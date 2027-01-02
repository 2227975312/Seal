package com.junkfood.seal.ui.page.settings

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Cookie
import androidx.compose.material.icons.rounded.EnergySavingsLeaf
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SettingsApplications
import androidx.compose.material.icons.rounded.SignalCellular4Bar
import androidx.compose.material.icons.rounded.SignalWifi4Bar
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.ViewComfy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.junkfood.seal.App
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.Route
import com.junkfood.seal.ui.component.PreferencesHintCard
import com.junkfood.seal.ui.component.SettingItem
import com.junkfood.seal.util.EXTRACT_AUDIO
import com.junkfood.seal.util.PreferenceUtil.getBoolean

@SuppressLint("BatteryLife")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPage(onNavigateTo: (String) -> Unit) {
    val context = LocalContext.current
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    var showBatteryHint by remember {
        mutableStateOf(
            !pm.isIgnoringBatteryOptimizations(context.packageName)
        )
    }
    val intent =
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = "package:${context.packageName}".toUri()
        }
    val isActivityAvailable: Boolean =
        context.packageManager
            .queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_SYSTEM_ONLY.toLong()),
            )
            .isNotEmpty()

    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            showBatteryHint = !pm.isIgnoringBatteryOptimizations(context.packageName)
        }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()


    val typography = MaterialTheme.typography

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            val overrideTypography =
                remember(typography) { typography.copy(headlineMedium = typography.displaySmall) }

            MaterialTheme(typography = overrideTypography) {
                LargeTopAppBar(
                    title = { Text(text = stringResource(id = R.string.settings)) },
                    scrollBehavior = scrollBehavior,
                    expandedHeight = TopAppBarDefaults.LargeAppBarExpandedHeight + 24.dp,
                )
            }
        },
    ) {
        LazyColumn(modifier = Modifier, contentPadding = it) {
            item {
                AnimatedVisibility(
                    visible = showBatteryHint && isActivityAvailable,
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    PreferencesHintCard(
                        title = stringResource(R.string.battery_configuration),
                        icon = Icons.Rounded.EnergySavingsLeaf,
                        description = stringResource(R.string.battery_configuration_desc),
                    ) {
                        launcher.launch(intent)
                        showBatteryHint =
                            !pm.isIgnoringBatteryOptimizations(context.packageName)
                    }
                }
            }
            item {
                SettingsGroup(stringResource(R.string.download)) {
                    SettingItem(
                        title = stringResource(id = R.string.general_settings),
                        description = stringResource(id = R.string.general_settings_desc),
                        icon = Icons.Rounded.SettingsApplications,
                    ) {
                        onNavigateTo(Route.GENERAL_DOWNLOAD_PREFERENCES)
                    }
                    SettingItem(
                        title = stringResource(id = R.string.download_directory),
                        description = stringResource(id = R.string.download_directory_desc),
                        icon = Icons.Rounded.Folder,
                    ) {
                        onNavigateTo(Route.DOWNLOAD_DIRECTORY)
                    }
                    SettingItem(
                        title = stringResource(id = R.string.format),
                        description = stringResource(id = R.string.format_settings_desc),
                        icon =
                            if (EXTRACT_AUDIO.getBoolean()) Icons.Rounded.AudioFile
                            else Icons.Rounded.VideoFile,
                    ) {
                        onNavigateTo(Route.DOWNLOAD_FORMAT)
                    }
                    SettingItem(
                        title = stringResource(id = R.string.network),
                        description = stringResource(id = R.string.network_settings_desc),
                        icon =
                            if (App.connectivityManager.isActiveNetworkMetered)
                                Icons.Rounded.SignalCellular4Bar
                            else Icons.Rounded.SignalWifi4Bar,
                    ) {
                        onNavigateTo(Route.NETWORK_PREFERENCES)
                    }
                    SettingItem(
                        title = stringResource(R.string.cookies),
                        description = stringResource(R.string.manage_cookie_profiles),
                        icon = Icons.Rounded.Cookie,
                    ) {
                        onNavigateTo(Route.COOKIE_PROFILE)
                    }
                    SettingItem(
                        title = stringResource(id = R.string.custom_command),
                        description = stringResource(id = R.string.custom_command_desc),
                        icon = Icons.Rounded.Terminal,
                    ) {
                        onNavigateTo(Route.TEMPLATE)
                    }
                }
            }
            item {
                SettingsGroup(stringResource(R.string.personalization)) {
                    SettingItem(
                        title = stringResource(id = R.string.look_and_feel),
                        description = stringResource(id = R.string.display_settings),
                        icon = Icons.Rounded.Palette,
                    ) {
                        onNavigateTo(Route.APPEARANCE)
                    }
                    SettingItem(
                        title = stringResource(id = R.string.interface_and_interaction),
                        description = stringResource(id = R.string.settings_before_download),
                        icon = Icons.Rounded.ViewComfy,
                    ) {
                        onNavigateTo(Route.INTERACTION)
                    }
                }
            }
            item {
                SettingsGroup(stringResource(R.string.advanced_settings)) {
                    SettingItem(
                        title = stringResource(R.string.trouble_shooting),
                        description = stringResource(R.string.trouble_shooting_desc),
                        icon = Icons.Rounded.BugReport,
                    ) {
                        onNavigateTo(Route.TROUBLESHOOTING)
                    }
                    SettingItem(
                        title = stringResource(id = R.string.about),
                        description = stringResource(id = R.string.about_page),
                        icon = Icons.Rounded.Info,
                    ) {
                        onNavigateTo(Route.ABOUT)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Text(
        text = title,
        modifier = Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
    Surface(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column { content() }
    }
}
