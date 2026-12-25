package com.junkfood.seal.ui.page.settings.network

import com.junkfood.seal.util.DownloadCookies
import com.junkfood.seal.util.DownloadCookies.toCookiesFileContent
import android.content.res.Configuration
import android.webkit.CookieManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.TextButton
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalClipboard
import com.junkfood.seal.ui.common.readPlainText
import kotlinx.coroutines.withContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.CookieProfile
import com.junkfood.seal.ui.common.HapticFeedback.slightHapticFeedback
import com.junkfood.seal.ui.common.booleanState
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.ui.component.ConfirmButton
import com.junkfood.seal.ui.component.DialogSwitchItem
import com.junkfood.seal.ui.component.DismissButton
import com.junkfood.seal.ui.component.HelpDialog
import com.junkfood.seal.ui.component.PasteFromClipBoardButton
import com.junkfood.seal.ui.component.PreferenceItemVariant
import com.junkfood.seal.ui.component.PreferenceSwitchWithContainer
import com.junkfood.seal.ui.component.SealDialog
import com.junkfood.seal.ui.theme.SealTheme
import com.junkfood.seal.ui.theme.generateLabelColor
import com.junkfood.seal.util.COOKIES
import com.junkfood.seal.util.PreferenceUtil.getBoolean
import com.junkfood.seal.util.PreferenceUtil.updateBoolean
import com.junkfood.seal.util.USER_AGENT
import com.junkfood.seal.util.matchUrlFromClipboard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookieProfilePage(
    cookiesViewModel: CookiesViewModel,
    navigateToCookieGeneratorPage: () -> Unit = {},
    onNavigateBack: () -> Unit = {},
) {
    val scrollBehavior =
        TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
            rememberTopAppBarState(),
            canScroll = { true },
        )
    val cookies = cookiesViewModel.cookiesFlow.collectAsState(emptyList()).value
    val scope = rememberCoroutineScope()
    val hapticFeedback = LocalHapticFeedback.current
    val context = LocalContext.current
    val state by cookiesViewModel.stateFlow.collectAsStateWithLifecycle()
    var showClearCookieDialog by remember { mutableStateOf(false) }
    var isCookieEnabled by remember { mutableStateOf(COOKIES.getBoolean()) }
    val cookieManager = CookieManager.getInstance()
    var showHelpDialog by remember { mutableStateOf(false) }
    val view = LocalView.current

    var cookieList by remember { mutableStateOf(listOf<Cookie>()) }

    var shouldUpdateCookies by remember { mutableStateOf(false) }

    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    var managing by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf<CookieImport?>(null) }
    val clipboard = LocalClipboard.current.nativeClipboard
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)!!.bufferedReader().use { reader ->
                        val buffer = CharArray(1048577)
                        var count = 0
                        while (count < buffer.size) {
                            val read = reader.read(buffer, count, buffer.size - count)
                            if (read < 0) break
                            count += read
                        }
                        require(count < buffer.size)
                        String(buffer, 0, count).removePrefix("\uFEFF")
                    }
                }.getOrNull()
            }
            if (raw == null) android.widget.Toast.makeText(context, R.string.cookie_file_error,
                android.widget.Toast.LENGTH_LONG).show()
            else draft = CookieImport("", "", raw)
        }
    }

    LaunchedEffect(cookies, shouldUpdateCookies) {
        cookieList = withContext(Dispatchers.IO) { DownloadCookies.refreshCookies() }
        shouldUpdateCookies = false
    }

    if (adding) {
        CookieSources(
            dismiss = { adding = false },
            web = { showEditDialog = true },
            manual = { draft = CookieImport("", "", "") },
            file = { filePicker.launch(arrayOf("*/*")) },
            paste = { draft = CookieImport("", "", clipboard.readPlainText().orEmpty()) },
        )
    }
    draft?.let { initial ->
        CookieEditor(initial, onClose = { draft = null }) { data, parsed ->
            cookiesViewModel.updateCookieProfile(data.profile(state.editingCookieProfile.id, parsed))
            draft = null
        }
        return
    }

    if (managing) {
        CookieManagerPage(cookies, cookiesViewModel, close = {
            managing = false
            shouldUpdateCookies = true
        }) { profile ->
            cookiesViewModel.setEditingProfile(profile)
            draft = profile.imported()
        }
        return
    }

    val exportLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("text/plain")
        ) { uri ->
            uri?.let {
                scope.launch(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(cookieList.toCookiesFileContent().toByteArray())
                    }
                }
            }
        }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(modifier = Modifier, text = stringResource(id = R.string.cookies)) },
                navigationIcon = { BackButton { onNavigateBack() } },
                actions = {
                    var expanded by remember { mutableStateOf(false) }
                    IconButton(onClick = { showHelpDialog = true }) {
                        Icon(
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.how_does_it_work),
                        )
                    }
                    IconButton(onClick = { expanded = true }) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.show_more_actions),
                        )
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        var userAgent by USER_AGENT.booleanState
                        fun toggleUserAgent(boolean: Boolean = !userAgent) {
                            expanded = false
                            userAgent = boolean
                            USER_AGENT.updateBoolean(boolean)
                        }
                        DropdownMenuItem(
                            modifier =
                                Modifier.toggleable(
                                    value = userAgent,
                                    onValueChange = ::toggleUserAgent,
                                ),
                            leadingIcon = {
                                Checkbox(
                                    checked = userAgent,
                                    onCheckedChange = null,
                                    modifier = Modifier.clearAndSetSemantics {},
                                )
                            },
                            text = { Text(stringResource(id = R.string.ua_header)) },
                            onClick = ::toggleUserAgent,
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.FileCopy, null) },
                            text = { Text(stringResource(id = R.string.export_to_file)) },
                            enabled = cookieList.isNotEmpty(),
                            onClick = {
                                expanded = false
                                exportLauncher.launch(
                                    "cookies_exported${System.currentTimeMillis()}.txt"
                                )
                            },
                        )
                        DropdownMenuItem(
                            leadingIcon = { Icon(Icons.Outlined.DeleteForever, null) },
                            text = { Text(stringResource(id = R.string.clear_all_cookies)) },
                            onClick = {
                                expanded = false
                                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                showClearCookieDialog = true
                            },
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        LazyColumn(modifier = Modifier, contentPadding = paddingValues) {
            item {
                PreferenceSwitchWithContainer(
                    title = stringResource(R.string.use_cookies),
                    icon = null,
                    isChecked = isCookieEnabled,
                    onClick = {
                        if (isCookieEnabled) {
                            isCookieEnabled = false
                            COOKIES.updateBoolean(false)
                        } else if (
                            (cookies.none { it.imported() != null } && !cookieManager.hasCookies()) && !isCookieEnabled
                        ) {
                            showHelpDialog = true
                        } else {
                            isCookieEnabled = true
                            COOKIES.updateBoolean(true)
                        }
                    },
                )
            }
            item {
                PreferenceItemVariant(
                    title = stringResource(R.string.cookie_manage),
                    icon = Icons.Outlined.Cookie,
                ) { managing = true }
            }
            itemsIndexed(cookies) { _, item ->
                PreferenceItemVariant(
                    modifier = Modifier.padding(vertical = 4.dp),
                    title = item.displayName(),
                    onClick = {
                        cookiesViewModel.setEditingProfile(item)
                        draft = item.imported()
                        showEditDialog = draft == null
                    },
                    onClickLabel = stringResource(id = R.string.edit),
                    onLongClick = {
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        cookiesViewModel.setEditingProfile(item)
                        showDeleteDialog = true
                    },
                    onLongClickLabel = stringResource(R.string.remove),
                )
            }

            item {
                PreferenceItemVariant(
                    title = stringResource(id = R.string.cookie_add),
                    icon = Icons.Outlined.Add,
                ) {
                    cookiesViewModel.setEditingProfile()
                    adding = true
                }
            }
            item {
                androidx.compose.material3.HorizontalDivider()
                val cookiesCount = cookieList.size
                val siteCount = cookieList.distinctBy { it.domain }.size
                Text(
                    text = stringResource(R.string.cookies_in_database, cookiesCount, siteCount),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (showEditDialog) {
        CookieGeneratorDialog(
            cookiesViewModel = cookiesViewModel,
            navigateToCookieGeneratorPage = {
                cookiesViewModel.updateCookieProfile()
                navigateToCookieGeneratorPage()
            },
        ) {
            showEditDialog = false
            shouldUpdateCookies = true
        }
    }

    if (showDeleteDialog) {
        DeleteCookieDialog(cookiesViewModel) { showDeleteDialog = false }
    }

    if (showHelpDialog) {
        HelpDialog(
            text = stringResource(id = R.string.cookies_usage_msg),
            onDismissRequest = { showHelpDialog = false },
        )
    }
    if (showClearCookieDialog) {
        ClearCookiesDialog(onDismissRequest = { showClearCookieDialog = false }) {
            view.slightHapticFeedback()
            cookieManager.removeAllCookies {
                cookiesViewModel.clearImports()
                shouldUpdateCookies = true
            }
        }
    }
}

@Composable
fun CookieGeneratorDialog(
    cookiesViewModel: CookiesViewModel,
    navigateToCookieGeneratorPage: () -> Unit = {},
    onDismissRequest: () -> Unit,
) {

    val state by cookiesViewModel.stateFlow.collectAsStateWithLifecycle()
    val profile = state.editingCookieProfile
    val url = profile.url

    val target = normalizeLoginUrl(url)
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    fun openPage() {
        cookiesViewModel.updateUrl(target ?: return)
        focus.clearFocus()
        keyboard?.hide()
        onDismissRequest()
        navigateToCookieGeneratorPage()
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = { Icon(Icons.Outlined.Cookie, null) },
        title = { Text(stringResource(R.string.cookies)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    value = url,
                    label = { Text("URL") },
                    onValueChange = { cookiesViewModel.updateUrl(it) },
                    trailingIcon = {
                        PasteFromClipBoardButton {
                            cookiesViewModel.updateUrl(matchUrlFromClipboard(it))
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { openPage() }),
                )
                TextButton(enabled = target != null, onClick = { openPage() }) {
                    Text(stringResource(R.string.generate_new_cookies))
                }
            }
        },
        dismissButton = { DismissButton { onDismissRequest() } },
        confirmButton = {
            ConfirmButton(enabled = target != null) {
                cookiesViewModel.updateUrl(target ?: return@ConfirmButton)
                cookiesViewModel.updateCookieProfile()
                onDismissRequest()
            }
        },
    )
}

@Composable
fun DeleteCookieDialog(cookiesViewModel: CookiesViewModel, onDismissRequest: () -> Unit = {}) {
    val state by cookiesViewModel.stateFlow.collectAsState()
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.remove)) },
        text = {
            Text(
                stringResource(
                    if (state.editingCookieProfile.imported() == null) R.string.remove_cookie_profile_desc
                    else R.string.cookie_delete_import,
                    state.editingCookieProfile.displayName(),
                ),
                style = LocalTextStyle.current.copy(lineBreak = LineBreak.Paragraph),
            )
        },
        dismissButton = { DismissButton { onDismissRequest() } },
        confirmButton = {
            ConfirmButton {
                cookiesViewModel.deleteCookieProfile()
                onDismissRequest()
            }
        },
        icon = { Icon(Icons.Outlined.Delete, null) },
    )
}

