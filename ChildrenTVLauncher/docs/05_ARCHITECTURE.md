# 儿童电视桌面（Children TV Launcher）— V1.0 技术架构设计

> **文档状态**：V1.0 已确认（第六阶段结项，依据 DEC-013 定案）\
> **所属阶段**：第六阶段 — 技术架构及代码规范（已完成）\
> **日期**：2026-12-10\
> **依据基线**：[AGENTS.md](../AGENTS.md)、[00_PROJECT.md](00_PROJECT.md)（REQ-001～REQ-061）、[11_DECISIONS.md](11_DECISIONS.md)（DEC-001～DEC-013）、[01_FEASIBILITY.md](01_FEASIBILITY.md)、[02_PRD.md](02_PRD.md)、[03_UX_DESIGN.md](03_UX_DESIGN.md)、[04_UI_SPEC.md](04_UI_SPEC.md)\
> **重要声明**：本文档中的所有机制均属于**架构设计结论**；按 `DEC-009`，尚未在目标真机（TCL 雷鸟鹤 6）上执行实际运行测试。文中第 9 节严格区分**设计结论**与**实测结果（当前均标记为未验证/待真机验证）**。

---

## 1. 已确认技术选型总览（路线 B 常规 Android 方案）

经项目负责人通过 DEC-013 确认，本项目基于 **DEC-009（路线 B：标准 Launcher + AccessibilityService + 常规 ADB 辅助授权，不动账号、不重置、不禁用原系统桌面）**，锁定以下常规 Android 技术栈：

| 维度 | 最终选型 | 关键说明 |
|---|---|---|
| **开发语言与工具链** | Kotlin `2.0.x` + Kotlin Compose Compiler Plugin + AGP `8.7+` + Gradle `8.9+` + JDK 17 | 统一驱动三大状态机、计时心跳与声明式 UI；移除旧版 `kotlinCompilerExtensionVersion`；具体小版本在第七阶段初始化工程编译实测锁定 |
| **SDK 版本** | `compileSdk = 35`，`minSdk = 26`（Android 8.0），`targetSdk = 34`（Android 14） | `compileSdk = 35` 满足新版 AndroidX / Compose BOM 依赖要求；`minSdk = 26` 原生支持 `java.time` 与 `AudioFocusRequest`；`targetSdk = 34` 适配 Android 14 前台服务类型 |
| **UI 框架** | Jetpack Compose BOM（Compose Foundation `1.7+`）+ `androidx.tv:tv-material`（`1.0.1` / `1.1.0`） | 精准匹配 `UI-00～UI-14` 星际驾驶舱 4 态组件与 4×3 自由槽位；**不引入已部分废弃的 `androidx.tv:tv-foundation`**，不使用旧版 Leanback `BrowseSupportFragment` |
| **工程结构** | 双模块：`:core-domain`（纯 Kotlin JVM）+ `:app`（Android TV） | 纯业务规则与 Android Framework 彻底解耦，核心规则 100% 本地 JVM 单测覆盖；JSON 序列化 DTO 归属 `:app/data` |
| **依赖注入** | 手动构造器注入（`AppContainer`） | 零注解编译与反射开销；确保 `CrashGuard` 启动保护路径零重型依赖 |
| **本地持久化** | 主配置：`AtomicFile` + 版本化 JSON（`:app/data` 层 `kotlinx.serialization`）原子刷盘；崩溃计数：独立轻量原子文件 | 无 Room 迁移负担，即时同步落盘（REQ-057/058）；崩溃计数与主配置完全隔离（REQ-060） |
| **安全与时钟** | `PBKDF2WithHmacSHA256`（16 字节随机盐）；`SystemClock.elapsedRealtime()` + `BOOT_COUNT` | 杜绝密码明文/日志/万能密码；计时增量与 60 秒冷却抗系统墙钟篡改 |
| **系统管控核心** | `AccessibilityService` + `ForegroundService(specialUse)` + `activity-alias`（`HomeLauncherAlias`） | 绝不禁用原桌面；单会话防跨跳、按键拦截、右上角非抢焦点浮层、音频焦点暂停 |

---

## 2. 系统分层架构与模块职责

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                         :app (Android TV 应用层)                         │
│  ┌──────────────────────┐  ┌──────────────────────┐  ┌───────────────┐  │
│  │ UI 层 (Compose TV)   │  │ 系统管控层 (Route B) │  │ 平台与持久层  │  │
│  │ • P01~P09 界面与弹窗 │  │ • GuardAccessibility │  │ • AtomicStore │  │
│  │ • TvFocusEngine      │  │   Service (窗口/按键/│  │ • CrashGuard  │  │
│  │ • HiddenGestureHost  │  │   O01 浮层)          │  │ • PackageRepo │  │
│  │ • ViewModels (UDF)   │  │ • UsageMonitorService│  │ • HomeSwitch  │  │
│  │                      │  │   (前台计时/待机广播)│  │   (Alias 控)  │  │
│  └──────────┬───────────┘  └──────────┬───────────┘  └───────┬───────┘  │
└─────────────┼─────────────────────────┼──────────────────────┼──────────┘
              │                         │                      │
              ▼                         ▼                      ▼
