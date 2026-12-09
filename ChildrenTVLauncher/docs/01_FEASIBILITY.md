# 儿童电视桌面 — 技术可行性研究与技术路线对比

> **文档状态**：已确认（第二阶段定案，依据 DEC-009）\
> **阶段**：第二阶段 技术可行性研究与路线对比（已完成；经负责人批准跳过 2.3 真机 PoC 验证）\
> **日期**：2026-12-09\
> **依据基线**：[AGENTS.md](../AGENTS.md)、[00_PROJECT.md](00_PROJECT.md)（V1.0，REQ-001～REQ-061）、[11_DECISIONS.md](11_DECISIONS.md)（DEC-001～DEC-009）\
> **重要声明**：本文档基于 Android 官方文档、AOSP 源码机制及 Android TV / Google TV 常规权限模型完成研究。按 DEC-009 决策，第二阶段不执行真机 PoC 验证，**文中所有标注“待真机验证”的能力当前均处于“未真机验证”状态**，留待后续研发与真机测试阶段实测并针对性适配，不得将其视为已真机验证通过。

---

## 1. 整体技术可行性结论

### 1.1 总体判断

在**不 Root、无厂商系统签名、仅使用 APK 安装 + ADB 辅助配置**的家庭部署条件下，儿童电视桌面 V1.0 的 **61 项需求（REQ-001～REQ-061）呈现明显分层**：

1. **业务闭环层（约 36 项，主要为桌面 UI、编辑、家长密码/会话、时长规则配置、本地持久化、离线运行）**：**理论可行**，基于标准 Android / Leanback 公开 API 即可实现，不依赖特殊系统权限。
2. **系统级管控与防绕过层（约 18 项，核心 P0 能力：默认桌面接管、禁止跨应用跳转、禁用非白名单与系统入口、限制 HDMI/直播/投屏、到期强制退出与锁定、后台提醒、连续崩溃恢复原桌面）**：**强依赖设备系统能力与权限模型（有条件可行 / 待真机验证）**。
   - **普通第三方 Launcher** 绝对无法满足本项目“严格准入、禁止绕过（DEC-006 / REQ-050）”的要求。
   - **Device Owner（DPC）+ Lock Task Mode + ADB 辅助配置** 是 AOSP 原生安全模型下最接近“严格管控”的标准路线，但**大量消费级 Android TV / Google TV 及国内厂商电视固件未声明 `android.software.device_admin` 特性，或裁剪了 DevicePolicyManager / LockTaskController 能力**，因此无法默认所有电视均支持。
   - **Launcher + AccessibilityService + ADB 辅助授权（`WRITE_SECURE_SETTINGS` / `PACKAGE_USAGE_STATS` / `SYSTEM_ALERT_WINDOW` 等）** 在电视端兼容性显著高于 Device Owner（如开源/社区方案 Projectivy Launcher 的思路），但其管控属于“事件拦截 + 窗口状态纠偏 + 包状态控制”的组合，在防瞬时跳转、强杀第三方应用、拦截厂商硬编码按键与底层信号源切换上存在固有短板，且受部分国产电视后台查杀无障碍服务的风险影响。
3. **存在明确需求与系统能力冲突的硬边界**：
   - **HDMI / 电视直播 / 投屏（REQ-047）与遥控器专用快捷键（REQ-046）**：在部分电视上由电视主板 MCU、底层 HAL 或 `PhoneWindowManager` 硬编码路由直接接管信号源或拉起厂商应用，普通应用层甚至无障碍服务可能完全收不到按键事件或无法阻止硬件通道切换。
   - **禁止第三方应用之间直接跳转，即使目标在白名单内（REQ-045 / DEC-006）**：Android 原生 `Lock Task Mode` 仅校验“目标包是否在 `lockTaskPackages` 白名单中”，**原生并不阻止白名单应用 A 直接跳转到白名单应用 B**；普通应用更无法在内核/AMS 启动前拦截其他应用发出的 `startActivity()`，只能通过“动态单应用白名单（按需放行）”或“事后窗口变化检测拉回”实现，后者存在短暂闪现窗口。
   - **目标设备信息**：已知机型为 TCL 雷鸟鹤 6，支持打开 ADB，遥控器含 Bilibili 快捷键。系统版本、按键分发与管控能力仍待验证，核心 P0 能力的最终可行性**必须依赖目标真机实测**，符合基线“严格准入：不达标则不正式启用（REQ-050 / DEC-006）”。

---

## 2. 技术候选机制研究

本节和第 5 节保留路线比较记录。路线 B 的已批准范围及待验收项见第 6～9 节。

### 2.1 Launcher 及系统桌面接管

| 研究子项 | Android / AOSP 机制与电视端现实 | 关键限制与版本/厂商差异 |
|---|---|---|
| **第三方 Launcher 注册** | 在主 Activity 声明 `ACTION_MAIN` + `CATEGORY_HOME` + `CATEGORY_DEFAULT`（电视端同时声明 `CATEGORY_LEANBACK_LAUNCHER` 以便在应用列表中可见）。 | 仅声明 `CATEGORY_HOME` 不会自动成为默认桌面，且部分国产电视（如小米 PatchWall、海信 VIDAA、创维酷开、TCL）屏蔽了系统设置中的“默认主屏幕应用”选择入口。 |
| **替换默认桌面（启用管控）** | 1) **Device Owner 路线**：调用 `DevicePolicyManager.addPersistentPreferredActivity()` 将 `ACTION_MAIN + CATEGORY_HOME + CATEGORY_DEFAULT` 绑定到本应用，无需禁用原桌面即可强制接管。<br>2) **ADB / `cmd package set-home-activity`**：在部分 Android 10+ 设备上可通过 `cmd package set-home-activity` 或 `cmd role add-role-holder android.app.role.HOME <pkg>` 设置默认桌面。<br>3) **ADB 停用原桌面**：`pm disable-user --user 0 <stock_launcher>`（如 Google TV 的 `com.google.android.apps.tv.launcherx` 或 Android TV 的 `com.google.android.tvlauncher`），使本应用成为唯一 `CATEGORY_HOME` 候选。<br>4) **AccessibilityService 覆盖**：监听窗口/Home 事件并在进入原桌面时立即拉起儿童桌面（Projectivy 方案）。 | - 停用原桌面存在**黑屏/变砖高风险**：若儿童桌面卸载、失效或崩溃，无备选 Home 将导致无桌面可用（与 REQ-060 连续崩溃恢复原桌面直接冲突，除非有外部机制或原桌面未被 `disable-user` 而是通过默认优先级/Role/DPM 切换）。<br>- 国产定制 TV 往往将原桌面深度耦合广告、信号源管理、待机唤醒或语音服务，强制禁用可能导致系统异常或重启后被系统守护进程重新启用。 |
| **开机、重启、休眠、唤醒** | - 开机：系统启动完成由 `ActivityTaskManagerService` 启动默认 `CATEGORY_HOME` Activity（`Direct Boot` 未解锁阶段若设备开启 FBE 需考虑 `directBootAware`，但绝大多数电视无锁屏密码）。<br>- 休眠/唤醒：电视多为“浅休眠（STR / Suspend-to-RAM）”而非彻底关机，唤醒后直接恢复休眠前顶层 Activity（可能是第三方应用或原桌面），**未必触发 `BOOT_COMPLETED` 广播**，需监听 `ACTION_SCREEN_ON` / `ACTION_SCREEN_OFF` / `ACTION_DREAMING_STARTED`。 | - 许多国产电视开机默认播放开机广告并强制拉起厂商 Launcher，或唤醒时自动切回上次 HDMI 信号源。<br>- Android 8.0+ 禁止静态注册大多数隐式广播（`SCREEN_ON/OFF` 必须动态注册于前台服务或无障碍服务中）。 |
| **Home 键与 Back 键分发** | - **Home 键**：在 AOSP `PhoneWindowManager.interceptKeyBeforeDispatching()` / `interceptKeyBeforeQueueing()` 中由系统直接拦截并发送 `ACTION_MAIN + CATEGORY_HOME` Intent，**不会传递给普通 Activity 的 `onKeyDown()`**。<br>- **Back 键**：分发给当前焦点窗口。儿童桌面自身重写 `onBackPressed()` / `OnBackPressedDispatcher` 即可阻止按返回键退出桌面（REQ-043）。 | - 只有在儿童桌面成为真正默认 Home（或处于 Lock Task Mode 且启用 `LOCK_TASK_FEATURE_HOME`）时，在第三方应用中按 Home 才会稳定回到儿童桌面。<br>- 若原桌面未真正替换而仅靠无障碍监听切回，按 Home 会出现原桌面闪现。 |
| **解除管控与重新启用** | - **Device Owner 路线**：`clearPackagePersistentPreferredActivities()` + `stopLockTask()` + 启动原桌面，重启后仍保持停用；再次打开 App 时重新配置即可（完美匹配 REQ-051～054）。<br>- **非 Device Owner 路线**：普通应用无法在无特权下自我修改系统默认 Home Role 或重新 `pm enable` 已禁用的系统原桌面！若用 `PackageManager.setComponentEnabledSetting()` 停用自身 `HomeActivity` 别名（`activity-alias`），可尝试让系统解析其他 Home 候选，实际回退及重启表现待真机验证；再次打开主入口 Activity 时重新启用该 `activity-alias`——但系统可能会弹出“选择主屏幕应用”弹窗，或在部分 TV 上无法自动切回默认。 | 需在真机验证 `activity-alias` 开关方案 vs `DevicePolicyManager` 方案在启用/停用/重启后的真实行为。 |

