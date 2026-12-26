package com.junkfood.seal.download.request

import java.io.File

internal interface DownloadFiles {
    val cache: File
    val cookies: File
    val archive: File
    val temp: File
    val privateTemp: File

    fun config(id: String): File

    fun sdcardTemp(id: String): File

    fun directory(audio: Boolean, privateDirectory: Boolean): String
}
