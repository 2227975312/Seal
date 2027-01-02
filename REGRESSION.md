# 回归验收 · 2.2.3

## 2027-01-01 PHZ110 真机调试

Android 17、arm64-v8a。按机主要求跳过资料备份，核对签名、包名和版本后将 Debug 从 2.0.0-alpha.9-debug（200000190）覆盖升级至 2.2.3-debug（202030400）。初次冷启动 780 毫秒。正式版保持 2.0.1。

临时安装独立测试包，执行 HistoryMigrationTest 和 ExampleInstrumentedTest 中的 8 项隔离测试，共 9 项通过（35.728 秒）。覆盖临时库迁移、包名与 SDK、原生程序、本地下载合并、字幕、封面缓存及冲突重试、隔离偏好。跳过操作真实队列的 retryFailedCustomCommand 和 changeLimitAndCancelBackoff，未验证真实站点下载。

测试后移除独立测试包。Debug 再次冷启动 779 毫秒，主界面位于前台，JDWP 可发现进程，当前进程崩溃缓冲区未发现致命异常。未附加断点调试器。

## 2026-12-31 记录、设置、任务卡片和新建面板

**构建及迁移**　2.2.0、2.2.1 分别执行 `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest --offline --max-workers=4`，两轮 Debug 应用和测试包构建成功，65 项 JVM 测试全部通过。检查 Room 6 导出结构，下载记录新增 `downloadedAtMillis`，旧数据默认 0。独立迁移测试按版本 5 的建表语句创建临时库，插入旧记录，使用 Room 6 打开后核对原路径、未知日期及新时间戳读写。旧备份缺少时间字段的解码也已通过 JVM 测试。

**模拟器**　全新 Android 17 x86_64、16 KB 内存页、手势导航。使用回环 HTTP 服务和 FFmpeg 生成的 6 秒竖屏测试视频。每次覆盖安装前备份数据库、MMKV、媒体文件及已安装包，核对包名、签名指纹和递增的版本号。

- 2.2.0（202000400）完成本地视频和音频下载。无痕音频生成文件但未写入历史。记录按日期分组，验证音频和全部筛选、搜索后切换页面再返回、多选与退出、打开视频播放和唤起系统分享面板。未对外发送文件。新建测试模板 `--version`，键盘弹出时提交成功，能查看完成日志。
- 2.2.1（202010400）覆盖后保留历史与模板。通过 Android SEND 冷启动主界面及连续分享，快速下载窗口连续接收两条不同链接，均只显示一份面板和当前链接。打开下载字幕后收起再展开高级选项，封装字幕入口仍在。手动选格式进入后处理页面。大屏深色、1.3 倍字体下检查侧边导航、设置分组、滚动恢复、Cookies、命令模板和关于。执行 `HistoryMigrationTest` 与 `ExampleInstrumentedTest` 共 11 项通过。窄屏发现新建按钮挡住更多操作、详情原因重复。
- 2.2.2（202020400）Debug 两个包构建和 JVM 测试通过。窄屏深色（880 × 1800，420 dpi，1.15 倍字体）下使用本地 404 样本，点击重试、打开更多操作，确认原因只显示一次，滚动后可看到标题和收起的新建按钮。使用限速回环服务，下载进度从 37.8% 变化到 45.5%，同时显示速率和剩余时间。下载、记录、设置三页的角标均为 1，取消后角标消失，任务进入已取消。

- 2.2.3（202030400）修复缺少作者时显示 `null` 的问题。Debug 和测试包构建成功，66 项 JVM 测试通过，无失败、错误或跳过。覆盖安装后再次运行上述 11 项仪器测试，全部通过（12.027 秒）。冷启动进入已取消筛选，确认旧样本只显示标题，不再出现作者占位值。

**限制**　原有队列快照不保存异常对象。应用重启后，旧失败任务可能显示通用原因，重试后可看到当前错误。未在真机验收，未测试真实站点、完整播放列表下载、不同动态色板或实际对外发送。

## 2026-12-31 一级导航与下载筛选

**构建**　2.1.0（201000400）和 2.1.1（201010400）分别执行 `.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest`。两轮 Debug 应用与测试包均构建成功，64 项 JVM 测试通过。新增筛选测试覆盖排队、获取信息、下载、两个阶段的等待重试、失败、取消和完成。未执行仪器测试。