**核心源码参考**：
- AOSP `frameworks/base/services/core/java/com/android/server/policy/PhoneWindowManager.java`（Home/Power/Assist/TV 按键拦截与分发）
- AOSP `frameworks/base/services/core/java/com/android/server/wm/RootWindowContainer.java` & `ActivityTaskManagerService.java`（默认 Home 启动与解析）

---

### 2.2 应用管理及访问控制

| 研究子项 | Android / AOSP 机制与电视端现实 | 关键限制与版本/厂商差异 |
|---|---|---|
| **获取已安装应用与包可见性** | Android 11（API 30）引入包可见性限制（Package Visibility）。桌面应用需在 Manifest 声明 `<queries>`（查询 `ACTION_MAIN` + `CATEGORY_LEANBACK_LAUNCHER` 及 `CATEGORY_LAUNCHER`），或声明 `QUERY_ALL_PACKAGES` 权限（本项目仅家庭自用，不涉及 Google Play 上架审核）。 | - 电视应用可能只声明 `CATEGORY_LEANBACK_LAUNCHER`，而侧载的手机/平板应用只声明 `CATEGORY_LAUNCHER`，需两者合并去重并优先读取 TV Banner/Icon。<br>- `PackageManager.getLeanbackLaunchIntentForPackage()` 与 `getLaunchIntentForPackage()` 需做兜底。 |
| **应用更新与失效清理（REQ-016/017）** | 监听 `ACTION_PACKAGE_ADDED` / `REMOVED` / `REPLACED` / `CHANGED`，并在回到桌面时校验 `PackageManager.getApplicationInfo()` 及可启动 Intent。 | 需区分“应用卸载”与“应用正在更新/外部存储未挂载（`ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE`）”，避免误删桌面布局（对应 R-06）。 |
| **阻止非白名单应用启动（REQ-044）** | 1) **Device Owner + Lock Task Mode**：系统层 `LockTaskController` 直接阻止未在 `setLockTaskPackages()` 中的 Activity 启动（最强）。还可配合 `setPackagesSuspended()`（API 24+）或 `setApplicationHidden()`（API 21+）彻底冻结非白名单应用。<br>2) **AccessibilityService 监听 + 纠偏**：监听 `TYPE_WINDOW_STATE_CHANGED` 获取前台包名，发现非白名单包时立即 `performGlobalAction(GLOBAL_ACTION_HOME)` 或拉起儿童桌面/锁屏页。 | - 无障碍方案属于**事后纠偏**，存在几十到数百毫秒的目标界面闪现。<br>- Android 10+ **后台启动 Activity 限制（BAL）** 会拦截后台服务直接调用 `startActivity()`；但拥有 `SYSTEM_ALERT_WINDOW` 权限、作为活跃 `AccessibilityService` 或作为 `Device Owner` 可获得 BAL 例外（Android 14+ 需显式处理 `PendingIntent` 标志）。 |
| **禁止第三方应用间直接跳转，即使目标在白名单内（REQ-045 / DEC-006）** | **关键技术难点**：<br>- 若将全部 12 个白名单应用同时加入 `setLockTaskPackages()`，Android 原生 `LockTaskController` **允许白名单应用 A 直接跳转到白名单应用 B**，**违背 REQ-045**！<br>- **可行架构解法（动态单应用白名单）**：在 Device Owner + Lock Task Mode 下，任意时刻 `setLockTaskPackages()` 仅包含 `[儿童桌面, 当前从儿童桌面启动的唯一目标应用, 必要系统例外组件]`。当儿童退回桌面启动下一个应用时，动态更新白名单。这样应用 A 尝试跳转到白名单内的应用 B 时，系统会直接拒绝！<br>- 若无 Device Owner，则仅能靠无障碍服务记录“当前合法会话包名”，发现前台切换为其他第三方包（即使在白名单内）即刻强制退回桌面（仍有短暂闪现）。 | - 动态单应用白名单需真机验证：`setLockTaskPackages()` 在已处于 Lock Task Mode 时动态更新的生效时机，以及部分多进程/多包名组件应用（如某些视频 App 登录/支付子包）的兼容性。<br>- Android 公开 API **不存在**供第三方应用拦截其他应用 `startActivity()` 的前置 Hook（`IActivityTaskManager` 拦截仅限系统级/Framework 修改）。 |
| **必要系统组件例外（输入法、权限弹窗等）** | 输入法（IME）以 `TYPE_INPUT_METHOD` 窗口叠加，不改变顶层 Activity；但系统权限弹窗（`com.android.permissioncontroller` / `com.google.android.packageinstaller`）、蓝牙/音量浮层、系统 Toast 属于系统包。 | 若使用 Lock Task Mode 或无障碍包名白名单，**必须精准识别并放行必要系统弹窗 Activity（而非整个系统设置包）**，否则权限弹窗会被拦截导致应用无法使用；同时需防止通过弹窗内的“前往设置”链接逃逸（REQ-046）。 |
| **检测第三方应用退出、崩溃与前后台切换** | - 第三方应用正常退出或崩溃后，系统自动回退到任务栈底部的默认 Launcher（触发儿童桌面 `onResume()`），天然满足 REQ-059。<br>- 实时监测前后台切换：可通过 `AccessibilityService`（`TYPE_WINDOW_STATE_CHANGED`）或轮询 `UsageStatsManager.queryEvents()`（需 `PACKAGE_USAGE_STATS` 权限，可用 ADB `appops set <pkg> GET_USAGE_STATS allow` 授予）。 | - 部分电视应用崩溃后系统弹出“应用已停止运行”系统对话框，需确认焦点与自动恢复行为。<br>- 仅靠 `UsageStatsManager` 存在轮询延迟，适合作为辅助校对而非实时拦截主通道。 |

**核心源码参考**：
- AOSP `frameworks/base/services/core/java/com/android/server/wm/LockTaskController.java`（Lock Task 白名单校验 `isPackageAllowlisted` 与任务锁定逻辑）
- AOSP `frameworks/base/services/core/java/com/android/server/wm/BackgroundActivityStartController.java`（Android 10～14+ 后台启动 Activity 限制与豁免条件）

---

### 2.3 系统功能及遥控器管控

