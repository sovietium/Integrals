# MinimalApp

极简 Android 工程骨架 —— Kotlin + Jetpack Compose，单 Activity，零第三方依赖。

## 环境

| 项 | 值 |
|---|---|
| JDK | 17（你机器上的 Temurin 17.0.19） |
| Gradle | 8.9（`D:\Android\gradle-8.9`） |
| AGP | 8.7.3 |
| Kotlin | 2.0.21 |
| compileSdk / targetSdk | 35 |
| minSdk | 24（Android 7.0 及以上都能装） |
| Android SDK | `D:\Android\sdk`（见 `local.properties`） |

## 用 IntelliJ IDEA 打开

`File → Open` → 选本目录（**不是** 选 `app` 子目录）→ 信任工程 → 等 Gradle 同步。

同步时如果提示 "Gradle JVM"，选 JDK 17。

## 构建

```bash
cd "D:\The Neoforge Mods\Android"
.\gradlew.bat assembleDebug    # Git Bash 里用 ./gradlew assembleDebug
```

或在 IDEA 右侧 Gradle 面板双击 `app → Tasks → build → assembleDebug`。

首次全量约 3 分钟（要下 AGP、Kotlin、Compose 依赖），之后增量 30 秒左右。
产物：`app/build/outputs/apk/debug/app-debug.apk`

## 装到手机

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

或直接把 apk 拷到手机，用文件管理器点开安装（需允许"未知来源"）。

## 改哪里

- **界面**：`app/src/main/java/com/example/minimalapp/MainActivity.kt` 里的 `HomeScreen()`
- **应用名**：`app/src/main/res/values/strings.xml`
- **图标**：`app/src/main/res/drawable/ic_launcher.xml`（当前是个蓝色三角）
- **包名**：`app/build.gradle.kts` 的 `namespace` 与 `applicationId`，同时要改 `MainActivity.kt` 的 `package`
- **版本号**：`app/build.gradle.kts` 的 `versionCode` / `versionName`

## 注意

- 当前是 `debug` 包，用调试签名，能直接装手机。要发布到应用商店得配 `release` 签名。
- 工程没申请任何权限（无网络、无存储），所以装上不会有权限弹窗。
- IDEA 里没有 Android 插件，所以**没有 Compose 预览和 Logcat**，界面效果靠装到手机上看。

## 一个坑（换电脑时必看）

`gradle/wrapper/gradle-wrapper.properties` 里的 `distributionUrl` 已被我改成**本地路径**：

```
distributionUrl=file\:///D:/Android/gradle-8.9-bin.zip
```

原因：这台机器上 `services.gradle.org` 的 TLS 握手失败（官方 Gradle 下载地址被墙），
用原始 `https` 地址会让 IDEA 同步卡在"Downloading Gradle"上。指向本地 zip 后完全离线可用。

**把工程拷到别的电脑时**，把这一行改回：

```
distributionUrl=https\://services.gradle.org/distributions/gradle-8.9-bin.zip
```

如果 IDEA 同步仍然卡下载，可以在 `Settings → Build, Execution, Deployment → Build Tools → Gradle`
里把 "Distribution" 选为 `Local installation`，目录填 `D:\Android\gradle-8.9`。
