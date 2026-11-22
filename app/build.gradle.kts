plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.minimalapp"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.minimalapp"
        minSdk = 24
        targetSdk = 35
        versionCode = 5
        versionName = "1.4"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    // APK 输出文件名带版本号，例如 Integrals-1.3-debug.apk
    // 说明：AGP 8 的公开 Variant API 不暴露 outputFileName，只能走旧 API 的 BaseVariantOutputImpl
    applicationVariants.all {
        val vName = this.versionName ?: "unversioned"
        val bType = this.buildType.name
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "Integrals-$vName-$bType.apk"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.compose.ui:ui-tooling-preview")
}

/**
 * 构建产物归档：每次 assemble 之后，把 APK 复制到项目根目录的 libs/。
 *
 * - 文件名本身带版本号（Integrals-1.3-debug.apk），所以旧版本不会被覆盖
 * - 只复制不删除，历史版本一直留着
 * - 目录结构打平，libs/ 下直接就是一堆 apk，不按 debug/release 分子目录
 */
val archiveApk = tasks.register<Copy>("archiveApk") {
    from(layout.buildDirectory.dir("outputs/apk")) {
        include("**/Integrals-*.apk")
    }
    into(rootProject.layout.projectDirectory.dir("libs"))
    includeEmptyDirs = false
    eachFile {
        relativePath = org.gradle.api.file.RelativePath(true, name)
    }
}

tasks.whenTaskAdded {
    if (name == "assembleDebug" || name == "assembleRelease") {
        finalizedBy(archiveApk)
    }
}
