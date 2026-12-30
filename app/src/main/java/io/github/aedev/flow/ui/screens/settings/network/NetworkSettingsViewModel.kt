package io.github.aedev.flow.ui.screens.settings.network

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.StreamClient
import io.github.aedev.flow.data.local.VideoInstance
import io.github.aedev.flow.network.AppProxyConfig
import io.github.aedev.flow.network.AppProxyType
import io.github.aedev.flow.network.VpnStateMonitor
import io.github.aedev.flow.player.stream.instance.InstanceAnswer
import io.github.aedev.flow.player.stream.instance.InstanceApi
import io.github.aedev.flow.ui.screens.settings.SettingsViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The proxy form as typed, before it is validated and saved. */
@Immutable
data class ProxyDraft(
    val enabled: Boolean,
    val type: AppProxyType,
    val host: String,
    val port: String,
    val username: String,
    val password: String,
    val bypassOnVpn: Boolean = false,
) {
    val hostError: Boolean get() = enabled && host.isBlank()
    val portError: Boolean get() = enabled && port.toIntOrNull()?.let { it in PORT_RANGE } != true
    val valid: Boolean get() = !hostError && !portError

    fun toConfig(fallbackPort: Int) =
        AppProxyConfig(
            enabled = enabled,
            type = type,
            host = host.trim(),
            port = port.toIntOrNull() ?: fallbackPort,
            username = username.trim(),
            password = password,
            bypassOnVpn = bypassOnVpn,
        )

    companion object {
        val PORT_RANGE = 1..65535

        fun of(config: AppProxyConfig) =
            ProxyDraft(
                config.enabled,
                config.type,
                config.host,
                config.port.toString(),
                config.username,
                config.password,
                config.bypassOnVpn,
            )
    }
}

/**
 * Holds the proxy form while it is edited. Nothing reaches the network stack until [save], because a
 * half-typed host would otherwise reroute every request as each key is pressed.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NetworkSettingsViewModel
    @Inject
    constructor(
        private val preferences: PlayerPreferences,
        vpnStateMonitor: VpnStateMonitor,
    ) : SettingsViewModel() {
        private var savedPort = DEFAULT_PORT
        private val _saved = MutableStateFlow<ProxyDraft?>(null)
        private val _draft = MutableStateFlow<ProxyDraft?>(null)
        val saved: StateFlow<ProxyDraft?> = _saved.asStateFlow()
        val draft: StateFlow<ProxyDraft?> = _draft.asStateFlow()

        /** Whether a VPN is pausing the saved proxy right now. */
        val pausedByVpn: StateFlow<Boolean> =
            preferences.proxyConfig
                .distinctUntilChanged()
                .flatMapLatest { config -> if (config.watchesVpn()) vpnStateMonitor.vpnActive() else flowOf(false) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), false)

        init {
            viewModelScope.launch {
                val config = preferences.proxyConfig.first()
                savedPort = config.port
                _saved.value = ProxyDraft.of(config)
                _draft.value = ProxyDraft.of(config)
            }
        }

        val streamClient = preferences.streamClient.asState(StreamClient.AUTOMATIC)

        fun setStreamClient(client: StreamClient) = write { preferences.setStreamClient(client) }

        val videoInstance = preferences.videoInstance.asState(null)

        private val instanceApi = InstanceApi()
        private var instanceJob: Job? = null
        private val instanceCheckState = MutableStateFlow<InstanceCheck>(InstanceCheck.Idle)
        internal val instanceCheck: StateFlow<InstanceCheck> = instanceCheckState.asStateFlow()

        /** Plays a known video through [instance] and saves it when that works; otherwise says what is wrong. */
        internal fun checkInstance(
            instance: VideoInstance,
            onSaved: () -> Unit,
        ) {
            instanceJob?.cancel()
            instanceCheckState.value = InstanceCheck.Running
            instanceJob =
                viewModelScope.launch {
                    val problem = problemOf(instance)
                    if (problem == null) {
                        setVideoInstance(instance)
                        onSaved()
                    } else {
                        instanceCheckState.value = InstanceCheck.Problem(instance, problem)
                    }
                }
        }

        fun setVideoInstance(instance: VideoInstance?) {
            clearInstanceCheck()
            write { preferences.setVideoInstance(instance) }
        }

        fun clearInstanceCheck() {
            instanceJob?.cancel()
            instanceCheckState.value = InstanceCheck.Idle
        }

        private suspend fun problemOf(instance: VideoInstance): InstanceProblem? =
            when (val answer = instanceApi.ask(instance, CHECK_VIDEO_ID)) {
                is InstanceAnswer.Streams -> InstanceProblem.NOT_RELAYING.takeUnless { instanceApi.relays(answer.result) }
                is InstanceAnswer.Refused -> InstanceProblem.REFUSED
                InstanceAnswer.NoStreams -> InstanceProblem.NO_STREAMS
                InstanceAnswer.NotAnInstance -> InstanceProblem.NOT_AN_INSTANCE
                InstanceAnswer.Unreachable -> InstanceProblem.UNREACHABLE
            }

        fun edit(transform: (ProxyDraft) -> ProxyDraft) = _draft.update { it?.let(transform) }

        /** Saves the draft when it is valid; reports whether it was. */
        fun save(): Boolean {
            val current = _draft.value ?: return false
            if (!current.valid) return false
            val config = current.toConfig(savedPort)
            savedPort = config.port
            _saved.value = ProxyDraft.of(config)
            _draft.value = ProxyDraft.of(config)
            write { preferences.setProxyConfig(config) }
            return true
        }

        private companion object {
            const val DEFAULT_PORT = 8080

            /** YouTube's first video: short, public everywhere and never taken down. */
            const val CHECK_VIDEO_ID = "jNQXAC9IVRw"
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
