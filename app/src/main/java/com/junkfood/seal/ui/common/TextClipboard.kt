package com.junkfood.seal.ui.common

import android.content.ClipData
import android.content.ClipboardManager

internal fun ClipboardManager.copyPlainText(text: String) {
    setPrimaryClip(ClipData.newPlainText(null, text))
}

internal fun ClipboardManager.readPlainText(): String? {
    val clip = primaryClip ?: return null
    return if (clip.itemCount > 0) clip.getItemAt(0).text?.toString() else null
}