| 研究子项 | Android / AOSP 机制与电视端现实 | 关键限制与版本/厂商差异 |
|---|---|---|
| **Home / Back / Menu / Settings 按键** | - `KEYCODE_HOME`：由 `PhoneWindowManager` 直接消费，触发默认 Home。<br>- `KEYCODE_BACK` / `KEYCODE_MENU`：普通应用与无障碍服务（`flagRequestFilterKeyEvents` + `onKeyEvent()`）均可拦截。<br>- `KEYCODE_SETTINGS`：在 AOSP `PhoneWindowManager` 或 `global_keys.xml` 中常被系统直接处理拉起 `TvSettings`，**未必分发到 `AccessibilityService.onKeyEvent()`**；但可通过 Lock Task Mode 或 `setPackagesSuspended` / 窗口纠偏阻止 `TvSettings` 呈现。 | 不同品牌电视 `global_keys.xml` 映射差异极大。 |
| **遥控器特殊按键及应用快捷键（Netflix / 爱奇艺 / 优酷 / 语音键等）** | 常见两类实现：<br>1) 映射为 Android `KeyEvent`（如 `KEYCODE_BUTTON_1`～`16`、厂商自定义 KeyCode、或通过 `global_keys.xml` 广播拉起对应包）；<br>2) `PhoneWindowManager` 硬编码直接启动特定应用或语音助手（`KEYCODE_ASSIST` / `KEYCODE_VOICE_ASSIST` / `KEYCODE_SEARCH`）。 | - 若走 `InputDispatcher` 普通按键流程，`AccessibilityService.onKeyEvent()` 可拦截。<br>- 若在 `PhoneWindowManager.interceptKeyBeforeQueueing()` 直接消费并拉起目标应用，则按键拦截无效，只能靠 **Lock Task Mode 阻断目标 Activity 启动** 或 **Device Owner 停用/挂起目标包** 兜底。 |
| **系统设置、应用商店、语音助手（REQ-046）** | - **Device Owner 路线**：`LockTaskController` 阻止非白名单包启动 + `UserManager.DISALLOW_APPS_CONTROL` / `DISALLOW_INSTALL_APPS` / `DISALLOW_UNINSTALL_APPS` / `DISALLOW_CONFIG_DATE_TIME` / `DISALLOW_SAFE_BOOT` 等用户限制 + 必要时对商店/语音包执行 `setPackagesSuspended()`。<br>- **无障碍路线**：检测到设置/商店/语音包窗口即刻退回桌面。 | 语音助手在部分国产电视上以**系统级悬浮层（Overlay / Service）** 形式拉起，可能不切换顶层 Activity，需真机实测其窗口类型及能否被 `setPackagesSuspended` 或 `DISALLOW` 限制。 |
| **HDMI、电视直播、投屏（REQ-047）** | **高风险难点领域**：<br>- **投屏（Miracast / DLNA / 乐播 / Google Cast / Chromecast built-in）**：多为独立系统或第三方服务/应用（如 `com.google.android.apps.mediashell`、厂商乐播投屏包），通过局域网触发直接拉起播放 Activity。在 Device Owner 下可通过 Lock Task Mode 阻止其 Activity 抢占或挂起投屏包；在无障碍下可检测到投屏窗口后立即踢回。<br>- **电视直播（Live TV / TIF）**：Android TV 标准框架下为 `TvInputService` + Live Channels / 厂商直播 App，属于 Android 应用层，管控机制同上。<br>- **HDMI / 信号源切换（`KEYCODE_TV_INPUT` / 物理信号源键 / HDMI-CEC）**：**存在本质分歧**——部分电视的 HDMI 切换走 Android `TvInputManager` Activity；但许多国产电视/品牌电视的信号源切换由**底层 TV HAL / 主板 MCU** 直接切换显示通道（甚至通过 HDMI-CEC 自动唤醒切换），**完全绕过 Android Activity 栈与权限系统**。 | **明确冲突预警**：若目标电视的 HDMI 切换由底层硬件/MCU 直接接管，**纯 Android 应用层（即使拥有 Device Owner）在当前非 Root/非厂商固件条件下无法阻止硬件通道切换**。必须在目标真机上实测。 |
| **保留电源、待机、音量、静音（REQ-048）** | `KEYCODE_POWER`、`KEYCODE_SLEEP`、`KEYCODE_VOLUME_UP/DOWN/MUTE` 在 `PhoneWindowManager` 底层处理；Lock Task Mode 中启用 `LOCK_TASK_FEATURE_GLOBAL_ACTIONS` 即可保留长按电源关机/重启菜单；音量与静音在 Lock Task Mode 下默认保留。 | 需在真机确认音量调节 UI 在 Lock Task Mode 下是否正常显示、长按电源是否暴露非授权入口（如“截图/设置/截屏分享”）。 |
| **遥控器隐藏操作与方向键密码（REQ-018～022）** | - 在儿童桌面内：直接在 Activity / View 层拦截 `dispatchKeyEvent()` 即可精准识别预设隐藏按键序列（如特定方向键组合、长按某键、菜单键连按等）与 4～8 位方向键密码（`DPAD_UP/DOWN/LEFT/RIGHT`），全程以星号展示。<br>- 在锁定状态：锁定界面本身是儿童桌面的全屏锁定态，天然可监听隐藏操作并弹出方向键密码验证。 | **关键注意点**：预设隐藏操作不可选用被系统全局拦截的键（如 Home、Power、语音键），也不可选用部分极简遥控器（如小米/Apple/Google TV 极简遥控器）缺失的物理按键（如数字键、彩色键）。建议候选预设基于所有电视遥控器都具备的 **方向键 + 确认键 + 返回键（或菜单键）** 组合，待 UX 与真机验证确认。 |

---

### 2.4 使用时长管理

