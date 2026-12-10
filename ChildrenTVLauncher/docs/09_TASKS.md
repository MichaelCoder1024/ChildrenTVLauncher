# 儿童电视桌面（Children TV Launcher）— V1.0 分任务研发清单

> **文档状态**：V1.0 研发跟进版（第七阶段工程初始化已完成，第八阶段 M1～M4 代码已实现待验收）\
> **所属阶段**：第八阶段 — 分任务研发（代码实现待验收，雷鸟鹤 6 真机门禁 `T-006 / T-021` 待授权）\
> **日期**：2026-12-10\
> **依据基线**：[AGENTS.md](../AGENTS.md)、[00_PROJECT.md](00_PROJECT.md)（REQ-001～REQ-061，AC-01～AC-15）、[11_DECISIONS.md](11_DECISIONS.md)（DEC-001～DEC-013）、[05_ARCHITECTURE.md](05_ARCHITECTURE.md)、[06_CODING_SPEC.md](06_CODING_SPEC.md)、[08_ROADMAP.md](08_ROADMAP.md)\
> **状态说明**：遵循 `AGENTS.md` §3 任务状态体系（`待确认`、`待开发`、`开发中`、`待验收`、`已完成`、`阻塞`）。当前 `T-001～T-002` 已完成，`T-003～T-005` / `T-007～T-020` 为 **`待验收`**，`T-006` / `T-021～T-022` 为 **`待确认`**；所有雷鸟鹤 6 真机验收项（`TV-01～TV-08`）均为 **`未验证`**。

---

## 1. 任务依赖总览

```text
M0 (工程初始化):
  T-001 (双模块Gradle/工具链) ──▶ T-002 (Manifest/服务骨架/静态检查)
                                        │
M1 (P0 核心管控与最早雷鸟鹤6真机门禁):     ▼
  T-003 (HomeSwitchManager & PROVISIONING回退) ─┐
  T-004 (CrashGuard双保险恢复) ─────────────────┼──▶ T-006 (M1雷鸟鹤6真机门禁: TV-08/TV-01/TV-07)
  T-005 (GuardAccessibilityService最小骨架) ────┘
                                        │ (M1真机门禁通过后)
M2 (P1 纯领域规则与持久化闭环):           ▼
  T-007 (三大状态机 & 使用策略) ────────┐
  T-008 (12槽位布局 & 跳空位最近邻) ────┤
  T-009 (密码PBKDF2/冷却 & 隐藏序列) ───┼──▶ T-011 (AtomicConfigStore & PackageCatalogRepo)
  T-010 (周时段合并/提醒调度/墙钟保护) ──┘
                                        │
M3 (P1 核心TV UI与主业务闭环):            ▼
  T-012 (UI-00星际驾驶舱4态组件库 & TvSafeArea)
    ├──▶ T-013 (P02儿童桌面: 正常/空态/锁定)
    ├──▶ T-014 (P03方向键密码弹窗 & 连错冷却态)
    ├──▶ T-015 (P02家长编辑/移动模式 & P04添加应用 & UI-14菜单弹窗)
    └──▶ T-016 (P05设置中心 & P06使用时长与多时段配置)
                                        │
M4 (P2 引导/临时授权/计时提醒/全量管控):    ▼
  T-017 (P01 5步初始化引导 & 准入检测)
  T-018 (P07临时授权/主动锁定 & P08身份安全 & P09管控诊断)
  T-019 (UsageMonitorService计时/休眠暂停 & O01浮层 & 到期锁定/音频焦点)
  T-020 (GuardAccessibilityService全量单会话防跨跳/快捷键拦截 & 包清理)
                                        │
M5 (全量测试验收与家庭部署):               ▼
  T-021 (雷鸟鹤6全量真机验收: TV-02~TV-06 & AC-01~AC-15) ──▶ T-022 (Release签名打包与家庭部署文档)
```

---

## 2. 分任务详细清单（T-001 ～ T-022）

### 里程碑 M0：正式工程初始化（第七阶段后半）