@Composable
fun ClearCookiesDialog(onDismissRequest: () -> Unit = {}, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(stringResource(R.string.clear_all_cookies)) },
        text = {
            Text(
                stringResource(R.string.clear_all_cookies_desc),
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        dismissButton = { DismissButton { onDismissRequest() } },
        confirmButton = {
            ConfirmButton {
                onConfirm()
                onDismissRequest()
            }
        },
        icon = { Icon(Icons.Outlined.DeleteForever, null) },
    )
}

@Composable
fun CookiesQuickSettingsDialog(
    onDismissRequest: () -> Unit = {},
    onConfirm: () -> Unit = {},
    cookieProfiles: List<CookieProfile> = emptyList(),
    onCookieProfileClicked: (CookieProfile) -> Unit = {},
    isCookiesEnabled: Boolean = false,
    onCookiesToggled: (Boolean) -> Unit = {},
) {
    SealDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            ConfirmButton(
                text = stringResource(id = R.string.confirm)
            ) {
                onDismissRequest()
                onConfirm()
            }
        },
        icon = { Icon(imageVector = Icons.Outlined.Cookie, contentDescription = null) },
        title = {
            Text(text = stringResource(id = R.string.cookies), textAlign = TextAlign.Center)
        },
        text = {
            Column {
                Text(
                    text = stringResource(id = R.string.refresh_cookies_desc),
                    modifier = Modifier.padding(horizontal = 24.dp),
                    //                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(modifier = Modifier.height(12.dp))
                androidx.compose.material3.HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                LazyColumn() {
                    items(items = cookieProfiles) {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable(enabled = it.imported() == null) { onCookieProfileClicked(it) }
                                    .padding(horizontal = 24.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier =
                                    Modifier.padding(end = 12.dp)
                                        .size(16.dp)
                                        .background(
                                            color = it.url.hashCode().generateLabelColor(),
                                            shape = CircleShape,
                                        )
                                        .clearAndSetSemantics {}
                            ) {}
                            Text(
                                text = it.displayName(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                androidx.compose.material3.HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
                DialogSwitchItem(
                    text = stringResource(id = R.string.use_cookies),
                    value = isCookiesEnabled,
                    onValueChange = onCookiesToggled,
                )
            }
        },
    )
}

@Preview
@Preview(name = "Dark Mode", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CookiesQuickSettingsDialogPreview() {
    SealTheme {
        var isCookiesEnabled by remember { mutableStateOf(false) }
        CookiesQuickSettingsDialog(
            cookieProfiles =
                mutableListOf<CookieProfile>().apply {
                    repeat(4) {
                        add(
                            CookieProfile(id = it, url = "https://www.example$it.com", content = "")
                        )
                    }
                },
            isCookiesEnabled = isCookiesEnabled,
            onCookiesToggled = { isCookiesEnabled = it },
        )
    }
}

internal fun normalizeLoginUrl(input: String): String? {
    val raw = input.trim()
    val url = (if ("://" in raw) raw else "https://$raw").toHttpUrlOrNull() ?: return null
    return url.toString().takeIf { url.username.isEmpty() && url.password.isEmpty() }
}