| 研究子项 | Android / AOSP 机制与电视端现实 | 关键限制与版本/厂商差异 |
|---|---|---|
| **统一累计计时与休眠/待机/关机状态判断（REQ-031/032/040）** | - 由常驻前台服务（Foreground Service，Android 14+ 需声明合适的 `foregroundServiceType`，如 `specialUse`）或 `AccessibilityService` 驱动定时心跳（如每 1～5 秒采样并周期性刷盘）。<br>- 监听 `ACTION_SCREEN_OFF` / `ACTION_SCREEN_ON`、`ACTION_DREAMING_STARTED` / `STOPPED`、`ACTION_SHUTDOWN`、`PowerManager.isInteractive()`、`DisplayManager` 状态，在息屏/屏保/待机/关机/家长管理/锁定时立即暂停计时。 | - 部分电视进入“假待机（仅关闭背光/HDMI 输出，Android 系统未触发 `SCREEN_OFF`）”或接外置盒子时电视关机但盒子仍在运行，可能导致误计时——**必须真机实测待机广播与 `Display.getState()` 行为**。<br>- 需防国产电视省电策略杀掉前台服务（需结合 ADB `dumpsys deviceidle whitelist +<pkg>` 或 Device Owner 豁免电池优化）。 |
| **第三方应用前台时显示剩余 5 分钟 & 1 分钟提醒（REQ-034）** | 三种候选实现路径：<br>1) **`AccessibilityService` + `TYPE_ACCESSIBILITY_OVERLAY`**：无需额外申请 `SYSTEM_ALERT_WINDOW` 权限即可在第三方应用上方绘制非抢焦点（`FLAG_NOT_FOCUSABLE \| FLAG_NOT_TOUCHABLE`）的提醒浮层，路线 B 的首选方案，效果待真机验证。<br>2) **`SYSTEM_ALERT_WINDOW` + `TYPE_APPLICATION_OVERLAY`**：需系统授权，但 **Android TV / Google TV 普遍缺失“悬浮窗权限”设置页面**，需通过 ADB `appops set <pkg> SYSTEM_ALERT_WINDOW allow` 授予；且 Google TV Android 14+ 存在已知 Bug 导致重启后 `SYSTEM_ALERT_WINDOW` 权限重置。<br>3) **系统 Toast / Notification**：Android 11+ 禁止后台自定义 Toast 视图；Android TV 默认屏蔽或弱化传统通知栏，全屏视频播放时极易不可见。 | 需真机验证浮层在 **DRM 加密视频播放（SurfaceView / Secure Surface）** 上方是否可见、是否会中断遥控器焦点。 |
| **时间耗尽强制结束第三方应用并锁定（REQ-035）** | - **Device Owner 路线**：<br>  1) 调用 `dpm.setPackagesSuspended(admin, new String[]{currentPkg}, true)`（API 24+）——可限制目标应用部分行为，进程及媒体状态须实测，随后立即将其 `setPackagesSuspended(..., false)`（或保持挂起直至解锁），并拉起儿童桌面锁定态。<br>  2) 或在 Lock Task Mode 中更新白名单仅保留儿童桌面并拉起桌面锁定页（需验证后台音视频是否继续出声）。<br>- **非 Device Owner 路线**：普通应用**无 `FORCE_STOP_PACKAGES` 权限**（该权限为 `signature\|privileged`），无法真正强杀第三方应用！调用 `performGlobalAction(GLOBAL_ACTION_HOME)` 或拉起儿童桌面锁定页只能将第三方应用切至后台——**如果视频/音乐应用支持后台继续播放，可能出现画面已锁但声音仍在播放的问题**（除非借助音频焦点抢占 `AudioManager.requestAudioFocus(AUDIOFOCUS_GAIN)` 迫使媒体暂停，但无法保证 100% 所有应用遵守）。 | **显著能力差距**：能否彻底终止第三方应用进程/音视频播放，是 Device Owner 路线与纯无障碍路线的核心分水岭之一。 |
| **防重启、杀进程、修改系统时间绕过（REQ-039/054/058）** | - **防杀进程/清数据**：Device Owner 下配置 `UserManager.DISALLOW_APPS_CONTROL` 禁止强停与清数据；非 Device Owner 下依赖封锁“系统设置”入口。<br>- **防修改系统时间**：<br>  1) 计时增量**严禁依赖墙钟 `System.currentTimeMillis()`**，必须使用单调递增时钟 `SystemClock.elapsedRealtime()`（不受系统时间篡改影响，仅开机归零，每次刷盘记录 `bootId` / `BOOT_COUNT` + 累计秒数）。<br>  2) 允许使用时间段判断依赖墙钟，Device Owner 下可配置 `UserManager.DISALLOW_CONFIG_DATE_TIME` 禁止修改系统时间；离线环境下若设备掉电导致 RTC 归零（部分无电池电视盒子常见），需检测时间大幅倒退（`ACTION_TIME_CHANGED` / 墙钟早于上次记录时间）并进入保护或提示状态（对应 R-05，策略待后续细化）。 | 突然断电会丢失最后一次刷盘至断电之间的增量（如 5～10 秒误差），需结合持久化频率与写入磨损权衡。 |

---

### 2.5 异常及安全恢复

| 研究子项 | 技术机制与关键风险分析 |
|---|---|
| **Launcher 崩溃恢复与连续崩溃自动恢复原系统桌面（REQ-060 / DEC-007）** | - **机制设计**：在 `Application` 中注册 `Thread.setDefaultUncaughtExceptionHandler`（并在进程启动时记录带时间戳的启动计数器到独立轻量存储，避免主库损坏导致无法计数）。若在短时间窗口（如 30～60 秒内）连续未正常完成首帧渲染即崩溃达阈值 N 次（阈值待细化），则在恢复钩子中触发**自动解除接管**：<br>  - Device Owner 路线：调用 `stopLockTask()` + `clearPackagePersistentPreferredActivities()` + 解除所有被挂起包，直接启动原系统桌面。<br>  - `activity-alias` 路线：禁用自身的 Home `activity-alias`，是否回退原桌面须真机验证。<br>- **关键死锁警告**：**绝对不能采用“用 ADB `pm disable-user` 彻底禁用原系统桌面”作为常规运行模式**！因为一旦原系统桌面被 `disable-user`，普通应用甚至 Device Owner 在崩溃时均无法自我恢复被 Shell 禁用的系统包，必然导致电视黑屏无桌面，违背 REQ-060 与 `AGENTS.md` 第 4 节“不得造成无法恢复的设备状态”。<br>- **安全评估（R-02）**：需防止儿童通过快速反复按键触发 OOM/ANR 故意诱导连续崩溃从而逃逸至原桌面，应将“业务页面局部异常”与“Launcher 主进程不可恢复启动崩溃”严格隔离。 |
| **外部紧急恢复途径（REQ-005 / AC-13 / DEC-008）** | 正式启用前，必须在目标电视上实测由已授权的外部设备解除儿童桌面管控并恢复原系统桌面，记录适用系统版本、恢复步骤、影响及结果。恢复操作须经负责人授权，且不得停用原系统桌面或清空其他无障碍服务。安全模式是否可用须实测。 |
| **系统升级或权限失效后的严格准入（REQ-002 / REQ-050）** | 启用前核对目标设备核心能力与外部紧急恢复的实测结果，并检查当前 Home 接管和无障碍状态。升级或能力变化后重新确认准入。能力未就绪时显示阻断提示。 |

---

## 3. 核心需求可行性分析矩阵（REQ-001～REQ-061）

状态标签严格遵循规定：
- **理论可行**：标准 Android / TV 公开 API 可直接实现，不依赖特殊系统权限或厂商定制。
- **有条件可行**：机制明确可行，但依赖特定前提（如 Device Owner、AccessibilityService、ADB 授权或特定 Android 版本）。
- **待真机验证**：强依赖目标电视品牌、系统版本、厂商定制或遥控器硬件行为，必须在目标真机上实测确认。
- **当前条件下不可行**：在非 Root、无系统签名、无厂商特权接口条件下，存在原理性不可突破限制（若仅特定子场景不可行，在说明中精确界定）。
- **信息不足**：因目标电视系统版本或遥控器实际行为仍待确认，尚无法给出确定结论。