| 任务编号 | 任务名称 | 状态 | 关联 REQ / AC / DEC | 前置条件 | 交付物 | 验收方式 |
|---|---|---|---|---|---|---|
| **T-001** | 创建双模块 Gradle 工程与 Version Catalog | 已完成 | REQ-061；DEC-013（P6-1） | 负责人批准 `08_ROADMAP.md` 与 `09_TASKS.md` 并授权创建工程；确认本机 JDK 17 与 `ANDROID_HOME` | `settings.gradle.kts`、根 `build.gradle.kts`、`gradle/libs.versions.toml`、`gradle/wrapper/`、`:core-domain/build.gradle.kts`、`:app/build.gradle.kts`、`config/detekt/detekt.yml` | 执行 `./gradlew :core-domain:test :app:assembleDebug` 成功；确认 `:core-domain` 无任何 `android.*`/`androidx.*` 依赖、未引入 `tv-foundation` |
| **T-002** | 搭建 Manifest、核心服务空骨架与静态检查门禁 | 已完成 | REQ-002、041、051、061；DEC-009、013 | `T-001` | `AndroidManifest.xml`（含 `EntryActivity`、`HomeLauncherAlias[enabled=false]`、`GuardAccessibilityService`、`UsageMonitorService[specialUse]`、`QUERY_ALL_PACKAGES`、无 `INTERNET`）、`accessibility_service_config.xml`、`LauncherApplication`、`AppContainer` 骨架、占位单测 | `./gradlew :core-domain:test :app:assembleDebug ktlintCheck detekt :app:lintDebug` 全通过；核查 Manifest 无 `INTERNET` 权限 |

---

### 里程碑 M1：P0 核心管控骨架与最早雷鸟鹤 6 真机门禁

| 任务编号 | 任务名称 | 状态 | 关联 REQ / AC / DEC / TV | 前置条件 | 交付物 | 验收方式 |
|---|---|---|---|---|---|---|
| **T-003** | 实现 `HomeSwitchManager`、`PROVISIONING` 事务启用与失败回退 | 待验收 | REQ-002、005、041、042、050、051、052、053、054；AC-01、13、15；DEC-001、009、013（P6-2/P6-3）；`TV-01` | `T-002` | `HomeSwitchManager`（`resolveActivity(CATEGORY_HOME)` + `RoleManager` 原生接管校验）、`DISABLED → PROVISIONING → ENABLED` 持久化标志、`rollbackToDisabled()` 自动回退（含重启残留 `PROVISIONING` 回退） | L1/L2 单测模拟引导中途退出、服务启动异常、重启未完成 `PROVISIONING` 自动回退验证 `HomeLauncherAlias` 归位 `DISABLED`；真机纳入 `T-006` |
| **T-004** | 实现 `CrashThresholdEngine` 与 `CrashGuard` 双保险恢复 | 待验收 | REQ-060；AC-14；DEC-007、010、013（P6-4）；`TV-07` | `T-002`、`T-003` | `:core-domain` `CrashThresholdEngine`（15s 稳定窗口 / 60s 内 3 次熔断）；`:app/data` `CrashGuard`（`Application.onCreate` 最前端预检 + `UncaughtExceptionHandler`、独立 `crash_guard_v1.dat`、写停用标志、静默无障碍、禁用 `HomeLauncherAlias` 并拉起 `CATEGORY_HOME`） | L1 单测 100% 覆盖 15s/60s/3 次边界；L2 模拟 3 次未稳定启动验证自动禁用别名与安全标志写入；真机纳入 `T-006` |
| **T-005** | 实现 `GuardAccessibilityService` 最小存活检测与无障碍静默钩子 | 待验收 | REQ-002、043、050；DEC-009、013 | `T-002`、`T-004` | `GuardAccessibilityService` 基础连接状态监控、熔断/停用态静默检查钩子、最小调试验证面板（仅 Debug 构建用于 M1 门禁实测） | L1/L2 校验熔断标志置位时无障碍立即放行不拉回；静态检查全绿 |
| **T-006** | **M1 雷鸟鹤 6 最早真机准入门禁实测（TV-08 / TV-01 / TV-07）** | 待确认 | REQ-005、041、042、050～054、060；AC-01、13、14、15；DEC-013；**`TV-08`、`TV-01`、`TV-07`** | `T-003`、`T-004`、`T-005`；**必须另行获得负责人对 `DEV-01～DEV-06` 的设备操作授权** | 雷鸟鹤 6 实测记录报告（按 `05_ARCHITECTURE.md` §9 填报 `TV-08`/`TV-01`/`TV-07` 真实结果与适用 ADB 恢复命令） | L3 雷鸟鹤 6 真机按序实测：① `TV-08` 外部 ADB 恢复闭环 → ② `TV-01` 原生默认 Home 接管、重启/唤醒、失败回退与解除/重启用 → ③ `TV-07` 3 次受控崩溃自动回原桌面无黑屏（当前均为 **`未验证`**；任一核心准入不通过则按 `REQ-050` 报告阻塞） |

