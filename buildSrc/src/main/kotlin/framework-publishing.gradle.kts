import org.gradle.api.publish.maven.MavenPublication
import org.gradle.plugins.signing.Sign

plugins {
    `maven-publish`
    signing
}

// 库模块的统一发布配置：POM 元数据、签名、本地仓库。
//
// 为什么放在 buildSrc 而不是 apply 一个 gradle/*.gradle.kts 脚本插件：
// Gradle 能编译脚本插件，但 IDE 不一定会把 Gradle API 放进其 classpath，
// 于是 PublishingExtension 这类类型会显示为未解析。buildSrc 下的预编译脚本插件
// 被当作普通 Kotlin 项目索引，编辑器干净，各模块也能共用一份定义。

// Central 要求完整元数据，这几项缺任何一条都会被驳回，
// 且驳回发生在上传之后 —— 等于白跑一轮 CI，所以宁可提前读死。
val libName = "undecorated-window"
val repoUrl = "https://github.com/Jayvinz/kmp-undecorated-window"

publishing {
    // 本地构建只发布到项目内的 local-repo，不碰任何生产仓库。
    // 正式发布由 release workflow 完成：它把签名产物打包成 bundle 上传 Central。
    // 构建脚本里不配置生产仓库，是为了防止本地 publish 误发。
    repositories {
        maven {
            name = "local"
            url = rootProject.layout.projectDirectory.dir("local-repo").asFile.toURI()
        }
    }

    publications.withType<MavenPublication>().configureEach {
        pom {
            name.set(libName)
            description.set(
                "Frameless windows for Compose Multiplatform (KMP) desktop that keep native " +
                    "drag, resize, snap and double-click-to-maximize on Windows, macOS and Linux."
            )
            url.set(repoUrl)
            licenses {
                license {
                    name.set("Apache License 2.0")
                    url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                }
            }
            developers {
                developer {
                    id.set("Jayvinz")
                    name.set("Jayvin")
                }
            }
            scm {
                url.set(repoUrl)
                connection.set("scm:git:git://github.com/Jayvinz/kmp-undecorated-window.git")
                developerConnection.set("scm:git:ssh://git@github.com/Jayvinz/kmp-undecorated-window.git")
            }
        }
    }
}

// ---------------------------------------------------------------------------
// 签名
//
// Central 强制要求每个文件带 .asc。密钥来源按优先级：
//   1. 环境变量 SIGNING_KEY（ASCII-armored 私钥，CI 用这个）
//   2. Gradle 属性 signing.keyId / signing.password / signing.secretKeyRingFile
//      （本地 ~/.gradle/gradle.properties 里的那套，与 droid-spi 共用）
//
// 两者都没有时签名任务整体跳过 —— 本地构建照样能跑，只是产物不能发布。
// 这样既不会因为缺密钥让日常开发失败，也不会在 CI 里悄悄产出未签名的包：
// release workflow 会先检查密钥是否存在，不存在直接 fail。
// ---------------------------------------------------------------------------
val envSigningKey = providers.environmentVariable("SIGNING_KEY").orNull
val hasEnvKey = !envSigningKey.isNullOrBlank()
// Gradle 的 signing.keyId 只接受 8 位短 ID（如 00B5050F），传 16 位长 ID 会直接报
// "The key ID must be in a valid form" —— 而 gpg --list-secret-keys --keyid-format LONG
// 输出的正是 16 位，很容易顺手抄错。这里只做检测并给出可操作的提示，
// 不试图替用户改写全局配置（那是用户的文件，不该被构建脚本覆盖）。
val rawKeyId = providers.gradleProperty("signing.keyId").orNull
if (!rawKeyId.isNullOrBlank() && rawKeyId.trim().removePrefix("0x").length > 8) {
    logger.warn(
        "[undecorated-window] signing.keyId is a 16-char long ID ($rawKeyId) but Gradle " +
            "requires the 8-char short form. Use the last 8 chars " +
            "(${rawKeyId.trim().takeLast(8)}) in your Gradle properties."
    )
}

val hasPropKey = !rawKeyId.isNullOrBlank()

signing {
    // 没有任何密钥时不能设 required，否则所有 publish 任务都会因"无 signatory"失败
    isRequired = hasEnvKey || hasPropKey

    if (hasEnvKey) {
        // Gradle 在 password 为 null 时不会注册 signatory；
        // 未加密的私钥必须传空字符串而不是 null。
        useInMemoryPgpKeys(
            envSigningKey,
            providers.environmentVariable("SIGNING_PASSWORD").orNull ?: ""
        )
    }
    // 属性那条路径走插件内置的 signatory：它会自己读 signing.keyId /
    // signing.secretKeyRingFile / signing.password。这里不做 useInMemoryPgpKeys ——
    // 那个 API 要求第二个参数是 ASCII armored 文本，而 secretKeyRingFile
    // 是二进制密钥环，硬塞进去会解析失败。
}

