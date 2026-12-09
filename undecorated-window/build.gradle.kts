import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    // 发布配置（POM 元数据、签名、local-repo）由 buildSrc 统一提供，
    // 与 droid-spi 的 framework-publishing 约定一致
    id("framework-publishing")
}

kotlin {
    jvm("desktop") {
        withJava()
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    explicitApi()   // 公共 API 必须显式声明可见性与返回类型，避免泄漏实现细节

    sourceSets {
        val desktopMain by getting {
            dependencies {
                // api：公共 API 直接暴露了 Composable，使用方编译期需要这两个
                api(compose.runtime)
                api(compose.ui)
                // implementation：只在本库内部使用，不泄漏到使用方编译期。
                // JNA 尤其重要 —— 使用方代码里不应出现 com.sun.jna.*
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation("net.java.dev.jna:jna:5.14.0")
                implementation("net.java.dev.jna:jna-platform:5.14.0")
            }
        }
    }
}