---

### 里程碑 M2：P1 领域规则引擎与持久化闭环

| 任务编号 | 任务名称 | 状态 | 关联 REQ / AC / DEC | 前置条件 | 交付物 | 验收方式 |
|---|---|---|---|---|---|---|
| **T-007** | 实现三大独立状态机与儿童使用策略判定引擎 | 待验收 | REQ-010、011、023～028、035、049、050、055；AC-06、09、10；DEC-003、007、008 | `T-002`（建议 `T-006` 通过后） | `:core-domain` `ControlStateMachine`、`IdentityStateMachine`（含空闲超时配置 `1/3/5/10/15` 分钟与 5 路径降级）、`UsagePolicyEngine`（严格优先级：能力异常 > 主动锁定 > 时间异常 > 时段锁定 > 额度耗尽 > 允许） | L1 纯 JVM 单测覆盖全部状态转换、今日不限时不得解除主动锁定、验证不等于解锁、退出家长态立即重算 |
| **T-008** | 实现 12 槽位自由布局与儿童跳空位最近邻导航引擎 | 待验收 | REQ-006、007、009、013、014、015、056；AC-04；DEC-002、007、008 | `T-002` | `:core-domain` `SlotLayoutEngine`（固定 `0..11` 槽位、禁止重复添加、空位保留不压缩、移至空位/两槽位互换、0 应用空桌面、加权曼哈顿跳空位最近邻算法） | L1 纯 JVM 单测覆盖空桌面、满 12 槽位拒绝、互换、删除留空、四方向跳空位与边界原地停留 |
| **T-009** | 实现 PBKDF2 密码引擎、60 秒跨重启冷却与 3 套隐藏序列状态机 | 待验收 | REQ-018、019、020、021、022；AC-05；DEC-005、006、010、011 | `T-002` | `:core-domain` `PasswordAuthEngine`（4～8 位方向键 PBKDF2WithHmacSHA256 + 16 字节盐 + `CharArray` 清零 + 5 次错锁 60s 与 `BOOT_COUNT` 跨重启冷却延续）、`HiddenSequenceMatcher`（3 套预设与步间超时重置） | L1 纯 JVM 单测覆盖 4～8 位边界、星号无明文、5 次锁定 60s、模拟重启延续剩余冷却秒数、3 套隐藏序列命中与超时重置 |
| **T-010** | 实现周时段合并、累计计时、提醒调度与墙钟回退保护 | 待验收 | REQ-027～040、058；AC-07、08、09、11；DEC-004、005、008、010、011 | `T-007` | `:core-domain` `TimeRuleMerger`（单日 `00:00～23:59` 校验、周独立与批量复制、重叠/相邻时段自动合并）、`ReminderScheduler`（双限制最小值 5分/1分去重 + `DEC-011` 低阈值触发规则）、`UsageClockEngine`（单调时钟增量、关闭限制仍累计、跨日重置、墙钟倒退 > 5 分钟保护） | L1 纯 JVM 单测覆盖重叠合并、跨日清临时授权不清主动锁定、3 分钟/40 秒低阈值提醒、`elapsedRealtime` 钳位与墙钟回退 |
| **T-011** | 实现 `AtomicConfigStore` 原子持久化与 `PackageCatalogRepository` | 待验收 | REQ-008、012、016、017、057、058、061；AC-04、11、12；DEC-008、010、013 | `T-007`～`T-010` | `:app/data` `AtomicConfigStore`（`AtomicFile` + 版本化 JSON DTO + 独立备份文件损坏回退 + 即时落盘）、`PackageCatalogRepository`（`LEANBACK_LAUNCHER` + `LAUNCHER` 扫描去重、排除本应用/高危系统包/已添加应用、Banner/Icon 读取、无虚构副标题） | L2 测试验证原子写盘、主文件损坏自动回退备份、去重与高危包过滤、零网络权限 |

---

### 里程碑 M3：P1 核心 TV UI 与主业务闭环

