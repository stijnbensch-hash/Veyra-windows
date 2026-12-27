package com.veyra.windows.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.HearingPreference
import com.veyra.windows.data.playback.IntroDbClient
import com.veyra.windows.data.playback.LoadedSubtitle
import com.veyra.windows.data.playback.PlaybackLanguage
import com.veyra.windows.data.playback.PlaybackLanguages
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.PlaybackSettings
import com.veyra.windows.data.playback.ResumeRule
import com.veyra.windows.data.playback.SkipSegment
import com.veyra.windows.data.playback.SkipSegmentLogic
import com.veyra.windows.data.playback.SkipSegmentType
import com.veyra.windows.data.playback.SubtitleMode
import com.veyra.windows.data.playback.SubtitleResult
import com.veyra.windows.data.playback.SubtitleService
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.lighting.HueMpvFrameSource
import com.veyra.windows.data.lighting.VeyraLights
import com.veyra.windows.data.playback.formatDelay
import com.veyra.windows.data.playback.formatPlaybackTime
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.simkl.SimklController
import com.veyra.windows.data.simkl.SimklRef
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktPlaybackScrobbler
import com.veyra.windows.data.trakt.TraktRef
import com.veyra.windows.playback.mpv.MpvEndReason
import com.veyra.windows.playback.mpv.MpvState
import com.veyra.windows.playback.mpv.MpvTrack
import com.veyra.windows.ui.VeyraTextField
import com.veyra.windows.playback.mpv.MpvController
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.VeyraPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class PlayerPanel { Audio, Subtitles, Settings }

/**
 * De videospeler (Apple: `PlayerScreen`, Google TV: `PlayerScreen`). Toont het beeld van libmpv en
 * daaroverheen de bediening: afspelen/pauzeren, vooruit/terug, tijdlijn met skipmarkers, volume,
 * taalkeuze (audio en ondertitels), online ondertitels met vertraging, instellingen van de speler
 * en de LGPL-melding van libmpv. Onderaan de aflevering volgt de volgende aflevering met een
 * aftelklok als die er is.
 */
