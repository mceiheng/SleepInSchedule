<p align="center">
  <img src="docs/icon_preview.png" width="112" alt="SleepIn课程表 图标" />
</p>

<h1 align="center">SleepIn课程表</h1>

<p align="center">
  一款轻量、极简、<b>100% 纯离线</b>的原生 Android 课程表应用（Kotlin + Jetpack Compose + Room）。<br/>
  无广告、无联网权限、无账号登录、无多余模块，打开即看课表。
</p>

<p align="center">
  <a href="https://github.com/mceiheng/SleepInSchedule/releases/tag/v1.5.1"><b>下载 v1.5.1 正式版 APK</b></a> ·
  <a href="https://github.com/mceiheng/SleepInSchedule/releases">历史版本</a> ·
  <a href="docs/README_v1.5.0.md">v1.5.0 README</a>
</p>

---

## 核心特性

- **纯离线零广告**：`AndroidManifest.xml` 不申请 `INTERNET`、定位、电话、相机、存储等权限，仅通过系统 SAF 文件选择器读写本地课表文件。
- **清爽周视图与磨砂玻璃交互**：
  - 柔和冷灰淡紫蓝渐变背景与半透明马卡龙配色课程卡片，固定顶栏与星期日期栏共享滚动模糊背景（Android 12+ 实时模糊与渐变透明度，旧版柔光玻璃底）；
  - 左右滑动弹性切周（含图层缩放、透明度与周标题联动），今天星期与日期共用纵向蓝色胶囊与等宽数字，点击顶部标题可快速跳转周次或一键返回本周；
  - 统一圆头矢量图标、分组圆角表单、可拖动开关、自绘周次滑杆、短触弹簧缩放与系统触感反馈（已全局关闭 Material 3 水波纹）；
  - 支持点击空白格快速加课、点击课程块查看单层玻璃详情卡（编辑/复制/删除）、单/双周及非本周课程半透明展示、课程冲突分组查看、自定义调色盘、滚轮节次选择器与单周/全周备注。
- **纯离线课前提醒**（`…` → `课表设置` → `课前提醒`，默认关闭）：
  - 原生锁屏/下拉实时倒计时通知，支持 `5 / 10 / 15 / 20 / 30 / 45 / 60` 分钟提前提醒与一键测试提醒；
  - 可选「上课时自动免打扰」（默认关闭，仅在上课期间开启并在下课后恢复原状态）；
  - 开机、系统时间/时区变化、覆盖升级、精确闹钟权限状态变化及课表修改后自动重排本地闹钟；未授予精确闹钟权限时自动降级。
- **本地 `.csv` / `.ics` 双格式导入**：
  - **CSV 课表导入**：自动识别 `UTF-8 BOM` / `UTF-8` / `UTF-16` / `GBK(GB18030)` 编码及 `,` / `;` / `\t` 分隔符，支持连续周、单双周与离散周（示例见 [docs/schedule_template.csv](docs/schedule_template.csv)）；
  - **ICS（iCalendar / RFC 5545）导入**：内置零外部依赖解析器，支持长行折叠、转义字符、`TZID` 与 `UTC (Z)` 时区转换、`RRULE`（`FREQ=WEEKLY` / `INTERVAL` / `COUNT` / `UNTIL` / `BYDAY` / `EXDATE`），以及展开式多条 `VEVENT` 自动聚类合并周次、区分同课程改时后的时段并忽略 `STATUS:CANCELLED` 事件；当文件日期与当前开学日期不一致时，弹窗支持一键对齐首周周一；
  - 导入前均提供清晰分行预览框，支持「覆盖当前课表」与「追加导入」。
- **三款原生桌面小组件**（数据变更与跨天自动刷新）：
  - **今日迷你（`2×2`）**：优先展示接下来未结束的 2 门课，支持下课与无课提示；
  - **今日课程（`4×2`）**：展示当日课程清单、时间、节次与 `@教室`，带手动刷新按钮；
  - **本周课表（`4×4`）**：本地高分 Canvas 实时绘制完整周课表网格，缩放时自动重绘。
  - 在应用内 **`…` → `课表设置` → 底部「桌面小组件」** 提供一键添加到桌面入口。
- **基础设置**：课表名称、开学日期、总周数、每日节数、单节高度、周六/周日/非本周课程/教师/网格线显示开关，以及分列对齐的 24 小时制作息时间表编辑器。