┌─────────────────────────────────────────────────────────────────────────┐
│                    :core-domain (纯 Kotlin JVM 规则层)                   │
│  • ControlStateMachine    (管控状态: DISABLED / PROVISIONING / ENABLED)                 │
│  • IdentityStateMachine   (身份状态: CHILD / PARENT + 空闲超时)          │
│  • UsagePolicyEngine      (儿童使用状态判定优先级 + 额度/时段/临时授权)  │
│  • TimeRuleMerger         (单日 00:00~23:59 校验 + 重叠/相邻时段合并)    │
│  • ReminderScheduler      (5分/1分阈值去重 + DEC-011 低于阈值触发规则)   │
│  • PasswordAuthEngine     (PBKDF2 校验 + 5次60s冷却状态机)               │
│  • HiddenSequenceMatcher  (3 套预设隐藏序列状态机)                       │
│  • SlotLayoutEngine       (12 槽位 0..11 自由排列/互换/跳空位最近邻)     │
│  • CrashThresholdEngine   (15s 启动窗口 / 60s 内 3 次崩溃判定)           │
└─────────────────────────────────────────────────────────────────────────┘
```

### 各核心模块职责边界

| 模块 / 组件 | 所在层 | 核心职责 | 关联 REQ / DEC |
|---|---|---|---|
| **`:core-domain`** | 纯 Kotlin | 承载全部不依赖 Android SDK 的状态机、规则判定、算法与安全校验，仅依赖标准库与 `java.time`（通过注入 `ClockProvider` 实现完全可测） | REQ-006～040、049、055～060 |
| **`HomeLauncherAlias` & `EntryActivity`** | `:app/launcher` | `EntryActivity` 作为 `LEANBACK_LAUNCHER` 应用列表入口（停用态可打开重新启用）；`HomeLauncherAlias` 承载 `CATEGORY_HOME` + `CATEGORY_DEFAULT`，由 `HomeSwitchManager` 动态启停，**绝不禁用原桌面** | REQ-041～043、051～054、060 |
| **`GuardAccessibilityService`** | `:app/control` | 路线 B 管控核心：① 监听 `TYPE_WINDOW_STATE_CHANGED` 执行单会话白名单与跨跳拉回；② 拦截非授权遥控器按键；③ 管理 `TYPE_ACCESSIBILITY_OVERLAY` 到期提醒浮层 `O01`；④ 维护无障碍存活状态供准入检测 | REQ-002、034～035、044～050；DEC-009 |
| **`UsageMonitorService`** | `:app/timing` | 轻量常驻前台服务（`foregroundServiceType="specialUse"`）：驱动 1 秒单调时钟心跳、10 秒/事件驱动刷盘、动态监听 `SCREEN_ON/OFF`、`DREAMING`、`SHUTDOWN`、`TIME_CHANGED`、`PACKAGE_*` 广播，并触发到期锁定与音频焦点抢占 | REQ-016～017、031～035、039～040、058 |
| **`TvFocusEngine` & Compose UI** | `:app/ui` | 落实 `UI-00～UI-14` 星际驾驶舱规范、4 态单焦点管理、儿童跳空位导航、跨页焦点记忆、移动模式锁网格与密码弹窗全局按键捕获 | REQ-001～030、036～038、049、056；DEC-010～012 |
| **`AtomicConfigStore` & `CrashGuard`** | `:app/data` | 主配置原子持久化与独立崩溃计数看门狗；`CrashGuard` 在 `Application.attachBaseContext/onCreate` 最早期初始化，不依赖主配置或 UI | REQ-057～061 |

---

## 3. 遥控器焦点与按键分发架构

### 3.1 单焦点铁律与四态模型（对齐 `04_UI_SPEC.md` §5）
- 全应用所有可交互控件严格区分 `Default`、`Selected`（仅标识上下文如左侧菜单项/星期 Tab，无发光外框）、`Focused`（全屏唯一焦点，亮色描边+外发光+轻缩放）、`Disabled`。
- 页面级通过 `FocusStateHolder` 记录离开前焦点的 `FocusKey`（如 `Slot(index)`、`TopAction(id)`、`LeftMenu(id)`）；从 `P04` 或 `P05～P09` 返回来源页时，在首帧布局完成后自动 `requestFocus()` 恢复原位。

### 3.2 `P02` 儿童桌面 4×3 网格焦点导航算法（`SlotLayoutEngine`）
- **数据结构**：固定长度 12 的槽位数组 `slots[0..11]`（UI 展示为 `#1..#12`），每个槽位映射 `(row = idx / 4, col = idx % 4)`。
- **儿童正常态（跳过空槽位）**：
  - 当按下方向键 `dir ∈ {UP, DOWN, LEFT, RIGHT}` 时，过滤所有非空槽位中位于当前槽位目标半平面内的候选集（如按 `RIGHT` 要求 `targetCol > curCol`）；
  - 计算加权曼哈顿距离 `score = primaryAxisDelta * 10 + secondaryAxisDelta * 3`（优先同行/同列最近项，其次相邻行/列最近项），选取最小 `score` 槽位获焦；若候选集为空则焦点留在原地（不回绕、不乱跳）。