@Composable
fun PlayerScreen(
    request: PlaybackRequest,
    settings: PlaybackSettings,
    onSettingsChange: (PlaybackSettings) -> Unit,
    progressStore: WatchProgressStore,
    historyStore: WatchHistoryStore,
    subtitleService: SubtitleService,
    introDb: IntroDbClient,
    nextEpisodeLabel: String?,
    onNextEpisode: (() -> Unit)?,
    onToggleFullscreen: (() -> Unit)? = null,
    trakt: TraktController? = null,
    simkl: SimklController? = null,
    kronix: KronixController? = null,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }

    var controller by remember { mutableStateOf<MpvController?>(null) }
    var startupError by remember { mutableStateOf<String?>(null) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var state by remember { mutableStateOf(MpvState()) }
    var prepared by remember { mutableStateOf(false) }
    var segments by remember { mutableStateOf<List<SkipSegment>>(emptyList()) }
    var loadedSubtitle by remember { mutableStateOf<LoadedSubtitle?>(null) }
    var onlineResults by remember { mutableStateOf<List<SubtitleResult>>(emptyList()) }
    var subtitleStatus by remember { mutableStateOf<String?>(null) }
    var searchingSubtitles by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<PlayerPanel?>(null) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteraction by remember { mutableIntStateOf(0) }
    var draggedFraction by remember { mutableStateOf<Float?>(null) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var ended by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showAttribution by remember { mutableStateOf(false) }
    var lastSavedAt by remember { mutableStateOf(0L) }
    var historyEventId by remember(request.contentId) { mutableStateOf<String?>(null) }
    val muted = remember { mutableStateOf(false) }
    // Snelheid en slaaptimer zoals Apple's spelerbalk (`VeyraVideoSleepTimer`, `VeyraNumberText`).
    var playbackRate by remember { mutableStateOf(1f) }
    var sleepChoice by remember { mutableStateOf(SleepChoice.Off) }
    var sleepExpired by remember { mutableStateOf(false) }
    var rateMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var fullscreenToggle by remember { mutableStateOf(false) }

    // Philips Hue-verlichting: de speler geeft elk ruw beeld door aan de beeldbron; de lichtsessie leest daar
    // hooguit 48×27 punten uit (zie Instellingen > Verlichting). Zonder koppeling of met de functie uit gebeurt er niets.
    val contentIdState = rememberUpdatedState(request.contentId)
    val lightSource = remember { HueMpvFrameSource { contentIdState.value } }
    val seekTo: (Double) -> Unit = { lightSource.pictureDidJump(); controller?.seekAbsolute(it) }
    val seekBy: (Double) -> Unit = { lightSource.pictureDidJump(); controller?.seekRelative(it) }

    val resumeAt = remember(request.contentId) { ResumeRule.startPosition(progressStore.entry(request.contentId)) }

    // Kijkvoortgang aan Trakt (Apple: `TraktPlaybackTracker`), alleen voor films en afleveringen
    // met een TMDB-id en niet voor live tv. [TraktController.scrobble] bewaakt de koppeling en de
    // schakelaar in Instellingen > Trakt.
    val scrobbleRef = remember(request.contentId, request.tmdbId, request.isEpisode, request.season, request.episode) {
        val tmdb = request.tmdbId
        if (request.isLive || tmdb == null || tmdb <= 0) {
            null
        } else {
            TraktRef(isEpisode = request.isEpisode, tmdbId = tmdb, season = request.season, number = request.episode)
        }
    }
    val scrobbler = remember(request.contentId) {
        val ref = scrobbleRef ?: return@remember null
        val controller = trakt
        TraktPlaybackScrobbler { action, progress ->
            if (controller != null && controller.linked) {
                scope.launch { runCatching { controller.scrobble(action, ref, request.title, progress) } }
            }
        }
    }
    // Kijkvoortgang aan Simkl (Apple: `SimklPlaybackTracker`): dezelfde toestandsmachine (start,
    // pause, stop) als Trakt. [SimklController.scrobble] bewaakt de koppeling, de schakelaar en
    // `media:write`; zonder die drie gaat er niets de deur uit. Simkl kent een titel aan IMDb of TMDB.
    val simklRef = remember(request.contentId, request.tmdbId, request.imdbId, request.isEpisode, request.season, request.episode) {
        if (request.isLive) {
            null
        } else {
            val tmdb = request.tmdbId?.takeIf { it > 0 }
            val imdb = request.imdbId?.trim()?.takeIf { it.isNotEmpty() }
            if (tmdb == null && imdb == null) {
                null
            } else {
                SimklRef(
                    isMovie = !request.isEpisode,
                    tmdbId = tmdb,
                    imdbId = imdb,
                    season = if (request.isEpisode) request.season else null,
                    number = if (request.isEpisode) request.episode else null,
                )
            }
        }
    }
    val simklScrobbler = remember(request.contentId) {
        val ref = simklRef ?: return@remember null
        val controller = simkl
        TraktPlaybackScrobbler { action, progress ->
            if (controller != null && controller.connected && controller.scrobbling && controller.canWrite) {
                scope.launch { runCatching { controller.scrobble(action, ref, progress) } }
            }
        }
    }

    // Kronix: de plek waar je pauzeert of stopt als tussenstand voor "Verder kijken" op een ander
    // toestel. Alleen films en afleveringen met een TMDB-identiteit; live tv telt niet mee.
    val publishKronixPosition: (Double, Double) -> Unit = { position, duration ->
        val id = request.contentId
        if (!request.isLive && duration > 0.0 && id.startsWith("tmdb:")) {
            kronix?.publishPosition(id, request.displayTitle, position * 100.0 / duration)
        }
    }

    fun saveProgress() {
        if (request.isLive) return
        val current = controller?.state?.value ?: return
        if (current.loaded && current.durationSeconds > 0) {
            progressStore.record(request, current.positionSeconds, current.durationSeconds)
            historyEventId?.let { historyStore.update(it, current.positionSeconds, current.durationSeconds) }
        }
    }

    val closePlayer: () -> Unit = {
        val snapshot = controller?.state?.value
        scrobbler?.finish(
            samplePosition = snapshot != null,
            time = snapshot?.positionSeconds ?: 0.0,
            duration = snapshot?.durationSeconds ?: 0.0,
        )
        simklScrobbler?.finish(
            samplePosition = snapshot != null,
            time = snapshot?.positionSeconds ?: 0.0,
            duration = snapshot?.durationSeconds ?: 0.0,
        )
        snapshot?.let { publishKronixPosition(it.positionSeconds, it.durationSeconds) }
        saveProgress()
        kronix?.onWatchStopped()
        onClose()
    }

    // Speler maken en bij het verlaten weer sluiten.
    DisposableEffect(Unit) {
        val created = MpvController.create { message -> startupError = message }
        controller = created
        created?.frameListener = { image ->
            scope.launch(Dispatchers.Main) { frame = image.asComposeImageBitmap() }
        }
        created?.rawFrameListener = { bytes, width, height, stride ->
            lightSource.onFrame(bytes, width, height, stride, contentIdState.value)
        }
        onDispose {
            VeyraLights.endPlayback()
            lightSource.detach()
            // Ook als de speler niet via de sluitknop weggaat (volgende aflevering), telt het
            // kijkmoment mee en gaat er een `stop` naar Trakt.
            val snapshot = created?.state?.value
            scrobbler?.finish(
                samplePosition = snapshot != null,
                time = snapshot?.positionSeconds ?: 0.0,
                duration = snapshot?.durationSeconds ?: 0.0,
            )
            simklScrobbler?.finish(
                samplePosition = snapshot != null,
                time = snapshot?.positionSeconds ?: 0.0,
                duration = snapshot?.durationSeconds ?: 0.0,
            )
            snapshot?.let { publishKronixPosition(it.positionSeconds, it.durationSeconds) }
            kronix?.onWatchStopped()
            created?.frameListener = null
            created?.rawFrameListener = null
            created?.loadedListener = null
            created?.endedListener = null
            created?.errorListener = null
            created?.close()
            controller = null
        }
    }

    // Toestand volgen en af en toe de voortgang bewaren.
    LaunchedEffect(controller) {
        val active = controller ?: return@LaunchedEffect
        active.state.collect { snapshot ->
            state = snapshot
            if (!request.isLive && snapshot.loaded && snapshot.durationSeconds > 0) {
                val now = System.currentTimeMillis()
                if (now - lastSavedAt >= 5_000L || (snapshot.paused && now - lastSavedAt >= 1_500L)) {
                    lastSavedAt = now
                    progressStore.record(request, snapshot.positionSeconds, snapshot.durationSeconds)
                    historyEventId?.let { historyStore.update(it, snapshot.positionSeconds, snapshot.durationSeconds) }
                }
                if (!snapshot.eofReached) {
                    if (snapshot.paused) {
                        scrobbler?.paused(snapshot.positionSeconds, snapshot.durationSeconds)
                        simklScrobbler?.paused(snapshot.positionSeconds, snapshot.durationSeconds)
                        publishKronixPosition(snapshot.positionSeconds, snapshot.durationSeconds)
                    } else if (!snapshot.buffering) {
                        scrobbler?.playing(snapshot.positionSeconds, snapshot.durationSeconds)
                        simklScrobbler?.playing(snapshot.positionSeconds, snapshot.durationSeconds)
                    }
                }
            }
        }
    }

    // Laden zodra de speler bestaat, en de gebeurtenissen aan de UI koppelen.
    LaunchedEffect(controller, request.contentId, request.source.url) {
        val active = controller ?: return@LaunchedEffect
        // Een nieuwe titel of zender: de lampen houden hun laatste kleur tot er nieuw beeld is (overdracht), daarna
        // wordt de sessie op het nieuwe beeld gezet. De eerste keer is de overdracht een lege no-op.
        VeyraLights.beginChannelHandoff()
        lightSource.pictureDidJump()
        VeyraLights.beginPlayback({ lightSource }, {
            val now = active.state.value
            now.loaded && !now.paused && !now.buffering && !now.eofReached
        })
        prepared = false
        segments = emptyList()
        loadedSubtitle = null
        onlineResults = emptyList()
        subtitleStatus = null
        ended = false
        countdown = null
        errorText = null
        playbackRate = 1f
        active.setProperty("speed", "1.0")

        active.loadedListener = { duration ->
            if (!prepared) {
                prepared = true
                scope.launch(Dispatchers.Main) {
                    applyInitialTracks(active, settings, request, duration, subtitleService) { loaded, results, status ->
                        loadedSubtitle = loaded
                        onlineResults = results
                        subtitleStatus = status
                    }
                    active.setSubtitleDelay(settings.subtitleDelaySeconds)
                }
                if (settings.onlineSkipMarkers && (request.tmdbId != null || !request.imdbId.isNullOrBlank())) {
                    scope.launch(Dispatchers.Main) {
                        val found = withContext(Dispatchers.IO) {
                            introDb.segments(
                                tmdbId = request.tmdbId,
                                imdbId = request.imdbId,
                                season = request.season,
                                episode = request.episode,
                                durationSeconds = duration.takeIf { it > 0 },
                            )
                        }
                        segments = found
                    }
                }
            }
        }
        active.endedListener = { reason, error ->
            scope.launch(Dispatchers.Main) {
                when (reason) {
                    MpvEndReason.Eof -> {
                        if (!request.isLive) {
                            val snapshot = active.state.value
                            scrobbler?.ended(snapshot.positionSeconds, snapshot.durationSeconds)
                            simklScrobbler?.ended(snapshot.positionSeconds, snapshot.durationSeconds)
                            progressStore.markFinished(request)
                            historyEventId?.let { id ->
                                val duration = progressStore.entry(request.contentId)?.durationSeconds ?: state.durationSeconds
                                historyStore.update(id, duration, duration, completed = true)
                            }
                            kronix?.onWatchStopped()
                        }
                        ended = true
                        // De slaaptimer blokkeert de volgende aflevering (Apple: `blocksAutoNext`).
                        if (onNextEpisode != null && nextEpisodeLabel != null && settings.autoNext &&
                            !sleepExpired && sleepChoice != SleepChoice.EndOfEpisode
                        ) {
                            countdown = settings.countdown
                        }
                    }
                    MpvEndReason.Error -> {
                        val snapshot = active.state.value
                        scrobbler?.failed(snapshot.positionSeconds, snapshot.durationSeconds)
                        simklScrobbler?.failed(snapshot.positionSeconds, snapshot.durationSeconds)
                        errorText = error?.message ?: "De speler gaf een fout."
                        ended = true
                    }
                    else -> Unit
                }
            }
        }
        active.errorListener = { mpvError ->
            scope.launch(Dispatchers.Main) {
                if (mpvError.code == com.veyra.windows.playback.mpv.LibMpv.ERROR_LOADING_FAILED) {
                    errorText = mpvError.message
                }
            }
        }
        historyEventId = if (request.isLive) null else historyStore.begin(request)
        active.load(request.source.url, request.source.headers, if (request.isLive) 0.0 else resumeAt)
        active.setVolume(settings.volume)
        panel = null
    }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    // Aftelklok voor de volgende aflevering.
    LaunchedEffect(countdown, ended, nextEpisodeLabel) {
        val current = countdown ?: return@LaunchedEffect
        if (current <= 0) {
            countdown = null
            onNextEpisode?.invoke()
        } else {
            delay(1_000)
            countdown = current - 1
        }
    }

    // Bediening wegklappen na drie seconden spelen, zoals Apple's `scheduleMacHide`/`scheduleHideControls`:
    // alleen terwijl het beeld echt speelt en de balk niet openstaat. Pauzeren toont hem meteen weer.
    val menuOpen = rateMenuOpen || sleepMenuOpen || moreMenuOpen
    LaunchedEffect(lastInteraction, controlsVisible, countdown, panel, menuOpen, state.paused, state.loaded, ended) {
        if (!controlsVisible || panel != null || countdown != null || menuOpen) return@LaunchedEffect
        if (!state.loaded || state.paused || ended) return@LaunchedEffect
        delay(3_000)
        controlsVisible = false
    }
    LaunchedEffect(state.paused, ended, panel, countdown) {
        if (state.paused || ended || panel != null || countdown != null) {
            controlsVisible = true
            lastInteraction += 1
        }
    }

    // Slaaptimer: na het gekozen aantal minuten pauzeert de speler (Apple: `VeyraVideoSleepTimer`).
    LaunchedEffect(sleepChoice) {
        val minutes = sleepChoice.minutes ?: return@LaunchedEffect
        delay(minutes * 60_000L)
        controller?.pause()
        sleepExpired = true
        sleepChoice = SleepChoice.Off
    }
    LaunchedEffect(state.paused) { if (!state.paused) sleepExpired = false }

    // Ondertitelvertraging doorgeven aan mpv zodra de instellingen veranderen.
    LaunchedEffect(settings.subtitleDelaySeconds, controller) {
        controller?.setSubtitleDelay(settings.subtitleDelaySeconds)
        loadedSubtitle?.let { loaded ->
            if (loaded.delaySeconds != settings.subtitleDelaySeconds) {
                loadedSubtitle = loaded.copy(delaySeconds = settings.subtitleDelaySeconds)
            }
        }
    }

    // Automatisch overslaan van een segment waarvoor de kijker dat aanzette.
    val activeSkip = SkipSegmentLogic.activeSegment(segments, state.positionSeconds, settings)
    LaunchedEffect(activeSkip?.key, settings.autoSkip) {
        val segment = activeSkip ?: return@LaunchedEffect
        if (SkipSegmentLogic.shouldAutoSkip(segment, settings)) {
            val end = segment.endSeconds
            if (end != null && end.isFinite() && end > state.positionSeconds + 0.5) {
                seekTo(end + 0.2)
            }
        }
    }

    // Toetsenbord: spatie pauzeert, pijlen spoelen en verstellen het geluid, Escape sluit.
    val onKey: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else {
            when (event.key) {
                Key.Spacebar -> {
                    controller?.togglePause()
                    lastInteraction += 1
                    controlsVisible = true
                    true
                }
                Key.DirectionLeft -> {
                    seekBy(-10.0)
                    true
                }
                Key.DirectionRight -> {
                    seekBy(10.0)
                    true
                }
                Key.DirectionUp -> {
                    controller?.setVolume(settings.volume + 5)
                    true
                }
                Key.DirectionDown -> {
                    controller?.setVolume(settings.volume - 5)
                    true
                }
                Key.Escape -> {
                    if (panel != null) panel = null else closePlayer()
                    true
                }
                else -> false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent(onKey)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        lastInteraction += 1
                        controlsVisible = true
                    }
                }
            },
    ) {
        // Het videobeeld, passend binnen het scherm.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size -> controller?.setRenderSize(size.width, size.height) },
            contentAlignment = Alignment.Center,
        ) {
            frame?.let { bitmap ->
                Image(
                    bitmap = bitmap,
                    contentDescription = request.displayTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
            if (frame == null && startupError == null && errorText == null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(38.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Bezig met laden…", color = VeyraColors.secondary, fontSize = 14.sp)
                }
            }
            if (state.buffering && frame != null && !state.paused) {
                CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(46.dp))
            }
            if (countdown != null) {
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .veyraCard(radius = 20.dp)
                        .padding(horizontal = 26.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Volgende aflevering", color = VeyraColors.cyan, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(nextEpisodeLabel ?: "", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text("Start over ${countdown ?: 0} s", color = VeyraColors.secondary, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        VeyraButton("Nu starten", {
                            countdown = null
                            onNextEpisode?.invoke()
                        })
                        VeyraButton("Annuleren", { countdown = null })
                    }
                }
            }
        }

        // Laadfouten en meldingen van de speler.
        val failure = startupError ?: (errorText ?: state.loadError)
        if (failure != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 520.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .veyraCard(radius = 18.dp)
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Afspelen lukte niet", style = MaterialTheme.typography.h4, color = Color.White)
                Spacer(Modifier.height(8.dp))
                Text(failure, color = VeyraColors.secondary, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    VeyraButton("Opnieuw proberen", {
                        val active = controller
                        if (active != null) {
                            errorText = null
                            active.load(request.source.url, request.source.headers, resumeAt)
                        }
                    })
                    VeyraButton("Sluiten", closePlayer)
                }
            }
        }

        // Onderaan: tijdlijn en knoppen, zoals Apple's spelerbalk (`MacPlayerSurface`/`VeyraPlayerChrome`):
        // geen bovenbalk, tijdlijn met de tijd links en rechts, en de knoppen in één rij eronder op een
        // verloop dat naar zwart loopt (zodat het beeld niet verspringt als de balk wijkt).
        if (controlsVisible || panel != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))))
                    .padding(horizontal = 18.dp)
                    .padding(top = 10.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (loadedSubtitle != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VeyraPill(text = "ONDERTITEL", color = VeyraColors.cyan)
                        Text(
                            text = "${loadedSubtitle?.displayName}${if (settings.subtitleDelaySeconds != 0.0) " · ${formatDelay(settings.subtitleDelaySeconds)}" else ""}",
                            color = Color.White.copy(alpha = 0.82f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                }
                val displayPosition = draggedFraction?.let { it * state.durationSeconds } ?: state.positionSeconds
                if (request.isLive) {
                    Text(
                        text = "Streampositie",
                        color = Color.White.copy(alpha = 0.70f),
                        fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.durationSeconds > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = formatPlaybackTime(displayPosition),
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        TimelineBar(
                            modifier = Modifier.weight(1f),
                            positionSeconds = state.positionSeconds,
                            durationSeconds = state.durationSeconds,
                            markers = SkipSegmentLogic.markers(segments, state.durationSeconds, settings),
                            onScrub = { fraction -> draggedFraction = fraction },
                            onSeek = { fraction -> seekTo(fraction * state.durationSeconds) },
                            onScrubEnd = { draggedFraction = null },
                        )
                        Text(
                            text = formatPlaybackTime(state.durationSeconds),
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Links alleen informatie (Apple: afleveringscode cyaan, LIVE in rood); rechts de ronde knoppen.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        request.episodeCode?.let { code ->
                            Text(
                                text = code,
                                color = VeyraColors.cyan,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        if (request.isLive) {
                            Text(
                                text = "LIVE",
                                color = VeyraColors.red,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))

                    PlayerIconButton(
                        description = if (state.paused || ended) "Afspelen" else "Pauzeren",
                        icon = if (state.paused || ended) Icons.Default.PlayArrow else Icons.Default.Pause,
                    ) {
                        if (ended && countdown == null) {
                            controller?.load(request.source.url, request.source.headers, 0.0)
                            ended = false
                        } else {
                            controller?.togglePause()
                        }
                        lastInteraction += 1
                        controlsVisible = true
                    }
                    PlayerIconButton("10 seconden terug", Icons.Default.Replay10) { seekBy(-10.0) }
                    PlayerIconButton("10 seconden vooruit", Icons.Default.Forward10) { seekBy(10.0) }
                    if (onNextEpisode != null && nextEpisodeLabel != null && ended) {
                        PlayerIconButton("Volgende aflevering", Icons.Default.SkipNext) { onNextEpisode() }
                    }

                    // Volume: op de Mac regelt het systeem het, op Windows hoort het bij de spelerbalk.
                    Text(
                        text = "−",
                        color = Color.White,
                        fontSize = 18.sp,
                        modifier = Modifier.clickable {
                            controller?.setVolume((settings.volume - 5).coerceIn(0, 150))
                            lastInteraction += 1
                        }.padding(horizontal = 4.dp),
                    )
                    Text(
                        text = "${settings.volume}%",
                        color = Color.White.copy(alpha = 0.86f),
                        fontSize = 12.sp,
                        modifier = Modifier.width(40.dp),
                    )
                    Text(
                        text = "+",
                        color = Color.White,
                        fontSize = 18.sp,
                        modifier = Modifier.clickable {
                            controller?.setVolume((settings.volume + 5).coerceIn(0, 150))
                            lastInteraction += 1
                        }.padding(horizontal = 4.dp),
                    )
                    PlayerIconButton(
                        description = if (muted.value) "Geluid aan" else "Geluid uit",
                        icon = if (muted.value) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                    ) {
                        muted.value = !muted.value
                        controller?.setMuted(muted.value)
                    }
                    PlayerIconButton("Audiotrack kiezen", Icons.Default.VolumeUp, active = panel == PlayerPanel.Audio) {
                        panel = if (panel == PlayerPanel.Audio) null else PlayerPanel.Audio
                    }
                    PlayerIconButton("Ondertitels", Icons.Default.Subtitles, active = panel == PlayerPanel.Subtitles) {
                        panel = if (panel == PlayerPanel.Subtitles) null else PlayerPanel.Subtitles
                    }
                    PlayerIconButton("Spelerinstellingen", Icons.Default.Settings, active = panel == PlayerPanel.Settings) {
                        panel = if (panel == PlayerPanel.Settings) null else PlayerPanel.Settings
                    }

                    // Afspeelsnelheid (Apple: menu 0,5×–2×, `VeyraNumberText.rate`).
                    Box {
                        PlayerTextButton(
                            text = formatRate(playbackRate),
                            description = "Afspeelsnelheid",
                            onClick = { rateMenuOpen = true },
                        )
                        DropdownMenu(expanded = rateMenuOpen, onDismissRequest = { rateMenuOpen = false }) {
                            for (rate in PLAYBACK_RATES) {
                                DropdownMenuItem(onClick = {
                                    rateMenuOpen = false
                                    playbackRate = rate
                                    controller?.setProperty("speed", rate.toString())
                                }) {
                                    Text(
                                        text = formatRate(rate),
                                        color = if (rate == playbackRate) VeyraColors.cyan else Color.White,
                                        fontSize = 14.sp,
                                    )
                                }
                            }
                        }
                    }

                    // Slaaptimer (Apple: `VeyraVideoSleepMenu`: uit, 15/30/60 min, na deze aflevering).
                    Box {
                        PlayerIconButton("Slaaptimer", Icons.Default.Bedtime, active = sleepChoice != SleepChoice.Off) {
                            sleepMenuOpen = true
                        }
                        DropdownMenu(expanded = sleepMenuOpen, onDismissRequest = { sleepMenuOpen = false }) {
                            for (choice in SleepChoice.entries.filter { it != SleepChoice.EndOfEpisode || (request.isEpisode && !request.isLive) }) {
                                DropdownMenuItem(onClick = {
                                    sleepMenuOpen = false
                                    sleepExpired = false
                                    sleepChoice = choice
                                    controller?.play()
                                }) {
                                    Text(
                                        text = if (choice == sleepChoice) "✓  ${choice.label}" else choice.label,
                                        color = if (choice == sleepChoice) VeyraColors.cyan else Color.White,
                                        fontSize = 14.sp,
                                    )
                                }
                            }
                        }
                    }

                    if (onToggleFullscreen != null) {
                        PlayerIconButton(
                            description = if (fullscreenToggle) "Volledig scherm sluiten" else "Volledig scherm",
                            icon = if (fullscreenToggle) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        ) {
                            fullscreenToggle = !fullscreenToggle
                            onToggleFullscreen()
                        }
                    }

                    Box {
                        PlayerIconButton("Meer", Icons.Default.MoreVert) { moreMenuOpen = true }
                        DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                            DropdownMenuItem(onClick = {
                                moreMenuOpen = false
                                showAttribution = true
                            }) {
                                Text("Over de speler (LGPL)", color = Color.White, fontSize = 14.sp)
                            }
                            if (onNextEpisode != null && nextEpisodeLabel != null) {
                                DropdownMenuItem(onClick = {
                                    moreMenuOpen = false
                                    countdown = null
                                    onNextEpisode()
                                }) {
                                    Text(
                                        text = countdown?.let { "Volgende aflevering over ${it}s" } ?: "Volgende aflevering",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                    )
                                }
                            }
                        }
                    }

                    PlayerIconButton("Sluiten", Icons.Default.Close) { closePlayer() }
                }

                if (activeSkip != null && !SkipSegmentLogic.shouldAutoSkip(activeSkip, settings)) {
                    val interaction = remember { MutableInteractionSource() }
                    val hovered by interaction.collectIsHoveredAsState()
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (hovered) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f), RoundedCornerShape(9.dp))
                            .border(1.5.dp, VeyraColors.cyan.copy(alpha = 0.90f), RoundedCornerShape(9.dp))
                            .hoverable(interaction)
                            .clickable(interactionSource = interaction, indication = null) {
                                val end = activeSkip.endSeconds
                                if (end != null && end.isFinite()) {
                                    seekTo(end + 0.2)
                                } else if (activeSkip.type == SkipSegmentType.Credits) {
                                    val duration = controller?.state?.value?.durationSeconds ?: 0.0
                                    if (duration > 0) seekTo(duration - 0.5)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(activeSkip.type.skipLabel, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Zijpanelen.
        when (panel) {
            PlayerPanel.Audio -> AudioPanel(
                tracks = state.audioTracks,
                selectedId = state.selectedAudioId,
                onSelect = { id -> controller?.selectAudio(id) },
            )
            PlayerPanel.Subtitles -> SubtitlePanel(
                tracks = state.subtitleTracks,
                selectedId = state.selectedSubtitleId,
                results = onlineResults,
                loaded = loadedSubtitle,
                status = subtitleStatus,
                searching = searchingSubtitles,
                settings = settings,
                onSelectEmbedded = { id -> controller?.selectSubtitle(id) },
                onSelectOnline = { result ->
                    val active = controller ?: return@SubtitlePanel
                    searchingSubtitles = true
                    subtitleStatus = null
                    scope.launch {
                        try {
                            val downloaded = withContext(Dispatchers.IO) {
                                subtitleService.download(result, active.state.value.durationSeconds.takeIf { it > 0 })
                            }
                            active.setSubtitleDelay(settings.subtitleDelaySeconds)
                            active.addSubtitle(downloaded.absolutePath, select = true)
                            loadedSubtitle = LoadedSubtitle(
                                path = downloaded.absolutePath,
                                result = result,
                                displayName = "${result.displayName} · ${result.name}",
                                language = result.language,
                                delaySeconds = settings.subtitleDelaySeconds,
                            )
                        } catch (failure: Exception) {
                            subtitleStatus = failure.message ?: "Ondertitel downloaden lukte niet."
                        } finally {
                            searchingSubtitles = false
                        }
                    }
                },
                onSearch = {
                    val active = controller ?: return@SubtitlePanel
                    searchingSubtitles = true
                    subtitleStatus = null
                    scope.launch {
                        try {
                            val found = withContext(Dispatchers.IO) {
                                subtitleService.search(request, settings.subtitleLanguage, request.source)
                            }
                            onlineResults = found
                            subtitleStatus = if (found.isEmpty()) "Geen ondertitels gevonden." else null
                        } catch (failure: Exception) {
                            subtitleStatus = failure.message ?: "Ondertitels zoeken lukte niet."
                        } finally {
                            searchingSubtitles = false
                        }
                    }
                },
                onToggleOff = { controller?.selectSubtitle(null) },
                onDelayChange = { delta ->
                    val next = (settings.subtitleDelaySeconds + delta).coerceIn(-60.0, 60.0)
                    onSettingsChange(settings.copy(subtitleDelaySeconds = next))
                },
                onResetDelay = { onSettingsChange(settings.copy(subtitleDelaySeconds = 0.0)) },
            )
            PlayerPanel.Settings -> PlayerSettingsPanel(
                settings = settings,
                onSettingsChange = onSettingsChange,
                onShowAttribution = { showAttribution = true },
            )
            null -> Unit
        }

        if (showAttribution) {
            AttributionDialog(onClose = { showAttribution = false })
        }
    }
}

/** Kiest na het laden de audiotrack en (ingebakken of online) ondertitel zoals Apple dat doet. */
private suspend fun applyInitialTracks(
    controller: MpvController,
    settings: PlaybackSettings,
    request: PlaybackRequest,
    durationSeconds: Double,
    subtitleService: SubtitleService,
    onSubtitle: (LoadedSubtitle?, List<SubtitleResult>, String?) -> Unit,
) {
    val snapshot = controller.state.value
    val audio = snapshot.audioTracks
    if (audio.isNotEmpty()) {
        val index = PlaybackLanguages.audioTrackIndex(audio.map { it.toDescriptor() }, settings)
        if (index != null && index in audio.indices) {
            controller.selectAudio(audio[index].id)
        }
    }
    val audioTrack = audio.firstOrNull { it.selected } ?: audio.firstOrNull()
    val embedded = snapshot.subtitleTracks
    val choice = PlaybackLanguages.subtitleChoice(embedded.map { it.toDescriptor() }, audioTrack?.toDescriptor(), settings)
    if (settings.subtitleMode == SubtitleMode.Off) {
        controller.selectSubtitle(null)
        onSubtitle(null, emptyList(), null)
        return
    }
    if (choice.trackIndex != null && choice.trackIndex in embedded.indices) {
        controller.selectSubtitle(embedded[choice.trackIndex].id)
        onSubtitle(null, emptyList(), null)
        return
    }
    if (settings.subtitleMode == SubtitleMode.ForcedOnly) {
        // Alleen verplichte ondertitels gevraagd; er is er geen: dan ook geen online zoektocht.
        controller.selectSubtitle(null)
        onSubtitle(null, emptyList(), null)
        return
    }
    if (!settings.hasSubtitleSource) {
        controller.selectSubtitle(null)
        onSubtitle(null, emptyList(), null)
        return
    }
    // Geen ingebakken ondertitel die past: zoek er online een en zet de beste op.
    try {
        val results = withContext(Dispatchers.IO) { subtitleService.search(request, settings.subtitleLanguage, request.source) }
        val best = results.firstOrNull { !it.forced } ?: results.firstOrNull()
        if (best == null) {
            controller.selectSubtitle(null)
            onSubtitle(null, emptyList(), "Geen online ondertitel gevonden.")
            return
        }
        val file = withContext(Dispatchers.IO) { subtitleService.download(best, durationSeconds.takeIf { it > 0 }) }
        controller.setSubtitleDelay(settings.subtitleDelaySeconds)
        controller.addSubtitle(file.absolutePath, select = true)
        onSubtitle(
            LoadedSubtitle(
                path = file.absolutePath,
                result = best,
                displayName = "${best.displayName} · ${best.name}",
                language = best.language,
                delaySeconds = settings.subtitleDelaySeconds,
            ),
            results,
            null,
        )
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        controller.selectSubtitle(null)
        onSubtitle(null, emptyList(), failure.message ?: "Ondertitel zoeken lukte niet.")
    }
}

/** De maten en het menu van Apple's spelerbalk (`MacPlayerSurface`). */
private val PLAYBACK_RATES = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private fun formatRate(rate: Float): String {
    val text = if (rate == rate.toInt().toFloat()) rate.toInt().toString() else rate.toString().replace('.', ',')
    return "$text×"
}

private enum class SleepChoice(val label: String, val minutes: Int?) {
    Off("Slaaptimer uit", null),
    Min15("Stopt na 15 min", 15),
    Min30("Stopt na 30 min", 30),
    Min60("Stopt na 60 min", 60),
    EndOfEpisode("Stopt na deze aflevering", null),
}

/**
 * Een knop in de spelerbalk zoals Apple's `MacPlayerControlButtonStyle`: minstens 34 × 32,
 * hoek 9, glasachtig wit (0,10; bij hover 0,22) met een dun wit kader, en bij `active`
 * (een open paneel) een cyaan kader.
 */
@Composable
private fun PlayerBarButton(
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .height(32.dp)
            .widthIn(min = 34.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = if (hovered) 0.22f else 0.10f), shape)
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) VeyraColors.cyan.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.16f),
                shape = shape,
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun PlayerIconButton(
    description: String,
    icon: ImageVector,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    PlayerBarButton(description = description, onClick = onClick, active = active) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun PlayerTextButton(
    text: String,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    PlayerBarButton(description = description, onClick = onClick, active = active) {
        Text(text = text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TimelineBar(
    positionSeconds: Double,
    durationSeconds: Double,
    markers: List<Pair<Double, Double>>,
    onScrub: (Float) -> Unit,
    onSeek: (Float) -> Unit,
    onScrubEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableStateOf(1f) }
    val fraction = if (durationSeconds > 0) (positionSeconds / durationSeconds).coerceIn(0.0, 1.0).toFloat() else 0f
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(26.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(widthPx) {
                detectTapGestures { offset -> onSeek((offset.x / widthPx).coerceIn(0f, 1f)) }
            }
            .pointerInput(widthPx) {
                detectDragGestures(
                    onDragStart = { offset -> onScrub((offset.x / widthPx).coerceIn(0f, 1f)) },
                    onDragEnd = { onScrubEnd() },
                    onDragCancel = { onScrubEnd() },
                ) { change, _ ->
                    val next = (change.position.x / widthPx).coerceIn(0f, 1f)
                    onScrub(next)
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val trackHeight = 4.dp.toPx()
            val centerY = size.height / 2f
            val radius = CornerRadius(trackHeight / 2f, trackHeight / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = radius,
            )
            if (durationSeconds > 0) {
                for ((start, end) in markers) {
                    val x = (start / durationSeconds).toFloat().coerceIn(0f, 1f) * size.width
                    val w = ((end - start) / durationSeconds).toFloat().coerceIn(0f, 1f) * size.width
                    if (w > 1f) {
                        drawRoundRect(
                            color = VeyraColors.amber.copy(alpha = 0.55f),
                            topLeft = Offset(x, centerY - trackHeight / 2f),
                            size = Size(w, trackHeight),
                            cornerRadius = radius,
                        )
                    }
                }
                drawRoundRect(
                    color = VeyraColors.cyan,
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(size.width * fraction, trackHeight),
                    cornerRadius = radius,
                )
                drawCircle(color = Color.White, radius = 6.dp.toPx(), center = Offset(size.width * fraction, centerY))
            }
        }
    }
}

@Composable
private fun SidePanel(modifier: Modifier, title: String, content: @Composable () -> Unit) {
    Column(
        modifier = modifier
            .padding(top = 70.dp, bottom = 110.dp, end = 18.dp)
            .width(340.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF0B1119).copy(alpha = 0.96f), RoundedCornerShape(18.dp))
            .border(0.5.dp, VeyraColors.cyan.copy(alpha = 0.32f), RoundedCornerShape(18.dp))
            .padding(18.dp),
    ) {
        Text(title, style = MaterialTheme.typography.h4, color = Color.White)
        Spacer(Modifier.height(12.dp))
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
private fun AudioPanel(tracks: List<MpvTrack>, selectedId: Int?, onSelect: (Int) -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        SidePanel(Modifier, "Audiotrack") {
            if (tracks.isEmpty()) {
                Text("Deze bron heeft geen aparte audiotracks.", color = VeyraColors.secondary, fontSize = 13.sp)
            }
            tracks.forEach { track ->
                PanelRow(text = track.displayName, selected = track.id == selectedId, onClick = { onSelect(track.id) })
            }
        }
    }
}

@Composable
private fun SubtitlePanel(
    tracks: List<MpvTrack>,
    selectedId: Int?,
    results: List<SubtitleResult>,
    loaded: LoadedSubtitle?,
    status: String?,
    searching: Boolean,
    settings: PlaybackSettings,
    onSelectEmbedded: (Int?) -> Unit,
    onSelectOnline: (SubtitleResult) -> Unit,
    onSearch: () -> Unit,
    onToggleOff: () -> Unit,
    onDelayChange: (Double) -> Unit,
    onResetDelay: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
    SidePanel(Modifier, "Ondertitels") {
        PanelRow(text = "Uit", selected = selectedId == null && loaded == null, onClick = onToggleOff)
        tracks.forEach { track ->
            PanelRow(text = track.displayName, selected = track.id == selectedId, onClick = { onSelectEmbedded(track.id) })
        }
        if (loaded != null) {
            Spacer(Modifier.height(2.dp))
            Text("Gekozen ondertitel", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(loaded.displayName, color = VeyraColors.cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Vertraging", color = VeyraColors.secondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(formatDelay(settings.subtitleDelaySeconds), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            VeyraButton("−0,5", { onDelayChange(-0.5) })
            VeyraButton("+0,5", { onDelayChange(0.5) })
        }
        if (settings.subtitleDelaySeconds != 0.0) {
            VeyraButton("Vertraging op 0 zetten", onResetDelay)
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VeyraButton(
                text = if (searching) "Zoeken…" else "Ondertitels zoeken (${settings.subtitleLanguage.label})",
                enabled = !searching,
                onClick = onSearch,
            )
        }
        if (settings.subtitleLanguage != PlaybackLanguage.Original) {
            Text("Zoekt op de ingestelde ondertiteltaal; wijzig die bij de spelerinstellingen.", color = VeyraColors.faint, fontSize = 11.sp, lineHeight = 15.sp)
        }
        status?.let { message ->
            Text(message, color = VeyraColors.amber, fontSize = 12.sp, lineHeight = 17.sp)
        }
        if (results.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text("Gevonden ondertitels", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            results.forEach { result ->
                Column(Modifier.fillMaxWidth()) {
                    PanelRow(
                        text = "${result.displayName} · ${result.provider.title}",
                        sub = result.name,
                        note = result.qualityNote,
                        selected = loaded?.result?.id == result.id,
                        onClick = { onSelectOnline(result) },
                    )
                }
            }
        }
    }
    }
}

@Composable
private fun PlayerSettingsPanel(
    settings: PlaybackSettings,
    onSettingsChange: (PlaybackSettings) -> Unit,
    onShowAttribution: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
    SidePanel(Modifier, "Spelerinstellingen") {
        Text("Ondertitels", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        SubtitleMode.entries.forEach { mode ->
            PanelRow(text = mode.label, selected = settings.subtitleMode == mode, onClick = { onSettingsChange(settings.copy(subtitleMode = mode)) })
        }
        Spacer(Modifier.height(4.dp))
        Text("Ondertiteltaal", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        PlaybackLanguage.entries.forEach { language ->
            PanelRow(text = language.label, selected = settings.subtitleLanguage == language, onClick = { onSettingsChange(settings.copy(subtitleLanguage = language)) })
        }
        Spacer(Modifier.height(4.dp))
        Text("Audiotaal", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        PlaybackLanguage.entries.forEach { language ->
            PanelRow(text = language.label, selected = settings.audioLanguage == language, onClick = { onSettingsChange(settings.copy(audioLanguage = language)) })
        }
        Spacer(Modifier.height(4.dp))
        Text("Slechthorenden", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        HearingPreference.entries.forEach { preference ->
            PanelRow(text = preference.label, selected = settings.subtitleHearing == preference, onClick = { onSettingsChange(settings.copy(subtitleHearing = preference)) })
        }
        Spacer(Modifier.height(4.dp))
        Text("Overslaan", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        PanelRow("Volgende aflevering automatisch", selected = settings.autoNext, onClick = { onSettingsChange(settings.copy(autoNext = !settings.autoNext)) })
        PanelRow("Aftelklok ${settings.countdown} s", selected = false, onClick = { onSettingsChange(settings.nextCountdown()) })
        PanelRow("Skipknoppen tonen", selected = settings.showSkipButtons, onClick = { onSettingsChange(settings.copy(showSkipButtons = !settings.showSkipButtons)) })
        PanelRow("Skipmarkers online ophalen", selected = settings.onlineSkipMarkers, onClick = { onSettingsChange(settings.copy(onlineSkipMarkers = !settings.onlineSkipMarkers)) })
        SkipSegmentType.entries.forEach { type ->
            PanelRow("${type.label} stil overslaan", selected = type.name in settings.autoSkip, onClick = { onSettingsChange(settings.togglingAutoSkip(type)) })
        }
        Spacer(Modifier.height(4.dp))
        Text("Ondertitelbronnen", color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        VeyraTextField(
            value = settings.openSubtitlesApiKey,
            onValueChange = { onSettingsChange(settings.copy(openSubtitlesApiKey = it.trim())) },
            placeholder = "OpenSubtitles API-sleutel",
            modifier = Modifier.fillMaxWidth(),
            isSecret = true,
        )
        VeyraTextField(
            value = settings.subDLKey,
            onValueChange = { onSettingsChange(settings.copy(subDLKey = it.trim())) },
            placeholder = "SubDL API-sleutel",
            modifier = Modifier.fillMaxWidth(),
            isSecret = true,
        )
        VeyraTextField(
            value = settings.subSourceKey,
            onValueChange = { onSettingsChange(settings.copy(subSourceKey = it.trim())) },
            placeholder = "SubSource API-sleutel",
            modifier = Modifier.fillMaxWidth(),
            isSecret = true,
        )
        VeyraTextField(
            value = settings.introDbApiKey,
            onValueChange = { onSettingsChange(settings.copy(introDbApiKey = it.trim())) },
            placeholder = "TheIntroDB API-sleutel (optioneel)",
            modifier = Modifier.fillMaxWidth(),
            isSecret = true,
        )
        Spacer(Modifier.height(4.dp))
        VeyraButton("Over de speler (LGPL)", onShowAttribution)
    }
    }
}

@Composable
private fun PanelRow(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    sub: String? = null,
    note: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    selected -> VeyraColors.cyan.copy(alpha = 0.18f)
                    hovered -> Color.White.copy(alpha = 0.07f)
                    else -> Color.Transparent
                },
                RoundedCornerShape(10.dp),
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = text,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.86f),
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!sub.isNullOrBlank()) {
            Spacer(Modifier.height(1.dp))
            Text(sub, color = VeyraColors.faint, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(note, color = VeyraColors.amber, fontSize = 11.sp)
        }
    }
}

@Composable
private fun AttributionDialog(onClose: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 620.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0B1119), RoundedCornerShape(18.dp))
                .border(0.5.dp, VeyraColors.cyan.copy(alpha = 0.34f), RoundedCornerShape(18.dp))
                .clickable(onClick = {})
                .padding(24.dp),
        ) {
            Text("Over de speler", style = MaterialTheme.typography.h3, color = Color.White)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Veyra speelt video met libmpv, de bibliotheek van mpv. libmpv-2.dll staat naast de app en is " +
                    "mpv samen met de FFmpeg-bibliotheken die erin zitten. mpv valt onder de GNU Lesser General " +
                    "Public License versie 2.1 of later; de FFmpeg erin onder versie 3 of later, zodat de bibliotheek " +
                    "als geheel onder LGPL-3.0 valt. De licentiebestanden staan naast de bibliotheek.",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Je mag libmpv-2.dll vervangen door een eigen bouwsel van een compatibele versie. Veyra " +
                    "gebruikt alleen de publieke C-API van libmpv. In de bibliotheek zitten onder hun eigen, met LGPL " +
                    "verenigbare licenties onder meer FFmpeg (LGPL-3.0+), libplacebo (LGPL-2.1+), libass (ISC), " +
                    "FreeType (FreeType-licentie), HarfBuzz (MIT), FriBidi (LGPL-2.1+), dav1d (BSD-2-Clause), " +
                    "libvpx (BSD-3-Clause), zimg (WTFPL), Little CMS (MIT), libarchive (BSD-2-Clause), libbluray " +
                    "(LGPL-2.1+), uchardet (MPL-1.1), LuaJIT (MIT), MuJS (ISC), libcurl (curl), libssh (LGPL-2.1) " +
                    "en SPIRV-Cross en shaderc (Apache-2.0).",
                color = VeyraColors.secondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
            Spacer(Modifier.height(16.dp))
            VeyraButton("Sluiten", onClose)
        }
    }
}
