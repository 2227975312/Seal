package com.junkfood.seal.ui.page.settings.network

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.core.view.doOnLayout
import android.view.ViewGroup.LayoutParams
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.R
import com.junkfood.seal.util.PreferenceUtil.updateString
import com.junkfood.seal.util.USER_AGENT_STRING

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewPage(cookiesViewModel: CookiesViewModel, onDismissRequest: () -> Unit) {

    val state by cookiesViewModel.stateFlow.collectAsStateWithLifecycle()

    val cookieManager = CookieManager.getInstance()
    val websiteUrl = state.editingCookieProfile.url
    var browser by remember { mutableStateOf<WebView?>(null) }
    var title by remember(websiteUrl) { mutableStateOf("") }
    BackHandler {
        val view = browser
        if (view != null && view.canGoBack()) view.goBack() else onDismissRequest()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = { onDismissRequest() }) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            stringResource(id = R.string.close),
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        key(websiteUrl) {
            AndroidView(
                modifier = Modifier.padding(paddingValues).fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                        browser = this
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest,
                            ) = request.url.scheme !in listOf("https", "http")
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onReceivedTitle(view: WebView, newTitle: String?) {
                                title = newTitle.orEmpty()
                            }
                        }
                        settings.run {
                            javaScriptCanOpenWindowsAutomatically = true
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            textZoom = 100
                            USER_AGENT_STRING.updateString(userAgentString)
                        }
                        cookieManager.setAcceptThirdPartyCookies(this, true)
                        doOnLayout { if (browser === this) loadUrl(websiteUrl) }
                    }
                },
                onRelease = { view ->
                    if (browser === view) browser = null
                    view.stopLoading()
                    cookieManager.flush()
                    view.destroy()
                },
            )
        }
    }
}
