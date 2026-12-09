plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "1.9.24"
    id("org.jetbrains.intellij") version "1.17.4"
}

group = "com.wxr"
version = "3.17.0"

repositories {
    mavenCentral()
}

dependencies {
    // 只依赖平台自身，不引入任何第三方库（JSON 解析自带，见 MiniJson.kt）
}

intellij {
    // 2023.3 起兼容，覆盖 2023.3 ~ 2025.x
    version.set("2023.3.8")
    type.set("IC")
}

tasks {
    patchPluginXml {
        sinceBuild.set("233")
        untilBuild.set(provider { null })
    }
    buildSearchableOptions {
        enabled = false
    }
    compileKotlin {
        kotlinOptions.jvmTarget = "17"
    }
    compileJava {
        sourceCompatibility = "17"
        targetCompatibility = "17"
    }
    signPlugin {
        enabled = false
    }
    publishPlugin {
        enabled = false
    }
}
