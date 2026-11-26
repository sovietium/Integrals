import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// 签名信息从 keystore.properties 读取。该文件与 keystore/ 目录都在 .gitignore 里，
// 不会进仓库；换机器时把这两样单独拷过去即可。
val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        FileInputStream(keystorePropsFile).use { load(it) }
    }
}

android {
    namespace = "com.example.minimalapp"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.minimalapp"
        minSdk = 24
        targetSdk = 35
        versionCode = 14
        versionName = "1.12.2"
    }

    signingConfigs {
        create("release") {
            if (keystorePropsFile.exists()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 有 keystore 就用正式签名；没有（比如别人 clone 下来）退回 debug 签名，保证仍能构建
            signingConfig = if (keystorePropsFile.exists()) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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
