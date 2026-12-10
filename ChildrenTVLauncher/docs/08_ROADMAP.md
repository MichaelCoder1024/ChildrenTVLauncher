# 儿童电视桌面（Children TV Launcher）— V1.0 研发路线图与工程初始化方案

> **文档状态**：V1.0 草案（第七阶段研发计划产出，待项目负责人审定后执行工程初始化）\
> **所属阶段**：第七阶段 — 研发计划及正式工程初始化（当前仅交付计划，**尚未创建 Android 工程**）\
> **日期**：2026-12-10\
> **依据基线**：[AGENTS.md](../AGENTS.md)、[00_PROJECT.md](00_PROJECT.md)（REQ-001～REQ-061）、[11_DECISIONS.md](11_DECISIONS.md)（DEC-001～DEC-013）、[05_ARCHITECTURE.md](05_ARCHITECTURE.md)、[06_CODING_SPEC.md](06_CODING_SPEC.md)\
> **范围承诺**：P0 / P1 / P2 仅为研发执行顺序，**不删减 V1.0 全部 61 项需求（REQ-001～REQ-061）与 15 项验收目标（AC-01～AC-15）**；雷鸟鹤 6 的 `TV-01～TV-08` 当前均为 **`未验证`**。

---

## 1. 里程碑规划（M0 ～ M5）

遵循“**先打通工程基线 → 最早验证雷鸟鹤 6 核心准入门禁（P0） → 再推进纯规则与核心业务闭环（P1） → 完善引导/临时授权/提醒/异常（P2） → 全量真机验收与部署**”原则，避免在未确认电视原生 Home 接管与外部紧急恢复前盲目堆砌大量 UI 代码。

| 里程碑 | 优先级 | 目标与核心范围 | 关联任务 | 关键门禁（Exit Criteria） |
|---|---|---|---|---|
| **M0：正式工程初始化** | 基础 | 创建 `:core-domain` + `:app` 双模块 Gradle 工程、Version Catalog、静态检查（`ktlint`/`detekt`/Lint）、Manifest 与组件空骨架 | `T-001` ～ `T-002` | `./gradlew :core-domain:test :app:assembleDebug :app:lint ktlintCheck detekt` 全通过；`:core-domain` 零 Android 依赖；无 `INTERNET` 权限 |
| **M1：P0 核心管控骨架与最早雷鸟鹤 6 真机门禁** | **P0** | 实现 `HomeSwitchManager`（`PROVISIONING` 事务启用与 `rollbackToDisabled()` 回退）、`CrashGuard` 双保险、`GuardAccessibilityService` 最小管控骨架，并在**雷鸟鹤 6 真机最早验证 `TV-01`（默认 Home 接管与回退）、`TV-08`（外部紧急恢复）、`TV-07`（连续崩溃恢复）** | `T-003` ～ `T-006` | **准入生死门禁**：雷鸟鹤 6 实测 `TV-01`（DEC-013 选项 A 原生默认 Home 接管成功 + 失败回退无残留）、`TV-08`（外部 ADB 紧急恢复闭环）、`TV-07`（3 次未稳定启动自动回原桌面无黑屏）全部通过；若不达标立即暂停并上报负责人决策 |
| **M2：P1 领域规则引擎与持久化闭环** | **P1** | 在 `:core-domain` 完成三大状态机、12 槽位自由排列/跳空位算法、周时段合并、5分/1分提醒调度、PBKDF2 密码与 60 秒跨重启冷却、3 套隐藏序列、墙钟回退保护；在 `:app/data` 完成 `AtomicConfigStore` 与 `PackageCatalogRepository` | `T-007` ～ `T-011` | L1 纯 JVM 单测覆盖全部核心规则与边界用例并通过；`AtomicConfigStore` 原子写入与 `.bak` 损坏回退测试通过 |
| **M3：P1 核心 TV UI 与主业务闭环** | **P1** | 实现 `UI-00` 星际驾驶舱 4 态组件库与 `TvSafeArea`、`P02` 儿童桌面（正常/空态/锁定/家长编辑/移动模式）、`P03` 方向键密码弹窗、`P04` 添加应用页、`P05/P06` 设置中心与周时长时段配置 | `T-012` ～ `T-016` | 遥控器单焦点铁律（`Selected` vs `Focused` 分离）、移动模式锁网格、短按退格/长按清空、焦点记忆、零内部工程术语文案全部通过 L2 测试与静态检查 |
| **M4：P2 引导、临时授权、计时提醒与全量管控** | **P2** | 实现 `P01` 5 步初始化引导、`P07` 临时授权与主动锁定、`P08` 身份安全设置、`P09` 管控与权限诊断、`UsageMonitorService` 计时心跳与休眠暂停、`O01` 提醒浮层、到期锁定与音频焦点暂停、完整按键/窗口双层拦截及 `UI-14` 弹窗 | `T-017` ～ `T-020` | 全部 61 项需求代码闭环、静态检查零错误、L1 + L2 自动化测试全绿 |
| **M5：全量测试验收与家庭部署（第九～十阶段）** | 验收 | 补全雷鸟鹤 6 真机 `TV-02～TV-06`（Bilibili 快捷键、跨跳、HDMI/直播/投屏、DRM 浮层与音频暂停、浅休眠待机、长按返回手感）及 `AC-01～AC-15` 全量离线验收、Release 签名打包与家庭部署 | `T-021` ～ `T-022` | `TV-01～TV-08` 与 `AC-01～AC-15` 实测记录完整且获负责人签收（含外部紧急恢复文档归档） |

