package com.junkfood.seal.repository

import com.junkfood.seal.database.VideoInfoDao
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import kotlinx.coroutines.flow.Flow

internal interface HistoryRepository {
    val entries: Flow<List<DownloadedVideoInfo>>

    suspend fun record(entries: List<DownloadedVideoInfo>)

    suspend fun delete(infoList: List<DownloadedVideoInfo>, deleteFile: Boolean)

    suspend fun importHistory(items: List<DownloadedVideoInfo>): Int
}

internal class RoomHistoryRepository(
    private val dao: VideoInfoDao,
    private val removeFile: (String) -> Unit,
) : HistoryRepository {
    override val entries = dao.getDownloadHistoryFlow()

    override suspend fun record(entries: List<DownloadedVideoInfo>) {
        dao.insertHistory(entries)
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
