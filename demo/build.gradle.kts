import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
}

kotlin {
    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    sourceSets {
        val desktopMain by getting {
            dependencies {
                implementation(project(":undecorated-window"))
                implementation(compose.desktop.currentOs)
                implementation(compose.material3)
                implementation(compose.materialIconsExtended)
                // 仅 VerifyNative 需要：直接问系统要样式位和命中结果。
                // 业务代码（Main.kt / Verify.kt）不需要 JNA —— 这就是库封装的目的。
                implementation("net.java.dev.jna:jna-platform:5.14.0")
            }
        }
    }
}

// 验证任务：跑库的自检
tasks.register<JavaExec>("verify") {
    group = "verification"
    mainClass.set("demo.Verify")
    val comp = kotlin.targets.getByName("desktop")
        .compilations.getByName("main") as org.jetbrains.kotlin.gradle.plugin.KotlinCompilation<*>
    classpath = files(
        comp.output.allOutputs,
        comp.runtimeDependencyFiles
    )
    dependsOn("desktopMainClasses")
}

// 更严格的一轮：样式位 + 命中测试
tasks.register<JavaExec>("verifyNative") {
    group = "verification"
    mainClass.set("demo.VerifyNative")
    val comp = kotlin.targets.getByName("desktop")
        .compilations.getByName("main") as org.jetbrains.kotlin.gradle.plugin.KotlinCompilation<*>
    classpath = files(
        comp.output.allOutputs,
        comp.runtimeDependencyFiles
    )
    dependsOn("desktopMainClasses")
}

// 真实鼠标拖动验证：四边缩放是否真的生效
tasks.register<JavaExec>("verifyResize") {
    group = "verification"
    mainClass.set("demo.VerifyResize")
    // 允许 -Pband=0 传入缩放带下限，用来对比修复前后
    (project.findProperty("band") as String?)?.let { args(it) }
    val comp = kotlin.targets.getByName("desktop")
        .compilations.getByName("main") as org.jetbrains.kotlin.gradle.plugin.KotlinCompilation<*>
    classpath = files(
        comp.output.allOutputs,
        comp.runtimeDependencyFiles
    )
    dependsOn("desktopMainClasses")
}

// Compose 窗口内的边缘缩放：纯 JFrame 测不出子 HWND 导致的失效
tasks.register<JavaExec>("verifyResizeCompose") {
    group = "verification"
    mainClass.set("demo.VerifyResizeCompose")
    val comp = kotlin.targets.getByName("desktop")
        .compilations.getByName("main") as org.jetbrains.kotlin.gradle.plugin.KotlinCompilation<*>
    classpath = files(comp.output.allOutputs, comp.runtimeDependencyFiles)
    dependsOn("desktopMainClasses")
}

compose.desktop {
    application {
        mainClass = "demo.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "UndecoratedDemo"
            packageVersion = "1.0.0"
        }
    }
}
