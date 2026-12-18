package com.junkfood.seal.ui.page.settings.network

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.ui.component.PasteFromClipBoardButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CookieSources(
    dismiss: () -> Unit,
    web: () -> Unit,
    manual: () -> Unit,
    file: () -> Unit,
    paste: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = dismiss) {
        Text(stringResource(R.string.cookie_add), Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge)
        listOf(
            R.string.cookie_web to web,
            R.string.cookie_manual to manual,
            R.string.cookie_file to file,
            R.string.cookie_clipboard to paste,
        ).forEach { (title, action) ->
            DropdownMenuItem(text = { Text(stringResource(title)) }, onClick = {
                dismiss()
                action()
            })
        }
        Spacer(Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CookieEditor(
    initial: CookieImport,
    onClose: () -> Unit,
    onSave: (CookieImport, List<Cookie>) -> Unit,
) {
    var data by remember { mutableStateOf(initial) }
    var visible by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    val format = remember(data.raw, data.format) { data.resolvedFormat() }
    val input = data
    var parsed by remember(input.raw, input.site, input.format) { mutableStateOf<List<Cookie>?>(null) }
    LaunchedEffect(input.raw, input.site, input.format) {
        delay(200)
        parsed = withContext(Dispatchers.Default) { runCatching { input.parse() }.getOrDefault(emptyList()) }
    }
    val rows = parsed.orEmpty()
    BackHandler(onBack = onClose)
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.cookie_manual)) },
            navigationIcon = { BackButton { onClose() } },
            actions = {
                TextButton(enabled = rows.isNotEmpty(), onClick = { onSave(data, rows) }) {
                    Text(stringResource(R.string.save))
                }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()
            .verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(data.label, { data = data.copy(label = it) }, Modifier.fillMaxWidth(),
                singleLine = true, label = { Text(stringResource(R.string.cookie_label)) })
            Box {
                var expanded by remember { mutableStateOf(false) }
                val auto = stringResource(R.string.cookie_auto)
                TextButton(onClick = { expanded = true }) {
                    Text((if (data.format == CookieFormat.Auto) auto else data.format.name) + " ▾")
                }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    CookieFormat.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(if (option == CookieFormat.Auto) auto else option.name) },
                            onClick = {
                                data = data.copy(format = option)
                                expanded = false
                            },
                        )
                    }
                }
            }
            if (format == CookieFormat.Header) {
                OutlinedTextField(data.site, { data = data.copy(site = it) }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text(stringResource(R.string.cookie_site)) },
                    supportingText = { Text(stringResource(R.string.cookie_scope)) })
            }
            Row {
                PasteFromClipBoardButton { data = data.copy(raw = it) }
                TextButton(onClick = { data = data.copy(raw = "") }) { Text(stringResource(R.string.clear)) }
                TextButton(onClick = { visible = !visible }) {
                    Text(stringResource(if (visible) R.string.cookie_hide else R.string.cookie_show))
                }
            }
            OutlinedTextField(data.raw, { data = data.copy(raw = it) }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.cookie_content)) },
                minLines = 5, maxLines = 10,
                visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation())
            if (data.raw.isNotBlank() && parsed != null) {
                if (rows.isEmpty()) {
                    Text(stringResource(if (format == CookieFormat.Header) R.string.cookie_bad_header
                        else R.string.cookie_bad_file), color = MaterialTheme.colorScheme.error)
                } else {
                    TextButton(onClick = { preview = !preview }) {
                        Text(stringResource(R.string.cookie_preview, format.name, rows.size))
                    }
                    if (preview) rows.take(50).forEach {
                        Text(it.domain + it.path + "  ·  " + it.name)
                    }
                }
            }
        }
    }
}