- **家长编辑态**：12 个槽位全部可获焦；第一行（`0..3`）按 `UP` 映射至顶部 3 按钮（`临时授权与锁定`、`家长设置`、`退出家长身份`），顶部栏按 `DOWN` 恢复至上次聚焦槽位（或第一行对应列）。
- **应用移动模式（`REQ-014`）**：启用 `focusProperties { up = FocusRequester.Cancel }` 锁死第一行向上路径，焦点严格限定在 `0..11` 网格内；按 `OK` 执行空位迁入或两槽位互换并原子落盘，按 `Back` 还原原位并回焦。
- **锁定态进入家长态智能落焦（`DEC-011`）**：`P03` 验证通过回调携带呼出前的 `LockReason`：能力异常 → 聚焦 `家长设置`；业务锁定（主动/时段/额度/时间异常）→ 聚焦 `临时授权与锁定`；正常/空态 → 聚焦上次槽位（无则槽位 `0`）。

### 3.3 隐藏序列与密码弹窗 `dispatchKeyEvent` 纪律
- **隐藏序列监听（`HiddenSequenceMatcher`）**：挂载在 `P02` Activity 的 `dispatchKeyEvent`（仅处理 `ACTION_DOWN`，且仅在儿童正常态/空态/锁定态生效，**第三方应用内不生效**）。
  - 预设 A（默认）：`UP, UP, DOWN, DOWN, LEFT, RIGHT`（步间超时 ≤ 2500ms）；
  - 预设 B：`LEFT, LEFT, RIGHT, RIGHT, UP, DOWN`（步间超时 ≤ 2500ms）；
  - 预设 C：连续 `BACK` × 5（步间超时 ≤ 800ms）；
  - 注意：`P02` 始终消费 `KEYCODE_BACK` 不退出桌面（REQ-043）。
- **密码弹窗（`P03` / `P01` 步 2 / `P08` 改密，`DEC-010`、`DEC-011`）**：
  - 弹窗顶层拦截 `↑↓←→` 直接追加方向枚举至临时 `MutableList<DpadDir>`（UI 仅渲染 `*` 数量，不绑定方向字符）；
  - 短按 `OK`（`ACTION_UP` 且非长按）：长度 4～8 位触发校验；
  - `BACK` 键长短按分离：在 `ACTION_DOWN` 启动 600ms 协程计时器，若达到 600ms 未松开则触发**一键清空当前输入**并置 `longPressConsumed = true`（不关闭弹窗、不触发提交与错误计数）；若 600ms 内 `ACTION_UP` 且未消费，则有字符时删最后 1 位，为空时关闭弹窗。

---

## 4. 应用白名单与单会话防跨跳引擎（路线 B）

### 4.1 已安装应用扫描与排除策略（`REQ-012`、`DEC-008`）
- Manifest 声明 `QUERY_ALL_PACKAGES` 及 `<queries>`（`LEANBACK_LAUNCHER` + `LAUNCHER`）。
- 扫描合并两类可启动入口，按 `packageName` 去重，优先读取 TV Banner，兜底读取应用图标；**严禁生成任何虚构分类副标题**（`04_UI_SPEC.md` §2.3）。
- **自动排除清单**：① 本应用自身；② 已知系统高危入口（系统设置 `com.android.tv.settings` / `com.android.settings`、包安装器、厂商应用商店等）；③ 已存在于 `slots[0..11]` 的包名（禁止重复添加）。

### 4.2 单会话防跨跳机制（`REQ-044`、`REQ-045`、`DEC-006`、`DEC-009`）
- 管控核心维护单一内存会话变量：`allowedActivePackage: String?`。
- **生命周期**：
  - 仅在 `管控 = ENABLED`、`身份 = CHILD`、`使用状态 = ALLOWED` 下，用户于 `P02` 按 `OK` 启动槽位应用时，先写入 `allowedActivePackage = targetPkg`，再发起 `startActivity(launchIntent)`。启动失败时立即清空授权会话；
  - 回到 `P02`（含正常退出、按 Home、第三方崩溃 `REQ-059`）、进入锁定态、切换家长态或停用管控时，立即清空 `allowedActivePackage = null`。
