package com.junkfood.seal.ui.page.settings.general

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SyncAlt
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.booleanState
import com.junkfood.seal.ui.common.intState
import com.junkfood.seal.ui.component.ConfirmButton
import com.junkfood.seal.ui.component.DismissButton
import com.junkfood.seal.ui.component.SealDialog
import com.junkfood.seal.util.GITHUB_MIRROR
import com.junkfood.seal.util.GITHUB_MIRROR_ENABLED
import com.junkfood.seal.util.PreferenceStrings.getUpdateIntervalText
import com.junkfood.seal.util.PreferenceUtil.getLong
import com.junkfood.seal.util.PreferenceUtil.getString
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.junkfood.seal.util.PreferenceUtil.updateInt
import com.junkfood.seal.util.PreferenceUtil.updateLong
import com.junkfood.seal.util.PreferenceUtil.updateString
import com.junkfood.seal.util.UpdateIntervalList
import com.junkfood.seal.util.YT_DLP_AUTO_UPDATE
import com.junkfood.seal.util.YT_DLP_NIGHTLY
import com.junkfood.seal.util.YT_DLP_STABLE
import com.junkfood.seal.util.YT_DLP_UPDATE_CHANNEL
import com.junkfood.seal.util.YT_DLP_UPDATE_INTERVAL
import kotlin.collections.component1
import kotlin.collections.component2
import kotlin.collections.iterator

@Composable
private fun DialogSingleChoiceItem(
    modifier: Modifier = Modifier,
    text: String,
    selected: Boolean,
    label: String,
    labelContainerColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .selectable(selected = selected, enabled = true, onClick = onClick)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        RadioButton(
            modifier = Modifier.clearAndSetSemantics {},
            selected = selected,
            onClick = onClick,
        )

        Text(text = text, style = MaterialTheme.typography.bodyLarge)
        Spacer(modifier = Modifier.weight(1f))
        Surface(modifier.padding(end = 12.dp), shape = CircleShape, color = labelContainerColor) {
            Text(
                modifier = Modifier.padding(4.dp),
                text = label,
                color = MaterialTheme.colorScheme.contentColorFor(labelContainerColor),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtdlpUpdateChannelDialog(modifier: Modifier = Modifier, onDismissRequest: () -> Unit) {
    var ytdlpUpdateChannel by YT_DLP_UPDATE_CHANNEL.intState
    var ytdlpAutoUpdate by YT_DLP_AUTO_UPDATE.booleanState
    var updateInterval by remember { mutableLongStateOf(YT_DLP_UPDATE_INTERVAL.getLong()) }
    var githubMirror by remember { mutableStateOf(GITHUB_MIRROR.getString()) }
    var githubMirrorEnabled by GITHUB_MIRROR_ENABLED.booleanState

    SealDialog(
        modifier = modifier,
        onDismissRequest = onDismissRequest,
        confirmButton = {
            ConfirmButton {
                YT_DLP_AUTO_UPDATE.updateBoolean(ytdlpAutoUpdate)
                YT_DLP_UPDATE_CHANNEL.updateInt(ytdlpUpdateChannel)
                YT_DLP_UPDATE_INTERVAL.updateLong(updateInterval)
                GITHUB_MIRROR_ENABLED.updateBoolean(githubMirrorEnabled)
                GITHUB_MIRROR.updateString(githubMirror.trim())
                onDismissRequest()
            }
        },
        dismissButton = { DismissButton { onDismissRequest() } },
        title = { Text(text = stringResource(id = R.string.ytdlp_update_action)) },
        icon = { Icon(Icons.Outlined.SyncAlt, null) },
        text = {
            LazyColumn() {
                item {
                    Text(
                        text = stringResource(id = R.string.update_channel),
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(top = 16.dp, bottom = 8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                item {
                    DialogSingleChoiceItem(
                        text = "yt-dlp",
                        selected = ytdlpUpdateChannel == YT_DLP_STABLE,
                        label = stringResource(R.string.ytdlp_stable),
                    ) {
                        ytdlpUpdateChannel = YT_DLP_STABLE
                    }
                }
                item {
                    DialogSingleChoiceItem(
                        text = "yt-dlp",
                        selected = ytdlpUpdateChannel == YT_DLP_NIGHTLY,
                        label = stringResource(R.string.ytdlp_nightly),
                        labelContainerColor = MaterialTheme.colorScheme.tertiary,
                    ) {
                        ytdlpUpdateChannel = YT_DLP_NIGHTLY
                    }
                }
                item {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .toggleable(
                                    value = githubMirrorEnabled,
                                    onValueChange = { githubMirrorEnabled = it },
                                )
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(id = R.string.github_mirror),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                            )
                            Text(
                                text = stringResource(id = R.string.github_mirror_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = githubMirrorEnabled,
                            onCheckedChange = null,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                }
                if (githubMirrorEnabled) {
                    item {
                        OutlinedTextField(
                            value = githubMirror,
                            onValueChange = { githubMirror = it },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                            label = { Text(text = stringResource(id = R.string.github_mirror)) },
                            placeholder = {
                                Text(text = stringResource(id = R.string.github_mirror_hint))
                            },
                            supportingText = {
                                Text(text = stringResource(id = R.string.github_mirror_input_desc))
                            },
                            singleLine = true,
                        )
                    }
                }
                item {
                    Text(
                        text = stringResource(id = R.string.additional_settings),
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(top = 16.dp, bottom = 16.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                item {
                    var expanded by remember { mutableStateOf(false) }

                    ExposedDropdownMenuBox(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                    ) {
                        OutlinedTextField(
                            value =
                                if (!ytdlpAutoUpdate) stringResource(id = R.string.disabled)
                                else getUpdateIntervalText(updateInterval),
                            onValueChange = {},
                            label = { Text(text = stringResource(id = R.string.auto_update)) },
                            readOnly = true,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                            },
                        )
                        ExposedDropdownMenu(
                            modifier = Modifier.verticalScroll(rememberScrollState()),
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(id = R.string.disabled)) },
                                onClick = {
                                    ytdlpAutoUpdate = false
                                    expanded = false
                                },
                            )
                            for ((interval, stringId) in UpdateIntervalList) {
                                DropdownMenuItem(
                                    text = { Text(text = stringResource(id = stringId)) },
                                    onClick = {
                                        ytdlpAutoUpdate = true
                                        updateInterval = interval
                                        expanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
    )
}