| 需求编号 | 所属模块 | 需求名称 | 可行性状态 | 技术实现要点、权限/ADB依赖及风险说明 |
|---|---|---|---|---|
| REQ-001 | 首次使用引导 | 首次安装初始化引导 | 理论可行 | 标准向导式 TV Activity/Fragment 流程，记录初始化完成标志。 |
| REQ-002 | 首次使用引导 | 核心管控能力检测 | 待真机验证 | 检测路线 B 的 Home 接管、无障碍、到期切回锁定页及浮层能力。 |
| REQ-003 | 首次使用引导 | 家长密码及隐藏入口初始化 | 理论可行 | 方向键密码加密哈希（如 PBKDF2/SHA-256+盐，结合 Android Keystore）本地存储；隐藏入口预设清单待真机遥控器验证。 |
| REQ-004 | 首次使用引导 | 初始桌面及时间规则配置 | 理论可行 | 本地配置界面与存储，不依赖特殊权限。 |
| REQ-005 | 首次使用引导 | 启用前必要配置检查 | 有条件可行 | 校验密码、隐藏入口、核心能力达标及**外部紧急恢复已验证确认**；其中外部紧急恢复本身须真机实测（AC-13）。 |
| REQ-006 | 儿童桌面 | 单页最多12个应用 | 理论可行 | 固定 12 槽位数据结构与单页网格布局。 |
| REQ-007 | 儿童桌面 | 自由排列及空白位置保留 | 理论可行 | 按槽位索引 `0..11` 持久化，允许空槽位，不自动压缩。 |
| REQ-008 | 儿童桌面 | 应用图标及名称展示 | 理论可行 | 通过 `PackageManager` 读取 TV Banner / App Icon 与 Label。 |
| REQ-009 | 儿童桌面 | 遥控器焦点导航及应用启动 | 理论可行 | 标准 Android TV D-pad 焦点体系（`nextFocus*`）及 `startActivity`；空槽位在儿童/家长模式下的焦点行为属 UX 设计。 |
| REQ-010 | 儿童桌面 | 儿童及家长身份展示 | 理论可行 | UI 状态绑定当前身份状态机。 |
| REQ-011 | 儿童桌面 | 剩余时间及锁定状态展示 | 理论可行 | UI 订阅本地计时服务与锁定状态机。 |
| REQ-012 | 桌面编辑 | 获取及选择已安装应用 | 有条件可行 | Android 11+ 需声明 `QUERY_ALL_PACKAGES` 或 `<queries>`（`LEANBACK_LAUNCHER` + `LAUNCHER`），家庭离线 APK 可直接使用。 |
| REQ-013 | 桌面编辑 | 家长身份下添加应用 | 理论可行 | 校验家长身份、12 个上限及去重后写入对应槽位。 |
| REQ-014 | 桌面编辑 | 应用位置移动 | 理论可行 | 遥控器选中-移动-放置交互，更新槽位索引。 |
| REQ-015 | 桌面编辑 | 删除桌面应用入口 | 理论可行 | 仅移除槽位配置记录，不调用卸载 API。 |
| REQ-016 | 桌面编辑 | 失效应用自动清理 | 有条件可行 | 监听包卸载广播 + 启动前校验；需排除外置存储暂不可用或应用更新瞬间的误判（R-06）。 |
| REQ-017 | 桌面编辑 | 应用信息更新及启动异常处理 | 理论可行 | 监听 `ACTION_PACKAGE_REPLACED` 刷新缓存，捕获 `ActivityNotFoundException` / `SecurityException` 并友好提示。 |
| REQ-018 | 家长身份管理 | 多种预设遥控器隐藏操作 | 待真机验证 | 桌面内可通过 `dispatchKeyEvent` 监听按键序列，但不同品牌遥控器物理按键差异大，预设键位需真机确认不被系统拦截。 |
| REQ-019 | 家长身份管理 | 隐藏入口选择及修改 | 理论可行 | 家长身份下切换预设策略并即时持久化。 |
| REQ-020 | 家长身份管理 | 4～8位方向键密码 | 理论可行 | 监听 `DPAD_UP/DOWN/LEFT/RIGHT`，校验长度 4～8 位。 |
| REQ-021 | 家长身份管理 | 密码星号显示及修改 | 理论可行 | UI 仅渲染 `*` 占位符，内存及时清理，严禁打印日志或明文落盘。 |
| REQ-022 | 家长身份管理 | 连续错误5次锁定1分钟 | 理论可行 | 使用 `SystemClock.elapsedRealtime()` 计算 1 分钟冷却期，并持久化错误次数防重启绕过。 |
| REQ-023 | 家长身份管理 | 持续家长身份授权 | 理论可行 | 应用内统一会话状态管理，桌面与内部管理页共享授权态。 |
| REQ-024 | 家长身份管理 | 主动退出家长身份 | 理论可行 | 立即清除家长会话并重新评估儿童使用状态。 |
| REQ-025 | 家长身份管理 | 无操作自动退出及时间配置 | 理论可行 | 重写 Activity `onUserInteraction()` / 按键事件重置空闲计时器（默认 5 分钟，可配置）。 |
| REQ-026 | 家长身份管理 | 离开管理范围后身份自动失效 | 有条件可行 | 结合 `ProcessLifecycleOwner` / 前后台切换、启动第三方应用钩子、待机/关机广播自动清空内存态家长身份；需真机验证电视浅休眠（STR）广播可靠性。 |
| REQ-027 | 使用时长管理 | 每日总时长独立开关 | 理论可行 | 本地布尔配置与规则引擎判断。 |
| REQ-028 | 使用时长管理 | 允许使用时间段独立开关 | 理论可行 | 本地布尔配置与规则引擎判断。 |
| REQ-029 | 使用时长管理 | 周一至周日独立配置及批量设置 | 理论可行 | 按 `DayOfWeek` 独立存储规则，支持 UI 批量复制到多天。 |
| REQ-030 | 使用时长管理 | 每日多个允许使用时间段 | 理论可行 | 每日维护有序时段列表，分钟级配置（跨午夜/重叠规则待 PRD 细化）。 |
| REQ-031 | 使用时长管理 | 儿童桌面及第三方应用累计计时 | 有条件可行 | 需常驻前台服务/无障碍服务 + `elapsedRealtime()` 累计；依赖设备不随意查杀后台计时服务（需 ADB 白名单或 Device Owner 保护）。 |
| REQ-032 | 使用时长管理 | 家长管理、待机及锁定暂停计时 | 待真机验证 | 家长管理与锁定态可在应用内精确暂停；**待机/息屏暂停强依赖电视真机是否正确发送 `SCREEN_OFF` / `DREAMING` 或改变 `Display` 状态**。 |
| REQ-033 | 使用时长管理 | 所有应用共享每日额度 | 理论可行 | 按日期维度汇总全局已用时长，不区分单应用。 |
| REQ-034 | 使用时长管理 | 剩余5分钟及1分钟提醒 | 待真机验证 | 第三方应用前台展示提醒需 `TYPE_ACCESSIBILITY_OVERLAY`（需无障碍）或 `TYPE_APPLICATION_OVERLAY`（TV 需 ADB 授权且 Android 14+ 重启可能重置），并需实测 DRM 全屏视频上层覆盖及焦点不抢占。 |
| REQ-035 | 使用时长管理 | 额度或时间段到期后强制锁定 | 有条件可行 | **Device Owner 下**可通过 `setPackagesSuspended` 强停第三方应用并拉起锁定页；**非 Device Owner 下**无法强杀第三方进程，仅能拉回桌面+抢音频焦点，存在后台继续发声风险，须真机验证。 |
| REQ-036 | 使用时长管理 | 临时增加今日额度 | 理论可行 | 记录当日额外额度增量，次日自动失效，不解除时段限制。 |
| REQ-037 | 使用时长管理 | 临时解除时间段限制 | 理论可行 | 记录当日时段豁免标记，支持主动撤销，不增加额度。 |
| REQ-038 | 使用时长管理 | 今日不限时 | 理论可行 | 当日同时豁免额度与时段，但不影响主动锁定（REQ-049）与系统管控。 |
| REQ-039 | 使用时长管理 | 次日规则自动更新 | 有条件可行 | 监听日期变更/定时跨日切换；若离线电视断电导致 RTC 归零或时间异常，需额外容错策略（R-05）。 |
| REQ-040 | 使用时长管理 | 关闭限制仍累计实际用量 | 理论可行 | 计时模块与限制执行模块解耦，关闭限制仅跳过到期锁定。 |
| REQ-041 | 儿童安全管控 | 接管电视默认桌面 | 待真机验证 | 依赖 `DevicePolicyManager.addPersistentPreferredActivity()` 或 `cmd role` / `activity-alias`；不同电视厂商对替换默认桌面的限制差异极大，必须真机验证。 |
| REQ-042 | 儿童安全管控 | Home键返回儿童桌面 | 待真机验证 | 依赖默认桌面真正接管成功（或 Lock Task Mode）；部分国产电视将 Home 键硬编码绑定至厂商桌面，必须真机验证。 |
| REQ-043 | 儿童安全管控 | 禁止返回键退出管控 | 理论可行 | 儿童桌面主 Activity 拦截并消费 `KEYCODE_BACK`。 |
| REQ-044 | 儿童安全管控 | 限制非白名单应用启动 | 有条件可行 | **Device Owner + Lock Task Mode** 可在系统层强阻断；**无障碍方案**仅能窗口变化后纠偏拉回（有闪现）。 |
| REQ-045 | 儿童安全管控 | 禁止第三方应用之间直接跳转 | 有条件可行 | **原生 Lock Task Mode 若放行全部白名单则无法阻止白名单内互跳**；需采用**动态单应用 Lock Task 白名单**（有条件可行，待实测）或无障碍单会话包名纠偏（有短暂闪现）。 |
| REQ-046 | 儿童安全管控 | 限制系统设置、商店及语音入口 | 待真机验证 | Device Owner（Lock Task + `UserManager` 限制 + 挂起包）能力较强；但语音助手悬浮层与厂商快捷键在 `PhoneWindowManager` 层的行为必须真机验证。 |
| REQ-047 | 儿童安全管控 | 限制HDMI、直播及投屏 | 待真机验证 | 投屏/直播 App 在 Android 层可按非白名单/挂起包管控；**但若 HDMI 物理键或 HDMI-CEC 由电视底层 MCU/HAL 直接切换通道，则在当前非 Root/非厂商固件条件下不可行**。需针对目标机型实测区分。 |
| REQ-048 | 儿童安全管控 | 保留电源、待机、音量及静音 | 待真机验证 | 系统底层默认保留，Lock Task Mode 下通过 `LOCK_TASK_FEATURE_GLOBAL_ACTIONS` 保留电源菜单；需真机验证音量浮层与电源菜单无绕过入口。 |
| REQ-049 | 儿童安全管控 | 家长主动锁定及解除 | 理论可行 | 持久化主动锁定标志，锁定态最高优先级（仅次于核心能力异常），仅家长验证后可解除。 |
| REQ-050 | 儿童安全管控 | 严格设备准入控制 | 有条件可行 | 可实现前置能力探测与阻断启用逻辑；但部分底层风险（如 HDMI 硬切换）无法纯代码自动探测，需结合人工真机验收检查表确认。 |
| REQ-051 | 管控状态管理 | 正式启用儿童桌面 | 待真机验证 | 依赖默认桌面接管与管控模式激活机制在目标设备上的稳定性。 |
| REQ-052 | 管控状态管理 | 家长解除管控及恢复原桌面 | 待真机验证 | Device Owner 下可无感恢复；非 Device Owner 下若原桌面曾被 ADB 禁用则无法应用内恢复，必须采用 `activity-alias` 或 Role 切换并真机实测。 |
| REQ-053 | 管控状态管理 | 重新启用儿童桌面 | 待真机验证 | 需验证解除后重新打开 App 能否无缝恢复接管，不弹出阻碍性系统弹窗或丢失权限。 |
| REQ-054 | 管控状态管理 | 重启后恢复此前管控状态 | 待真机验证 | 需真机验证重启后默认桌面、Device Owner / 无障碍服务、ADB 授予权限是否持久化不丢失。 |
| REQ-055 | 管控状态管理 | 重启后保留主动锁定状态 | 理论可行 | 主动锁定状态即时落盘，开机启动儿童桌面首帧即读取并进入锁定态。 |
| REQ-056 | 异常及基础能力 | 允许空桌面正常启用 | 理论可行 | 0 个应用时正常渲染空态儿童桌面并保留家长隐藏入口。 |
| REQ-057 | 异常及基础能力 | 配置修改后即时保存 | 理论可行 | 采用同步落盘（如事务性 SQLite / DataStore 同步刷盘 / 原子文件写入）。 |
| REQ-058 | 异常及基础能力 | 使用时长及当日授权持久化 | 有条件可行 | 正常重启可 100% 保留；极端突然断电存在数秒级未刷盘误差（R-05）。 |
| REQ-059 | 异常及基础能力 | 第三方应用崩溃返回桌面 | 待真机验证 | 依赖默认桌面接管生效；需实测第三方崩溃弹窗在电视端的焦点及退出表现。 |
| REQ-060 | 异常及基础能力 | 桌面连续崩溃恢复原系统桌面 | 有条件可行 | 可通过启动崩溃计数 + 自动解除接管实现；**前提是未用 ADB `pm disable-user` 彻底禁用原桌面**，否则无法自动恢复。须真机演练。 |
| REQ-061 | 异常及基础能力 | 核心功能完全离线运行 | 理论可行 | 所有逻辑、存储、校验、管控均在本地完成，零网络依赖。 |