- **窗口变化纠偏（`GuardAccessibilityService.onAccessibilityEvent`）**：
  - 监听 `TYPE_WINDOW_STATE_CHANGED`，提取非空 `packageName` 与 `className`；
  - 若 `管控 == ENABLED && 身份 == CHILD`：
    1. 若 `pkg == selfPackage` → 放行；
    2. 若 `使用状态 == ALLOWED && pkg == allowedActivePackage` → 放行；
    3. 若命中 **最小必要系统组件例外表**（当前输入法 IME 包、`com.android.permissioncontroller` / `com.google.android.packageinstaller` 的权限确认弹窗 Activity、系统音量浮层）→ 放行（同时监测弹窗内若跳转到 `Settings` 详情页立即拦截）；
    4. **其余一切包名（含其他白名单应用、系统设置、应用商店、语音助手、投屏、直播、原系统桌面）** → 立即判定未授权启动或跨应用跳转，执行 `bringChildrenLauncherToFront(reason = UNAUTHORIZED_BLOCK)` 并展示 2.5 秒轻提示（依据 `DEC-009` 接受窗口纠偏短暂闪现）。

### 4.3 遥控器按键双层拦截（`REQ-046～048`）
- `GuardAccessibilityService` 声明 `flagRequestFilterKeyEvents`，在 `onKeyEvent(event)` 中：
  - **严格放行列表（REQ-048）**：`KEYCODE_POWER`、`KEYCODE_SLEEP`、`KEYCODE_WAKEUP`、`KEYCODE_VOLUME_UP/DOWN/MUTE` 及常规方向/确认/返回/媒体播放键；
  - **儿童态拦截列表（REQ-046/047）**：`KEYCODE_SETTINGS`、`KEYCODE_ASSIST`、`KEYCODE_VOICE_ASSIST`、`KEYCODE_SEARCH`、`KEYCODE_TV_INPUT`、`KEYCODE_TV`、`KEYCODE_GUIDE`、`KEYCODE_APP_SWITCH` 及可配置的厂商快捷键 KeyCode 集合（如雷鸟 Bilibili 快捷键，待真机采集确认）；命中时返回 `true` 消费按键。
  - 若厂商固件在 `PhoneWindowManager` 提前消费按键并直接拉起目标应用，则由 4.2 窗口层纠偏兜底拉回。

### 4.4 失效应用防误删规则（`REQ-016`、`REQ-017`、`DEC-010`）
- 动态注册 `ACTION_PACKAGE_FULLY_REMOVED`、`ACTION_PACKAGE_REPLACED`、`ACTION_EXTERNAL_APPLICATIONS_UNAVAILABLE`。
- **仅当收到 `ACTION_PACKAGE_FULLY_REMOVED`（且 `EXTRA_REPLACING != true`）** 时，自动清空对应槽位并原子保存（其余槽位索引不变）；
- 收到 `ACTION_PACKAGE_REPLACED` 时仅刷新图标与名称缓存；
- 回到桌面校验若包查询失败（可能是外置存储暂不可用或被禁用），**不自动删槽位**，仅在点击启动捕获 `ActivityNotFoundException` / `SecurityException` 时提示“该应用暂时无法启动，请联系家长检查”。

---

## 5. 家长身份授权与密码安全架构

### 5.1 密码加密与安全红线（`REQ-020～021`、`AGENTS.md` §4）
- 密码存储结构：`PasswordRecord(saltBase64, hashBase64, iterations = 120_000, algorithm = "PBKDF2WithHmacSHA256")`。
- 方向序列转换为内部字符数组（`CharArray`）参与哈希，校验完成后立即以 `Arrays.fill(chars, '\u0000')` 清零；严禁出现任何日志打印、明文落盘、默认密码或万能后门密码。

### 5.2 连续错误 5 次锁定 60 秒（跨重启防绕过，`REQ-022`）
- 持久化字段：`AuthLockoutState(failedCount: Int, remainingLockSeconds: Int, lockStartElapsedMs: Long, lockBootCount: Int)`。
- **同一次开机内**：以 `elapsedRealtime() - lockStartElapsedMs` 精确计算已冷却秒数，不受修改系统时间影响；每秒同步更新剩余秒数。
- **跨重启恢复**：重启后 `BOOT_COUNT` 变化且 `elapsedRealtime()` 归零；若重启前 `remainingLockSeconds > 0`，则开机后**以持久化记录的 `remainingLockSeconds` 作为剩余冷却时长继续倒计时**（并重置新的 `lockStartElapsedMs` 与 `lockBootCount`），确保孩子无法通过拔电源/重启电视清零 60 秒冷却。验证成功后清空 `failedCount` 与 `remainingLockSeconds`。

