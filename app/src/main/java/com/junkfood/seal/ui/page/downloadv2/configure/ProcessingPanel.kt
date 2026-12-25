package com.junkfood.seal.ui.page.downloadv2.configure

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.download.format.ContainerPlan
import com.junkfood.seal.download.format.planContainer
import com.junkfood.seal.download.media.Format
import com.junkfood.seal.util.*
import com.junkfood.seal.util.PreferenceUtil.getBoolean

internal data class Processing(
    val options: DownloadPreferences,
    val plan: ContainerPlan,
    val manual: String?,
    val source: String,
    val subtitles: Boolean,
    val clips: Boolean,
    val select: (String?) -> Unit,
    val update: (DownloadPreferences) -> Unit,
)

@Composable
internal fun rememberProcessing(
    formats: List<Format>,
    audio: Boolean,
    subtitles: Boolean,
    clips: Boolean,
    saved: DownloadPreferences? = null,
): Processing {
    val preview = LocalInspectionMode.current
    val defaults = remember {
        saved ?: if (preview) DownloadPreferences.EMPTY else DownloadPreferences.createFromPreferences()
    }
    val preferMkv = remember { !preview && MERGE_OUTPUT_MKV.getBoolean() }
    var settings by remember(audio) {
        mutableStateOf(if (saved?.outputContainer != null) saved else defaults.copy(
            extractAudio = audio,
            embedMetadata = !audio || defaults.embedMetadata,
            embedThumbnail = if (audio) defaults.embedMetadata else defaults.embedThumbnail,
        ))
    }
    val plan = planContainer(formats, audio, settings.embedThumbnail,
        subtitles && settings.embedSubtitle, preferMkv)
    var manual by remember(formats, plan.choices) {
        mutableStateOf(saved?.outputContainer?.takeIf { it in plan.choices })
    }
    val container = manual ?: plan.recommended
    val source = formats.joinToString(" + ") {
        val codecs = listOfNotNull(it.vcodec, it.acodec).filter { c -> c != "none" }
        val extension = it.ext.orEmpty().uppercase()
        if (codecs.isEmpty()) extension else "$extension (${codecs.joinToString("/")})"
    }
    return Processing(
        settings.copy(
            outputContainer = container.takeIf { formats.isNotEmpty() },
            downloadSubtitle = subtitles,
            embedSubtitle = !audio && subtitles && settings.embedSubtitle,
            embedChapters = !clips && settings.embedChapters,
            convertSubtitle = if (!audio && subtitles && settings.embedSubtitle &&
                settings.convertSubtitle == CONVERT_LRC) CONVERT_SRT else settings.convertSubtitle,
        ),
        plan, manual, source, subtitles, clips,
        select = { manual = it },
        update = { settings = it },
    )
}

@Composable
internal fun ProcessingPanel(state: Processing) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val options = state.options
    OutlinedCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.post_processing), style = MaterialTheme.typography.titleSmall)
                Text("${state.source} → ${options.outputContainer?.uppercase()}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            Text(stringResource(if (expanded) R.string.processing_less else R.string.processing_more))
        }
        if (expanded) {
            HorizontalDivider()
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.container_hint), style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(state.manual == null, { state.select(null) },
                        { Text(stringResource(R.string.container_auto, state.plan.recommended.uppercase())) })
                    state.plan.choices.forEach { ext ->
                        FilterChip(state.manual == ext, { state.select(ext) }, { Text(ext.uppercase()) })
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (includeTags in listOf(false, true)) {
                        TextButton(onClick = {
                            state.update(options.copy(
                                embedMetadata = includeTags,
                                embedThumbnail = includeTags,
                                embedChapters = includeTags && !state.clips,
                                embedSubtitle = includeTags && state.subtitles && !options.extractAudio,
                                createThumbnail = false,
                                cropArtwork = false,
                            ))
                        }) {
                            Text(stringResource(if (includeTags) R.string.processing_tags else R.string.processing_clean))
                        }
                    }
                }
                ProcessingToggle(R.string.embed_metadata, options.embedMetadata) {
                    state.update(options.copy(embedMetadata = it))
                }
                ProcessingToggle(R.string.embed_thumbnail, options.embedThumbnail) {
                    state.update(options.copy(embedThumbnail = it))
                }
                if (options.extractAudio && options.embedThumbnail) {
                    ProcessingToggle(R.string.crop_artwork, options.cropArtwork) {
                        state.update(options.copy(cropArtwork = it))
                    }
                }
                ProcessingToggle(R.string.create_thumbnail, options.createThumbnail) {
                    state.update(options.copy(createThumbnail = it))
                }
                if (!options.extractAudio && state.subtitles) {
                    ProcessingToggle(R.string.embed_subtitles, options.embedSubtitle) {
                        state.update(options.copy(embedSubtitle = it))
                    }
                }
                if (state.subtitles) {
                    if (options.embedSubtitle) {
                        ProcessingToggle(R.string.keep_subtitle_files, options.keepSubtitle) {
                            state.update(options.copy(keepSubtitle = it))
                        }
                    }
                    Text(stringResource(R.string.convert_subtitle))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val formats = mapOf(0 to stringResource(R.string.processing_original),
                            CONVERT_SRT to "SRT", CONVERT_VTT to "VTT", CONVERT_ASS to "ASS",
                            CONVERT_LRC to "LRC")
                        formats.forEach { (code, name) ->
                            if (!options.embedSubtitle || code != CONVERT_LRC) {
                                FilterChip(options.convertSubtitle == code, {
                                    state.update(options.copy(convertSubtitle = code))
                                }, { Text(name) })
                            }
                        }
                    }
                }
                if (!state.clips) {
                    ProcessingToggle(R.string.processing_chapters, options.embedChapters) {
                        state.update(options.copy(embedChapters = it))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProcessingToggle(label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}
