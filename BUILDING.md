# Seal 自用版构建

目标为 Android 17（API 37）及以上。Debug 支持 arm64-v8a 和 x86_64，Release 仅支持 arm64-v8a。两个包可以共存。

## 本机构建

使用 Temurin 21 运行 Gradle，Android Studio 可继续使用自带的 JBR。设置 JAVA_HOME 和 ANDROID_HOME，或在 local.properties 设置 sdk.dir。需要 Android SDK 37.2、Build Tools 37.0.0、Platform Tools、NDK 28.2.13676358，以及 PATH 中的 Python 3.12+、CMake 和 Ninja。Windows 使用 python，Linux 使用 python3。

本地 keystore.properties 由项目根目录的忽略规则保护，包含 storeFile、storePassword、keyAlias、keyPassword。storeFile 使用绝对路径。该文件明文保存密码，仅限本机账户读取，不要加入版本控制或分享。配置存在时，两个构建类型均使用此证书。配置缺失时只使用 Debug，Release 未签名，不能作为更新包。

在项目根目录运行以下 PowerShell 命令。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest
.\gradlew.bat :app:assembleRelease :app:lintRelease
python -B tools/check_apk.py debug app/build/outputs/apk/debug/app-debug.apk
python -B tools/check_apk.py release app/build/outputs/apk/release/app-release.apk
& "$env:ANDROID_HOME/build-tools/37.0.0/apksigner.bat" verify --print-certs app/build/outputs/apk/release/app-release.apk
& "$env:ANDROID_HOME/build-tools/37.0.0/zipalign.exe" -c -P 16 4 app/build/outputs/apk/release/app-release.apk
```

测试专用设备上可用 `:app:connectedDebugAndroidTest` 执行仪器测试。测试会生成临时媒体，启动本机回环 HTTP 服务，验证下载、合并和音视频流，结束时清理样例文件。不要在存有重要数据的设备上运行会自动移除测试包的任务。

## 下载模块维护

完成一次 Debug 构建后，在仓库根目录运行 `python -B tools/test_download_core.py`。脚本从 Gradle 缓存读取编译器、序列化插件和 JVM 依赖，直接编译当前源码，在临时目录运行 JUnit 4。它不调用 Android Gradle 插件，也不加载应用构建产物、Android SDK、Room 或 yt-dlp。新增核心文件或测试类时更新脚本的 `CORE` 和 `TESTS`，升级 Kotlin 时核对编译器的传递依赖版本。应用侧映射、请求和持久化仍需运行完整单测。

核心接口见 `download/DownloadEngine.kt`。应用层 `YtdlpEngine.kt` 负责原生调用，把原生取消转为 `EngineCanceled`，协程取消仍向上传播。`QueueNotifications.kt` 只发出通知事件，`AndroidQueueNotifications.kt` 将失败类型映射到资源并调用系统通知。`TaskFactory` 将 Room 命令模板映射成 `CommandSpec`，保留快照中原有的 `id`、`name`、`template` 字段。

主界面、分享入口和命令列表统一使用 Koin 注册的 `DownloaderV2` 单例。应用层在 `DownloadModule.kt` 装配依赖。配置页预览和队列执行共用 `DownloadEngine` 单例，生产实现为 `YtdlpEngine`。取消使用对应的任务标识和协程。队列、引擎和 yt-dlp 更新必须共用同一个 `engineGate`。

修改存储位置时，通过 `DownloadFiles` 在构建请求时读取最新目录。服务绑定使用队列独有的所有者标识，启动和停止时必须使用同一对象。排查队列行为时，可参考 `DownloaderInjectionTest` 直接构造队列，替换引擎、通知、快照、重试、并发上限、服务回调和时钟。`download/` 下的四个组件可通过 `QueueComponentsTest` 分别验证。

| 组件 | 维护要点 |
| --- | --- |
| `QueueScheduler.kt` | 在队列锁内分配名额，先登记运行标识再启动任务，任务结束时释放引擎。 |
| `DownloadRetry.kt` | 每阶段独立计数，按 `DownloadFailure.kt` 判断错误，等待后复查开关和网络。 |
| `QueueSnapshots.kt` | 先恢复再合并写入请求，进度快照间隔 4 秒。复用已发布的只读快照，锁外读写偏好。 |
| `QueueNotifications.kt` | 每轮独立限制进度通知频率，绑定本轮取消操作，由 Android 适配器调用 `NotificationUtil`。 |

`DownloaderV2.taskStates` 通过 `StateFlow<Map<Task, Task.State>>` 提供队列状态。队列在锁内完成恢复、调度、进度或重试状态变更后调用 `QueueState.publish()`，一次发布完整的只读映射。新增状态写入路径时，同步检查发布时机。界面通过 `collectAsStateWithLifecycle()` 订阅，操作任务仍调用下载器。测试需要等待状态时，使用带超时的 `first { ... }`，不要缓存旧映射等待它变化。

自定义命令用 `TaskFactory.createCommand` 构建，不自动重试。

命令详情按 `Task.id` 定位，导航时对 ID 做 URI 编码。每轮执行用独立的 `runId` 标识原生进程和取消通知。运行标识和完整命令日志仅保留在内存中。更新 yt-dlp 时，`util/EngineGate.kt` 等待队列和配置页释放引擎，更新结束后恢复调度。新增引擎调用时注意避免在更新内部再次申请读权限。

引擎负责执行请求、解析返回值和清理临时命令配置。格式选择只根据偏好计算排序字段，由请求构建代码写入 yt-dlp 参数。下载完成后，媒体处理代码负责扫描、转存和记录历史。通用文件和文本操作保留在 `util/FileUtil.kt` 和 `util/TextUtil.kt`。

| 需要修改的行为 | 位置（相对 `app/src/main/java/com/junkfood/seal/`） |
| --- | --- |
| 偏好快照、平台读取、键名和默认值 | `util/DownloadPreferences.kt`、`util/DownloadPreferenceReader.kt`、`util/PreferenceUtil.kt` |
| 排序常量和纯文本辅助函数 | `util/DownloadValues.kt` |
| 音视频排序、封装推荐 | `download/format/FormatSelector.kt`、`download/format/ContainerPlan.kt` |
| 信息解析请求、自定义命令、字幕和音视频参数 | `download/request/YtdlpOptions.kt` |
| 下载目录、归档检查、播放列表条目与输出模板 | `download/request/MediaRequest.kt` |
| WebView 和导入 Cookie 的合并及写入 | `util/DownloadCookies.kt` |
| 视频、播放列表和格式数据 | `download/media/VideoInfo.kt` |
| 文件扫描、SD 卡转存、输出流检查和历史记录 | `download/media/MediaFiles.kt`、`download/media/OutputProbe.kt`、`download/media/DownloadHistory.kt` |

三个 Repository 由 `DownloadModule.kt` 注册。历史页和下载引擎共用 `repository/HistoryRepository.kt`。同一任务的输出按路径去重并在 Room 事务提交后报告完成。导入旧备份沿用原有的记录比较和 ID 重分配规则。

`repository/PreferenceRepository.kt` 读写默认 MMKV，设置页保留原来的扩展函数。`repository/QueueRepository.kt` 负责 `task_list` 的结构化 JSON，损坏时先保留到 `task_list_unreadable`。保留失败时暂停覆盖原文，下次写入再试。`QueueSnapshots` 负责恢复状态和写入时机。

新增偏好时保留旧序列化名称，为新字段提供默认值。检查 `download/Task.kt` 的 `taskHash()`，避免改变旧配置生成的任务 ID。修改后运行 `RepositoryCompatibilityTest`、`DownloadEngineTest`、`DownloadRequestTest`、`ContainerPlanTest` 和模拟器回归。

## 16 KB 内存页

FFmpeg 0.18.1 的 libffmpeg.zip.so 内含五个 4 KB 对齐的 WebP 库，详见 [上游问题 365](https://github.com/yausername/youtubedl-android/issues/365)。prepareFfmpeg 在首次或 clean 后从 [WebP 官方发布目录](https://storage.googleapis.com/downloads.webmproject.org/releases/webp/libwebp-1.6.0.tar.gz) 下载 1.6.0 源码，核对固定 SHA-256，用 NDK 构建两种 ABI 的共享库，替换本地 AAR 副本中的五个文件并附带 COPYING 和 PATENTS。不会修改 Gradle 下载缓存中的原件。

该步骤需要网络。断网构建前可预先将已校验的源码包放到 app/build/webp/libwebp.tar.gz，保留 Gradle 依赖缓存并避免 clean。上游修复后，可恢复直接依赖 FFmpeg，移除 prepareFfmpeg 和重建脚本，重新运行两种 APK 检查及 16 KB 设备测试。

## 更新与回退

从 2.0.0 起，Release 使用 `Version.Stable`，版本名固定为 `A.B.C`。按本次改动中影响最大的一项选择递增位，提升高位时将低位置零。每次构建前检查版本名变化且版本码递增。Debug 共用基础版本，由 Gradle 追加 `-debug`。

| 改动范围 | 递增位 | 从 2.0.0 起的示例 |
| --- | --- | --- |
| 重大不兼容变更，例如旧数据无法直接沿用 | A 主版本 | 3.0.0 |
| 保持兼容的新功能或较大改进 | B 次版本 | 2.1.0 |
| 缺陷修复、小幅优化和维护性调整 | C 修订版本 | 2.0.1 |

版本号由 buildSrc/src/main/kotlin/Version.kt 生成。安装前对比已装应用的包名、证书和版本号，备份设置、自定义命令、历史记录和文件。若签名冲突，保留原安装，避免卸载导致数据丢失。自用版不检测上游 Seal APK 更新，yt-dlp 更新入口保留。只有使用局域网代理或媒体服务器时才需要在网络设置中授权局域网访问。