### 5.3 家长持续授权与 5 路径自动降级（`REQ-023～026`）
- 家长会话仅存内存（`IdentityStateMachine`），进程重启天然回归 `CHILD`；
- 在基类 Activity 的 `dispatchKeyEvent` / `onUserInteraction` 中刷新 `lastInteractionElapsedMs`，超时阈值（默认 5 分钟，可选 `1/3/5/10/15 分钟`）由协程定时检测；
- 通过 `ProcessLifecycleOwner`（`ON_STOP` 切后台）、`SCREEN_OFF / DREAMING / SHUTDOWN` 广播及“主动点击退出家长身份”统一触发 `exitParentMode()`：关闭 `P04～P09` 与临时编辑弹窗、返回 `P02`、立即重新执行 `UsagePolicyEngine.evaluate()`。

---

## 6. 使用时长、提醒与防篡改持久化架构

### 6.1 统一累计计时与暂停判定（`REQ-031～033`、`REQ-040`）
- `UsageMonitorService` 运行 1 秒单调时钟心跳（比较本次与上次 `elapsedRealtime()` 差值 `deltaMs`，防系统休眠后单次跳变，单次心跳上限钳位 5 秒）：
  - **累计条件**（必须全部满足）：`管控 == ENABLED` && `身份 == CHILD` && `使用状态 == ALLOWED` && `PowerManager.isInteractive == true` && `!isDreaming`；
  - 即使每日总时长与允许时段开关均关闭，只要满足上述条件仍累计 `todayUsedSeconds`（REQ-040）；
  - 任意暂停条件触发瞬间立即结算增量并原子刷盘；正常计时期间每 **10 秒** 原子刷盘一次。

### 6.2 跨日切换与系统墙钟回退保护（`REQ-039`、`REQ-058`、`DEC-010`）
- 持久化记录 `lastKnownWallClockMs` 与 `currentUsageDate (YYYY-MM-DD)`：
  - 若 `nowWallClockMs + 5 * 60_000 < lastKnownWallClockMs`（系统时间倒退超 5 分钟）：标记 `clockTampered = true`，**当日已用时长不清零**；若开启了允许使用时间段限制，在 `UsagePolicyEngine` 中优先进入“系统时间异常锁定态”，待家长核对时间（或壁钟恢复正常）后解除；
  - 正常跨日（`todayDate > currentUsageDate`）：自动归零 `todayUsedSeconds`、清除当日三种临时授权（加时/时段豁免/今日不限时）与当日提醒触发标记，**绝不清除 `activeLockByParent`（主动锁定）**。

### 6.3 提醒调度与到期强制锁定（`REQ-034～035`、`DEC-009～011`）
- **有效剩余时间**：`effectiveRemainingSec = min(quotaRemainingSec[若开启且无今日不限时], windowRemainingSec[若开启且无时段豁免与今日不限时])`。
- **提醒去重与低阈值规则（DEC-010 / DEC-011）**：
  - 维护当日/当前有效会话的 `notified5Min`、`notified1Min` 标记（家长增加额度或修改规则后按新剩余时间重置对应标记）；
  - 刚进入儿童允许态时：若 `60 < effectiveRemainingSec <= 300`，标记 `notified5Min = true`（不立即弹窗，等 1 分钟再提示）；若 `0 < effectiveRemainingSec <= 60`，立即触发 1 分钟提醒并置 `notified1Min = true`；
  - 前台在儿童桌面直接显示提醒；前台在第三方应用时由 `GuardAccessibilityService` 添加 `TYPE_ACCESSIBILITY_OVERLAY`（`FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE`）右上角胶囊，8 秒后自动 `removeView`。
- **到期强制锁定（`effectiveRemainingSec <= 0`）**：
  1. 立即切换使用状态为对应锁定态并停止计时、即时刷盘；
  2. 请求音频焦点（`AUDIOFOCUS_GAIN`）促使后台媒体暂停。音频焦点申请或媒体暂停失败时仍继续切回锁定态，并记录真机结果；
  3. 拉起 `P02`（锁定态）至任务栈顶并清空 `allowedActivePackage`。

### 6.4 持久化存储设计（`AtomicConfigStore`）
- 主配置文件：`filesDir/launcher_state_v1.json`，使用 `androidx.core.util.AtomicFile` 执行“写临时文件 → `fsync` → 原子重命名”，杜绝断电半写损坏；同时保留一份 `.bak` 备份在读取反序列化失败时回退。
- 独立崩溃计数文件：`filesDir/crash_guard_v1.dat`（纯 ASCII 轻量行记录，**不经主 JSON 序列化器与主 DI 容器**）。

---

## 7. 管控异常与安全恢复架构

