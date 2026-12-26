package com.junkfood.seal

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.junkfood.seal.download.AndroidQueueNotifications
import com.junkfood.seal.download.DownloadEngine
import com.junkfood.seal.download.DownloadRetry
import com.junkfood.seal.download.DownloaderV2
import com.junkfood.seal.download.DownloaderV2Impl
import com.junkfood.seal.download.QueueNotifications
import com.junkfood.seal.download.QueueSnapshots
import com.junkfood.seal.download.YtdlpEngine
import com.junkfood.seal.download.media.onFinishDownloading
import com.junkfood.seal.download.media.probeOutput
import com.junkfood.seal.download.request.DownloadFiles
import com.junkfood.seal.repository.HistoryRepository
import com.junkfood.seal.repository.JsonQueueRepository
import com.junkfood.seal.repository.MmkvPreferenceRepository
import com.junkfood.seal.repository.PreferenceRepository
import com.junkfood.seal.repository.QueueRepository
import com.junkfood.seal.ui.page.downloadv2.configure.DownloadDialogViewModel
import com.junkfood.seal.util.DatabaseUtil
import com.junkfood.seal.util.FileUtil.getArchiveFile
import com.junkfood.seal.util.FileUtil.getConfigFile
import com.junkfood.seal.util.FileUtil.getCookiesFile
import com.junkfood.seal.util.FileUtil.getExternalTempDir
import com.junkfood.seal.util.FileUtil.getInternalTempDir
import com.junkfood.seal.util.FileUtil.getSdcardTempDir
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.QUEUE_LIMIT
import com.junkfood.seal.util.QUEUE_RETRY
import com.junkfood.seal.util.engineGate
import com.junkfood.seal.util.makeToast
import com.tencent.mmkv.MMKV
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

private class AndroidDownloadFiles(private val context: Context) : DownloadFiles {
    override val cache get() = context.cacheDir
    override val cookies get() = context.getCookiesFile()
    override val archive get() = context.getArchiveFile()
    override val temp get() = getExternalTempDir()
    override val privateTemp get() = context.getInternalTempDir()

    override fun config(id: String) = context.getConfigFile(id)

    override fun sdcardTemp(id: String) = context.getSdcardTempDir(id)

    override fun directory(audio: Boolean, privateDirectory: Boolean) =
        when {
            privateDirectory -> App.privateDownloadDir
            audio -> App.audioDownloadDir
            else -> App.videoDownloadDir
        }
}

internal val downloadModule = module {
    single<PreferenceRepository> { MmkvPreferenceRepository(MMKV.defaultMMKV()) }
    single<QueueRepository> { JsonQueueRepository(get<PreferenceRepository>()) }
    single<HistoryRepository> { DatabaseUtil.history }
    single<DownloadFiles> { AndroidDownloadFiles(androidContext()) }
    single<DownloadEngine> {
        val context = androidContext()
        val files = get<DownloadFiles>()
        val history = get<HistoryRepository>()
        YtdlpEngine(
            files = files,
            gate = engineGate,
            awaitInitialization = App.Companion::awaitInitialization,
            cancel = App.Companion::cancelProcess,
            message = context::getString,
            probeOutput = context::probeOutput,
            finish = { preferences, info, directory, output ->
                context.onFinishDownloading(
                    files, history::record, preferences, info, directory, output
                )
            },
        )
    }
    single<DownloaderV2> {
        val owner = Any()
        val preferences = get<PreferenceRepository>()
        val queue = get<QueueRepository>()
        DownloaderV2Impl(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
            gate = engineGate,
            engine = get(),
            notifications = QueueNotifications(AndroidQueueNotifications(androidContext())::send),
            retry =
                DownloadRetry(
                    { preferences.getBoolean(QUEUE_RETRY) },
                    { PreferenceUtil.isNetworkAvailableForDownload() },
                ),
            snapshots =
                QueueSnapshots(queue::read) { snapshot ->
                    queue.write(snapshot).onFailure { Log.e("QueueSnapshots", "Checkpoint write failed") }
                },
            limit = { preferences.getInt(QUEUE_LIMIT) },
            setServiceActive = { active ->
                if (active) App.startService(owner) else App.stopService(owner)
            },
            nowMillis = SystemClock::elapsedRealtime,
        )
    }
    viewModel { DownloadDialogViewModel(get(), get(), androidContext()::makeToast) }
}