if (hasEnvKey || hasPropKey) {
    // 逐个 publication 签名。KMP 会生成 kotlinMultiplatform 和 desktop 两个
    // publication，必须都签，漏一个 Central 就拒收。
    publishing.publications.withType<MavenPublication>().configureEach {
        signing.sign(this)
    }
    // 签名任务依赖 jar，避免并行时先签后打包导致签名对不上
    tasks.withType<Sign>().configureEach {
        mustRunAfter(tasks.withType<org.gradle.jvm.tasks.Jar>())
    }
}

// ---------------------------------------------------------------------------
// Javadoc jar
//
// Central 强制要求每个组件都带 javadoc 附件，缺了会得到
//   "Javadocs must be provided but not found in entries"
// 而且这个错误只在上传后的异步校验阶段才暴露 —— 上传本身是成功的，
// CI 全绿，几天后才发现根本没发出去。
//
// KMP 的 withJava() 会生成 compileJava，但不会自动挂 javadoc 任务，
// 所以这里自己产一个。
//
// 注意：任务注册必须平铺，不能在一个 tasks.register 的配置块里再 register ——
// 配置阶段不允许嵌套注册，会报
// "DefaultTaskContainer#register(...) cannot be executed in the current context"。
// ---------------------------------------------------------------------------
val javaSources = fileTree("src") { include("**/java/**/*.java") }

// 先把 Javadoc 任务注册出来（即使没有 Java 源也注册，避免 NO-SOURCE 导致附件缺失）
val javadocTask = tasks.register<Javadoc>("javadocForPublication") {
    group = "documentation"
    description = "Generates Javadoc from the Java sources in this module."
    source = javaSources
    // 源码含中文，CI 跑 Linux 而本地跑 Windows，固定 UTF-8 才能可复现
    options.encoding = "UTF-8"
    isFailOnError = false
    // 用 runtimeClasspath 而不是 compileClasspath：本库的 JNA 是 implementation 依赖，
    // 不在 compileClasspath 上，而 Java 源码直接 import com.sun.jna.*，
    // 用 compileClasspath 会刷一屏 "cannot find symbol" —— 不影响产物，但会淹没真正的错误。
    classpath = configurations.named("desktopRuntimeClasspath").get()
    // 没有源文件时不要 fail，让 jar 任务自己处理空目录
    onlyIf { !javaSources.isEmpty }
    // 未解析的类型（如 JDK 内部类）不该挡住发布；附件存在性才是 Central 的要求
    (options as StandardJavadocDocletOptions).addBooleanOption("Xdoclint:none", true)
    (options as StandardJavadocDocletOptions).addStringOption("Xmaxwarns", "1")
}

val javadocJar = tasks.register<Jar>("javadocJar") {
    group = "documentation"
    description = "Assembles a javadoc jar for Maven Central."
    archiveClassifier.set("javadoc")
    from(javadocTask)
    // 纯 Kotlin 模块没有 Java 源时产出一个说明文件。
    // 不能让任务整体跳过 —— 跳过等于附件缺失，Central 又会拒。
    if (javaSources.isEmpty) {
        from(
            resources.text.fromString(
                "This artifact is written in Kotlin. See the sources jar for KDoc."
            )
        ) { rename { "README.txt" } }
    }
}

// 每个 publication 必须有自己的 artifact 实例。
//
// KMP 有 kotlinMultiplatform 和 desktop 两个 publication，如果两者都挂同一个
// javadocJar，签名任务会为同一个 jar 产出两个 .asc，文件名相同 →
// Gradle 报 "uses this output of task signXxx without declaring a dependency"，
// 因为它无法确定该依赖哪个签名任务。
//
// 解法：artifactId 已由 publication 决定，这里给 Jar 任务带上 publication 名，
// 保证每个 publication 的 javadoc 附件是独立文件。
publishing.publications.withType<MavenPublication>().configureEach {
    val pubName = name
    val perPubJavadoc = tasks.register<Jar>("${pubName}JavadocJar") {
        group = "documentation"
        archiveClassifier.set("javadoc")
        // 文件名跟随 publication，避免与另一个 publication 的产物重名
        archiveBaseName.set(project.name)
        destinationDirectory.set(
            layout.buildDirectory.dir("javadoc-jars/$pubName")
        )
        from(javadocTask)
        if (javaSources.isEmpty) {
            from(
                resources.text.fromString(
                    "This artifact is written in Kotlin. See the sources jar for KDoc."
                )
            ) { rename { "README.txt" } }
        }
    }
    artifact(perPubJavadoc)
}
