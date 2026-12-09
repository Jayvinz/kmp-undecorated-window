plugins {
    kotlin("multiplatform") version "2.1.0" apply false
    id("org.jetbrains.compose") version "1.7.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0" apply false
}

// 版本与坐标只在 gradle.properties 定义一次，各模块通过 providers.gradleProperty 读取。
// 不跨项目读模型，isolated projects 下也能正常工作。
subprojects {
    group = providers.gradleProperty("GROUP_ID").get()
    version = providers.gradleProperty("libVersion").get()
}
