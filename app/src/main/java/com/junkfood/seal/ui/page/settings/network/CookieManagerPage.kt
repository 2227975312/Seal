package com.junkfood.seal.ui.page.settings.network

import android.content.ClipData
import android.content.ClipDescription
import android.os.PersistableBundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.database.objects.CookieProfile
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.util.DownloadCookies
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CookieManagerPage(
    profiles: List<CookieProfile>,
    model: CookiesViewModel,
    close: () -> Unit,
    edit: (CookieProfile) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var revision by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var rows by remember(profiles, revision) { mutableStateOf<List<CookieRow>?>(null) }
    var detail by remember(rows) { mutableStateOf<CookieRow?>(null) }
    var pending by remember { mutableStateOf(emptyList<CookieRow>()) }
    LaunchedEffect(profiles, revision) {
        val result = withContext(Dispatchers.IO) {
            val web = DownloadCookies.webCookies()
            web.isFailure to inventory(profiles, web.getOrDefault(emptyList()))
        }
        failed = failed || result.first
        rows = result.second
    }
    val groups = remember(rows, query) {
        rows.orEmpty().filter {
            it.cookie.domain.contains(query, true) || it.cookie.name.contains(query, true)
        }.groupBy { it.cookie.domain.removePrefix(".") }.toSortedMap()
    }
    val expired = remember(rows) { rows.orEmpty().filter { it.cookie.expired() } }
    BackHandler(onBack = close)
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.cookie_manage)) },
            navigationIcon = { BackButton { close() } },
            actions = {
                TextButton(enabled = !busy && expired.isNotEmpty(), onClick = { pending = expired }) {
                    Text(stringResource(R.string.cookie_cleanup))
                }
            },
        )
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(16.dp),
                singleLine = true, label = { Text(stringResource(R.string.cookie_search)) })
            if (failed) Text(stringResource(R.string.cookie_partial), Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.error)
            if (busy || rows == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (groups.isEmpty()) Text(stringResource(R.string.cookie_empty), Modifier.padding(16.dp))
            else LazyColumn {
                groups.forEach { (domain, matches) ->
                    item {
                        ListItem(
                            headlineContent = { Text("$domain · ${matches.size}") },
                            trailingContent = {
                                TextButton(onClick = { pending = matches }) {
                                    Text(stringResource(R.string.cookie_delete_group, matches.size))
                                }
                            },
                        )
                        HorizontalDivider()
                    }
                    items(matches) { row ->
                        val cookie = row.cookie
                        val source = row.sourceLabel ?: stringResource(R.string.cookie_web)
                        ListItem(
                            modifier = Modifier.clickable { detail = row },
                            headlineContent = { Text(cookie.name) },
                            supportingContent = { Text("$source · ${cookie.domain}${cookie.path}") },
                        )
                    }
                }
            }
        }
    }
    detail?.let { row ->
        val cookie = row.cookie
        var visible by remember(row) { mutableStateOf(false) }
        val clipboard = LocalClipboard.current.nativeClipboard
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(cookie.name, maxLines = 2) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(cookie.domain + cookie.path)
                    Text("Secure: ${cookie.secure} · HttpOnly: ${cookie.httpOnly}")
                    Text(if (cookie.expiry == 0L) stringResource(R.string.cookie_session)
                        else stringResource(R.string.cookie_expiry,
                            DateFormat.getDateTimeInstance().format(Date(cookie.expiry.coerceAtMost(Long.MAX_VALUE / 1000) * 1000))))
                    Text(if (visible) cookie.value else "••••••••")
                    Row {
                        TextButton(onClick = { visible = !visible }) {
                            Text(stringResource(if (visible) R.string.cookie_hide else R.string.cookie_show))
                        }
                        TextButton(onClick = {
                            val clip = ClipData.newPlainText("Cookie", cookie.value)
                            clip.description.extras = PersistableBundle().apply {
                                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                            }
                            clipboard.setPrimaryClip(clip)
                        }) { Text(stringResource(R.string.cookie_copy)) }
                    }
                    row.profile?.let { profile ->
                        TextButton(onClick = { edit(profile) }) { Text(stringResource(R.string.cookie_edit_source)) }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { detail = null }) { Text(stringResource(R.string.close)) }
            },
            confirmButton = {
                TextButton(onClick = { detail = null; pending = listOf(row) }) {
                    Text(stringResource(R.string.delete))
                }
            },
        )
    }
    if (pending.isNotEmpty()) AlertDialog(
        onDismissRequest = { pending = emptyList() },
        text = { Text(stringResource(R.string.cookie_remove_rows, pending.size)) },
        dismissButton = {
            TextButton(onClick = { pending = emptyList() }) { Text(stringResource(R.string.cancel)) }
        },
        confirmButton = {
            TextButton(onClick = {
                busy = true
                model.removeRows(pending) { success ->
                    failed = !success
                    busy = false
                    revision++
                }
                pending = emptyList()
            }) { Text(stringResource(R.string.delete)) }
        },
    )
}