| 任务编号 | 任务名称 | 状态 | 关联 REQ / AC / DEC | 前置条件 | 交付物 | 验收方式 |
|---|---|---|---|---|---|---|
| **T-012** | 实现 `UI-00` 星际驾驶舱主题、4 态 TV 组件库与焦点记忆框架 | 待验收 | REQ-008、009、010；DEC-012、013 | `T-002` | `ui/theme/`（色彩/字体/间距 Token）、`TvSafeArea`（5% 安全区、无 1px 参考线）、`AppCard` / `EmptySlot` / `TvButton` / `SideMenuItem` / `SettingToggleRow` / `WeekdayTab` / `StatusPill`（严格区分 `Selected` 与 `Focused`）、`FocusStateHolder` | Compose UI 测试验证 4 态渲染与单焦点互斥；核查 `strings.xml` 零内部工程术语 |
| **T-013** | 实现 `P02` 儿童桌面（正常态、空桌面态与锁定覆盖态） | 待验收 | REQ-006～011、017、043、049、050、055、056、059；AC-02、04、10、14；DEC-001、007、012 | `T-008`、`T-011`、`T-012` | `UI-01`、`UI-02`、`UI-05` 对应 Compose 页面、儿童跳空位导航接入、消费 `KEYCODE_BACK` 不退出、静默挂载 `HiddenSequenceMatcher`、启动第三方登记 `allowedActivePackage` 与启动失败 3 秒提示 | L2 Compose 测试验证跳过空位、空桌面无报错、锁定态禁止启动应用且隐藏入口可用、按 Back 不退出 |
| **T-014** | 实现 `P03` 方向键密码验证弹窗与连错 5 次冷却锁定态 | 待验收 | REQ-018、020、021、022；AC-05；DEC-006、010、011、012 | `T-009`、`T-012` | `UI-07`、`UI-14(3)` 对应密码弹窗组件（8 格星号、短按 `OK` 提交、短按 `Back` 退格/空时关闭、长按 `Back` ≥ 600ms 一键清空且 `ACTION_UP` 不误触发、60 秒冷却倒计时态） | L2 测试验证全程星号无方向箭头、短按退格/关闭、长按清空不触发提交、连错 5 次禁用输入与倒计时；源码扫描无密码日志 |
| **T-015** | 实现 `P02` 家长编辑态、应用移动模式、`P04` 添加应用页与操作弹窗 | 待验收 | REQ-006、007、012～015、023～026；AC-04、06；DEC-002、008、011、012 | `T-013`、`T-014` | `UI-06`（顶部 3 按钮 + 12 槽位 `#1～#12` + 锁定态进入智能落焦）、`UI-13`（移动模式锁 12 槽位禁止上移进顶栏 + 迁入/互换）、`UI-08`（`P04` 角标 `按确认添加` + 禁止重复）、`UI-14(1)(2)`（仅 `移动位置`/`移出桌面`、移出确认默认焦 `取消`） | L2 测试验证智能落焦、移动态锁网格、互换与取消还原、移出留空位不卸载、禁止重复添加与焦位记忆 |
| **T-016** | 实现 `P05` 家长设置中心与 `P06` 使用时长/多时段配置页 | 待验收 | REQ-023、024、027～030、057；AC-06、07、11；DEC-004、008、010、012 | `T-010`、`T-012`、`T-015` | `UI-03` 对应双栏 `P05` + `P06`（双独立开关默认关、周一至周日切换与批量复制、分钟级时长调节弹窗、多时段增删改、结束 ≤ 开始报错不关弹窗、重叠自动合并提示、逐级 `Back` 复焦） | L2 测试验证单焦点（左侧 `Selected` 无发光）、结束时间校验、重叠合并、即时保存与返回复焦 |

---

### 里程碑 M4：P2 引导、临时授权、计时提醒与全量管控完善

