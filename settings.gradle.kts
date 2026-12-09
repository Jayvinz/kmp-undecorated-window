rootProject.name = "undecorated-window"

include(":undecorated-window")
include(":demo")

pluginManagement {
    repositories {
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/public")
        gradlePluginPortal()
        mavenCentral()
        google()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}

dependencyResolutionManagement {
    repositories {
        // 本库的签名产物发布在这里。demo 仍用 project 依赖（verification 需要
        // 跑当前源码），但保留这个仓库是为了能用真实发布坐标做消费端自测：
        // 换掉 demo 的依赖声明即可验证 POM / 元数据 / 签名产物是否可用。
        maven {
            name = "local"
            url = rootDir.toURI().resolve("local-repo")
        }
        maven("https://maven.aliyun.com/repository/public")
        mavenCentral()
        google()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}