> **统计汇总（61 项）**：理论可行 35 项 | 有条件可行 12 项 | 待真机验证 14 项 | 当前条件下不可行 0 项（注：REQ-047 中“MCU/HAL 硬件直通 HDMI 切换”子场景若在目标真机存在，则该子场景转为“当前条件下不可行”）| 信息不足 0 项（目标机型已知，能力仍待真机验证）。

---

## 4. Android 系统权限及版本限制总览

| 权限 / 能力 | 最低版本 | 授予方式 | Android TV / 高版本关键限制 |
|---|---|---|---|
| `CATEGORY_HOME` / `ROLE_HOME` | API 1 / API 29 (`RoleManager`) | 用户选择、DPM 或 ADB `cmd role` | Android TV 系统设置普遍隐藏“默认桌面”UI；国产 TV 厂商常白名单限制默认 Home。 |
| `QUERY_ALL_PACKAGES` / `<queries>` | API 30 (Android 11) | Manifest 声明（免运行时授权） | Android 11+ 未声明则无法枚举第三方应用；本项目不上架 Play 商店，可合法声明。 |
| `Device Owner` (`BIND_DEVICE_ADMIN`) | API 21 (Android 5.0) | `adb shell dpm set-device-owner` | **必须满足**：固件支持 `android.software.device_admin`、设备上**无已登录账号**（通常需先移除账号或恢复出厂设置）；正式签名非 `testOnly` 包设置后**无法用外部 ADB `dpm remove-active-admin` 强制移除**。 |
| `Lock Task Mode` (`setLockTaskPackages` / `setLockTaskFeatures`) | API 21 / API 28 (`setLockTaskFeatures`) | 需 Device Owner | Android 9 (API 28)+ 才支持精细控制 `LOCK_TASK_FEATURE_HOME` 与 `LOCK_TASK_FEATURE_GLOBAL_ACTIONS`。 |
| `setPackagesSuspended` | API 24 (Android 7.0) | 需 Device Owner | 可直接停止运行中的第三方应用并禁止其启动；Android 9+ 支持挂起系统级部分非关键包，但核心系统包不可挂起。 |
| `AccessibilityService` (`flagRequestFilterKeyEvents` + `TYPE_ACCESSIBILITY_OVERLAY`) | API 18 (KeyEvents) / API 22 (Overlay) | 设置页手动开启或 ADB `settings put secure enabled_accessibility_services` | **Android 13 (API 33)+ 引入“受限设置（Restricted Settings）”**：侧载 APK 无法在设置 UI 中直接开启无障碍，需在应用信息页“允许受限设置”或直接通过 ADB 写入 `secure` 设置开启；部分国产 TV 会在重启后清空非白名单无障碍服务。 |
| `SYSTEM_ALERT_WINDOW` (`TYPE_APPLICATION_OVERLAY`) | API 23 / API 26 (`TYPE_APPLICATION_OVERLAY`) | TV 端多需 ADB `appops set <pkg> SYSTEM_ALERT_WINDOW allow` | Android TV 普遍无对应设置页；Google TV Android 14+ 存在重启后该权限重置的已知问题。 |
| `PACKAGE_USAGE_STATS` | API 21 | TV 端多需 ADB `appops set <pkg> GET_USAGE_STATS allow` | 同样常缺失 TV 设置页，需 ADB 一次性授权。 |
| `FOREGROUND_SERVICE` + `foregroundServiceType` | API 28 / API 34 (Android 14 强制声明类型) | Manifest 声明 | Android 14+ 启动前台服务必须声明类型；后台启动 Activity 受 BAL 严格限制（Android 10～14 逐代收紧）。 |
| `FORCE_STOP_PACKAGES` | API 8+ | `signature\|privileged` 系统特权权限 | **普通第三方应用及 Device Owner 均无法直接获取**；仅系统特权应用或 ADB Shell（`am force-stop`）可用。 |
| `WRITE_SECURE_SETTINGS` | API 3+ | ADB `pm grant <pkg> android.permission.WRITE_SECURE_SETTINGS` | 可用于应用内读取/修改部分 `Settings.Secure` 项（如维护自身无障碍开关），但不能替代 `FORCE_STOP_PACKAGES` 或系统级签名。 |

---

## 5. 不同技术路线详细对比（2.2）

为满足家庭自用、免 Root、可恢复、严格管控的产品基线，以下对比 7 类主流与潜在技术路线：

