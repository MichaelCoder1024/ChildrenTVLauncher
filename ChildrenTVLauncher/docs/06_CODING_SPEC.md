# 儿童电视桌面（Children TV Launcher）— V1.0 代码与工程规范

> **文档状态**：V1.0 已确认（第六阶段结项，依据 DEC-013 定案）\
> **所属阶段**：第六阶段 — 技术架构及代码规范（已完成）\
> **日期**：2026-12-10\
> **依据基线**：[AGENTS.md](../AGENTS.md)、[05_ARCHITECTURE.md](05_ARCHITECTURE.md)、[04_UI_SPEC.md](04_UI_SPEC.md)、[11_DECISIONS.md](11_DECISIONS.md)（DEC-001～DEC-013）

---

## 1. 工程模块与包结构规范

采用双模块结构，严格隔离纯业务规则与 Android TV 系统实现：

```text
ChildrenTVLauncher/
├── core-domain/                          # 纯 Kotlin JVM 模块（零 Android 依赖）
│   └── src/main/kotlin/com/childrentv/launcher/domain/
│       ├── model/                        # 不可变领域模型（DomainModels：方向键、隐藏预设、时段、临时授权、快照、锁屏原因等）
│       ├── state/                        # 三大独立状态机与时钟抽象（ControlState/ClockProvider、ControlStateMachine、IdentityStateMachine、UsagePolicyEngine）
│       ├── auth/                         # PasswordAuthEngine（PBKDF2 + 60s 跨重启冷却）、HiddenSequenceMatcher
│       ├── timing/                       # TimeRuleMerger、ReminderScheduler、UsageClockEngine
│       ├── layout/                       # SlotLayoutEngine（12 槽位自由排列、互换、跳空位最近邻）
│       └── crash/                        # CrashThresholdEngine（15s/60s/3次 崩溃阈值判定）
└── app/                                  # Android TV 应用模块（compileSdk=35, minSdk=26, targetSdk=34）
    └── src/main/kotlin/com/childrentv/launcher/
        ├── app/                          # LauncherApplication、AppContainer（手动 DI）
        ├── launcher/                     # MainLauncherActivity、EntryActivity、HomeSwitchManager
        ├── control/                      # GuardAccessibilityService、KeyInterceptPolicy、OverlayReminderHost、RuntimeGuardState、AccessibilityStatusChecker、ExternalRecoveryVerifier、ExternalRecoveryDrillReceiver、PackageChangeReceiver
        ├── timing/                       # UsageMonitorService（含动态屏幕/休眠/时间广播监听）、UsageTickCoordinator、AudioFocusHelper
        ├── data/                         # AtomicConfigStore、LauncherConfigDto、CrashGuard、PackageCatalogRepository
        └── ui/
            ├── LauncherViewModel.kt      # 单一主状态协调器（P01～P09 路由、密码流转、即时落盘）
            ├── theme/                    # CockpitTheme（色彩/字体/间距 Token，与 04_UI_SPEC.md 1:1 映射）
            ├── components/               # UI-00 可复用 4 态 TV 组件（CockpitComponents、SettingsComponents、TvSafeArea、FocusStateHolder）
            ├── onboarding/               # P01 首次初始化 5 步引导（OnboardingScreen）
            ├── desktop/                  # P02 儿童桌面（ChildDesktopScreen）与家长编辑/移动态（ParentDesktopScreen）
            ├── auth/                     # P03 方向键密码验证与 60s 冷却弹窗（PasswordModal）
            ├── picker/                   # P04 添加应用选择页（AddAppScreen）
            └── settings/                 # P05 设置中心（ParentSettingsScreen）、P06 时长时段（TimeRulesPane）、P07～P09（ManagementPanes）
```

- **依赖方向红线**：`:core-domain` **严禁**引入任何 `android.*`、`androidx.*` 或持久化序列化框架注解；JSON DTO 映射归属 `:app/data`，`:app` 单向依赖 `:core-domain`。
- **工具链与依赖约束（DEC-013）**：采用 Kotlin `2.0.x` + `org.jetbrains.kotlin.plugin.compose` + Compose BOM（Foundation `1.7+`）+ `androidx.tv:tv-material`，**禁止引入已部分废弃的 `androidx.tv:tv-foundation`**；`ktlint` 与 `detekt` 须选用兼容 Kotlin 2.0 语法版本。
- **零越权依赖**：未经负责人批准，不得擅自引入网络库（Retrofit/OkHttp）、统计/埋点 SDK、账号 SDK 或重型数据库/DI 框架（遵循 `REQ-061` 完全离线原则）。

