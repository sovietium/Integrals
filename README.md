# Integrals
坚决不让这个app碰任何系统级权限。
极简无广告记账 App —— Kotlin + Jetpack Compose，单 Activity，零第三方依赖。

## 现在能做什么

- **记一笔**：金额、支出/收入、分类、备注、付款方式（可选）
- **按天查看**：顶栏左右箭头切上一天/下一天，点中间的日期弹出日历可跳到任意一天；未来日期不可选
- **当日小计**：顶部显示当天的支出与收入合计，严格等于下方列表之和
- **方式明细**：点顶栏「支出 ¥x ▾」或「收入 ¥x ▾」就地展开，按付款方式汇总
- **付款方式管理**：自建 / 改名 / 删除，支出与收入共用同一组标签
- **删除记录**：右侧垃圾桶，点击后先弹确认框（显示金额与备注），防误删
- **数据备份**：导出 / 导入 JSON，导入前自动快照

不做：广告、账号、云同步、多账本、预算提醒、图表社区。

## 环境

| 项 | 值 |
|---|---|
| JDK | 17（Temurin 17.0.19） |
| Gradle | 8.9（`D:\Android\gradle-8.9`） |
| AGP | 8.7.3 |
| Kotlin | 2.0.21 |
| compileSdk / targetSdk | 35 |
| minSdk | 24（Android 7.0 及以上） |
| Android SDK | `D:\Android\sdk`（见 `local.properties`） |

## 用 IntelliJ IDEA 打开

`File → Open` → 选本目录（**不是** `app` 子目录）→ 信任工程 → 等 Gradle 同步。

提示 "Gradle JVM" 时选 JDK 17。

## 构建

```bash
cd "D:\The Neoforge Mods\Android"
.\gradlew.bat assembleDebug    # Git Bash 用 ./gradlew assembleDebug
```

产物：`app/build/outputs/apk/debug/Integrals-<版本>-debug.apk`，例如 `Integrals-1.3-debug.apk`。

**构建后会自动复制一份到项目根目录 `libs/`**，文件名带版本号，旧版本不会被覆盖也不会被删除，可随时回滚。`libs/` 不进 git（单个 APK 约 9MB）。

首次全量约 3 分钟（下 AGP / Kotlin / Compose 依赖），之后增量 30 秒左右。

## 装到手机

```bash
adb install -r "app/build/outputs/apk/debug/Integrals-1.3-debug.apk"
```

或把 apk 拷到手机用文件管理器点开安装（需允许"未知来源"）。

## 代码结构

```
app/src/main/java/com/example/minimalapp/
├── MainActivity.kt   全部界面：列表、记账弹层、方式管理、备份入口
├── Record.kt         数据模型 + SharedPreferences 存储 + 金额工具
└── Backup.kt         备份序列化/解析/合并 + 自动快照管理
```

## 改哪里

| 想改 | 位置 |
|---|---|
| 界面布局 | `MainActivity.kt` 的 `LedgerScreen()` |
| 应用名 | `app/src/main/res/values/strings.xml` |
| 图标 | `app/src/main/res/drawable/ic_launcher.xml`（蓝底 + 白色积分号） |
| 分类清单 | `MainActivity.kt` 顶部的 `EXPENSE_CATEGORIES` / `INCOME_CATEGORIES` |
| 版本号 | `app/build.gradle.kts` 的 `versionCode` / `versionName` |
| 包名 | `app/build.gradle.kts` 的 `namespace` 与 `applicationId`，同时改 `MainActivity.kt` 的 `package` |

## 注意

- 当前是 `debug` 包，调试签名，能直接装手机。上架应用商店需配 `release` 签名。
- 工程不申请任何权限（无网络、无存储），装上不会有权限弹窗。
- IDEA 里没有 Android 插件，**没有 Compose 预览和 Logcat**，界面效果只能装到手机上看。

## 一个坑（换电脑时必看）

`gradle/wrapper/gradle-wrapper.properties` 的 `distributionUrl` 指向本地文件：

```
distributionUrl=file\:///D:/Android/gradle-8.9-bin.zip
```

原因：这台机器访问 `services.gradle.org` 时 TLS 握手失败，用官方 https 地址会让 IDEA 同步卡在 "Downloading Gradle"。

**拷到别的电脑**时改回：

```
distributionUrl=https\://services.gradle.org/distributions/gradle-8.9-bin.zip
```

若仍卡下载，可在 `Settings → Build, Execution, Deployment → Build Tools → Gradle` 里把 Distribution 选为 `Local installation`，目录填 `D:\Android\gradle-8.9`。
