# 第五轮回归验收 · 2.0.0-alpha.7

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

3. 依次执行 verifyUpgrade、corruptBackup、batch、backgroundTransfer。后台阶段按 Home，观察服务和临时文件。等待每个阶段通过后再继续。
4. 运行 interruptTransfer，在另一个终端确认 `adb -s emulator-5582 shell run-as com.junkfood.seal.debug test -s files/ready-to-resume` 成功后，在 90 秒内执行 `adb -s emulator-5582 shell am force-stop com.junkfood.seal.debug`。再执行 recoverTransfer。
5. 运行 cancelRunning 和 transientServerFailure。仅在临时实例上为调试应用允许文件管理权限后运行 realMedia。每次完整复测使用新的临时实例，避免已有下载文件影响结果。

## 尚未覆盖

ARM64 Release 真机升级及日常使用、小时级锁屏或省电模式、真实 Wi-Fi 与蜂窝网络切换、外部账号登录、在线 yt-dlp 更新、真实站点播放列表、SD 卡和低存储空间。测试流量来自本地服务，不能推断外部站点的可用性。