---

## 2. Kotlin、协程与状态管理规范

1. **不可变状态与单向数据流（UDF）**：
   - 所有状态对象（`UiState`、配置快照、规则模型）必须定义为不可变 `data class`，通过 `StateFlow<T>` 对外只读暴露（内部私有 `MutableStateFlow`）。
   - 三大状态（管控 / 身份 / 使用）必须独立建模，**禁止**通过单一布尔值混用“家长已验证”与“已解锁”或“已停用管控”。
2. **协程作用域与调度器**：
   - 严禁使用 `GlobalScope`；所有协程绑定至 `viewModelScope`、Service 专属 `SupervisorJob` 或 `AppContainer` 受控作用域。
   - 文件落盘（`AtomicConfigStore`）与密码 PBKDF2 哈希运算必须在 `Dispatchers.IO` / `Dispatchers.Default` 执行；仅 `CrashGuard` 未捕获异常同步落盘路径允许在崩溃线程极简同步写盘。
3. **时间来源强制注入**：
   - 业务规则与计时逻辑中**禁止直接调用 `System.currentTimeMillis()` 或 `SystemClock.elapsedRealtime()`**，必须通过 `ClockProvider` 接口注入（便于纯 JVM 单元测试精确模拟跨日、5 分钟提醒、60 秒冷却与墙钟倒退）。
4. **命名与可读性**：
   - 类名 `PascalCase`，函数/属性 `camelCase`，常量 `UPPER_SNAKE_CASE`，Compose 组件函数以名词 `PascalCase` 命名；
   - UI 层槽位展示统一 `slotDisplayNumber = slotIndex + 1`（`#1～#12`），底层统一使用 `slotIndex: Int`（`0..11`），变量命名明确区分 `slotIndex` 与 `displayNumber`。

---

## 3. Compose for TV 焦点与遥控器编码规范

1. **单焦点与四态分离（对齐 `04_UI_SPEC.md` §5）**：
   - 每个可交互 TV 组件显式区分 `isSelected: Boolean`（上下文选中，无亮色外框）与 `isFocused: Boolean`（全屏唯一焦点，亮色边框 + 外发光 + 缩放）；禁止把 `isSelected` 渲染成聚焦样式。
   - 页面切换前必须保存当前焦点 `FocusKey`，返回时通过 `LaunchedEffect` 恢复焦点，防止焦点丢失或回跳至左上角。
2. **禁止在 Compose 组件内硬编码散落的 KeyCode 逻辑**：
   - 方向键、确认键、返回键与长按返回清空逻辑统一封装至 `TvKeyHandlers` 与 `HiddenSequenceMatcher`；
   - 明确区分 `KeyEvent.ACTION_DOWN` 与 `KeyEvent.ACTION_UP`，长按返回清空消费事件后必须在 `ACTION_UP` 忽略释放，防止误触发短按退格或关闭弹窗。
3. **安全区与文案净化**：
   - 所有 16:9 顶层页面统一套用 `TvSafeArea` 容器（按实际窗口宽高分别内缩 5%，设计稿在 1920 × 1080 下对应左右各 96 px、上下各 54 px）；**严禁绘制设计稿中的 1px 安全区辅助参考线**。
   - 所有用户可见文案集中定义在 `res/values/strings.xml`，**严禁出现 `REQ-xxx`、`DEC-xxx`、`路线 B`、`[待真机验证]`、`CATEGORY_HOME`、`AccessibilityService`、`加盐哈希` 等内部工程术语**。

---

## 4. 安全与崩溃恢复编码红线（强制门禁）