### 7.1 默认 Home 接管判定、事务型启用与失败回退（`REQ-050～054`、`DEC-001`、`DEC-009`、`DEC-013`）
- Manifest 中配置两个入口：
  - `EntryActivity`（`ACTION_MAIN + CATEGORY_LEANBACK_LAUNCHER`）：始终启用，停用管控后家长可从原桌面应用列表打开本应用并一键重新启用；
  - `HomeLauncherAlias`（`activity-alias` 指向主桌面 Activity，声明 `ACTION_MAIN + CATEGORY_HOME + CATEGORY_DEFAULT`，初始 `enabled="false"`）。
- **原生默认 Home 接管成功的严格判定标准（DEC-013 选项 A）**：
  - 仅当 **`HomeLauncherAlias` 状态为 `ENABLED`**，**且** `PackageManager.resolveActivity(Intent(ACTION_MAIN).addCategory(CATEGORY_HOME), MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == selfPackageName`（API 29+ 同时交叉校验 `RoleManager.isRoleHeld(RoleManager.ROLE_HOME)`）时，才判定为默认 Home 接管成功。
  - 若解析结果为 `"android"`（系统 `ResolverActivity` 未选定默认桌面）或仍为原厂商桌面包名，均**不算接管成功**，不得以纯无障碍拉回静默替代；若雷鸟鹤 6 无法达成原生默认 Home 接管，按 `REQ-050` 判定该机型不准入并上报负责人。
- **事务型启用与自动回退（`DISABLED → PROVISIONING → ENABLED`）**：
  1. `PROVISIONING`（引导准备态）：进入 `P01` 步骤 1 时临时启用 `HomeLauncherAlias`，供用户在系统设置或 ADB 中将其设为默认桌面。进入准备态时持久化待回退标志，启用完成或回退完成后清除；此时 `controlEnabled` 仍为 `false`，后台拦截与计时均未激活。
  2. 点击 `完成并启用儿童桌面` 时按严格事务顺序执行：① 复核全部 4 项必检项（含上述原生默认 Home 接管成功 + 无障碍服务存活 + 外部紧急恢复已演练确认）→ ② 启动 `UsageMonitorService` → ③ 原子落盘 `controlEnabled = true` → ④ 激活无障碍管控。
  3. **中途失败或退出引导自动回退（`rollbackToDisabled()`）**：任一步骤失败（如 Android 14 `ForegroundServiceStartNotAllowedException`、无障碍中途断开、默认 Home 校验未通过）或用户在任一引导步骤确认退出时，立即执行回退：**停止 `UsageMonitorService` → 置 `controlEnabled = false` → 禁用 `HomeLauncherAlias`（`COMPONENT_ENABLED_STATE_DISABLED`）**。若 Home 已临时接管，还须请求返回原桌面并核对结果。进程重启时发现未完成的 `PROVISIONING` 状态，优先完成同一回退流程。
- **解除管控（REQ-052）**：持久化 `controlEnabled = false` → 停止无障碍拦截与计时 → 禁用 `HomeLauncherAlias` → 发起由系统解析的 `CATEGORY_HOME` Intent，请求返回原系统桌面。**全程不禁用、不修改原系统桌面包**。

### 7.2 连续崩溃双保险恢复原系统桌面（`REQ-060`、`DEC-007`、`DEC-010`、`DEC-013`）
1. **启动最前端预检（检查上次未稳定启动的记录）**：在 `Application.onCreate()` 最前端（初始化任何 UI、Compose、主 JSON 配置或 `AppContainer` 之前）立即调用 `CrashGuard.onProcessLaunch(this)`：
   - 读取独立纯 ASCII 文件 `crash_guard_v1.dat`，统计最近 **60 秒窗口内** 未完成 15 秒稳定标记的启动次数；
   - 若历史未稳定启动次数 **已 ≥ 3 次**，**在下一次启动的主流程前触发恢复**（跳至第 4 步）。该路径可识别未完成稳定标记的启动，实际能否再次进入预检须经真机验证；
   - 若未达 3 次，立即同步追加本次“待稳定启动时间戳”，并注册 `Thread.setDefaultUncaughtExceptionHandler` 作为 Java/Kotlin 异常同步触发通道。