---

## 2. 最早真机验证里程碑（M1）与需另行授权的设备操作清单

遵循 `AGENTS.md` §4，涉及真实电视（**TCL 雷鸟鹤 6**）的任何配置修改或高风险操作，**必须在执行前逐项说明影响与恢复途径，并获得项目负责人单独明确授权，绝不擅自执行**：

| 序号 | 需另行授权的设备操作（M1 / M5） | 所属里程碑 | 预期影响 | 恢复途径 | 对应验收 |
|---|---|---|---|---|---|
| **DEV-01** | 开启雷鸟鹤 6 开发者选项 / 网络 ADB 调试并完成电脑端 RSA 信任授权 | M1 前置 | 开放局域网 ADB 调试端口，允许安装测试 APK 与读取只读诊断日志 | 电视设置中随时可关闭 ADB 调试开关 | TV-08 前置 |
| **DEV-02** | 通过 ADB 安装本应用调试版 APK（`adb install`） | M1 | 仅新增一个普通第三方应用，不修改任何系统分区或原系统桌面 | `adb uninstall <pkg>` 一键卸载 | TV-01 / TV-08 |
| **DEV-03** | 在雷鸟鹤 6 上演练外部紧急恢复（`adb shell pm disable-user --user 0 <selfPkg>` / `adb uninstall <selfPkg>`） | M1（**最早执行**） | 验证忘记密码/锁死时从外部电脑彻底解除本应用接管；**严禁触碰原系统桌面及其他无障碍服务** | 重新安装或 `pm enable <selfPkg>` | **TV-08（REQ-005）** |
| **DEV-04** | 在 `PROVISIONING` 态下将本应用 `HomeLauncherAlias` 设为系统默认 Home（系统设置页或 `adb shell cmd role` / `cmd package set-home-activity`）并测试失败回退 | M1 | 临时将电视 Home 键指向本应用，用于验证原生默认 Home 接管与 `rollbackToDisabled()` 自动回退 | 触发回退自动禁用 `HomeLauncherAlias`；异常时用已验证的 DEV-03 外部 ADB 命令秒级恢复原桌面 | **TV-01（REQ-041/042/050～054）** |
| **DEV-05** | 在雷鸟鹤 6 开启本应用的 `GuardAccessibilityService` 无障碍服务（系统设置或 ADB 仅追加本服务，不清空其他服务） | M1 / M5 | 允许本应用监听窗口变化、拦截非授权遥控器按键与绘制右上角提醒浮层 | 系统设置关闭无障碍开关，或使用 DEV-03 停用/卸载本应用 | TV-02 / TV-03 / TV-04 |
| **DEV-06** | 仅在 Debug 构建中触发受控测试崩溃（3 次 15 秒内启动崩溃）演练 `CrashGuard` 自动恢复 | M1 | 验证 60 秒内连续 3 次启动崩溃后自动禁用 `HomeLauncherAlias` 并返回原系统桌面 | 触发后自动回原桌面；若出现黑屏异常立即执行已验证的 DEV-03 恢复 | **TV-07（REQ-060）** |
| **DEV-07** | 授予常规辅助权限（`GET_USAGE_STATS`、`dumpsys deviceidle whitelist +<pkg>`，可选） | M5 | 提升前台校对与后台计时保活稳定性，不涉及 Root/Device Owner/账号 | `appops reset` / `deviceidle whitelist -<pkg>` 或卸载即清除 | TV-05 |

---

## 3. `:app` 与 `:core-domain` 工程初始化方案（M0）

> **说明**：以下初始化方案待您确认后再执行（当前仓库内尚无任何 Gradle 或 Kotlin 代码文件）。

### 3.1 工程根目录与模块结构

在 `ChildrenTVLauncher/` 目录下创建标准双模块 Gradle Kotlin DSL 工程（与 `docs/` 平级，不污染已有文档）：

```text
ChildrenTVLauncher/
├── docs/                                # 既有阶段文档基线（保持不变）
├── gradle/
│   ├── libs.versions.toml               # 统一 Version Catalog 版本锁定
│   └── wrapper/                         # Gradle Wrapper（8.9+）
├── config/
│   └── detekt/detekt.yml                # detekt 静态分析配置
├── build.gradle.kts                     # 根工程插件与 ktlint/detekt 统一配置
├── settings.gradle.kts                  # include(":core-domain", ":app")
├── gradle.properties                    # JVM 内存、Kotlin/Compose 编译优化
├── core-domain/
│   ├── build.gradle.kts                 # plugins { kotlin("jvm") } — 零 Android 依赖
│   └── src/
│       ├── main/kotlin/com/childrentv/launcher/domain/...
│       └── test/kotlin/com/childrentv/launcher/domain/...
└── app/
    ├── build.gradle.kts                 # Android Application + Compose Plugin + Serialization
    ├── proguard-rules.pro
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml      # EntryActivity + HomeLauncherAlias(enabled=false) + GuardAccessibilityService + UsageMonitorService(specialUse)，严禁 INTERNET 权限
        │   ├── res/xml/accessibility_service_config.xml
        │   ├── res/values/strings.xml
        │   └── kotlin/com/childrentv/launcher/...
        ├── test/kotlin/...              # JVM 单元测试（Robolectric/纯逻辑）
        └── androidTest/kotlin/...       # Compose 焦点与仪器测试骨架
```

