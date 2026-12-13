package com.junkfood.seal.ui.common

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

internal class RuntimePermission(val isGranted: Boolean, val request: () -> Unit)

@Composable
internal fun rememberRuntimePermission(
    permission: String,
    onResult: (Boolean) -> Unit = {},
): RuntimePermission {
    val context = LocalContext.current
    fun granted() = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
    var allowed by remember(context, permission) { mutableStateOf(granted()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        onResult(it)
    }
    LifecycleResumeEffect(context, permission) {
        // The user can change access in Settings while Seal is paused.
        allowed = granted()
        onPauseOrDispose {}
    }
    return RuntimePermission(allowed) { launcher.launch(permission) }
}
