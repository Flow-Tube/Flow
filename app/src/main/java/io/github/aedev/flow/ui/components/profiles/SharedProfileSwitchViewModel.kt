package io.github.aedev.flow.ui.components.profiles

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel

/** The activity's [ProfileSwitchViewModel], the one whose [SwitchRefusals] the app shell shows. */
@Composable
internal fun sharedProfileSwitchViewModel(): ProfileSwitchViewModel {
    val activity = LocalContext.current as? ComponentActivity
    return if (activity != null) hiltViewModel(activity) else hiltViewModel()
}