| 对比维度 | 路线 A：普通第三方 Launcher | 路线 B：Launcher + AccessibilityService + ADB 辅助授权 | 路线 C：Device Owner + Lock Task Mode（+ 可选无障碍增强） | 路线 D：纯 ADB 辅助配置（禁用原桌面/授权限） | 路线 E：Shizuku 等 Shell 代理权限方案 | 路线 F：系统级应用 / 特权权限（Root / 刷机 / 系统签名） | 路线 G：厂商专有接口 / 商业 MDM SDK |
|---|---|---|---|---|---|---|---|
| **核心权限要求** | 无特殊权限，仅 `CATEGORY_HOME` | `AccessibilityService` + ADB 授予 `WRITE_SECURE_SETTINGS`、`GET_USAGE_STATS`、`SYSTEM_ALERT_WINDOW`、电池白名单 | `Device Owner`（ADB `dpm set-device-owner`）+ `Lock Task Mode` + `UserManager` 限制；可选叠加无障碍做提醒浮层/按键拦截 | 通过 PC 端 ADB 一次性执行 `pm disable-user`、`appops`、`cmd role` 等 | 依赖 Shizuku 服务以 `shell` (UID 2000) 身份执行 `am force-stop`、`pm` 等 | Root 或系统平台签名，安装至 `/system/priv-app` | 厂商开放 SDK / 企业授权证书 |
| **设备前提条件** | 任何允许安装 APK 的 Android TV | 支持开启无障碍服务（或 ADB 写入 `enabled_accessibility_services`），不查杀无障碍 | 固件**必须支持 `android.software.device_admin`**，且激活时无系统账号（常需移除账号或重置）；建议 Android 9+（API 28+） | 开启开发者选项与 ADB 调试 | 需 Android 11+ 无线调试或每次重启后 PC 端 ADB 重新激活 | 解锁 Bootloader / Root / 自编译 ROM（多数品牌电视无法解锁） | 仅限特定商用/酒店版电视型号 |
| **部署难度** | 低（直接装 APK） | 中（装 APK + 一次性 ADB 脚本授权） | 中高（需移除账号/可能重置设备 + ADB 激活 Device Owner） | 中（依赖 PC ADB，且解除管控也需外部 ADB） | **高且维护差（无 Root 下电视每次重启 Shizuku 必然失效！）** | 极高（易变砖、失去保修） | 极高（个人家庭基本无法获取厂商企业签名/SDK） |
| **管控能力（P0 达标度）** | **极弱（完全不达标）**：无法防非白名单、跨应用跳转、设置/商店/语音、强停应用 | **中高（存在软肋）**：可拦截多数按键、纠偏非白名单与跨应用跳转、展示提醒浮层；**但存在界面闪现、无法真正强杀第三方进程（后台可能继续发声）** | **最高（标准 Android 最强管控）**：系统层阻断非白名单与动态单应用防互跳、`setPackagesSuspended` 强停应用、锁定时间/应用管理、原生恢复原桌面 | **仅作辅助，不可独立构成方案**：禁用原桌面虽可接管 Home，但与“家长应用内解除管控”和“连续崩溃恢复原桌面”冲突 | 激活期间权限极强（可 `am force-stop`），但**重启后彻底失效**，直接违背 REQ-054 | 极强（甚至可改 `PhoneWindowManager` 拦截多数按键），但底层 MCU HDMI 仍未必可控 | 取决于厂商，商用机可能可控 HDMI，家用机基本无接口 |
| **稳定性** | 桌面本身稳定，但易被系统重置回原桌面 | 中（部分国产 TV 重启后重置无障碍开关或杀后台服务） | **高**（系统级企业管控框架，重启持久生效） | 禁用原桌面存在黑屏高风险 | **极低（重启即掉）** | 高（若 ROM 稳定），但系统 OTA 升级会覆盖或导致开机循环 | 依赖厂商 |
| **兼容性（跨品牌 TV）** | 高 | **较高**（多数 Android TV / Google TV 及部分国产 TV 可用） | **中等偏低**（很多消费级 Google TV / 国产 TV 固件裁剪了 `device_admin`） | 差异大（部分国产 TV 禁用原桌面会引发系统异常） | 低（电视无线调试重启失效） | 极低（几乎无法跨机型复用） | 极低（严重绑定单一品牌商用机型） |
| **安全与恢复风险** | 低 | 较低（ADB 关闭无障碍或卸载即可恢复；原桌面未被禁用，连续崩溃可安全回退） | **高（必须严格设计退出机制）**：非 `testOnly` 的 Device Owner 无法用外部 ADB `remove-active-admin`，若无可用退出入口只能恢复出厂设置 | **极高**：禁用原桌面后若儿童桌面崩溃/卸载会导致黑屏 | 中（开启持久无线调试本身增加局域网攻击面） | 极高（Root/刷机风险） | 低 |
| **维护成本** | 低 | 中（需针对不同电视适配窗口包名与后台保活） | 中低（基于官方标准 Enterprise API，规则清晰） | 高（手动操作多） | 极高（每次重启需人工介入） | 极高 | 不可控 |

---

## 6. 已确认技术路线及决策依据（依据 DEC-009）

> **定案结论（DEC-009）**：经项目负责人明确批准，本项目正式选定 **路线 B（标准 Launcher + AccessibilityService 无障碍服务 + 常规 ADB 辅助授权）** 作为主选技术路线，以原生 Android TV / Google TV 常规权限模型为实现基准；不采用 Device Owner，不要求移除账号或恢复出厂设置，不禁用原系统桌面。

### 正式选定路线：路线 B（标准 Launcher + AccessibilityService + 常规 ADB 辅助授权）

- **选定依据**：
  1. **部署安全且家庭友好**：保留电视已有账号和原系统桌面，无需恢复出厂设置。应用内解除、连续崩溃回退与外部恢复均须真机验证。
  2. **跨机型通用性好**：基于原生 Android TV / Google TV 常规权限模型（`CATEGORY_HOME`、`AccessibilityService`、`TYPE_ACCESSIBILITY_OVERLAY`、按需使用常规 ADB 辅助配置，具体最小权限集合待技术设计和真机验证），不依赖厂商是否保留 `android.software.device_admin` 特性。
  3. **已确认可接受的客观边界（DEC-009）**：
     - 非白名单与跨应用跳转拦截采用无障碍监听前台窗口变化后立即拉回儿童桌面机制（接受短暂界面闪现）；
     - 到期强制锁定通过拉回儿童桌面锁定页 + 抢占音频焦点暂停播放实现，不强求系统级强杀进程；
     - 若后续在目标设备（TCL 雷鸟鹤 6）实际运行中遇到厂商定制差异（如灵控桌面 Home 锁定、Bilibili 快捷键底层拦截、HDMI 硬件通道直通等），再针对实际运行表现做针对性适配或处理。

### 放弃/不采用路线说明

- **路线 C（Device Owner + Lock Task Mode）**：虽然系统层阻断最强，但强依赖固件支持 `device_admin` 且要求无账号/重置设备，同时存在非 `testOnly` 难以从外部 ADB 解除的风险，已按 DEC-009 正式放弃。
- **路线 A（纯普通第三方 Launcher）**：缺少按键/窗口拦截与后台提醒能力，不满足需求。
- **路线 D（单独禁用原桌面）**：与 REQ-052（应用内解除管控）、REQ-060（连续崩溃恢复原桌面）冲突且存在黑屏高风险。
- **路线 E（Shizuku）**：无 Root 下电视重启必失效，违背 REQ-054。
- **路线 F（Root/刷机）与路线 G（厂商商用 SDK）**：超出家庭消费级电视免 Root、可恢复的现实边界。

---

## 7. 当前存在的技术风险、需求冲突与不确定事项