| 任务编号 | 任务名称 | 状态 | 关联 REQ / AC / DEC | 前置条件 | 交付物 | 验收方式 |
|---|---|---|---|---|---|---|
| **T-017** | 实现 `P01` 首次初始化 5 步引导与启用前准入检查 | 待验收 | REQ-001～005、050、051、056；AC-13、15；DEC-007、008、012、013 | `T-003`、`T-014`、`T-015`、`T-016` | `UI-04` 对应 5 步向导（能力检测 → 设密与隐藏入口 → 初始桌面/时长可跳过 → 外部恢复演练勾选 → 汇总启用）、中途退出 `rollbackToDisabled()` 确认（默认焦 `继续引导`）、已填步骤恢复 | L2 测试验证核心能力缺失或未勾选外部恢复时阻断启用、0 应用放行、中途退出自动回退 `HomeLauncherAlias` |
| **T-018** | 实现 `P07` 临时授权与主动锁定、`P08` 身份安全、`P09` 管控诊断与停用面板 | 待验收 | REQ-018～021、025、036～039、049～055、060；AC-05、09、10、13、14；DEC-001、008、011、012 | `T-014`、`T-016`、`T-017` | `UI-09`（主动锁定二次确认、`+15/+30/+60/自定义`、两项 Switch 可撤销临时授权）、`UI-10`（改密码三步、切隐藏预设、改空闲超时、无找回安全提示）、`UI-11`（权限诊断、外部应急恢复指引、二次确认解除管控、停用态重启用面板、连续崩溃恢复后异常告知弹窗） | L2 测试验证直达 `P07` 返回 `P02` 原按钮、高危二次确认默认焦 `取消`、解除/重启用状态持久化与崩溃告知弹窗 |
| **T-019** | 实现 `UsageMonitorService` 计时心跳、休眠暂停、`O01` 提醒浮层与到期强制锁定 | 待验收 | REQ-031～035、039、040、058；AC-07、08、11；DEC-004、009～012；`TV-04`、`TV-05` | `T-010`、`T-011`、`T-013` | `UsageMonitorService`（`specialUse` 前台服务、1s 单调心跳、10s/事件原子刷盘、`SCREEN_ON/OFF`+`DREAMING`+`SHUTDOWN`+`TIME_CHANGED` 动态监听）、`OverlayReminderHost`（`UI-12` 右上角 `TYPE_ACCESSIBILITY_OVERLAY` 非抢焦点单条胶囊 8s 淡出）、`AudioFocusHelper`（到期 `AUDIOFOCUS_GAIN` + 拉起 `P02` 锁定态） | L1/L2 测试验证暂停场景、关闭限制仍累计、5分/1分提醒去重与低阈值触发、到期切回锁定态；真机纳入 `T-021` |
| **T-020** | 完善 `GuardAccessibilityService` 单会话防跨跳、按键双层拦截与包卸载清理 | 待验收 | REQ-016、017、026、044～048、050、059；AC-02、03、06、14；DEC-006、009、010；`TV-02`、`TV-03` | `T-005`、`T-011`、`T-013`、`T-019` | `GuardAccessibilityService` 完整窗口单会话白名单（`allowedActivePackage` + 最小系统组件例外表）、`KeyInterceptPolicy`（放行电源/待机/音量/静音，拦截设置/语音/搜索/信号源/可配置厂商快捷键）、`PackageChangeReceiver`（仅 `ACTION_PACKAGE_FULLY_REMOVED` 且非更新才清槽位）、5 路径自动退出家长身份闭环 | L1/L2 测试验证白名单 A 跳白名单 B 被拉回、电源/音量放行、更新不误删槽位、切后台/待机自动退出家长态；真机纳入 `T-021` |

---

### 里程碑 M5：全量测试验收与家庭部署（第九～十阶段）

| 任务编号 | 任务名称 | 状态 | 关联 REQ / AC / DEC / TV | 前置条件 | 交付物 | 验收方式 |
|---|---|---|---|---|---|---|
| **T-021** | 雷鸟鹤 6 全量真机验收（`TV-02～TV-06` 与 `AC-01～AC-15` 全量离线验收） | 待确认 | REQ-001～061；AC-01～15；**`TV-01～TV-08`** | `T-006`、`T-017`～`T-020`；**另行获得设备操作授权（`DEV-05`、`DEV-07`）** | `docs/07_TEST_PLAN.md` 实测验收报告（逐条填报 `TV-01～TV-08` 与 `AC-01～AC-15` 真实结果、截图/日志与雷鸟快捷键/HDMI 实测结论） | L3 雷鸟鹤 6 断网全流程实测，覆盖 Bilibili 快捷键、白名单互跳、HDMI/投屏/直播、DRM 全屏浮层与音频暂停、浅休眠待机、长按返回清空与重启持久化（当前均为 **`未验证`**） |
| **T-022** | Release 签名打包与家庭部署手册 | 待确认 | REQ-005、051～054、061；AC-12、13 | `T-021` 全部核心验收通过并获负责人批准 | Release APK 构建产物、家庭离线部署与外部 ADB 紧急恢复操作手册、`docs/10_PROGRESS.md` 与 `docs/12_CHANGELOG.md` 结项归档 | 核验 Release 包无 Debug 崩溃触发开关、无 `INTERNET` 权限、签名安装与雷鸟鹤 6 正式启用冒烟通过 |