### 3.2 拟锁定的构建工具与依赖版本（`gradle/libs.versions.toml`）

| 类别 | 组件 / 插件 | 拟锁定版本 | 说明（对齐 DEC-013） |
|---|---|---|---|
| **JDK / Gradle** | JDK / Gradle Wrapper | **JDK `17.0.20.1`** / **Gradle `8.13`** | 已于本机实测锁定（`ms-17.0.20.1` + `ANDROID_HOME=~/Library/Android/sdk` 含 `android-34` / `android-35`） |
| **构建插件** | Android Gradle Plugin (AGP) | **`8.7.3`** | 支持 Gradle 8.9+、`compileSdk = 35`、Kotlin 2.0 |
| **语言与编译器** | Kotlin / Compose Compiler Plugin | **`2.0.21`** / `org.jetbrains.kotlin.plugin.compose` | 禁用旧版 `kotlinCompilerExtensionVersion` |
| **Android SDK** | `compileSdk` / `minSdk` / `targetSdk` | **`35` / `26` / `34`** | 与本机已装 SDK 平台完全匹配 |
| **Compose & TV** | Compose BOM / `androidx.tv:tv-material` | **`2024.10.01`**（Foundation `1.7.4`） / **`1.0.1`** | **不引入 `androidx.tv:tv-foundation`**；`tv-material 1.0.1` 包含低版本 ExoPlayer Surface 渲染修复 |
| **基础库** | `androidx.core:core-ktx` / `activity-compose` / `lifecycle-runtime-compose` / `lifecycle-process` | `1.15.0` / `1.9.3` / `2.8.7` / `2.8.7` | `lifecycle-process` 用于 `ProcessLifecycleOwner` 切后台退出家长态 |
| **协程与序列化** | `kotlinx-coroutines` / `kotlinx-serialization-json` | **`1.9.0`** / **`1.7.3`** | `kotlinx-serialization-json` 仅在 `:app`（`:app/data`）引入，不进入 `:core-domain` |
| **静态检查** | `ktlint-gradle`（ktlint `1.3.1`） / `detekt` | **`12.1.2`** / **`1.23.7`**（或兼容 Kotlin 2.0 最新稳定版，初始化编译实测确认） | 若初始化实测 `detekt 1.23.x` 与 Kotlin 2.0.21 存在 K2 解析兼容问题，立即切换至实测通过的兼容版本并记录 |
| **测试库** | `junit5` / `junit4` / `kotlinx-coroutines-test` / `compose-ui-test` | `5.11.3` / `4.13.2` / `1.9.0` / BOM 托管 | `:core-domain` 使用纯 JVM JUnit5，零模拟器依赖 |

> **本机环境实测备注（2026-12-10 只读核查）**：已核查本机 `~/Library/Android/sdk/platforms` 存在 `android-34` 与 `android-35`；当前默认 shell 未配置 `JAVA_HOME` 与 `ANDROID_HOME` 环境变量，在正式初始化并首次执行 Gradle 验证前，需定位 Android Studio 内置 JBR 17 或确认本机 JDK 17 路径。

### 3.3 初始化阶段验证命令（M0 验收门禁）

工程初始化完成后，必须依次执行并如实记录以下命令输出（任何一项失败均不得标记 M0 完成）：

```bash
# 1. 纯 JVM 领域层编译与单元测试（验证零 Android 依赖）
./gradlew :core-domain:test

# 2. Android TV Debug APK 构建（验证 Kotlin 2.0 + Compose BOM + tv-material + Manifest 兼容）
./gradlew :app:assembleDebug

# 3. 静态代码风格、复杂度与 Android Lint 检查
./gradlew ktlintCheck detekt :app:lintDebug

# 4. 离线红线核查（确认合并后的 Manifest 不含 INTERNET 权限）
grep -rn "android.permission.INTERNET" ChildrenTVLauncher/app/src/main/AndroidManifest.xml || echo "OK: No INTERNET permission"
```

---

## 4. 下一步执行门禁

本路线图与 [09_TASKS.md](09_TASKS.md) 经项目负责人确认后：
1. 授权执行 **M0（`T-001` ～ `T-002`）**：创建正式双模块 Android 工程并跑通全部 M0 验证命令，结项第七阶段；
2. 进入第八阶段，优先推进 **M1（`T-003` ～ `T-006`）** 并在获得设备操作单独授权后，于 **TCL 雷鸟鹤 6** 上第一时间执行 `TV-08` / `TV-01` / `TV-07` 真机准入门禁验收。