| 红线项 | 强制规则 | 对应基线 |
|---|---|---|
| **密码零泄露** | 密码输入仅用 `*` 渲染；**严禁**任何 `Log.d/i/w/e` 打印密码、方向序列或哈希盐；内存 `CharArray` 用毕立即 `fill('\u0000')`；**严禁**默认密码、通用万能密码或硬编码测试密码提交到仓库 | `AGENTS.md` §4、REQ-020～021 |
| **持久化原子性** | 所有配置修改成功必须立即触发 `AtomicFile` 原子落盘（禁止仅写内存延迟提交）；读取损坏时自动回退 `launcher_state_v1.backup.json` 备份并恢复主文件，同时记录诊断事件 | REQ-057～058 |
| **崩溃保护独立性** | `CrashGuard` 必须运行于 `Application.onCreate()` 最前端（启动预检 + `UncaughtExceptionHandler` 双触发），**零 UI、零 JSON、零主配置依赖**；发生 60 秒内 3 次未稳定启动时必须无条件先写停用/熔断标志、静默无障碍、禁用 `HomeLauncherAlias`（`DONT_KILL_APP`）并请求系统返回原桌面。恢复结果与重启循环通过 TV-07 验收 | REQ-060、DEC-010、DEC-013 |
| **启用事务回退** | 退出引导、重启时发现未完成的 `PROVISIONING`，或启用任一步骤失败时必须触发 `rollbackToDisabled()`（停服务、置 `controlEnabled = false`、禁用 `HomeLauncherAlias`），严禁残留半接管状态 | REQ-005、REQ-050～051、DEC-013 |
| **禁止破坏原系统桌面** | 任何代码与部署脚本**严禁**执行 `pm disable-user` 禁用原系统桌面或清空其他第三方无障碍服务 | `AGENTS.md` §4、DEC-009 |
| **高危操作安全默认焦** | 移出桌面、开启主动锁定、解除管控、退出首次引导的二次确认弹窗，默认焦点必须落在安全侧（`取消` / `继续引导`） | `03_UX_DESIGN.md` §1.6 |

---

## 5. 静态检查与分层测试规范

### 5.1 静态检查（每次合并/提交前必须通过）
- **Kotlin 代码风格**：`ktlint`（官方 Kotlin 风格集，统一 4 空格缩进、120 列软上限）。
- **静态分析**：`detekt`（开启复杂度、空异常处理、未使用变量检查）+ Android Lint（`abortOnError = true` 针对安全与正确性告警）。
- **安全扫描**：PR/任务自查确认无明文密码字面量、无密码日志输出、无 `INTERNET` 权限声明（`REQ-061` 离线红线）。

### 5.2 分层测试要求
1. **L1 纯 JVM 单元测试（`:core-domain`，强制覆盖核心规则）**：
   - 必须覆盖：三大状态机转换与优先级、12 槽位自由排列/互换/跳空位最近邻、周时段不跨午夜校验与重叠合并、5 分钟/1 分钟提醒去重与 `DEC-011` 低阈值规则、PBKDF2 校验与 5 次 60 秒跨重启冷却、3 套隐藏序列超时重置、墙钟回退 > 5 分钟保护、15s/60s/3 次崩溃阈值判定。
2. **L2 Android / Compose 焦点与持久层测试（`:app`）**：
   - 覆盖 `AtomicConfigStore` 原子写入与损坏回退、`P02` 移动模式锁网格（第一行按 `↑` 不进顶部栏）、`P03` 短按退格与长按清空、`P02` 消费返回键不退出。
3. **L3 雷鸟鹤 6 真机验收测试（不可由模拟器替代）**：
   - 严格按 [05_ARCHITECTURE.md](05_ARCHITECTURE.md#9-tcl-雷鸟鹤-6-真机验收清单设计结论-vs-实测结果) 中 `TV-01～TV-08` 逐项实测并如实填报结果；未执行一律标记 `未验证`。

---

## 6. Git 提交与任务研发纪律（对齐 `AGENTS.md`）

- 按可独立验证的小任务提交变更；Commit Message 采用约定式前缀并关联需求号，例如：`feat(timing): 实现周时段重叠合并与提醒去重 (REQ-030, REQ-034)`、`fix(focus): 修复移动态顶部栏焦点越界 (REQ-014)`。
- 未经项目负责人明确授权，不得执行 `git commit`、`git push`、强制推送、重写历史或直接在真实电视上执行高风险配置修改。
- 研发执行中若发现雷鸟鹤 6 真实系统行为与设计结论冲突，必须先记录事实日志与复现路径并上报负责人决策，不得静默降级或绕过准入检查。
