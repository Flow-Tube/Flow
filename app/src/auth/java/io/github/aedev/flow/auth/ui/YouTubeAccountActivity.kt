package io.github.aedev.flow.auth.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.aedev.flow.auth.account.YouTubeAccounts
import io.github.aedev.flow.auth.login.GoogleLoginActivity
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.data.local.AppFontPreferences
import io.github.aedev.flow.data.local.LocalDataManager
import io.github.aedev.flow.ui.startup.FlowTheme
import io.github.aedev.flow.ui.startup.themeSettings
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class YouTubeAccountActivity : ComponentActivity() {
    @Inject lateinit var accounts: YouTubeAccounts

    @Inject lateinit var appFontPreferences: AppFontPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val theme = LocalDataManager(applicationContext).themeSettings(appFontPreferences)
        setContent {
            val settings = theme.collectAsState(initial = null).value ?: return@setContent
            FlowTheme(settings) {
                val scope = rememberCoroutineScope()
                val state = accounts.state.collectAsStateWithLifecycle().value
                if (state == SessionState.SignedOut) {
                    finish()
                    return@FlowTheme
                }
                YouTubeAccountScreen(
                    state = state,
                    onBack = ::finish,
                    onSignInAgain = {
                        startActivity(Intent(this, GoogleLoginActivity::class.java))
                        finish()
                    },
                    onSignOut = { scope.launch { accounts.signOut() } },
                )
            }
        }
    }
}