---

## CSV 导入格式说明

标准表头（7 列，首行需包含「课程名称」与「开始节数」）：

```csv
课程名称,星期,开始节数,结束节数,老师,地点,周数
高等数学,1,1,2,张教授,教学楼A-201,1-16
数据结构与算法,2,3,4,王教授,信息楼C-108,1-15单
操作系统实验,2,5,6,陈老师,实验中心402,2-16双
计算机网络,3,1,2,刘教授,教学楼A-302,1-8、10-16
```

| 列 | 名称 | 说明 |
| --- | --- | --- |
| 1 | `课程名称` | 必填，空行自动跳过 |
| 2 | `星期` | 支持数字 `1`–`7` 或中文 `周一`～`周日` / `星期一`～`星期日` |
| 3 | `开始节数` | 整数 `1`–`60` |
| 4 | `结束节数` | 整数 `1`–`60` |
| 5 | `老师` | 可选 |
| 6 | `地点` | 可选（卡片内自动加 `@` 前缀） |
| 7 | `周数` | 多段用中文顿号 `、` 或英文逗号 `,` 分隔，支持 `1-16`、`1-15单`、`2-16双`、`1、3、5周` |

---

## 技术栈与环境

- **语言 / UI**：Kotlin 2.0.21 + Jetpack Compose (Material 3, BOM 2024.09.03)
- **持久化**：Room 2.6.1 (SQLite) + DataStore Preferences 1.1.1
- **小组件 / 提醒**：原生 `AppWidgetProvider` + `RemoteViews` / `Canvas` + 非导出 `FileProvider`；`AlarmManager` + 非导出 `ReminderReceiver`
- **构建**：Gradle 8.9 / AGP 8.5.2 / JDK 17 / `compileSdk 34` / `targetSdk 34` / `minSdk 24`（开启 `coreLibraryDesugaring`）

---

## 本地构建与测试

1. 复制 `local.properties.example` 为 `local.properties`，填入你的 Android SDK 路径。
2. 运行单元测试与 Debug 构建：

```bash
gradle testDebugUnitTest assembleDebug
```

输出 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`；当前已覆盖 17 项本地单元测试（`IcsScheduleCodecTest`、`ScheduleRegressionTest`、`ReminderSchedulerTest`）。

---

## 权限说明

应用**不申请 `INTERNET` 或任何存储/定位/相机/电话权限**，导入仅通过系统文件选择器读取所选文件。

- `POST_NOTIFICATIONS`：仅在开启课前提醒时按需请求；
- `SCHEDULE_EXACT_ALARM`：可选，未授权时自动降级按系统允许时间投递；
- `ACCESS_NOTIFICATION_POLICY`：可选，仅在开启「上课时自动免打扰」时使用；
- `RECEIVE_BOOT_COMPLETED`：设备重启后在本地重排课前提醒闹钟。

桌面小组件通过非导出 `FileProvider` 向系统桌面提供本地缓存预览图。

---

## v1.5.1 更新与升级说明

- **界面精修**：共享滚动模糊表头、定向高光/阴影玻璃质感、静态柔光背景缓存、卡片文字排版与教室折行优化、扩大课程块顶部点击热区（修复边缘误触新增页）、单层玻璃详情卡、分组表单、自绘周次滑杆、全局关闭水波纹并引入系统触感反馈。
- **应用 ID 与升级**：SleepIn 的应用 ID 是 `com.sleepin.schedule`。已安装同签名正式版（如 `v1.3.0`、`v1.5.0`）时可直接覆盖升级、保留全部课表数据；早期 `com.pureschedule.app` 属于独立安装，旧版课程不会自动迁移，请保留旧版并使用原始 CSV / ICS 在新版导入。
- **范围未变**：Room、解析器、课前提醒、小组件、图标、包名与权限清单均与 `v1.5.0` 保持一致。

---

## 历史版本文档

- [v1.5.0 README 归档](docs/README_v1.5.0.md)
- [v1.4.1 README 归档](docs/README_v1.4.1.md)
- [v1.3.0 初始版 README（Git 历史）](https://github.com/mceiheng/SleepInSchedule/blob/85a77e37248af7ff2bf096329aaa30af41774088/README.md)

## License

[MIT](LICENSE)