| 风险编号 | 关联基线/需求 | 风险/冲突描述 | 影响级别 | 当前结论与应对建议 |
|---|---|---|---|---|
| **T-01** | R-01 / REQ-041/050 | 雷鸟鹤 6 可能限制默认 Home 切换，或在重启后使无障碍服务失效。 | **高** | 验证启用、重启、待机唤醒、解除及重新启用。 |
| **T-02** | R-04 / REQ-047 | HDMI 可能由底层直接切换并绕过 Android 管控。 | **高** | 实测信号源键和 HDMI-CEC。若仍可绕过核心管控，报告阻塞并停止正式启用。 |
| **T-03** | R-04 / REQ-045 | 事后窗口纠偏存在短暂闪现。 | **高** | 验证未授权入口与跨应用跳转会回到儿童桌面，且无法在目标窗口继续操作。 |
| **T-04** | R-02 / R-03 / REQ-005/060 | 崩溃后回退及外部恢复取决于实际设备。 | **高** | 按 DEC-010 验证自动停用回退，并演练由外部恢复原系统桌面。 |
| **T-05** | R-04 / REQ-034 | 视频全屏时浮层可能被遮挡或影响遥控器焦点。 | **中** | 实测无障碍浮层的可见性、焦点与 8 秒展示时长。 |
| **T-06** | R-04 / REQ-032/035 | 浅休眠可能漏报，音频焦点也可能申请失败或无法停止特定应用的后台声音。 | **高** | 真机检查待机计时和到期后的画面、声音、可操作性。音频焦点行为见 [Android 开发者文档](https://developer.android.com/media/optimize/audio-focus)。 |
| **T-07** | R-01 / REQ-046/018 | 固件可能提前消费遥控器专用按键。 | **高** | 实测 Bilibili、语音、信号源等快捷键与 DEC-010 的三套隐藏入口。 |
| **T-08** | R-05 / REQ-039/058 | 墙钟回退与突然断电可能影响日期和计时。 | **中** | 按 DEC-010 验证用量、授权、时段锁定与持久化。 |

---

## 8. 路线 B 真机验收清单（均未验证）

DEC-009 已批准跳过第二阶段独立 PoC。以下项目留待获授权的后续研发与真机验收。正式启用前需验证核心管控与外部紧急恢复。

1. **环境与权限**：记录电视型号、固件、Android 版本、遥控器及所需权限，检查重启和待机后状态。
2. **默认桌面**：验证开机与 Home 返回、停用恢复原桌面、停用重启以及再次启用。
3. **应用与系统入口**：验证非白名单、白名单直跳、Bilibili 快捷键、设置、商店、语音、直播、投屏、HDMI 及 HDMI-CEC。确认基础按键仍可用。
4. **提醒与强制锁定**：验证儿童桌面与视频全屏前台的两级提醒，检查到期锁定后的画面、声音和遥控器行为。
5. **异常与恢复**：验证第三方应用崩溃返回、桌面连续启动崩溃后的自动回退，以及外部紧急恢复闭环。

---

## 9. 目标设备信息与待验证项

### 9.1 已确认的目标设备概况（2026-12-09 补充）

- **目标机型**：**TCL 雷鸟鹤 6 电视**（国内 TCL 雷鸟品牌，电视本体）
- **ADB 能力**：支持打开 ADB 调试
- **遥控器情况**：常规遥控器，含有一个**特殊快捷键可直接打开 Bilibili 电视版（云视听小电视）APP**
- **白名单应用**：当前阶段暂不预设常用白名单应用

### 9.2 针对 TCL 雷鸟鹤 6 的重点关注与风险修正

1. **灵控桌面 / 系统桌面高耦合与 Home 键强锁风险（高）**：
   - TCL / 雷鸟新版固件（特别是灵控桌面）对 `KEYCODE_HOME` 存在较强的系统级锁定，且官方桌面与系统功能耦合较深；**再次强调：严禁使用 `pm disable-user` 强行禁用或卸载官方桌面**（社区实践表明易导致黑屏或无限重启，且直接违背 REQ-060 连续崩溃恢复原桌面）。
2. **遥控器 Bilibili 专属快捷键绕过风险（高，直接关联 REQ-044/046）**：
   - 该物理快捷键是典型的“非桌面入口直接启动第三方应用”绕过路径（即使 Bilibili 不在白名单内，或即使在白名单内但当前已锁定/非从儿童桌面启动，都必须被阻止）。
   - 须在真机实测该按键是下发普通 KeyCode（可被 `AccessibilityService.onKeyEvent()` 拦截），还是在 TCL 定制的 `PhoneWindowManager` 中直接消费并拉起包名（此时按路线 B 验证窗口纠偏能否阻止继续操作）。
3. **路线 B 的权限持久化**：实际固件版本、默认桌面与无障碍服务在重启后能否保持仍待实测。
4. **HDMI / 信号源与电视本体特性**：
   - 雷鸟鹤 6 为电视本体（非外置盒子），遥控器/系统中的信号源切换（HDMI 通道）及雷鸟自带投屏（乐播/TCL 投屏）、语音助手、应用商店需全部纳入真机实测。
5. **APK 侧载与 ADB 安装限制**：
   - TCL / 雷鸟部分固件在 ADB 安装第三方 APK 时可能受系统属性/包校验限制，真机探测时需一并确认。

### 9.3 后续验证安排

待下游阶段授权后，按第 8 节进行。涉及系统配置变更或设备恢复的操作须先说明影响及恢复途径，并获得明确授权。

---

## 10. 参考资料（官方文档、AOSP 源码与开源项目）

### 10.1 Android 官方文档
1. **Lock Task Mode（Dedicated Devices / Kiosk）**：<https://developer.android.com/work/dpc/dedicated-devices/lock-task-mode>
2. **DevicePolicyManager API Reference**（`setLockTaskPackages`、`setLockTaskFeatures`、`addPersistentPreferredActivity`、`setPackagesSuspended`、`setApplicationHidden`、`addUserRestriction`）：<https://developer.android.com/reference/android/app/admin/DevicePolicyManager>
3. **UserManager User Restrictions**（`DISALLOW_APPS_CONTROL`、`DISALLOW_CONFIG_DATE_TIME`、`DISALLOW_SAFE_BOOT` 等）：<https://developer.android.com/reference/android/os/UserManager>
4. **Android TV 应用清单与 `LEANBACK_LAUNCHER`**：<https://developer.android.com/training/tv/start/start>
5. **Package Visibility（Android 11+ `<queries>` 与 `QUERY_ALL_PACKAGES`）**：<https://developer.android.com/training/package-visibility>
6. **Background Activity Launch（BAL）限制（Android 10～14+）**：<https://developer.android.com/guide/components/activities/background-starts>
7. **AccessibilityService 与 `TYPE_ACCESSIBILITY_OVERLAY` / `onKeyEvent`**：<https://developer.android.com/reference/android/accessibilityservice/AccessibilityService>

### 10.2 AOSP 核心源码位置
1. **按键全局拦截与分发（Home / Power / Assist / TV Input）**：`frameworks/base/services/core/java/com/android/server/policy/PhoneWindowManager.java`
2. **Lock Task Mode 白名单与任务锁定实现**：`frameworks/base/services/core/java/com/android/server/wm/LockTaskController.java`
3. **后台启动 Activity 限制（BAL）**：`frameworks/base/services/core/java/com/android/server/wm/BackgroundActivityStartController.java`
4. **设备策略服务（Device Owner / 挂起包 / 持久化默认 Activity）**：`frameworks/base/services/devicepolicy/java/com/android/server/devicepolicy/DevicePolicyManagerService.java`
5. **Android TV 物理按键全局映射模板**：`frameworks/base/core/res/res/xml/global_keys.xml`

### 10.3 参考开源项目与社区实践
1. **Google TestDPC**（官方 Device Policy Controller 参考实现，涵盖 Device Owner、Lock Task Mode、Persistent Preferred Activity、User Restrictions）：<https://github.com/googlesamples/android-testdpc>
2. **FLauncher**（开源轻量级 Android TV 桌面，参考 TV 应用枚举、Banner 加载与默认桌面替换实践）：<https://gitlab.com/flauncher/flauncher>
3. **Projectivy Launcher**（社区广泛使用的 Android TV 第三方桌面，其无障碍覆写默认桌面与 TV 按键处理实践极具参考价值，非完全开源但社区文档与讨论详尽）
4. **Shizuku**（用于评估非 Root ADB Shell 代理权限及重启失效边界）：<https://github.com/RikkaApps/Shizuku>