2. **稳定运行清零**：`P02` 主界面首帧绘制完成且稳定运行 **15 秒** 后，调用 `CrashGuard.markStableStartup()` 清空启动崩溃计数。
3. **15 秒内未捕获异常触发**：若进程启动后 15 秒内发生 Java/Kotlin 未捕获崩溃，`UncaughtExceptionHandler` 立即检查 60 秒窗口计数；一旦达到 **3 次**，立刻执行第 4 步熔断恢复后再交回系统默认异常处理器。
4. **熔断恢复顺序**：
   - ① 同步向独立状态文件写入 `safeRecoveryTriggered = true` 与 `controlEnabled = false`（`GuardAccessibilityService` 每次拉回前校验该标志，发现熔断后停止纠偏）；
   - ② 调用 `PackageManager.setComponentEnabledSetting(HomeLauncherAlias, COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)` 释放 Home 接管；
   - ③ 发起隐式 Home Intent `Intent(ACTION_MAIN).addCategory(CATEGORY_HOME).addFlags(FLAG_ACTIVITY_NEW_TASK)` 请求系统解析原桌面。实际返回行为须经 TV-07 验证。关于解析方式，见 [Android Intent 文档](https://developer.android.com/guide/components/intents-filters)。
5. 下次家长主动打开 `EntryActivity` 时，检测到 `safeRecoveryTriggered == true`，首先弹出异常告知弹窗（默认焦于“我知道了，查看诊断”），绝不自动重新强行接管。

### 7.3 运行时权限失效阻断（`REQ-002`、`REQ-050`）
- 每次 `P02` `onResume()` 及定时心跳校验：① `HomeLauncherAlias` 与默认 Home 状态；② `GuardAccessibilityService` 是否运行。
- 一旦核心权限被系统升级或重启收回，立即进入 `能力异常阻断态`（最高优先级锁定，禁止启动儿童应用），绝不静默降级为普通桌面。

---

## 8. 需求追踪映射摘要

- **初始化与严格准入（REQ-001～005、050）** → `P01` + `CapabilityChecker` + `HomeSwitchManager` + 外部 ADB 演练确认状态。
- **桌面、编辑与焦点（REQ-006～017、056）** → `SlotLayoutEngine` + `PackageCatalogRepository` + `TvFocusEngine` + Compose TV 4×3 网格。
- **身份、隐藏入口与密码（REQ-018～026）** → `HiddenSequenceMatcher` + `PasswordAuthEngine` + `IdentityStateMachine`。
- **时长、提醒与锁定（REQ-027～040、049、055）** → `UsagePolicyEngine` + `TimeRuleMerger` + `ReminderScheduler` + `UsageMonitorService`。
- **管控边界与异常恢复（REQ-041～048、051～054、057～061）** → `GuardAccessibilityService` + `AtomicConfigStore` + `CrashGuard`。

---

## 9. TCL 雷鸟鹤 6 真机验收清单（设计结论 vs 实测结果）

> **严格区分原则（`AGENTS.md` §1 & §3）**：下表“设计结论”仅代表基于原生 Android TV / 路线 B 机制的理论设计方案；**“实测结果”当前全部为 `未验证`，严禁以模拟器结果或理论推理替代雷鸟鹤 6 真机验收。**

| 验收编号 | 验收项 | 关联 REQ / AC | 验证方式（雷鸟鹤 6 真机） | 通过条件 | 失败时的处理策略 | 设计结论 | 实测结果 |
|---|---|---|---|---|---|---|---|
| **TV-01** | **默认桌面与 Home 键接管** | REQ-041/042/050～054 · AC-01/13 | 1) 在 `PROVISIONING` 态启用 `HomeLauncherAlias` 并设为默认桌面，核查 `resolveActivity(CATEGORY_HOME)`，API 29+ 交叉校验 `RoleManager`；2) 在第三方应用内按 Home 键；3) 关机重启与浅休眠唤醒；4) 模拟启用中途失败自动回退、应用内解除管控并重启、再重新启用 | **原生默认 Home 接管成功**（`resolveActivity == selfPackage` 且 `HomeLauncherAlias == ENABLED`），开机/唤醒及按 Home 稳定回儿童桌面；失败回退与停用态无损回原灵控桌面且重启保持停用；重启用可恢复 | 按 `DEC-013`（选项 A）：若雷鸟灵控桌面锁死原生默认 Home 导致无法达成原生默认接管，**不以纯无障碍拉回替代**，直接按 `REQ-050` 判定该机型不准入并上报负责人决策（**严禁使用 `pm disable-user` 禁用原桌面**） | `PROVISIONING` 事务启用 + 原生 `resolveActivity` 严格判定 + `rollbackToDisabled()` 自动回退 | **未验证** |
| **TV-02** | **厂商快捷键与系统入口拦截（含 Bilibili 物理键）** | REQ-044～046 · AC-02/03 | 儿童态在桌面及白名单应用内分别按下：Bilibili 专属快捷键、设置键、语音键、应用商店入口，以及从白名单应用 A 触发跳转到白名单应用 B | 按键被无障碍消费或触发窗口拉回，儿童无法停留在非授权页面继续操作；电源/待机/音量/静音正常可用（REQ-048） | 采集 `getevent` / `onKeyEvent` 真实 KeyCode 加入拦截表；若某键在底层被强消费且窗口拉回无效（如语音悬浮层无窗口事件），记录具体绕过路径并上报负责人评估针对性适配或判定不准入 | 无障碍 `onKeyEvent` 拦截 + `TYPE_WINDOW_STATE_CHANGED` 单会话拉回 | **未验证** |
| **TV-03** | **HDMI 信号源、电视直播与投屏限制** | REQ-047 · AC-03 | 儿童态按下遥控器信号源/HDMI 键、从局域网手机发起投屏（乐播/DLNA/Cast）、触发电视直播入口 | 投屏和直播无法继续播放，儿童无法通过信号源入口切换并使用 HDMI | 若投屏/直播走独立包名则纳入非白名单窗口拦截；**若 HDMI 物理键由主板 MCU/HAL 硬件直通完全绕过 Android 层**，如实记录冲突并按 `02_PRD.md` §4.6 上报负责人（不得悄悄降级宣称已拦截） | Android 层按键与窗口双层拦截 | **未验证** |
| **TV-04** | **到期提醒浮层与强制锁定（含音频暂停）** | REQ-034/035 · AC-08 | 在全屏视频应用（含 DRM 视频）播放中，分别触发剩余 5 分钟、1 分钟提醒及到期归零 | 5 分钟/1 分钟右上角胶囊清晰可见、8 秒自动淡出、不抢遥控器焦点；到期瞬间切回 `P02` 锁定态且视频声音停止 | 若 `TYPE_ACCESSIBILITY_OVERLAY` 被 DRM 窗口遮挡或音频焦点未能暂停特定视频 App，如实记录具体 App 与现象，评估额外音频焦点策略或向负责人汇报路线 B 客观边界 | `TYPE_ACCESSIBILITY_OVERLAY` 非抢焦点浮层 + 拉回 `P02` + `AUDIOFOCUS_GAIN` | **未验证** |
| **TV-05** | **浅休眠（STR）待机暂停计时与重启持久化** | REQ-031/032/054/058 · AC-07/11 | 遥控器短按电源进入雷鸟浅休眠 5 分钟后唤醒；另测试断电重启后当日用量、临时授权与主动锁定状态 | 休眠期间不累加儿童时长；唤醒自动退出家长态；重启后用量、有效临时授权、主动锁定与 60 秒密码冷却均完整保留 | 若雷鸟浅休眠不发 `SCREEN_OFF`，增加 `DisplayManager.DisplayListener`（监测 `STATE_OFF`）与 `PowerManager.isInteractive` 联合判定；若重启后无障碍被系统关闭，触发 `REQ-050` 能力异常阻断态并提示修复 | 动态广播 + 单调时钟 10 秒原子刷盘 + `BOOT_COUNT` 冷却延续 | **未验证** |
| **TV-06** | **遥控器隐藏入口与长按返回清空密码** | REQ-018/020～022 · AC-05 | 用雷鸟鹤 6 原装遥控器实测 3 套隐藏预设、4～8 位方向键输入、短按返回退格、长按返回（≥600ms）一键清空、连错 5 次锁定 60 秒 | 全部预设触发稳定，无明文/方向泄露；长按返回清空不关闭弹窗、不误触发提交；连错 5 次锁定 60 秒 | 若雷鸟遥控器长按 `Back` 下发连续重复 `ACTION_DOWN` 或被系统截获，调整长按识别为 `repeatCount` 判定或向负责人提议回退备用清空方案 | `dispatchKeyEvent` 序列状态机 + 600ms 长按返回清空 | **未验证** |
| **TV-07** | **连续崩溃安全恢复原桌面** | REQ-060 · AC-14 | 注入受控测试崩溃（含模拟 3 次未稳定启动），测试 60 秒内连续 3 次在启动 15 秒内崩溃 | 触发熔断后自动写停用标志、静默无障碍、禁用 `HomeLauncherAlias` 并返回雷鸟原系统桌面，无黑屏与无限重启；下次手动打开 App 弹出异常告知 | 若禁用 `HomeLauncherAlias` 后系统未自动拉起原桌面而停黑屏，核查 Home Intent 的系统解析结果与原桌面恢复路径，复测通过前禁止正式启用 | `CrashGuard` 启动预检 + Handler 双保险 + 无障碍静默 + 显式回原桌面 | **未验证** |
| **TV-08** | **外部紧急恢复闭环（启用前置条件）** | REQ-005/050 · AC-13/15 | 模拟忘记密码/主动锁定态，通过已授权电脑局域网 ADB 执行停用/卸载本应用命令（不破坏原桌面、不清空其他无障碍服务） | 电视立即恢复雷鸟原系统桌面且可正常操作；完整记录适用命令、系统版本与影响 | **外部紧急恢复未在雷鸟鹤 6 实测通过前，严禁正式启用儿童桌面**；排查 ADB 授权持久性或雷鸟开发者开关重启重置问题 | ADB `pm uninstall` / `pm disable-user <selfPkg>` 恢复 | **未验证** |
