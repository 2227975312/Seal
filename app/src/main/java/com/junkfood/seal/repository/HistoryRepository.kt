package com.junkfood.seal.repository

import com.junkfood.seal.database.VideoInfoDao
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

internal interface HistoryRepository {
    val entries: Flow<List<DownloadedVideoInfo>>

    fun record(info: DownloadedVideoInfo)

    suspend fun delete(infoList: List<DownloadedVideoInfo>, deleteFile: Boolean)

    suspend fun importHistory(items: List<DownloadedVideoInfo>): Int
}

internal class RoomHistoryRepository(
    private val dao: VideoInfoDao,
    private val scope: CoroutineScope,
    private val removeFile: (String) -> Unit,
) : HistoryRepository {
    override val entries = dao.getDownloadHistoryFlow()

    override fun record(info: DownloadedVideoInfo) {
        scope.launch(Dispatchers.IO) { dao.insertInfoDistinctByPath(info) }
    }

    override suspend fun delete(infoList: List<DownloadedVideoInfo>, deleteFile: Boolean) {
        dao.deleteInfoList(infoList)
        if (deleteFile) infoList.forEach { removeFile(it.videoPath) }
    }

    override suspend fun importHistory(items: List<DownloadedVideoInfo>): Int {
        if (items.isEmpty()) return 0
        val existing = dao.getDownloadHistory().toHashSet()
        val additions = items.filterNot { it in existing }.map { it.copy(id = 0) }
        if (additions.isNotEmpty()) dao.insertAll(additions)
        return additions.size
    }
}
