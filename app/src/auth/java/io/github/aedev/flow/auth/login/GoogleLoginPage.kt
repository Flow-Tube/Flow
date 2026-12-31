package io.github.aedev.flow.auth.login

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.AndroidRuntimeException
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import io.github.aedev.flow.R
import io.github.aedev.flow.ui.components.shared.FlowErrorState

/** What the login page is doing: how far a load is, whether Back has a page to go to, and why it stopped. */
private class LoginPageState {
    var progress by mutableIntStateOf(0)
    var canGoBack by mutableStateOf(false)
    var failure by mutableStateOf<Int?>(null)
}

/**
 * Google's sign-in page, with [onYouTubePage] called each time it lands on YouTube. A page that didn't load, or whose
 * process died, offers to start over; a device without a WebView can only close.
 */
@Composable
internal fun GoogleLoginPage(
    onYouTubePage: (WebView) -> Unit,
    onClose: () -> Unit,
) {
    var attempt by remember { mutableIntStateOf(0) }
    key(attempt) {
        val context = LocalContext.current
        val state = remember { LoginPageState() }
        val webView = remember { createLoginWebView(context, state, onYouTubePage) }
        val failure = if (webView == null) R.string.auth_login_no_webview else state.failure
        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            if (webView != null) {
                // Stays in place under a failure, so it is always destroyed the same way.
                AndroidView(factory = { webView }, modifier = Modifier.fillMaxSize(), onRelease = WebView::destroy)
            }
            if (failure != null) {
                val startOver: () -> Unit = { attempt++ }
                LoginFailure(failure, onRetry = startOver.takeIf { webView != null }, onClose = onClose)
            } else {
                BackHandler(enabled = state.canGoBack) { webView?.goBack() }
                if (state.progress < PROGRESS_DONE) {
                    LinearProgressIndicator(
                        progress = { state.progress / PROGRESS_DONE.toFloat() },
                        modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    )
                }
            }
        }
    }
}

@Composable
private fun LoginFailure(
    @StringRes message: Int,
    onRetry: (() -> Unit)?,
    onClose: () -> Unit,
) {
    FlowErrorState(
        error = stringResource(message),
        onRetry = onRetry,
        secondaryAction = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

/** Null when the device has no WebView, or it is being updated. */
@SuppressLint("SetJavaScriptEnabled")
private fun createLoginWebView(
    context: Context,
    state: LoginPageState,
    onYouTubePage: (WebView) -> Unit,
): WebView? =
    try {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webChromeClient =
                object : WebChromeClient() {
                    override fun onProgressChanged(
                        view: WebView,
                        newProgress: Int,
                    ) {
                        state.progress = newProgress
                    }
                }
            webViewClient = LoginWebViewClient(state, onYouTubePage)
            loadUrl(LoginCapture.START_URL)
        }
    } catch (_: AndroidRuntimeException) {
        null
    }

private class LoginWebViewClient(
    private val state: LoginPageState,
    private val onYouTubePage: (WebView) -> Unit,
) : WebViewClient() {
    override fun shouldOverrideUrlLoading(
        view: WebView,
        request: WebResourceRequest,
    ): Boolean = !LoginCapture.mayOpen(request.url.scheme, request.url.host)

    override fun onPageStarted(
        view: WebView,
        url: String,
        favicon: Bitmap?,
    ) {
        // Without this a remote's keys go nowhere until something on the page is touched.
        if (!view.hasFocus()) view.requestFocus()
    }

    override fun doUpdateVisitedHistory(
        view: WebView,
        url: String,
        isReload: Boolean,
    ) {
        state.canGoBack = view.canGoBack()
    }

    override fun onPageFinished(
        view: WebView,
        url: String,
    ) {
        if (state.failure == null && LoginCapture.isYouTubePage(Uri.parse(url).host)) onYouTubePage(view)
    }

    override fun onReceivedError(
        view: WebView,
        request: WebResourceRequest,
        error: WebResourceError,
    ) {
        if (request.isForMainFrame) fail(view)
    }

    override fun onRenderProcessGone(
        view: WebView,
        detail: RenderProcessGoneDetail,
    ): Boolean {
        fail(view)
        return true
    }

    private fun fail(view: WebView) {
        view.visibility = WebView.GONE
        state.failure = R.string.auth_login_load_failed
    }
}

private const val PROGRESS_DONE = 100