**模拟器**　全新 Android 17 x86_64，16 KB 内存页，手势导航。首次安装 2.1.1-debug。手机浅色模式（1080 × 2400，420 dpi）冷启动进入下载页，空队列无角标。重复点击记录，进入设置和常规，逐级返回下载页后仍选中“失败”。常规和自定义命令任务列表隐藏一级导航。从记录返回下载页，打开新建面板后返回可关闭。大屏深色模式（1400 × 960，200 dpi，字体 1.3 倍）显示侧边导航轨，三个入口可切换，设置返回下载页。

**待验证**　未在真机运行。模拟器仅使用空队列和空记录，未验证非零角标、长列表滚动、搜索和多选恢复、不同动态配色、文件操作、系统分享及实际下载。

## 2026-12-27 正式版构建与安装

2.0.0 首次构建在 Debug 增量打包阶段失败，未安装。隔离旧打包缓存与输出、限制并行任务后，递增至 2.0.1。Release、Debug 构建成功，63 项 JVM 单测通过。Release lint 为 0 个错误、61 个警告和 1 个提示。两种 APK 均通过 `tools/check_apk.py`、签名和 16 KB 对齐检查。

PHZ110 上已卸载独立测试包。核对正式版签名一致后，按机主要求跳过备份，从 200000170 覆盖升级至 200010400，系统回读版本名为 2.0.1。Debug 保持 200000190。此次仅核对正式版安装状态，未实测正式版下载。

## 2026-12-27 ARM64 真机补测

PHZ110，Android 17，arm64-v8a，4 KB 内存页。按机主要求跳过备份，核对签名后仅覆盖安装 Debug，从 200000170 升至 200000190。正式版仍为 200000170。

从 `ExampleInstrumentedTest` 选取 8 项，跳过会操作真实队列的 `retryFailedCustomCommand` 和 `changeLimitAndCancelBackoff`。首轮执行中断，第二轮 7 项通过，`embeddedCoverSurvivesTemporaryFileConflict` 在第二次请求的 `YoutubeDL.execute` 超过 90 秒。启动仪器测试后将 Debug 主界面切至前台，连续两轮 8 项全部通过（7.839 秒、7.881 秒）。覆盖包名和 SDK、原生工具权限与执行、隔离偏好、封面缓存、字幕参数、本地下载合并和封面冲突重试。

未确认非前台运行超时的原因，未更改系统后台策略。真机未执行强停恢复、队列并发或真实站点下载。

## 2026-12-27 下载核心解耦

Windows、Temurin 21、Gradle 9.9.4。以 `35dfa52e` 提升版本至 alpha.8 建立基线，改造后为 alpha.9。两次均运行 `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest`，Debug 应用和测试包构建成功。基线 61 项，改造后 63 项全部通过。新增用例固定 alpha.8 的普通、音频、MKV 任务 ID，检查引擎取消在解析和下载阶段均不触发重试。命令用例同时核对旧模板 JSON 和任务 ID。保留原始 alpha.6 样本，沿用旧快照读写、备份、排序和请求测试。

