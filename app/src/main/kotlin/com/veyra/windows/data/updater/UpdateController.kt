package com.veyra.windows.data.updater

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.AppInfo
import kotlinx.coroutines.CancellationException
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** De toestand van de updatecontrole, gedeeld tussen de meldingsbalk en Instellingen > Over. */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val version: String) : UpdateUiState
    data class Available(
        val release: ReleaseInfo,
        val asset: ReleaseAsset,
        val skipped: Boolean = false,
    ) : UpdateUiState

    data class NoInstaller(val release: ReleaseInfo) : UpdateUiState
    data class Downloading(
        val release: ReleaseInfo,
        val asset: ReleaseAsset,
        val receivedBytes: Long,
        val totalBytes: Long,
    ) : UpdateUiState

    data class ReadyToInstall(val release: ReleaseInfo, val installer: File) : UpdateUiState
    data class Failed(val message: String) : UpdateUiState
}

/**
 * Houdt de updater-toestand bij voor de hele app: bij het opstarten controleren (als dat aan staat),
 * handmatig controleren, downloaden en de stille installatie starten. De netwerkkosten draaien op de
 * IO-dispatcher in [AppUpdater]; deze klasse is veilig vanuit Compose aan te roepen.
 */
class UpdateController(
    val currentVersion: String = AppInfo.VERSION,
    private val store: UpdaterStore = UpdaterStore(),
    private val updater: AppUpdater = AppUpdater(currentVersion = currentVersion),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    var state by mutableStateOf<UpdateUiState>(UpdateUiState.Idle)
        private set

    var autoCheck by mutableStateOf(store.load().autoCheck)
        private set

    val canInstall: Boolean get() = updater.canInstall()

    val skippedVersion: String? get() = store.load().skippedVersion

    fun changeAutoCheck(enabled: Boolean) {
        autoCheck = enabled
        store.setAutoCheck(enabled)
    }

    /** Controleert op een nieuwe versie. [manual] = true negeert een eerder overgeslagen versie. */
    suspend fun check(manual: Boolean = false) {
        if (state is UpdateUiState.Checking || state is UpdateUiState.Downloading) return
        state = UpdateUiState.Checking
        try {
            when (val result = updater.check()) {
                UpdateCheckResult.UpToDate -> {
                    store.recordCheck(clock())
                    state = UpdateUiState.UpToDate(currentVersion)
                }
                is UpdateCheckResult.Available -> {
                    store.recordCheck(clock())
                    val skipped = !manual && store.load().skippedVersion == result.release.version
                    state = UpdateUiState.Available(result.release, result.asset, skipped)
                }
                is UpdateCheckResult.NoInstaller -> {
                    store.recordCheck(clock())
                    state = UpdateUiState.NoInstaller(result.release)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            state = UpdateUiState.Failed(messageFor(error))
        }
    }

    /** Downloadt de installateur van de beschikbare versie en zet hem klaar om te installeren. */
    suspend fun download() {
        val available = state as? UpdateUiState.Available ?: return
        state = UpdateUiState.Downloading(
            release = available.release,
            asset = available.asset,
            receivedBytes = 0L,
            totalBytes = available.asset.sizeBytes ?: -1L,
        )
        try {
            val file = updater.download(available.asset) { received, total ->
                val current = state
                if (current is UpdateUiState.Downloading) {
                    state = current.copy(receivedBytes = received, totalBytes = total)
                }
            }
            store.skip(null)
            state = UpdateUiState.ReadyToInstall(available.release, file)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            state = UpdateUiState.Failed(messageFor(error))
        }
    }

    /**
     * Start de stille installatie en roept [onQuit] aan zodra de installateur loopt; de app sluit dan
     * en de installateur opent de nieuwe versie weer. Lukt starten niet, dan blijft de app open met
     * een melding en een knop naar de releasepagina.
     */
    fun installAndQuit(onQuit: () -> Unit) {
        val ready = state as? UpdateUiState.ReadyToInstall ?: return
        if (updater.launchInstaller(ready.installer)) {
            onQuit()
        } else if (!updater.canInstall()) {
            state = UpdateUiState.Failed("Bijwerken kan alleen op Windows. De installateur staat klaar in ${ready.installer.parent}.")
        } else {
            state = UpdateUiState.Failed("De installateur kon niet worden gestart. Open de releasepagina en installeer de nieuwe versie met de hand.")
        }
    }

    /** Slaat deze versie over: bij de volgende automatische controle blijft de meldingsbalk weg. */
    fun skip(release: ReleaseInfo) {
        store.skip(release.version)
        val current = state
        if (current is UpdateUiState.Available) {
            state = current.copy(skipped = true)
        }
    }

    /** Haalt een eerder overgeslagen versie weg, zodat de meldingsbalk weer kan verschijnen. */
    fun clearSkipped() {
        store.skip(null)
        val current = state
        if (current is UpdateUiState.Available && current.skipped) {
            state = current.copy(skipped = false)
        }
    }

    fun openReleasePage(release: ReleaseInfo? = null) {
        runCatching { updater.openReleasePage(release?.htmlUrl ?: AppInfo.RELEASES_URL) }
    }

    private fun messageFor(error: Throwable): String = when (error) {
        is UpdateCheckException -> error.message ?: "De updatecontrole lukte niet."
        is UnknownHostException, is ConnectException -> "Geen verbinding met GitHub. Controleer je netwerk en probeer het opnieuw."
        is SocketTimeoutException -> "GitHub reageert niet op tijd. Probeer het later opnieuw."
        else -> error.message?.takeIf { it.isNotBlank() } ?: "De updatecontrole lukte niet."
    }
}
