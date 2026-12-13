package io.github.aedev.flow.auth.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import io.github.aedev.flow.auth.login.GoogleLoginActivity
import io.github.aedev.flow.auth.session.SessionState
import io.github.aedev.flow.data.local.AppFontPreferences
import io.github.aedev.flow.data.local.LocalDataManager
import io.github.aedev.flow.ui.startup.FlowTheme
import io.github.aedev.flow.ui.startup.themeSettings
import javax.inject.Inject

@AndroidEntryPoint
class YouTubeAccountActivity : ComponentActivity() {
    @Inject lateinit var appFontPreferences: AppFontPreferences

    private val viewModel: YouTubeAccountViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        edgeToEdgeLikeMain()
        val theme = LocalDataManager(applicationContext).themeSettings(appFontPreferences)
        setContent {
            val settings = theme.collectAsState(initial = null).value ?: return@setContent
            FlowTheme(settings) {
                AccountWindow {
                    val state = viewModel.state.collectAsStateWithLifecycle().value
                    LaunchedEffect(state) { if (state == SessionState.SignedOut) finish() }
                    YouTubeAccountScreen(
                        viewModel = viewModel,
                        state = state,
                        onBack = ::finish,
                        onSignInAgain = {
                            startActivity(Intent(this, GoogleLoginActivity::class.java))
                            finish()
                        },
                    )
                }
            }
        }
    }
}