按[构建说明](BUILDING.md#下载模块维护)执行 `python -B tools/test_download_core.py`，直接编译 15 个生产源文件和 6 个测试类，28 项通过，已包含在上述 63 项中。验证复用本机 Gradle 缓存，未验证全新空缓存。

全新 Android 17 x86_64 模拟器，页大小 16384。仅使用本地 HTTP 和临时数据。在 alpha.8 写入隔离标记，执行 `interruptTransfer`，确认部分文件与运行快照写入后强停。备份应用文件、偏好和数据库，核对调试包名、版本及基线、目标、测试 APK 的签名后，从 200000180 覆盖升级至 200000190。

- `recoverTransfer` 读回原命令任务 ID 与下载阶段，Range 起点等于部分文件长度，最终字节一致。`cancelRunning`、`transientServerFailure`、`batch` 验证取消后重启、旧回调隔离、等待重试时取消、并发上限 2、五条命令的去重和日志归属。
- `realMedia` 验证真实音视频流、音频提取、格式失败后保留视频信息并改用 MKV 重试，历史记录唯一。`repositories`、`corruptBackup` 和 `ExampleInstrumentedTest` 全部 10 项通过。
- `cancelFromShade` 从系统通知栏展开命令并点击取消，核对队列与持久化状态、拒绝重复取消。主页显示下载队列，向分享入口发送本地链接后打开下载前设置，切换播放列表时预设提示随之变化。

未实测完整播放列表下载、隐私模式历史、单视频分片并发、Release 或 ARM64 真机。未重跑 alpha.6 设备升级，后续执行 `verifyUpgrade` 时可传入 `-e expectedVersionCode 200000190`，按实际目标版本替换。

本轮保留现有 Gradle 模块。当前只有应用使用下载核心，脚本已能独立编译验证。若源码清单或编译器依赖频繁失配、平台依赖反复回流，或需要在没有 Android 构建缓存的环境下测试，再评估独立 Kotlin/JVM 模块。

## 2026-12-25 临时封面写入冲突

Windows、JDK 21，离线构建 Debug 和测试 APK 成功。61 项 JVM 测试通过。`ThumbnailConflictTest` 检查同名 JPG 错误只切换临时路径、保留旧文件和私有目录中的续传数据。其他目录、媒体文件、权限错误不会触发该重试，第二次冲突向上报告。

全新 Android 17 x86_64 临时模拟器使用回环 HTTP 服务。`embeddedCoverSurvivesTemporaryFileConflict` 在第一次执行前注入与报告同类的 `[Errno 17] File exists`，第二次用真实 yt-dlp 和 FFmpeg 处理 M4A 中的 FLAC 音轨及 JPG，ffprobe 确认输出含 FLAC 音轨和内嵌封面。完整 `ExampleInstrumentedTest` 10 项及 `realMedia` 通过。

未重现 ARM64 真机文件系统返回该错误的具体原因，未访问原站点或使用真实 Cookie，未测 SD 卡和 Release。

## 2026-12-25 队列生命周期自动化测试

Windows、JDK 21，Gradle Wrapper 离线运行 `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` 成功，59 项 JVM 测试全部通过。新增 8 项。以下命令连续执行 3 轮，每轮 7 项队列测试均通过。

```powershell
.\gradlew.bat --offline :app:testDebugUnitTest --rerun --tests com.junkfood.seal.QueueLifecycleTest
```

- `QueueLifecycleTest` 通过真实队列和可控引擎检查解析与下载失败后的重启阶段、两个线程同时取消、原生取消失败、移除后同任务重新入队、迟到回调、两阶段等待重试时取消，以及快照恢复时保留进度并过滤完成项。
- `RepositoryCompatibilityTest` 从[旧版队列样本](app/src/test/resources/queue-alpha6.json)读取并回写任务，检查 ID、创建时间、分片数和新增字段默认值。样本由全新临时模拟器上的 alpha.6 执行 `seedAlpha6` 生成，取自调试应用的 `cache/queue-alpha6.json`，只含本地测试数据。更新样本时保留旧版来源并核对内容。
- 全新 Android 17 x86_64 临时模拟器，16 KB 内存页。核对 Debug 包名和三个 APK 的签名后，运行 `seedAlpha6`，备份并检查数据库及应用文件，从 200000160 覆盖升级到 200000170。安装完成后等待 5 秒，`verifyUpgrade`、`repositories`、`corruptBackup` 均首次通过。
- 回环 HTTP 测试中 `batch`、`cancelRunning`、`transientServerFailure`、`realMedia` 和 9 项 `ExampleInstrumentedTest` 通过。`realMedia` 先用不存在的格式触发下载阶段错误，替换为 MKV 配置后检查旧任务移除、视频信息保留、文件生成和唯一历史记录。
- `interruptTransfer` 写出检查点后确认 `DownloadService` 运行并强停调试应用。`recoverTransfer` 通过，验证恢复阶段、续传偏移和最终文件内容。

本轮只修改测试和文档，未测其他版本组合、系统通知栏手动取消、Release 或 ARM64 真机。

## 2026-12-25 分支整合与数据兼容

本地 main 合入 `fix/cookies-and-download-history` 和 `feature/smart-remux`，包含远程 main 的构建工作流更新。Windows、JDK 21，离线运行 `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` 成功。最终 51 项 JVM 测试通过，无跳过。覆盖旧任务 ID、默认值、历史字段、损坏快照写入失败、Cookie 筛选与封装选择。Room schema 无变化。

在全新 Android 17 x86_64 临时模拟器（16 KB 内存页）上核对 Debug 包名、版本号和证书，使用本地 HTTP 样本。所有覆盖安装前均备份并检查应用文件、MMKV 和数据库。

- alpha.6（200000160）运行 `seedAlpha6` 后覆盖升级到 alpha.7（200000170）。紧接安装运行 `verifyUpgrade` 时仪器进程退出，未找到应用异常堆栈。保留数据重跑通过，未确定首次退出原因。分片数 16、模板、历史、文件和任务 ID 保留，解析任务恢复为已取消。
- `repositories`、`corruptBackup`、`batch`、`cancelRunning`、`transientServerFailure`、`realMedia` 和 9 项 `ExampleInstrumentedTest` 通过。MKV 输出在报告完成时已有唯一对应历史。观察到 `DownloadService` 后在检查点强停，`recoverTransfer` 验证续传偏移和文件内容通过。
- 主页「已完成」打开下载记录，可见旧记录和新增音视频。进入「管理全部 Cookie」确认搜索和清理入口，未使用真实登录数据。
- 在升级环境中分享测试地址，找不到选定模板时 `getTemplate()` 抛出 `NoSuchElementException`。改为订阅模板并仅在有有效模板时允许执行命令。复测时发现 MP4 缺少音视频编码信息会推荐 MKA。修复后再次覆盖，分享入口选择视频、自定义格式，展开后处理并选择「仅保留音视频」，推荐 MKV。实际生成 MKV，ffprobe 核对源文件和输出均包含 MPEG-4 视频和 AAC 音频，下载记录中出现对应条目。最终版复测 `repositories` 和 9 项仪器测试通过。

未测真实站点登录、SD 卡转存、后处理失败后调整选项重试、Release 和 ARM64 真机。

## 2026-12-25 下载依赖注入

Windows、JDK 21，Gradle Wrapper 离线运行 `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` 成功。38 项 JVM 测试全部通过。新增测试使用替身目录核对音频、视频、私有目录和 Cookie 文件路径，并通过替身引擎验证真实队列重启或移除后的迟到进度、过期取消、通知归属和服务启停。

使用全新 Android 17 x86_64 临时模拟器（16 KB 内存页），安装本轮 Debug 和测试包，使用独立测试标记和本地 HTTP 服务。

- `batch`、`cancelRunning`、`transientServerFailure`、`realMedia` 和 `ExampleInstrumentedTest` 9 项通过。覆盖更新互斥、并发与取消、等待重试时取消、服务恢复后重试、视频和音频流及历史记录。
- `interruptTransfer` 写出检查点后确认 `DownloadService` 在运行，强停调试应用。`recoverTransfer` 通过，任务标识、恢复状态、Range 偏移与最终文件内容均符合预期。
- 用回环测试地址通过系统分享 Intent 冷启动 `QuickDownloadActivity`，确认「下载前设置」显示下载类型和格式选项。未从该面板提交下载。

本轮未测 SD 卡转存、跨版本升级、Release 或 ARM64 真机。

## 2026-12-25 下载职责拆分

Windows、JDK 21，Gradle Wrapper 离线运行 `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` 成功。36 项 JVM 测试通过，其中新增的 4 项 `DownloadRequestTest` 检查自定义排序与预设回退、显式格式与音频转换优先级、播放列表和单项 JSON 模式、多链接命令参数。

在全新 Android 17 x86_64 临时模拟器（16 KB 内存页）安装当前 Debug 和测试包，写入独立测试标记，下载样本由本地 HTTP 服务提供。

- `batch` 通过（9.208 秒）。并发上限为 2，核对 5 条命令的去重、取消重启和输出内容。
- `realMedia` 通过（14.340 秒）。核对历史记录，ffprobe 确认视频包含音视频流，仅音频文件没有视频流。
- `ExampleInstrumentedTest` 9 项通过（7.657 秒），包括媒体信息解析和字幕参数检查。

本轮未实测 SD 卡转存、跨版本升级、Release 或 ARM64 真机。

## 2026-12-20 下载状态迁移

Windows、JDK 21、离线 Gradle Wrapper 构建 Debug 和测试 APK 成功。32 项 JVM 测试通过，新增快照只读性、历史快照隔离、进度订阅和重新订阅检查。下载模块已无 Compose 导入。

在全新 Android 17 x86_64 临时模拟器（16 KB 内存页）使用当前 Debug 和独立测试标记，流量仅访问本机回环地址。

- `corruptBackup`、`batch`、`cancelRunning`、`transientServerFailure`、`realMedia` 通过。`interruptTransfer` 在快照就绪后强停，`recoverTransfer` 恢复状态、续传偏移和文件内容检查通过。`ExampleInstrumentedTest` 9 项通过。
- 首次打开新建命令面板时，已选 ID 找不到模板，`getTemplate()` 抛出 `NoSuchElementException`。命令列表改为订阅模板列表，匹配前禁用开始按钮。备份测试数据并核对包名、签名和版本号后，同版本覆盖安装复测。保留原数据，打开面板后可选择已有模板并提交。
- 用本地未监听端口触发可预期的连接失败。列表和日志详情显示同一链接，日志页重启任务后切到后台再返回可见失败结果。主页选中「已取消」时，重启后任务退出筛选结果，失败后重新出现。通过操作面板删除后主页清空。
- 首次 `cancelFromShade` 因手动提交的失败任务仍在队列，等待空快照超时。删除该测试任务后重跑，系统通知栏取消、状态流发出已取消、快照写入和清空均通过（22.198 秒）。

本轮未测跨版本升级、长时间后台传输、Release 或 ARM64 真机。

## 2026-12-20 下载队列组件拆分

Windows、JDK 21、Gradle Wrapper 离线运行 `:app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest` 通过。JVM 共 30 项通过，其中 `QueueComponentsTest` 新增 6 项，覆盖调度与更新互斥、分阶段重试和网络复查、快照恢复与合并写入、进度通知节流和运行标识。

使用全新 Android 17 x86_64 临时模拟器（16 KB 内存页），仅安装当前 Debug 及测试包，写入独立测试所需标记。下载使用回环 HTTP 服务。

- `batch`、`cancelRunning` 通过。更新期间等待，释放后并发上限为 2，5 份命令输出与样本一致。重复和过期取消无效，移除后任务未恢复。
- `transientServerFailure`、`realMedia` 通过。HTTP 503 等待中可取消，服务恢复后自动重试成功。视频和仅音频文件及历史检查通过。
- `cancelFromShade` 通过。在系统通知栏点击命令下载的「取消」，进度通知消失，任务协程结束，界面读取的任务状态和快照均为已取消。未单独检查应用内页面渲染。
- `corruptBackup` 通过。运行 `interruptTransfer` 等待快照落盘后强停，仪器进程按预期中断。`recoverTransfer` 通过，恢复为已取消，从原偏移续传，最终文件逐字节一致。
- `ExampleInstrumentedTest` 9 项通过。本轮未复测跨版本升级、长时间后台传输、Release 或 ARM64 真机。

## 2026-12-20 下载调度迁移

在 Windows 上用 JDK 21、Gradle Wrapper 和离线依赖构建 Debug 及测试 APK。24 个 JVM 测试通过，包含命令身份和日志序列化、并发读、更新失败及取消后恢复。模拟器使用 Android 17（API 37）、x86_64、16 KB 内存页和本地回环服务。

### 迁移基线

- 主界面、分享和播放列表确认后已使用新版队列。旧下载页没有导航入口。抽屉中的命令列表仍直接执行命令，以链接和模板名标识任务，详情按对象哈希查找。旧路径累积进度行，成功时替换为标准输出和错误输出，失败时追加原始错误。两种命令路径均不写普通媒体历史。
- 新版队列用链接、任务类型和偏好哈希生成 ID，原先只保留最近一行进度。迁移后由队列管理命令日志，日志不随备份恢复。普通音视频沿用引擎的历史写入路径。
- 迁移前与迁移后分别使用全新实例，使用当前版本的测试标记直接运行独立阶段，不把这些阶段算作升级测试。两次 `batch` 和 `interruptTransfer` → 强停 → `recoverTransfer` 均通过，恢复时检查 Range 偏移及最终文件内容。

静态对照确认播放列表仍在解析时传条目索引，下载阶段沿用解析出的单条媒体地址。未改动 `DownloadEngine`、`MediaRequest`、`YtdlpOptions` 或 `DownloadHistory`。封面、字幕、输出路径和按文件路径写入历史的逻辑沿用原实现。未验证播放列表子目录或专辑元数据的实际输出。

### 迁移后设备结果

| 测试 | 实测结果 |
| --- | --- |
| `batch` | 模拟更新占用引擎期间 5 条任务均等待，释放后上限为 2。重复提交、末项取消重启、5 份 512 KiB 输出逐字节比对和各自日志文件名检查通过。活动期观察到前台服务，结束时出现解绑记录。 |
| `corruptBackup`、`cancelRunning` | 损坏队列原文保留。运行中按执行标识取消，重复取消和重启后使用旧标识均返回失败。新一轮收到续传请求，移除后没有恢复任务。 |
| `transientServerFailure`、`realMedia` | HTTP 503 等待时取消通过。另一次服务恢复后自动重试成功。视频和仅音频都由新版队列下载，核对历史及 ffprobe 流类型通过。 |
| `ExampleInstrumentedTest` | 9 项通过，包括失败命令重启、调整上限、字幕选项、原生工具和本地媒体处理。 |

首次在界面测试之后运行 `backgroundTransfer`，文件比对和解绑已完成，但之前的失败命令仍在队列，等待空队列超时。在全新临时实例单独复测通过，用时 144.977 秒。按 Home 后临时文件从 3,072 字节增长到 302,526 字节，采样时服务在前台。完成时 524,288 字节全部匹配，队列快照清空，服务解绑且不再出现在活动服务中。此阶段应在手动提交失败任务前运行。

### 升级和界面

核对 alpha.6（200000160）、当前 Debug（200000170）的包名均为 `com.junkfood.seal.debug`，两个 APK 及测试 APK 的签名证书 SHA-256 一致。首次 `seedAlpha6` 使用新增日志字段后的构造函数，旧 APK 报 `NoSuchMethodError`，未执行覆盖。改用旧 APK 的三参数 `Task.State` 构造函数后，在全新临时实例重新运行 `seedAlpha6`，备份应用文件和数据库，执行 `install -r`。两阶段均通过，`verifyUpgrade` 确认分片数 16、模板、历史、文件和任务 ID 保留，原解析任务恢复为可重新解析的已取消状态。

升级后从抽屉进入自定义命令列表，向本地未监听端口提交测试链接，打开对应日志，点击复制报告、重新开始、取消，再次重启后看到同一链接的错误输出并点击复制日志。未读取系统剪贴板核对文本。通过 ACTION_SEND 启动分享入口，确认显示下载配置。

### 本轮未覆盖

未实测在线 yt-dlp 更新、真实站点播放列表、封面和字幕文件、系统通知栏点击或 ARM64 真机。更新互斥通过 JVM 测试和模拟器占用引擎的测试验证，过期取消通过队列接口验证。分享入口只验证到配置页。本轮未重新构建 Release。

## 2026-12-18 回归记录

2026-12-18，版本号 200000170。Android 17（API 37）只读模拟器，x86_64，16 KB 内存页。测试包为 `com.junkfood.seal.debug`。使用临时数据和本机回环 HTTP 服务，测试结束后已关闭实例。

**结论**　模拟器覆盖的场景通过。Release 完成构建和静态检查，尚未在 ARM64 真机安装。升级验证只覆盖同签名 Debug 从 alpha.6 到 alpha.7。

## 已验证

| 场景 | 观测结果 |
| --- | --- |
| 覆盖升级 | 旧版自身写入分片数 16、命令模板、历史记录、文件及正在解析的任务。覆盖安装后保留数据，任务恢复为可重新解析的已取消状态。 |
| 备份损坏 | 无效队列数据返回空队列，后续写入新队列后仍保留损坏原文。未验证从损坏数据中找回任务。 |
| 批量执行 | 5 条不同自定义命令，上限 2。重复提交首项后仍为 5 条，取消并重启末项。采样未超过上限，5 份 512 KiB 输出逐字节一致。 |
| 后台传输 | 在仪器测试进程中，桌面获得焦点后观察到前台服务和持续增长的临时文件，约 130 秒完成，字节一致。通知权限未授予。 |
| 强停与续传 | 正在下载且写入队列检查点后强停。重启恢复为已取消，显式重新开始。支持 HTTP Range 的复测中，局部文件 3,072 字节，服务器收到偏移量 3,072，最终 524,288 字节全部匹配。 |
| 运行中取消 | 真实下载进程退出，移除后任务未重新出现，未生成完整文件。测试目录仍有 3,072 字节的 .part 文件。 |
| 临时故障 | 本地 HTTP 503 触发等待，取消后超过首次重试时间仍保持取消。另一轮服务器恢复后由队列自动重试并完成。 |
| 媒体与历史 | FFmpeg 生成带声音的两秒样片。新版队列下载视频，旧版提取音频，ffprobe 确认视频包含两种流、提取结果仅含音频，历史记录与路径匹配。 |
| 启动和分享 | 主窗口冷启动，显式 ACTION_SEND 打开快速下载窗口，返回主窗口后未观察到残留前台服务。 |
| 常规回归 | 21 项 JVM 测试和 ExampleInstrumentedTest 的 9 项设备测试通过。跨进程场景单独运行，不计入这 9 项。 |
| 构建与检查 | Debug、测试 APK、Release、git diff --check 通过。Release Lint 为 0 错误、56 警告、1 提示。 |

首轮写入旧数据时，测试代码引用了新版 FetchingInfo 构造函数。改用旧 APK 实际提供的构造函数后，写入和覆盖升级均成功。强停阶段的仪器进程中断是预期现象，恢复结果由另一个进程验证。

## 安装包核对

两包均通过 tools/check_apk.py、apksigner verify 和 zipalign -c -P 16 4。每个架构检查到 10 个原生条目。签名证书与旧 Debug 一致，SHA-256 为 `9ec171401038abf5194c725be3988b67afa36206890473a7feb420f0a6093be2`。

| 构建 | ABI | 字节 | APK SHA-256 |
| --- | --- | ---: | --- |
| Release | arm64-v8a | 67,705,402 | `C5DA9CC2344088E4736114B0B10904BDA82B37CB96310576F33F775C7C479DA6` |
| Debug | arm64-v8a、x86_64 | 209,240,903 | `F397AC047E4CEFE8C83A1F3292DCCE117E64BEFBF7A7DFB485BF09BC31FA8CA2` |

## 复现跨版本和跨进程测试

仅在全新的临时模拟器上运行。测试会写入应用目录、数据库和偏好并强停应用。该套件使用回环端口 38493，每个阶段独立启动。以下命令中的设备号应指向本次临时实例。

1. 按 [BUILDING.md](BUILDING.md) 构建调试包和测试包。在临时实例上安装同签名 alpha.6 Debug（200000160）和当前测试 APK。
2. 在 PowerShell 定义以下命令，运行 `Invoke-SealPhase seedAlpha6`。确认结果为 `OK (1 test)` 后，使用 `adb -s emulator-5582 install -r app/build/outputs/apk/debug/app-debug.apk` 覆盖安装，保留应用数据。

```powershell
function Invoke-SealPhase([string]$Phase) {
    adb -s emulator-5582 shell am instrument -w -e acceptance isolated -e class "com.junkfood.seal.AcceptanceTest#$Phase" com.junkfood.seal.debug.test/androidx.test.runner.AndroidJUnitRunner
}
```

3. 依次执行 verifyUpgrade、repositories、corruptBackup、batch、backgroundTransfer。后台阶段按 Home，观察服务和临时文件。等待每个阶段通过后再继续。
4. 运行 interruptTransfer，在另一个终端确认 `adb -s emulator-5582 shell run-as com.junkfood.seal.debug test -s files/ready-to-resume` 成功后，在 90 秒内执行 `adb -s emulator-5582 shell am force-stop com.junkfood.seal.debug`。再执行 recoverTransfer。
5. 运行 cancelRunning 和 transientServerFailure。仅在临时实例上为调试应用允许文件管理权限后运行 realMedia。每次完整复测使用新的临时实例，避免已有下载文件影响结果。

6. 在手动提交界面任务前验证通知，确保开始时队列为空。在临时实例授予调试应用通知权限，确认应用通知开关已开启。运行 `Invoke-SealPhase cancelFromShade`，在 90 秒内展开标题含 `shade.mp4` 的命令通知并点击「取消」。确认通知消失且仪器测试通过。

## 尚未覆盖

ARM64 Release 真机升级及日常使用、小时级锁屏或省电模式、真实 Wi-Fi 与蜂窝网络切换、外部账号登录、在线 yt-dlp 更新、真实站点播放列表、SD 卡和低存储空间。测试流量来自本地服务，不能推断外部站点的可用性。
