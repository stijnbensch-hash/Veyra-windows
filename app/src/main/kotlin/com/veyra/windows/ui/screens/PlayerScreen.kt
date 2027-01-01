package com.veyra.windows.ui.screens

import com.veyra.windows.data.TmdbClient
import com.veyra.windows.data.home.HomeGuideRow
import com.veyra.windows.data.iptv.ChannelHealthStore
import com.veyra.windows.data.iptv.IptvPlayback
import com.veyra.windows.data.iptv.LineRefused
import com.veyra.windows.data.iptv.LiveDropRecovery
import com.veyra.windows.data.iptv.LiveLoopDetector
import com.veyra.windows.data.iptv.LiveLoopRecovery
import com.veyra.windows.data.mdblist.MdbListController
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.veyra.windows.data.servers.PlayableSource
import com.veyra.windows.data.servers.SourceReliability
import com.veyra.windows.data.playback.SourceReturn
import com.veyra.windows.data.playback.StallSwitchPolicy
import com.veyra.windows.data.playback.StallTracker
import com.veyra.windows.playback.mpv.VideoFrameSink
import com.veyra.windows.ui.SubtitleAutoDelayEffect
import com.veyra.windows.ui.SubtitleAutoDelayState
import com.veyra.windows.ui.VideoFrameView
import com.veyra.windows.data.iptv.IptvProgramme
import com.veyra.windows.data.personal.WatchHistoryStore
import com.veyra.windows.data.playback.IntroDbClient
import com.veyra.windows.data.playback.NextEpisode
import com.veyra.windows.data.playback.LiveRefusalProbe
import com.veyra.windows.data.playback.LoadedSubtitle
import com.veyra.windows.data.playback.PlaybackLanguages
import com.veyra.windows.data.playback.PlaybackRequest
import com.veyra.windows.data.playback.PlaybackSettings
import com.veyra.windows.data.playback.ResumeRule
import com.veyra.windows.data.playback.SkipSegment
import com.veyra.windows.data.playback.SkipSegmentLogic
import com.veyra.windows.data.playback.SkipSegmentType
import com.veyra.windows.data.playback.StillWatchingRule
import com.veyra.windows.data.playback.SubtitleError
import com.veyra.windows.data.playback.SubtitleMode
import com.veyra.windows.data.playback.SubtitleProvider
import com.veyra.windows.data.playback.SubtitleHabit
import com.veyra.windows.data.playback.SubtitleMatch
import com.veyra.windows.data.playback.SubtitleSessionState
import com.veyra.windows.data.playback.TrackDescriptor
import com.veyra.windows.data.playback.SubtitleSyncStore
import com.veyra.windows.data.diagnostics.AppHealthLog
import com.veyra.windows.data.diagnostics.LiveFallbackKind
import com.veyra.windows.data.diagnostics.LiveMeasurementCenter
import com.veyra.windows.data.diagnostics.PlaybackEventMeter
import com.veyra.windows.data.diagnostics.PlaybackRestart
import com.veyra.windows.data.diagnostics.TechnicalEventCenter
import com.veyra.windows.data.diagnostics.TechnicalEventContract
import com.veyra.windows.data.playback.TrackMemoryStore
import com.veyra.windows.data.playback.SubtitleResult
import com.veyra.windows.data.playback.SubtitleService
import com.veyra.windows.data.playback.WatchProgressStore
import com.veyra.windows.data.lighting.HueAmbientProfile
import com.veyra.windows.data.lighting.HueLightSession
import com.veyra.windows.data.lighting.HueLightStore
import com.veyra.windows.data.lighting.HueMpvFrameSource
import com.veyra.windows.data.lighting.HueSettings
import com.veyra.windows.data.lighting.VeyraLights
import com.veyra.windows.data.lighting.activeProfile
import com.veyra.windows.data.lighting.apply
import com.veyra.windows.data.playback.AudioShaping
import com.veyra.windows.data.playback.formatDelay
import com.veyra.windows.data.playback.formatPlaybackTime
import com.veyra.windows.data.kronix.KronixController
import com.veyra.windows.data.simkl.SimklController
import com.veyra.windows.data.simkl.SimklRef
import com.veyra.windows.data.trakt.TraktController
import com.veyra.windows.data.trakt.TraktPlaybackScrobbler
import com.veyra.windows.data.trakt.TraktRef
import com.veyra.windows.playback.mpv.KeepAwake
import com.veyra.windows.playback.mpv.MpvEndReason
import com.veyra.windows.playback.mpv.MpvState
import com.veyra.windows.playback.mpv.MpvTrack
import com.veyra.windows.playback.mpv.MpvController
import com.veyra.windows.playback.mpv.MpvRecovery
import com.veyra.windows.playback.mpv.PlaybackVolume
import com.veyra.windows.playback.mpv.SingleConnectionReader
import com.veyra.windows.theme.VeyraColors
import com.veyra.windows.theme.veyraCard
import com.veyra.windows.ui.ProviderBusy
import com.veyra.windows.ui.VeyraButton
import com.veyra.windows.ui.WindowsCaptionButtons
import com.veyra.windows.ui.movesWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.ui.window.Dialog

/**
 * De videospeler (Apple: `VeyraPlayerScreen`/`VeyraPlayerChrome` op de Mac, `PlayerSubtitleControls`
 * op tvOS, Google TV: `PlayerScreen`). Toont het beeld van libmpv en daaroverheen de Mac-balk:
 * tijdlijn met skipmarkers, daaronder afspelen/pauzeren, 10 s terug/vooruit, Naar live, Terug naar de
 * vorige plek, Hoofdstukken, volledig scherm, het volume/mute-cluster (de gedocumenteerde
 * Windows-uitzondering), de uitklapmenu's voor ondertitels (met tweede ondertitel, vertraging en de
 * online zoeker in een eigen venster) en audio (met audiovertraging, nachtmodus, dialoog versterken
 * en meerkanaals naar stereo), Lampen (als Hue gekoppeld en aan staat), snelheid, slaaptimer, "Meer"
 * met de LGPL-melding en sluiten. De spelerkeuzes zelf staan op Instellingen > Afspelen, zoals bij
 * Apple. Onderaan de aflevering volgt de volgende aflevering met een aftelklok als die er is.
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
    /** Onthouden audiotaal en ondertitel per titel en de ondertitelgewoonte (Apple: `VeyraPlaybackChoiceMemory`). */
    trackMemory: TrackMemoryStore? = null,
    /** Welke verschuiving bij een release hoorde, voor het automatisch gelijkzetten van ondertitels. */
    subtitleSync: SubtitleSyncStore? = null,
    nextEpisodeLabel: String?,
    onNextEpisode: (() -> Unit)?,
    /** De knop "Volgende aflevering" komt zo in beeld: zoek de bron alvast (Apple: `NextEpisodeSourceResolver.prefetch`). */
    onPrepareNextEpisode: (() -> Unit)? = null,
    /** Er is doorgeklikt en de bron van de volgende aflevering wordt nog gezocht. */
    findingNextEpisode: Boolean = false,
    /** Een zender terug (-1) of verder (1) in de lijst waaruit gestart is; `null` als er niets te kiezen valt. */
    onChangeChannel: ((Int) -> Unit)? = null,
    /** Staat het venster systeem-volledig scherm (op de monitor of tv waar het venster staat)? */
    isFullscreen: Boolean = false,
    onToggleFullscreen: (() -> Unit)? = null,
    /** "Beeld in beeld": hetzelfde venster, klein en altijd bovenop. */
    isFloating: Boolean = false,
    onFloatingChange: (Boolean) -> Unit = {},
    onMoveWindow: (Float, Float) -> Unit = { _, _ -> },
    /** De vensterknoppen van de app (minimaliseren, maximaliseren/herstellen, sluiten) in een gewoon venster. */
    windowMaximized: Boolean = false,
    onMinimizeWindow: (() -> Unit)? = null,
    onToggleMaximizeWindow: (() -> Unit)? = null,
    onQuitApplication: (() -> Unit)? = null,
    trakt: TraktController? = null,
    simkl: SimklController? = null,
    kronix: KronixController? = null,
    onClose: () -> Unit,
    /**
     * Zoekt bij een mislukte live-zender dezelfde zender bij een andere aanbieder of op het
     * reserveadres (Apple: `LiveChannelFallbackResolver`). Nul als er geen andere weg is.
     */
    findLiveFallback: (suspend (PlaybackRequest, Set<String>) -> PlaybackRequest?)? = null,
    /**
     * Schakelt na herhaald haperen over naar een lichtere bron, op dezelfde plek. Geeft `true` als de
     * wissel is aangenomen (één keer per titel per app-sessie); `null` als er geen bronkeuze is.
     */
    onSwitchSource: ((PlayableSource, Double) -> Boolean)? = null,
    /** Zet de vorige bron terug op deze plek, omdat de andere niet speelt. */
    onReturnToSource: ((PlayableSource, Double) -> Unit)? = null,
    /** Meldt of de kijkbeurt uitgekeken is (>= 90% of het einde van het bestand), vóór `onClose`. */
    onFinishedWatching: (completed: Boolean) -> Unit = {},
    /** Eén technische afspeelmeting bij het sluiten van deze kijkbeurt (Apple: `VeyraTechnicalEvents`). */
    onMeasurement: ((com.veyra.windows.data.diagnostics.PlaybackMeasurement) -> Unit)? = null,
    /** Voor "Info" in het menu "Meer" (Apple: `VeyraLensSheet`): beschrijving, cast en cijfers van de titel. */
    infoClient: TmdbClient? = null,
    mdbList: MdbListController? = null,
    /** "Gids van favoriete zenders" bij een film of aflevering (Apple: `VeyraFavoriteGuideSheet`). */
    loadFavoriteGuide: (suspend () -> List<HomeGuideRow>)? = null,
    onPickFavorite: (HomeGuideRow, List<HomeGuideRow>) -> Unit = { _, _ -> },
) {
    val scope = rememberCoroutineScope()
    var reachedEof by remember { mutableStateOf(false) }
    // Bronbetrouwbaarheid (Apple: `SourceReliabilityStore`): één uitkomst per afspeelpoging.
    var loadStartedAt by remember { mutableStateOf(0L) }
    var outcomeRecorded by remember { mutableStateOf(false) }
    // De melding dat de speler zelf van bron wisselde, en de bron waar hij vandaan kwam (zie `SourceReturn`).
    var switchedNotice by remember { mutableStateOf<String?>(null) }
    var cameFrom by remember { mutableStateOf<SourceReturn?>(null) }
    var returnedFrom by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }

    var controller by remember { mutableStateOf<MpvController?>(null) }
    var startupError by remember { mutableStateOf<String?>(null) }
    val frames = remember { VideoFrameSink(scope) }
    var state by remember { mutableStateOf(MpvState()) }
    var prepared by remember { mutableStateOf(false) }
    var segments by remember { mutableStateOf<List<SkipSegment>>(emptyList()) }
    var loadedSubtitle by remember { mutableStateOf<LoadedSubtitle?>(null) }
    // Verschuiven in de speler hoort bij deze titel of serie; de verschuiving uit Instellingen komt eronder (Apple: per titel).
    var titleSubtitleDelay by remember(request.contentId) {
        mutableStateOf(if (request.isLive) 0.0 else trackMemory?.subtitleDelay(request.contentId) ?: 0.0)
    }
    val chosenSubtitleDelay = settings.subtitleDelaySeconds + titleSubtitleDelay
    val automaticSubtitleDelay = remember { SubtitleAutoDelayState() }
    SubtitleAutoDelayEffect(
        automatic = automaticSubtitleDelay,
        controller = controller,
        loaded = loadedSubtitle,
        enabled = settings.subtitleAutoSync && !request.isLive,
        sourceRelease = request.releaseName,
        manualDelay = chosenSubtitleDelay,
        memory = subtitleSync,
    )
    val automaticApplies = state.subtitleTracks.firstOrNull { it.id == state.selectedSubtitleId }?.external == true
    val subtitleDelay = chosenSubtitleDelay + if (automaticApplies) automaticSubtitleDelay.seconds else 0.0
    // Zodra de kijker zelf schuift is het geheel zijn keuze: wat Veyra erbij zette gaat daarin op.
    val chooseSubtitleDelay: (Double) -> Unit = { total ->
        titleSubtitleDelay = total - settings.subtitleDelaySeconds
        automaticSubtitleDelay.seconds = 0.0
        if (!request.isLive) trackMemory?.rememberSubtitleDelay(request.contentId, titleSubtitleDelay)
    }
    var onlineResults by remember { mutableStateOf<List<SubtitleResult>>(emptyList()) }
    var subtitleStatus by remember { mutableStateOf<String?>(null) }
    var searchingSubtitles by remember { mutableStateOf(false) }
    // De zijpanelen zijn vervangen door de uitklapmenu's van Apple's Mac-spelerbalk
    // (`VeyraPlayerChrome.swift`: `Menu` voor ondertitels en audiotracks) en één venster voor het
    // online zoeken, net als Apple's `OpenSubtitlesSearchView`.
    var audioMenuOpen by remember { mutableStateOf(false) }
    var subtitleMenuOpen by remember { mutableStateOf(false) }
    var showSubtitleSearch by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(false) }
    var showFavoriteGuide by remember { mutableStateOf(false) }
    // Zet de kijker de ondertitel uit, dan blijft hij de hele sessie uit, ook bij een automatisch
    // gestarte volgende aflevering of een herlaadbeurt (Apple, 25 december 2026).
    var subtitleSession by remember { mutableStateOf(SubtitleSessionState()) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteraction by remember { mutableIntStateOf(0) }
    // "Kijk je nog?": de klok telt vanaf de laatste handeling van de kijker en loopt door over
    // afleveringen die vanzelf starten (Apple: `VeyraPlaybackModel.startIdleMonitor`).
    var lastUserActivityAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var stillWatchingPrompt by remember { mutableStateOf(false) }
    var draggedFraction by remember { mutableStateOf<Float?>(null) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var ended by remember { mutableStateOf(false) }
    // De titel die in mpv geladen is. Bij een volgende aflevering loopt de aanvraag even voor op de speler; tot de nieuwe
    // geladen is, horen plek en duur nog bij de vorige.
    var openedContentId by remember { mutableStateOf<String?>(null) }
    // De kijker gaat door naar de volgende aflevering; deze is afgerond en krijgt geen kijkplek meer.
    var movingOn by remember(request.contentId) { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var showAttribution by remember { mutableStateOf(false) }
    // Bij een mislukte live-zender zoeken we eenmalig een andere weg naar dezelfde zender. De
    // geprobeerde adressen blijven in deze speler staan, zodat twee kapotte aanbieders niet
    // eindeloos heen en weer springen (Apple's `VeyraLiveFallbackTrail`).
    var fallbackInProgress by remember { mutableStateOf(false) }
    val triedLiveUrls = remember { HashSet<String>() }
    // Het lopende herstel van een zender; wie doorzapt wacht daar niet meer op.
    var recoveryJob by remember { mutableStateOf<Job?>(null) }
    // Net naar een andere zender gegaan: pas openen als de kijker even stilhoudt.
    var zapped by remember { mutableStateOf(false) }
    // Hoe vaak dezelfde zender al opnieuw gevraagd is na een weigering (Apple: `LiveRefusal.pause`).
    val liveRetryAttempts = remember { HashMap<String, Int>() }
    // Een zender zelf, tegenover een uitzending die je terugkijkt: die heeft een begin en een einde.
    val isChannel = request.isLive && !request.contentId.startsWith("live-catchup")
    val sourceUrl = rememberUpdatedState(request.source.url)
    // De plek waarop de verbinding is losgelaten (lang gepauzeerd, of geen antwoord op "Kijk je nog?").
    // Zolang dit gevuld is staat er niets open bij de bron; afspelen laadt hem hier opnieuw.
    var parkedAt by remember { mutableStateOf<Double?>(null) }
    val liveDrops = remember(request.contentId) { LiveDropRecovery() }
    val liveLoops = remember(request.contentId) { LiveLoopRecovery() }
    // Hoe vaak een film of aflevering te vroeg stopte, en waar.
    var earlyEnds by remember(request.contentId) { mutableIntStateOf(0) }
    var earlyEndAt by remember(request.contentId) { mutableStateOf(0.0) }
    // Wat Cortex over deze bron hoort (Apple: `VeyraPlaybackMeter`): één meting per bron, `null` als er niet gedeeld wordt.
    var playbackEvents by remember { mutableStateOf<PlaybackEventMeter?>(null) }
    val loadSource: (Double) -> Unit = { at ->
        val source = request.source
        val restart = when {
            errorText != null -> PlaybackRestart.Unknown
            // Losgelaten na een lange pauze, of nog eens vanaf het begin: dat vroeg de kijker zelf.
            parkedAt != null || reachedEof -> PlaybackRestart.ByDesign
            else -> PlaybackRestart.Unexpected
        }
        parkedAt = null
        errorText = null
        ended = false
        reachedEof = false
        prepared = false
        controller?.load(
            source.url,
            source.headers,
            if (isChannel) 0.0 else at,
            // Een film van een IPTV-aanbieder: springen mag daar nooit twee verbindingen tegelijk geven.
            oneConnection = source.isFromIptv && !isChannel && SingleConnectionReader.suits(source.url),
        )
        playbackEvents?.opened(restart)
    }
    // Voor het bolletje in de gids: of deze zender hier echt speelde.
    val noteChannel: (Boolean) -> Unit = { works ->
        if (isChannel) ChannelHealthStore.shared.note(request.source.url, works, keep = trackMemory != null)
    }
    // De tijd tot beeld telt vanaf de keuze van de zender, dus met het opzetten van de speler erbij.
    val isArchive = request.source.id.startsWith("live-catchup-")
    LaunchedEffect(request.contentId) {
        if (request.isLive) LiveMeasurementCenter.begin(request.contentId, isArchive) else LiveMeasurementCenter.finish()
    }
    // Speelt de bron waar de speler zelf naar wisselde niet, dan verder met de vorige. `true` als dat kon.
    val returnToPrevious: () -> Boolean = {
        val from = cameFrom
        val back = onReturnToSource
        if (from == null || back == null || from.targetId != request.source.id) {
            // Een tweede melding over de bron die al vervangen is, hoeft niets te doen.
            returnedFrom == request.source.id
        } else {
            cameFrom = null
            returnedFrom = request.source.id
            AppHealthLog.info("film of serie: de andere bron speelt niet, terug naar de vorige", "player")
            back(from.previous, from.positionSeconds)
            switchedNotice = SourceReturn.NOTICE
            true
        }
    }
    val attemptLiveFallback: (String) -> Unit = { message ->
        val resolver = findLiveFallback
        if (fallbackInProgress) {
            // Al bezig; een tweede foutmelding voor dezelfde stroom hoeft niets te doen.
        } else if (!request.isLive) {
            if (!returnToPrevious()) errorText = message
        } else {
            fallbackInProgress = true
            val failedUrl = request.source.url
            val neverPlayed = !prepared
            recoveryJob = scope.launch(Dispatchers.Main) {
                // De speler laat los voordat Veyra zelf gaat kijken wat er mis is.
                controller?.stop()
                // Een paneel dat nog geen plek vrij heeft, antwoordt soms met een foutstatus, een
                // lege verbinding, een tekst of een kort filmpje. Eerst even opnieuw vragen voordat
                // er naar een andere aanbieder wordt gesprongen (Apple: `HLSLiveSession.start`).
                val refusal = LiveRefusalProbe.examine(request.source.url, request.source.headers, viewing = controller?.viewing)
                LiveMeasurementCenter.failed(refusal?.outcomeWord(isArchive) ?: "unknown")
                val attempts = liveRetryAttempts[request.source.url] ?: 0
                val pause = refusal?.pauseAfterAttempts(attempts)
                if (refusal != null && pause != null) {
                    liveRetryAttempts[request.source.url] = attempts + 1
                    LiveMeasurementCenter.fallback(LiveFallbackKind.SameChannel)
                    delay(pause)
                    fallbackInProgress = false
                    if (parkedAt == null && sourceUrl.value == failedUrl) loadSource(0.0)
                } else if (resolver == null || request.source.url in triedLiveUrls) {
                    playbackEvents?.failed(refusal?.errorClass ?: "unknown")
                    if (neverPlayed && refusal?.isAboutAccount != true) noteChannel(false)
                    errorText = message
                    fallbackInProgress = false
                } else {
                    triedLiveUrls += request.source.url
                    playbackEvents?.failed(refusal?.errorClass ?: "unknown")
                    if (neverPlayed && refusal?.isAboutAccount != true) noteChannel(false)
                    val tried = triedLiveUrls.toSet()
                    val next = withContext(Dispatchers.IO) {
                        runCatching { resolver(request, tried) }.getOrNull()
                    }
                    fallbackInProgress = false
                    if (next == null) {
                        errorText = message
                    } else {
                        // De aanroeper zet de nieuwe bron; de laad-lus hieronder begint dan opnieuw.
                        errorText = null
                        prepared = false
                    }
                }
            }
        }
    }
    // Dezelfde zender opnieuw openen: eerst dicht, dan even rust, dan pas weer open.
    val reopenChannel: (Long) -> Unit = { pause ->
        if (!fallbackInProgress) {
            fallbackInProgress = true
            val url = request.source.url
            recoveryJob = scope.launch(Dispatchers.Main) {
                controller?.stop()
                delay(pause)
                fallbackInProgress = false
                if (parkedAt == null && sourceUrl.value == url) loadSource(0.0)
            }
        }
    }
    var lastSavedAt by remember { mutableStateOf(0L) }
    var measurementRecorder by remember {
        mutableStateOf<com.veyra.windows.data.diagnostics.PlaybackMeasurementRecorder?>(null)
    }
    var historyEventId by remember(request.contentId) { mutableStateOf<String?>(null) }
    val muted = remember { mutableStateOf(false) }
    // Snelheid en slaaptimer zoals Apple's spelerbalk (`VeyraVideoSleepTimer`, `VeyraNumberText`).
    var playbackRate by remember { mutableStateOf(1f) }
    // De volumestand van deze kijkbeurt (mpv krijgt hem meteen; Instellingen onthoudt hem). Lokaal
    // gehouden zodat snel achter elkaar indrukken (toetsherhaling of tikken op −/+) blijft optellen.
    var volume by remember { mutableIntStateOf(settings.volume) }
    var sleepChoice by remember { mutableStateOf(SleepChoice.Off) }
    var sleepExpired by remember { mutableStateOf(false) }
    var rateMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    var chaptersMenuOpen by remember { mutableStateOf(false) }
    var lightsMenuOpen by remember { mutableStateOf(false) }
    // "Terug naar ...": waar de kijker vandaan kwam bij een sprong van een minuut of meer (Apple: `noteJump`).
    var undoSeekPosition by remember { mutableStateOf<Double?>(null) }
    var undoSeekAt by remember { mutableStateOf(0L) }
    var seekRunOrigin by remember { mutableStateOf<Pair<Double, Long>?>(null) }
    // Haperen: de laatste sprong (tijdstip).
    var lastSeekAt by remember { mutableStateOf(0L) }

    // Philips Hue-verlichting: de speler geeft elk ruw beeld door aan de beeldbron; de lichtsessie leest daar
    // hooguit 48×27 punten uit (zie Instellingen > Verlichting). Zonder koppeling of met de functie uit gebeurt er niets.
    val contentIdState = rememberUpdatedState(request.contentId)
    val lightSource = remember { HueMpvFrameSource { contentIdState.value } }
    // De verlichtingsknoppen in het speler-menu (Apple: `VeyraHuePlayerMenu`): alleen als de functie aan
    // staat en de bridge gekoppeld is.
    val hueSettings by HueLightStore.settings.collectAsState()
    val hueCredentials by HueLightStore.credentials.collectAsState()
    val huePhase by HueLightSession.phase.collectAsState()
    val lightsAvailable = hueSettings.isEnabled && hueCredentials != null
    // Terug na een sprong: Apple's `noteJump` onthoudt de plek waar je vandaan kwam bij een sprong van
    // een minuut of meer, en zet hem na twintig seconden weg. Snel achter elkaar zoeken telt als één sprong.
    val noteJump: (Double) -> Unit = { target ->
        if (!request.isLive) {
            val now = System.currentTimeMillis()
            val origin = seekRunOrigin?.takeIf { now - it.second < 5_000L }?.first ?: state.positionSeconds
            seekRunOrigin = origin to now
            if (origin > 5.0 && abs(target - origin) >= 60.0) {
                undoSeekPosition = origin
                undoSeekAt = now
            }
        }
    }
    val seekTo: (Double) -> Unit = {
        lightSource.pictureDidJump(); noteJump(it)
        lastSeekAt = System.currentTimeMillis()
        controller?.seekAbsolute(it)
    }
    val seekBy: (Double) -> Unit = {
        lightSource.pictureDidJump()
        lastSeekAt = System.currentTimeMillis()
        controller?.seekRelative(it)
    }
    // Eén volumestap voor de balk, de pijltjestoetsen en de onthouden stand: de getoonde waarde
    // (`volume`) en mpv lopen zo nooit uiteen, en de grens is 130% (`PlaybackVolume.MAX`), wat mpv
    // zelf ook als maximum aanhoudt.
    val noteUserActivity: () -> Unit = {
        lastUserActivityAt = System.currentTimeMillis()
        if (stillWatchingPrompt) stillWatchingPrompt = false
    }
    val adjustVolume: (Int) -> Unit = { delta ->
        val next = PlaybackVolume.step(volume, delta)
        volume = next
        controller?.setVolume(next)
        if (next != settings.volume) onSettingsChange(settings.copy(volume = next))
        lastInteraction += 1
        noteUserActivity()
    }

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
        if (request.isLive || movingOn) return
        val current = controller?.state?.value ?: return
        if (current.loaded && current.durationSeconds > 0) {
            progressStore.record(request, current.positionSeconds, current.durationSeconds)
            historyEventId?.let { historyStore.update(it, current.positionSeconds, current.durationSeconds) }
        }
    }

    // Laat de verbinding met de bron los en onthoudt de plek; [togglePlay] gaat daar verder.
    val releaseConnection: () -> Unit = {
        val active = controller
        if (active != null && parkedAt == null) {
            saveProgress()
            parkedAt = active.state.value.positionSeconds
            active.stop()
        }
    }
    val togglePlay: () -> Unit = {
        val parked = parkedAt
        when {
            findingNextEpisode -> Unit
            parked != null -> {
                loadSource(parked)
                controller?.play()
            }
            ended && countdown == null -> {
                loadSource(0.0)
                controller?.play()
            }
            else -> controller?.togglePause()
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
        if (!movingOn) snapshot?.let { publishKronixPosition(it.positionSeconds, it.durationSeconds) }
        saveProgress()
        kronix?.onWatchStopped()
        val loaded = snapshot?.loaded == true && (snapshot.durationSeconds > 0 || reachedEof)
        val completed = !request.isLive && loaded &&
            (reachedEof || ResumeRule.isFinished(snapshot.positionSeconds, snapshot.durationSeconds))
        onFinishedWatching(completed)
        onClose()
    }

    // "Volgende aflevering" (Apple: `showNextEpisodeOverlay`): vanaf de laatste 5%, tijdens de aftiteling en na het einde.
    var nextOfferCancelled by remember(request.contentId) { mutableStateOf(false) }
    val goToNextEpisode: () -> Unit = {
        if (!findingNextEpisode && onNextEpisode != null) {
            countdown = null
            val active = controller
            // Wie doorklikt voor het einde heeft de aflevering gezien (Apple: `stopForDisappear(markWatched: true)`).
            if (!reachedEof && active != null) {
                val snapshot = active.state.value
                movingOn = true
                scrobbler?.ended(snapshot.durationSeconds, snapshot.durationSeconds)
                simklScrobbler?.ended(snapshot.durationSeconds, snapshot.durationSeconds)
                publishKronixPosition(snapshot.durationSeconds, snapshot.durationSeconds)
                progressStore.markFinished(request)
                historyEventId?.let { historyStore.update(it, snapshot.durationSeconds, snapshot.durationSeconds, completed = true) }
                kronix?.onWatchStopped()
                reachedEof = true
                ended = true
                // De oude bron gaat dicht voordat de volgende opengaat.
                active.stop()
            }
            onNextEpisode()
        }
    }
    // Het einde van een aflevering (Apple: `VeyraEpisodeCompletion`): aftellen, meteen door, of terug naar de afleveringen
    // als er niets volgt, als automatisch doorspelen uit staat, na "Annuleren" of als de slaaptimer afliep.
    val onEpisodeEnded: () -> Unit = {
        val advances = onNextEpisode != null && settings.autoNext && !nextOfferCancelled &&
            !sleepExpired && sleepChoice != SleepChoice.EndOfEpisode
        when {
            findingNextEpisode -> Unit
            !advances -> closePlayer()
            settings.nextEpisodeCountdown -> countdown = settings.countdown
            else -> goToNextEpisode()
        }
    }
    // De luisteraar op de speler wordt één keer gezet en moet toch de stand van nu zien.
    val episodeEnded = rememberUpdatedState(onEpisodeEnded)
    val cancelNextEpisode: () -> Unit = {
        nextOfferCancelled = true
        countdown = null
        if (ended) closePlayer()
    }

    // "Kijk je nog?": na vier uur zonder handeling vraagt de speler of er nog gekeken wordt; na
    // nog een minuut zonder antwoord stopt hij. De klok staat op de laatste handeling en wordt
    // niet gereset als een volgende aflevering vanzelf begint (Apple, 26 december 2026).
    LaunchedEffect(request.contentId) {
        while (true) {
            delay(StillWatchingRule.CHECK_INTERVAL_MS)
            val allowed = state.loaded && !ended && startupError == null && errorText == null &&
                (!request.isLive || !state.paused)
            when (StillWatchingRule.action(
                now = System.currentTimeMillis(),
                lastActivityAt = lastUserActivityAt,
                promptShown = stillWatchingPrompt,
                allowed = allowed,
            )) {
                StillWatchingRule.Action.Prompt -> stillWatchingPrompt = true
                StillWatchingRule.Action.Stop -> {
                    stillWatchingPrompt = false
                    // Pauzeren alleen hield de verbinding open, en bij een IPTV-aanbieder bleef er dan
                    // een kijker staan die er niet is.
                    releaseConnection()
                    // Apple's `stopForInactivity`: de speler blijft staan met de melding, zodat de
                    // kijker nog kan sluiten of opnieuw proberen in plaats van plots buiten beeld.
                    errorText = "Afspelen gestopt: geen reactie op \"Kijk je nog?\"."
                }
                StillWatchingRule.Action.None -> Unit
            }
        }
    }

    // Ook als de speler niet via de sluitknop weggaat, telt het kijkmoment mee en gaat er een `stop` naar Trakt. Altijd voor
    // de titel van nu: de speler kan intussen bij een volgende aflevering zijn.
    val onLeave: (MpvState?) -> Unit = { snapshot ->
        if (!movingOn) {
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
        }
        kronix?.onWatchStopped()
    }
    val leavePlayback = rememberUpdatedState(onLeave)

    // Speler maken en bij het verlaten weer sluiten.
    DisposableEffect(Unit) {
        val created = MpvController.create { message -> startupError = message }
        controller = created
        created?.let { frames.attach(it) }
        onDispose {
            measurementRecorder?.let { recorder ->
                val before = created?.state?.value
                if (before != null) {
                    recorder.onSnapshot(before.loaded, before.buffering, before.positionSeconds, before.durationSeconds)
                }
                if (recorder.endReasonWasUnknown()) recorder.noteEnd("stopped")
                onMeasurement?.invoke(recorder.finish())
                measurementRecorder = null
            }
            LiveMeasurementCenter.finish()
            playbackEvents?.finish()
            playbackEvents = null
            VeyraLights.endPlayback()
            lightSource.detach()
            leavePlayback.value(created?.state?.value)
            created?.frameListener = null
            created?.rawFrameListener = null
            frames.clear()
            created?.loadedListener = null
            created?.endedListener = null
            created?.errorListener = null
            created?.close()
            controller = null
        }
    }

    // De Hue-verlichting leest alleen ruwe pixels als er echt lampen meekijken; anders blijft het
    // Direct3D 11-pad volledig zero-copy zonder CPU-teruglezing.
    LaunchedEffect(controller, lightsAvailable) {
        val active = controller
        active?.rawFrameListener = if (lightsAvailable) { bytes, width, height, stride ->
            lightSource.onFrame(bytes, width, height, stride, contentIdState.value)
        } else {
            null
        }
    }

    // Toestand volgen en af en toe de voortgang bewaren.
    LaunchedEffect(controller, request.contentId) {
        val active = controller ?: return@LaunchedEffect
        active.state.collect { snapshot ->
            if (request.isLive && snapshot.pictureShown && !state.pictureShown) LiveMeasurementCenter.firstFrame()
            state = snapshot
            if (movingOn || openedContentId != request.contentId) return@collect
            measurementRecorder?.onSnapshot(snapshot.loaded, snapshot.buffering, snapshot.positionSeconds, snapshot.durationSeconds)
            playbackEvents?.observed(
                loaded = snapshot.loaded,
                pictureShown = snapshot.pictureShown,
                paused = snapshot.paused,
                buffering = snapshot.buffering,
                ended = snapshot.eofReached,
                failed = snapshot.loadError != null,
                // Wachten vlak na een sprong is zoeken en geen hapering.
                seeking = System.currentTimeMillis() - lastSeekAt < 10_000L,
            )
            if (!request.isLive && !outcomeRecorded && snapshot.loaded) {
                outcomeRecorded = true
                val elapsed = ((System.currentTimeMillis() - loadStartedAt) / 1000.0).coerceAtLeast(0.0)
                SourceReliability.record(request.source.originLabel, ok = true, startSeconds = elapsed)
            }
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

    // Haperen: drie keer stilvallen binnen tweeënhalve minuut schakelt één keer over naar een
    // lichtere bron (Apple: `offerAlternativeSourceIfStalling`). Alleen films en afleveringen uit
    // de bronkeuze; live tv houdt zijn eigen herstelpad.
    LaunchedEffect(controller, request.contentId, request.source.url) {
        val active = controller ?: return@LaunchedEffect
        if (request.isLive) return@LaunchedEffect
        val tracker = StallTracker()
        var wasPlaying = false
        var previousPosition = 0.0
        active.state.collect { snapshot ->
            val now = System.currentTimeMillis()
            if (abs(snapshot.positionSeconds - previousPosition) > 5.0) lastSeekAt = now
            previousPosition = snapshot.positionSeconds
            val playing = snapshot.loaded && !snapshot.paused && !snapshot.buffering && !snapshot.eofReached
            val buffering = snapshot.loaded && !snapshot.paused && snapshot.buffering
            val stalled = tracker.note(
                nowMs = now,
                startedAtMs = loadStartedAt,
                lastSeekAtMs = lastSeekAt,
                wasPlaying = wasPlaying,
                isBuffering = buffering,
            )
            if (stalled) {
                playbackEvents?.stalled()
                val alternative = StallSwitchPolicy.alternative(
                    sources = request.alternatives,
                    currentId = request.source.id,
                    currentSizeBytes = request.source.sizeBytes,
                )
                if (alternative != null && onSwitchSource?.invoke(alternative, snapshot.positionSeconds) == true) {
                    cameFrom = SourceReturn(request.source, snapshot.positionSeconds, alternative.id)
                    playbackEvents?.failed("timeout")
                    switchedNotice = "Haperde: verder met ${StallSwitchPolicy.label(alternative)}"
                }
            }
            wasPlaying = playing
        }
    }

    // Na een wissel: pas als de andere bron een paar tellen echt speelt is de vorige niet meer nodig. Komt er geen beeld, dan
    // gaat de speler terug; een fout loopt via `attemptLiveFallback`.
    LaunchedEffect(controller, cameFrom, request.source.id) {
        val active = controller ?: return@LaunchedEffect
        if (cameFrom?.targetId != request.source.id) return@LaunchedEffect
        var waited = 0L
        var playing = 0L
        while (true) {
            delay(250)
            val now = active.state.value
            when {
                now.loaded && now.paused -> continue
                now.loaded && !now.buffering -> playing += 250
                else -> {
                    playing = 0
                    waited += 250
                }
            }
            when (SourceReturn.step(waited, playing)) {
                SourceReturn.Step.Wait -> continue
                SourceReturn.Step.Settled -> cameFrom = null
                SourceReturn.Step.Back -> {
                    if (!outcomeRecorded) {
                        outcomeRecorded = true
                        SourceReliability.record(request.source.originLabel, ok = false)
                    }
                    returnToPrevious()
                }
            }
            return@LaunchedEffect
        }
    }

    // Een gepauzeerde IPTV-bron houdt zijn verbinding vast en telt bij de aanbieder als kijker (Apple:
    // `pauseReleaseAfter`). Na een kwartier laat Veyra los; afspelen gaat op dezelfde plek verder.
    LaunchedEffect(state.paused, state.loaded, request.source.url) {
        if (!state.paused || !state.loaded || !request.source.isFromIptv) return@LaunchedEffect
        delay(PAUSE_RELEASE_MS)
        releaseConnection()
    }

    // Een zender die hetzelfde fragment blijft herhalen geeft geen fout en geen haper; alleen de
    // speelpositie verraadt het (Apple: `LiveLoopGuard`). En wat hier echt speelt, kleurt het bolletje
    // in de gids.
    LaunchedEffect(controller, request.contentId, request.source.url) {
        val active = controller ?: return@LaunchedEffect
        if (!isChannel) return@LaunchedEffect
        val detector = LiveLoopDetector()
        var playingSince = 0L
        var noted = false
        while (true) {
            delay(2_000)
            val now = System.currentTimeMillis()
            val snapshot = active.state.value
            if (!snapshot.loaded || snapshot.paused || snapshot.buffering || snapshot.eofReached || fallbackInProgress) {
                detector.reset()
                playingSince = 0L
                continue
            }
            if (playingSince == 0L) playingSince = now
            if (!noted && now - playingSince >= 8_000L) {
                noted = true
                noteChannel(true)
            }
            if (detector.observe(snapshot.positionSeconds, now, playingSince)) {
                detector.reset()
                playingSince = 0L
                LiveMeasurementCenter.repeated()
                playbackEvents?.stalled()
                if (liveLoops.action(now) != null) {
                    reopenChannel(1_000L)
                } else {
                    attemptLiveFallback("Deze zender blijft op hetzelfde beeld staan.")
                }
            }
        }
    }

    // De melding over een bronwissel verdwijnt na tien seconden (Apple: `postSwitched`).
    LaunchedEffect(switchedNotice) {
        val notice = switchedNotice ?: return@LaunchedEffect
        delay(10_000)
        if (switchedNotice == notice) switchedNotice = null
    }

    // Laden zodra de speler bestaat, en de gebeurtenissen aan de UI koppelen.
    LaunchedEffect(controller, request.contentId, request.source.url) {
        val active = controller ?: return@LaunchedEffect
        outcomeRecorded = false
        // Een vorige afspeelbeurt (volgende aflevering) sluit eerst zijn eigen meting af.
        measurementRecorder?.let { previous ->
            val before = active.state.value
            previous.onSnapshot(before.loaded, before.buffering, before.positionSeconds, before.durationSeconds)
            if (previous.endReasonWasUnknown()) previous.noteEnd("stopped")
            onMeasurement?.invoke(previous.finish())
        }
        loadStartedAt = System.currentTimeMillis()
        LiveMeasurementCenter.playRequested()
        playbackEvents?.finish()
        playbackEvents = TechnicalEventCenter.beginPlayback(
            isLive = request.isLive,
            sourceKind = TechnicalEventContract.sourceKind(
                isLive = request.isLive,
                isIptv = request.source.isFromIptv,
                group = request.source.filterGroup,
                hasServer = request.source.serverId.isNotBlank(),
            ),
        )
        lastSeekAt = 0L
        measurementRecorder = com.veyra.windows.data.diagnostics.PlaybackMeasurementRecorder(
            kind = when {
                request.isLive -> "live"
                request.isEpisode -> "serie"
                else -> "film"
            },
            startedAt = loadStartedAt,
        ).also { recorder ->
            val current = active.state.value
            recorder.onSnapshot(current.loaded, current.buffering, current.positionSeconds, current.durationSeconds)
        }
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
        undoSeekPosition = null
        seekRunOrigin = null
        reachedEof = false
        ended = false
        countdown = null
        errorText = null
        playbackRate = 1f
        active.setProperty("speed", "1.0")
        // Buffering voor live tv (Apple: `IPTVBufferDurationOption`): een hogere stand houdt
        // meer live beeld klaar in mpv en start trager. Alleen voor live bronnen.
        if (request.isLive) {
            val seconds = IptvPlayback.settings.bufferDuration.seconds
            val ahead = if (seconds > 0) seconds else 1
            active.setProperty("cache-secs", ahead.toString())
            active.setProperty("demuxer-readahead-secs", ahead.toString())
        }

        val rememberedAudio = trackMemory?.audioLanguage(request.contentId)
        val rememberedSubtitle = trackMemory?.subtitleChoice(request.contentId)
        val habit = trackMemory?.habit()
        active.loadedListener = { duration ->
            if (!prepared) {
                prepared = true
                scope.launch(Dispatchers.Main) {
                    if (subtitleSession.shouldAutoSelect()) {
                        applyInitialTracks(
                            active, settings, request, duration, subtitleService,
                            rememberedAudio = rememberedAudio,
                            rememberedSubtitle = rememberedSubtitle,
                            habit = habit,
                        ) { loaded, results, status ->
                            loadedSubtitle = loaded
                            onlineResults = results
                            subtitleStatus = status
                        }
                    } else {
                        // De kijker zette de ondertitels in deze sessie uit: een nieuwe aflevering
                        // of herlaadbeurt zet geen spoor(ren) meer aan.
                        active.selectSubtitle(null)
                        loadedSubtitle = null
                        onlineResults = emptyList()
                        subtitleStatus = null
                    }
                    active.setSubtitleDelay(settings.subtitleDelaySeconds + titleSubtitleDelay)
                    active.applySubtitleAppearance(
                        settings.subtitleSize,
                        settings.subtitlePosition,
                        settings.subtitleBackground,
                        settings.subtitleShadow,
                    )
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
                        val last = active.state.value
                        // Een zender heeft geen einde: de aanbieder brak hem af.
                        if (isChannel) {
                            if (parkedAt == null && !fallbackInProgress) {
                                val pause = liveDrops.pauseAt(System.currentTimeMillis())
                                if (pause != null) reopenChannel(pause) else attemptLiveFallback("Deze zender valt steeds weg.")
                            }
                            return@launch
                        }
                        // De bron viel weg halverwege: verder op dezelfde plek, en zeker niet als uitgekeken tellen.
                        if (!request.isLive && MpvRecovery.endedEarly(last.positionSeconds, last.durationSeconds)) {
                            if (last.positionSeconds - earlyEndAt > 120.0) earlyEnds = 0
                            earlyEndAt = last.positionSeconds
                            earlyEnds += 1
                            val url = request.source.url
                            if (earlyEnds <= 2) {
                                delay(1_000L * earlyEnds)
                                if (parkedAt == null && sourceUrl.value == url) loadSource(last.positionSeconds)
                            } else {
                                val other = StallSwitchPolicy.alternative(
                                    sources = request.alternatives,
                                    currentId = request.source.id,
                                    currentSizeBytes = request.source.sizeBytes,
                                )
                                playbackEvents?.failed("network")
                                if (other != null && onSwitchSource?.invoke(other, last.positionSeconds) == true) {
                                    cameFrom = SourceReturn(request.source, last.positionSeconds, other.id)
                                    switchedNotice = "Viel weg: verder met ${StallSwitchPolicy.label(other)}"
                                } else {
                                    measurementRecorder?.noteEnd("error")
                                    errorText = "De bron viel weg voor het einde. Probeer het opnieuw of kies een andere bron."
                                }
                            }
                            return@launch
                        }
                        measurementRecorder?.noteEnd("eof")
                        reachedEof = true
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
                        if (request.isEpisode) episodeEnded.value()
                    }
                    MpvEndReason.Error -> {
                        measurementRecorder?.noteEnd("error")
                        // Bij een zender kijkt Veyra zelf nog wat er mis is; dan komt de oorzaak daarvandaan.
                        if (!request.isLive) playbackEvents?.failed(TechnicalEventContract.mpvErrorClass(error?.code ?: 0, error?.raw))
                        val snapshot = active.state.value
                        scrobbler?.failed(snapshot.positionSeconds, snapshot.durationSeconds)
                        simklScrobbler?.failed(snapshot.positionSeconds, snapshot.durationSeconds)
                        attemptLiveFallback(error?.message ?: "De speler gaf een fout.")
                        ended = true
                    }
                    else -> Unit
                }
            }
        }
        active.errorListener = { mpvError ->
            scope.launch(Dispatchers.Main) {
                if (mpvError.isLineBusy) {
                    // Er is niets geopend. Een andere bron of een nieuwe poging zou bij deze aanbieder weer een verbinding zijn.
                    AppHealthLog.info("aanbieder: er loopt al een verbinding, niets geopend", "player")
                    errorText = mpvError.message
                    if (mpvError.message != LineRefused.OVERTAKEN) ProviderBusy.show(mpvError.message)
                    return@launch
                }
                AppHealthLog.error("${if (request.isLive) "live" else "film of serie"}: speler meldt fout ${mpvError.code}", "player")
                if (mpvError.code == com.veyra.windows.playback.mpv.LibMpv.ERROR_LOADING_FAILED) {
                    measurementRecorder?.noteEnd("error")
                    if (!request.isLive) playbackEvents?.failed(TechnicalEventContract.mpvErrorClass(mpvError.code, mpvError.raw))
                    attemptLiveFallback(mpvError.message)
                    if (!request.isLive && !outcomeRecorded) {
                        outcomeRecorded = true
                        SourceReliability.record(request.source.originLabel, ok = false)
                    }
                }
            }
        }
        // Een volgende aflevering begint met haar eigen laadscherm, niet met het laatste beeld van de vorige.
        if (!request.isLive && openedContentId != null && openedContentId != request.contentId) frames.clear()
        // Een bronwissel houdt dezelfde kijkbeurt: geen tweede regel in de kijkgeschiedenis.
        if (request.isLive) {
            historyEventId = null
        } else if (historyEventId == null) {
            historyEventId = historyStore.begin(request)
        }
        // Teletekstpagina uit Instellingen > Live TV (Apple: `teletextPageOverride`, W1478).
        active.setTeletextPage(if (request.isLive) IptvPlayback.settings.teletextPageOverride else null)
        // Snel doorzappen opent alleen de zender waar de kijker stopt; elke zender ertussen zou bij de
        // aanbieder als een aparte verbinding tellen. Een volgende druk breekt deze wachttijd af.
        if (zapped) {
            zapped = false
            delay(ZAP_SETTLE_MS)
        }
        loadSource(if (request.isLive) 0.0 else (request.startAt ?: resumeAt))
        openedContentId = request.contentId
        active.play()
        active.setVolume(settings.volume)
        audioMenuOpen = false
        subtitleMenuOpen = false
        showSubtitleSearch = false
    }

    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }

    // Scherm en pc wakker houden zolang er beeld speelt: op een tv via HDMI mag het beeld na de
    // Windows-wachttijd niet in sluimerstand vallen. Bij pauzeren of sluiten gaat de vlag terug.
    val keepScreenAwake = state.loaded && !state.paused && !ended
    LaunchedEffect(keepScreenAwake) {
        if (keepScreenAwake) KeepAwake.hold() else KeepAwake.release()
    }
    DisposableEffect(Unit) { onDispose { KeepAwake.release() } }
    val fullscreenNow = rememberUpdatedState(isFullscreen)
    // De speler gaat dicht: het venster krijgt zijn gewone maat terug.
    DisposableEffect(Unit) { onDispose { onFloatingChange(false) } }

    // Apple's `IPTVChannelHealthStore`: zolang er gekeken wordt geen zendercontroles, zodat het
    // IPTV-paneel niet met een extra verbinding naast de start van de stream zit.
    DisposableEffect(Unit) {
        ChannelHealthStore.shared.beginPlayback()
        onDispose { ChannelHealthStore.shared.endPlayback() }
    }

    // Aftelklok voor de volgende aflevering.
    LaunchedEffect(countdown, ended, nextEpisodeLabel) {
        val current = countdown ?: return@LaunchedEffect
        if (current <= 0) {
            goToNextEpisode()
        } else {
            delay(1_000)
            countdown = current - 1
        }
    }

    // Bediening wegklappen na drie seconden spelen, zoals Apple's `scheduleMacHide`/`scheduleHideControls`:
    // alleen terwijl het beeld echt speelt en de balk niet openstaat. Pauzeren toont hem meteen weer.
    val menuOpen = rateMenuOpen || sleepMenuOpen || moreMenuOpen || audioMenuOpen || subtitleMenuOpen ||
        chaptersMenuOpen || lightsMenuOpen
    LaunchedEffect(lastInteraction, controlsVisible, countdown, menuOpen, showSubtitleSearch, state.paused, state.loaded, ended) {
        if (!controlsVisible || countdown != null || menuOpen || showSubtitleSearch) return@LaunchedEffect
        if (!state.loaded || state.paused || ended) return@LaunchedEffect
        delay(3_000)
        controlsVisible = false
    }
    LaunchedEffect(state.paused, ended, menuOpen, showSubtitleSearch, countdown) {
        if (state.paused || ended || menuOpen || showSubtitleSearch || countdown != null) {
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
    LaunchedEffect(subtitleDelay, controller) {
        controller?.setSubtitleDelay(subtitleDelay)
        loadedSubtitle?.let { loaded ->
            if (loaded.delaySeconds != subtitleDelay) loadedSubtitle = loaded.copy(delaySeconds = subtitleDelay)
        }
    }

    // Weergave van tekstondertitels (Apple: `SubtitleAppearanceSettingsView`): maat, plaatsing,
    // achtergrond en schaduw. mpv krijgt ze bij elke wijziging en zodra de speler klaar is.
    LaunchedEffect(settings.subtitleSize, settings.subtitlePosition, settings.subtitleBackground, settings.subtitleShadow, controller) {
        controller?.applySubtitleAppearance(
            settings.subtitleSize,
            settings.subtitlePosition,
            settings.subtitleBackground,
            settings.subtitleShadow,
        )
    }

    // Audiovertraging en geluidsvorming (Apple: `VeyraAudioDelay`, `VeyraSoundShaping`): de mpv-keten
    // opnieuw zetten zodra er iets verandert of een audiotrack met ander kanaalaantal gekozen wordt.
    LaunchedEffect(
        settings.audioDelayMs,
        settings.nightMode,
        settings.dialogueLift,
        settings.downmixStereo,
        settings.downmixLtRt,
        controller,
        state.loaded,
        state.selectedAudioId,
    ) {
        val active = controller ?: return@LaunchedEffect
        if (!state.loaded) return@LaunchedEffect
        active.setAudioDelay(settings.audioDelayMs / 1000.0)
        active.setAudioChannels(settings.downmixStereo)
        active.setAudioFilters(
            AudioShaping.af(
                channels = active.audioChannelCount(),
                nightMode = settings.nightMode,
                dialogueLift = settings.dialogueLift,
                downmixStereo = settings.downmixStereo,
                downmixLtRt = settings.downmixLtRt,
            ),
        )
    }

    // "Terug naar ..." verdwijnt na twintig seconden vanzelf (Apple: `undoSeekExpiry`).
    LaunchedEffect(undoSeekPosition, undoSeekAt) {
        val position = undoSeekPosition ?: return@LaunchedEffect
        delay(20_000)
        if (undoSeekPosition == position) {
            undoSeekPosition = null
            seekRunOrigin = null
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

    // Toetsenbord: spatie pauzeert, pijlen spoelen en verstellen het geluid, Escape sluit, en in
    // volledig scherm (op de tv) gaat Escape eerst terug naar het venster zoals Apple's speler en
    // Windows' eigen apps doen. Vooraf (`onPreviewKeyEvent`) zodat de toetsen ook werken als een
    // knop in de balk focus heeft; tijdens het online ondertitelvenster blijven de letters en
    // pijlen van het tekstveld werken.
    val canZap = isChannel && onChangeChannel != null
    // "Vorige zender" en "Volgende zender" (Apple: `changeLiveChannel`). Eerst laat de speler de huidige zender los,
    // zodat er bij de aanbieder nooit twee verbindingen naast elkaar staan.
    val changeChannel: (Int) -> Unit = { offset ->
        recoveryJob?.cancel()
        recoveryJob = null
        fallbackInProgress = false
        triedLiveUrls.clear()
        liveRetryAttempts.clear()
        zapped = true
        lastInteraction += 1
        controlsVisible = true
        controller?.stop()
        onChangeChannel?.invoke(offset)
    }
    val onKey: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { event ->
        if (event.type != KeyEventType.KeyDown) {
            false
        } else if (showSubtitleSearch && event.key != Key.Escape) {
            false
        } else {
            noteUserActivity()
            when (event.key) {
                Key.Spacebar -> {
                    togglePlay()
                    lastInteraction += 1
                    controlsVisible = true
                    true
                }
                // Bij een zender wisselen links en rechts van zender, bij al het andere spoelen ze (Apple:
                // `onMoveCommand` in `PlayerSubtitleControls`). Terugkijken is een opname en spoelt dus.
                Key.DirectionLeft -> {
                    if (!canZap) seekBy(-10.0) else if (!menuOpen) changeChannel(-1)
                    true
                }
                Key.DirectionRight -> {
                    if (!canZap) seekBy(10.0) else if (!menuOpen) changeChannel(1)
                    true
                }
                Key.PageDown -> {
                    if (canZap && !menuOpen) changeChannel(-1)
                    canZap
                }
                Key.PageUp -> {
                    if (canZap && !menuOpen) changeChannel(1)
                    canZap
                }
                Key.DirectionUp -> {
                    adjustVolume(5)
                    true
                }
                Key.DirectionDown -> {
                    adjustVolume(-5)
                    true
                }
                Key.Escape -> {
                    when {
                        showSubtitleSearch -> showSubtitleSearch = false
                        audioMenuOpen -> audioMenuOpen = false
                        subtitleMenuOpen -> subtitleMenuOpen = false
                        chaptersMenuOpen -> chaptersMenuOpen = false
                        lightsMenuOpen -> lightsMenuOpen = false
                        showAttribution -> showAttribution = false
                        isFloating -> onFloatingChange(false)
                        isFullscreen && onToggleFullscreen != null -> onToggleFullscreen()
                        else -> closePlayer()
                    }
                    true
                }
                else -> false
            }
        }
    }

    // Op de tv verdwijnt de cursor samen met de bedieningsbalk en blijft hij weg zolang er beeld
    // speelt; een beweging van de muis brengt hem en de balk meteen terug.
    val hiddenPointerIcon = remember {
        runCatching {
            val blank = java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)
            PointerIcon(java.awt.Toolkit.getDefaultToolkit().createCustomCursor(blank, java.awt.Point(0, 0), "veyra-hidden"))
        }.getOrDefault(PointerIcon.Default)
    }
    val hideCursor = !controlsVisible && state.loaded && !state.paused && !ended && !menuOpen &&
        !showSubtitleSearch && !showAttribution && countdown == null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent(onKey)
            .pointerHoverIcon(if (hideCursor) hiddenPointerIcon else PointerIcon.Default)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                        lastInteraction += 1
                        controlsVisible = true
                        noteUserActivity()
                    }
                }
            }
            // Het kleine venster heeft geen titelbalk: slepen aan het beeld verplaatst het.
            .then(if (isFloating) Modifier.movesWindow(onMoveWindow) else Modifier),
    ) {
        // Het videobeeld, passend binnen het scherm.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size -> controller?.setRenderSize(size.width, size.height) },
            contentAlignment = Alignment.Center,
        ) {
            val currentFrame = frames.frame
            VideoFrameView(
                frame = currentFrame,
                modifier = Modifier.fillMaxSize(),
            )
            if (currentFrame == null && startupError == null && errorText == null) {
                if (settings.introCard && !request.isLive) {
                    // Intro-kaart als laadscherm (Apple: `VeyraPlaybackIntroOverlay`): de regel met
                    // aflevering of jaar, de titel en een voortgangsring tot het eerste beeld er is.
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 40.dp)) {
                        val line = when {
                            request.isEpisode -> request.episodeCode.orEmpty()
                            request.year != null -> "${request.year} · FILM"
                            else -> "FILM"
                        }
                        Text(
                            text = line,
                            color = VeyraColors.cyan,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 3.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = request.seriesTitle?.takeIf { it.isNotBlank() } ?: request.title,
                            color = Color.White,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        if (request.isEpisode) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = request.title,
                                color = VeyraColors.secondary,
                                fontSize = 16.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Spacer(Modifier.height(22.dp))
                        CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(30.dp))
                    }
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(38.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Bezig met laden…", color = VeyraColors.secondary, fontSize = 14.sp)
                    }
                }
            }
            if ((state.buffering || fallbackInProgress) && currentFrame != null && !state.paused) {
                CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(46.dp))
            }
            if (findingNextEpisode) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = VeyraColors.cyan, modifier = Modifier.size(46.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("Volgende aflevering zoeken…", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // In een gewoon venster blijven de vensterknoppen zichtbaar over de speler, zoals Apple's
        // verkeerslichten in een niet-volledig-scherm venster; in volledig scherm en in "Beeld in
        // beeld" horen ze er niet. Slepen aan de bovenrand verplaatst het venster en dubbelklikken
        // vergroot of herstelt het, net als de sleepstrook van de kop.
        if (!isFullscreen && !isFloating) {
            // Een dunne donkere waas boven het beeld: de vensterknoppen zijn witte symbolen op een
            // doorzichtige achtergrond en zouden op een fel beeld anders wegvallen.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent))),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(36.dp)
                    .movesWindow(onMoveWindow)
                    .pointerInput(onToggleMaximizeWindow) {
                        detectTapGestures(onDoubleTap = { onToggleMaximizeWindow?.invoke() })
                    },
            )
            val minimize = onMinimizeWindow
            val toggleMaximize = onToggleMaximizeWindow
            val quit = onQuitApplication
            if (minimize != null && toggleMaximize != null && quit != null) {
                Box(modifier = Modifier.align(Alignment.TopEnd).zIndex(1f)) {
                    WindowsCaptionButtons(
                        isMaximized = windowMaximized,
                        onMinimize = minimize,
                        onToggleMaximize = toggleMaximize,
                        onClose = quit,
                    )
                }
            }
        }

        // Melding na een automatische bronwissel wegens haperen (Apple: "Haperde: verder met …").
        switchedNotice?.let { notice ->
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .veyraCard(radius = 16.dp)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("ANDERE BRON", color = VeyraColors.cyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(3.dp))
                Text(notice, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Laadfouten en meldingen van de speler.
        // Zolang er nog een poging loopt is er geen fout om te tonen.
        val failure = startupError ?: (errorText ?: state.loadError.takeUnless { fallbackInProgress })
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
                            noteUserActivity()
                            active.setTeletextPage(if (request.isLive) IptvPlayback.settings.teletextPageOverride else null)
                            // Verder waar het stopte, niet opnieuw vanaf het begin van deze kijkbeurt.
                            loadSource(parkedAt ?: state.positionSeconds.takeIf { it > 1.0 } ?: (request.startAt ?: resumeAt))
                            active.play()
                        }
                    })
                    VeyraButton("Sluiten", closePlayer)
                }
            }
        }

        // Onderaan: tijdlijn en knoppen, zoals Apple's spelerbalk (`MacPlayerSurface`/`VeyraPlayerChrome`):
        // geen bovenbalk, tijdlijn met de tijd links en rechts, en de knoppen in één rij eronder op een
        // verloop dat naar zwart loopt (zodat het beeld niet verspringt als de balk wijkt).
        if (isFloating && controlsVisible) {
            FloatingPlayerBar(
                title = request.title,
                playing = !state.paused && !ended,
                onTogglePlay = togglePlay,
                onFullscreen = onToggleFullscreen?.let { toggle ->
                    {
                        onFloatingChange(false)
                        scope.launch {
                            // Eerst krijgt het venster zijn gewone maat terug; stond het al op volledig scherm, dan is dit genoeg.
                            delay(300)
                            if (!fullscreenNow.value) toggle()
                        }
                    }
                },
                onReturn = { onFloatingChange(false) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        if (!isFloating && (controlsVisible || showSubtitleSearch)) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.90f))))
                    .padding(horizontal = 18.dp)
                    .padding(top = 10.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Programmatijdbalk van de livezender (Apple: `LivePlayerEPGTimeline`): alleen wat de
                // gids bij het openen van de speler al meegaf, nooit een netwerkverzoek tijdens het spelen.
                if (request.isLive && request.epgProgrammes.isNotEmpty()) {
                    LiveEpgTimeline(programmes = request.epgProgrammes)
                }
                val displayPosition = draggedFraction?.let { it * state.durationSeconds } ?: state.positionSeconds
                if (state.durationSeconds > 0) {
                    // Apple toont "Streampositie" alleen als er ook echt een tijdlijn is.
                    if (request.isLive) {
                        Text(
                            text = "Streampositie",
                            color = Color.White.copy(alpha = 0.70f),
                            fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = formatPlaybackTime(displayPosition),
                            color = Color.White,
                            style = playerClockStyle,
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
                            style = playerClockStyle,
                        )
                    }
                }
                // Hoever de kijker achterloopt bij een zender met een tijdsvenster (Apple: `model.behindLive`).
                // mpv kent geen aparte live-rand; het einde van het venster is de dichtstbijzijnde maat.
                val liveBehind = if (request.isLive && state.durationSeconds > 0) {
                    (state.durationSeconds - state.positionSeconds).coerceAtLeast(0.0)
                } else {
                    null
                }
                val canSeek = state.durationSeconds > 0
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Links alleen informatie (Apple: afleveringscode cyaan, LIVE in rood, "N s achter"
                    // oranje bij meer dan 5 seconden achterstand); rechts de ronde knoppen.
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        request.episodeCode?.let { code ->
                            Text(
                                text = code,
                                color = VeyraColors.cyan,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        if (liveBehind != null && liveBehind > 5.0) {
                            Text(
                                text = "${liveBehind.roundToInt()} s achter",
                                color = VeyraColors.orange,
                                fontSize = 14.sp,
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

                    if (canZap) {
                        PlayerIconButton("Vorige zender", Icons.Default.SkipPrevious) { changeChannel(-1) }
                    }
                    PlayerIconButton(
                        description = if (state.paused || ended || parkedAt != null) "Afspelen" else "Pauzeren",
                        icon = if (state.paused || ended || parkedAt != null) Icons.Default.PlayArrow else Icons.Default.Pause,
                    ) {
                        togglePlay()
                        lastInteraction += 1
                        controlsVisible = true
                    }
                    if (canZap) {
                        PlayerIconButton("Volgende zender", Icons.Default.SkipNext) { changeChannel(1) }
                    }
                    // ±10 s: verborgen bij een livezender zonder tijdsvenster (Apple: `if !isLive || stepsLive`),
                    // uitgeschakeld als er niets te zoeken valt (Apple: `.disabled(!macCanSeek && !stepsLive)`).
                    if (!request.isLive || canSeek) {
                        PlayerIconButton("10 seconden terug", Icons.Default.Replay10, enabled = canSeek) { seekBy(-10.0) }
                        PlayerIconButton("10 seconden vooruit", Icons.Default.Forward10, enabled = canSeek) { seekBy(10.0) }
                    }
                    // "Naar live" alleen als er echt iets te doen is (Apple: `behind >= 3` seconden).
                    // mpv kent geen aparte live-rand; bij een zender met een tijdsvenster is de duur het
                    // einde ervan en zoeken we tot één seconde daarvan, net achter de live-rand.
                    if (liveBehind != null && liveBehind >= 3.0) {
                        PlayerTextButton(
                            text = "Naar live",
                            description = "Naar live",
                            onClick = { seekTo((state.durationSeconds - 1.0).coerceAtLeast(0.0)) },
                        )
                    }
                    // "Terug naar ..." na een sprong van een minuut of meer (Apple: `undoSeekPosition`).
                    undoSeekPosition?.let { position ->
                        PlayerIconButton(
                            description = "Terug naar ${formatPlaybackTime(position)}",
                            icon = Icons.AutoMirrored.Filled.Undo,
                        ) {
                            undoSeekPosition = null
                            seekRunOrigin = null
                            lightSource.pictureDidJump()
                            controller?.seekAbsolute(position)
                        }
                    }
                    // Hoofdstukken (Apple: menu met "tijd · titel"; alleen als de bron meer dan één hoofdstuk heeft).
                    if (state.chapters.isNotEmpty()) {
                        Box {
                            PlayerIconButton("Hoofdstukken", Icons.AutoMirrored.Filled.FormatListBulleted, active = chaptersMenuOpen) {
                                chaptersMenuOpen = !chaptersMenuOpen
                            }
                            DropdownMenu(expanded = chaptersMenuOpen, onDismissRequest = { chaptersMenuOpen = false }) {
                                state.chapters.forEach { chapter ->
                                    DropdownMenuItem(onClick = {
                                        chaptersMenuOpen = false
                                        seekTo(chapter.startSeconds)
                                    }) {
                                        Text(
                                            text = "${formatPlaybackTime(chapter.startSeconds)} · ${chapter.title}",
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    PlayerIconButton("Beeld in beeld", Icons.Default.PictureInPictureAlt) { onFloatingChange(true) }
                    if (onToggleFullscreen != null) {
                        PlayerIconButton(
                            description = if (isFullscreen) "Volledig scherm sluiten" else "Volledig scherm",
                            icon = if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                        ) {
                            onToggleFullscreen()
                        }
                    }

                    // Volume/mute-cluster: de enige bewuste afwijking van Apple's Mac-balk, die geen
                    // volumeknoppen heeft omdat macOS het geluid via de systeemtoetsen en AirPlay regelt.
                    // Op Windows is er geen systeembreed volumekanaal voor een libmpv-app, dus de kijker
                    // verstelt hier het volume van de speler zelf (−5/+5, percentage en dempen).
                    Text(
                        text = "−",
                        color = Color.White,
                        fontSize = 18.sp,
                        modifier = Modifier.clickable {
                            adjustVolume(-5)
                        }.padding(horizontal = 4.dp),
                    )
                    Text(
                        text = "${volume}%",
                        color = Color.White.copy(alpha = 0.86f),
                        fontSize = 12.sp,
                        modifier = Modifier.width(40.dp),
                    )
                    Text(
                        text = "+",
                        color = Color.White,
                        fontSize = 18.sp,
                        modifier = Modifier.clickable {
                            adjustVolume(5)
                        }.padding(horizontal = 4.dp),
                    )
                    PlayerIconButton(
                        description = if (muted.value) "Geluid aan" else "Geluid uit",
                        icon = if (muted.value) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                    ) {
                        muted.value = !muted.value
                        controller?.setMuted(muted.value)
                    }
                    // Ondertitels (Apple's Mac-balk: `Menu` met Uit, de sporen, de tweede ondertitel en
                    // de online zoeker; de vertraging staat eronder, zoals Apple's schuifregelaar in de
                    // ondertitelinstellingen).
                    Box {
                        PlayerIconButton("Ondertitels", Icons.Default.Subtitles, active = subtitleMenuOpen) {
                            subtitleMenuOpen = !subtitleMenuOpen
                        }
                        DropdownMenu(expanded = subtitleMenuOpen, onDismissRequest = { subtitleMenuOpen = false }) {
                            SubtitleMenuContent(
                                tracks = state.subtitleTracks,
                                selectedId = state.selectedSubtitleId,
                                secondaryId = state.secondarySubtitleId,
                                loaded = loadedSubtitle,
                                delaySeconds = subtitleDelay,
                                automatic = automaticApplies && abs(automaticSubtitleDelay.seconds) >= 0.05,
                                onSelectEmbedded = { id ->
                                    subtitleMenuOpen = false
                                    subtitleSession = subtitleSession.afterUserChoice()
                                    controller?.selectSubtitle(id)
                                    if (!request.isLive) {
                                        val chosen = state.subtitleTracks.firstOrNull { it.id == id }
                                        if (chosen != null) {
                                            trackMemory?.recordSubtitleChosen(
                                                contentId = request.contentId,
                                                language = chosen.language ?: "",
                                                audioLanguage = state.audioTracks
                                                    .firstOrNull { it.id == state.selectedAudioId }?.language,
                                            )
                                        }
                                    }
                                },
                                onSelectSecond = { id ->
                                    subtitleMenuOpen = false
                                    controller?.selectSecondSubtitle(id)
                                },
                                onToggleOff = {
                                    subtitleMenuOpen = false
                                    subtitleSession = subtitleSession.afterUserTurnedOff()
                                    controller?.selectSubtitle(null)
                                    if (!request.isLive) {
                                        trackMemory?.recordSubtitleChosen(
                                            contentId = request.contentId,
                                            language = null,
                                            audioLanguage = state.audioTracks
                                                .firstOrNull { it.id == state.selectedAudioId }?.language,
                                        )
                                    }
                                },
                                onOpenSearch = {
                                    subtitleMenuOpen = false
                                    showSubtitleSearch = true
                                },
                                onDelayChange = { delta -> chooseSubtitleDelay((subtitleDelay + delta).coerceIn(-60.0, 60.0)) },
                                onResetDelay = { chooseSubtitleDelay(0.0) },
                            )
                        }
                    }

                    // Audiotrack, audiovertraging en geluidsvorming (Apple's Mac-balk: `Menu` met de
                    // audiotracks, `VeyraAudioDelayMenu` en `VeyraSoundShapingRows`).
                    Box {
                        PlayerIconButton("Audiospoor", Icons.Default.VolumeUp, active = audioMenuOpen) {
                            audioMenuOpen = !audioMenuOpen
                        }
                        DropdownMenu(expanded = audioMenuOpen, onDismissRequest = { audioMenuOpen = false }) {
                            AudioMenuContent(
                                tracks = state.audioTracks,
                                selectedId = state.selectedAudioId,
                                settings = settings,
                                onSelect = { id ->
                                    audioMenuOpen = false
                                    controller?.selectAudio(id)
                                    if (!request.isLive) {
                                        val chosen = state.audioTracks.firstOrNull { it.id == id }
                                        val activeSubtitle = if (state.selectedSubtitleId == null) {
                                            null
                                        } else {
                                            state.subtitleTracks.firstOrNull { it.id == state.selectedSubtitleId }?.language
                                                ?: loadedSubtitle?.language
                                        }
                                        val elapsed = if (loadStartedAt > 0) {
                                            System.currentTimeMillis() - loadStartedAt
                                        } else {
                                            0L
                                        }
                                        trackMemory?.recordAudioChosen(
                                            contentId = request.contentId,
                                            language = chosen?.language,
                                            subtitleLanguage = activeSubtitle,
                                            storeLanguage = elapsed > 4_000L,
                                        )
                                    }
                                },
                                onSettingsChange = onSettingsChange,
                            )
                        }
                    }

                    // Lampen (Apple: `VeyraHuePlayerMenu`): alleen met een gekoppelde en ingeschakelde bridge.
                    if (lightsAvailable) {
                        Box {
                            PlayerIconButton("Lampen", Icons.Default.Lightbulb, active = lightsMenuOpen) {
                                lightsMenuOpen = !lightsMenuOpen
                            }
                            DropdownMenu(expanded = lightsMenuOpen, onDismissRequest = { lightsMenuOpen = false }) {
                                LightsMenuContent(
                                    hue = hueSettings,
                                    running = huePhase.isRunning,
                                    onProfile = { profile -> HueLightStore.update { it.apply(profile) } },
                                    onBrightness = { level -> HueLightStore.update { it.copy(maxBrightness = level) } },
                                    onResume = {
                                        lightsMenuOpen = false
                                        VeyraLights.resumePlayback({ lightSource }, {
                                            val now = controller?.state?.value
                                            now != null && now.loaded && !now.paused && !now.buffering && !now.eofReached
                                        })
                                    },
                                    onRelease = {
                                        lightsMenuOpen = false
                                        HueLightSession.stopByViewer()
                                    },
                                )
                            }
                        }
                    }

                    // Afspeelsnelheid (Apple: menu 0,5×–2×, `VeyraNumberText.rate`).
                    Box {
                        PlayerTextButton(
                            text = formatRate(playbackRate),
                            description = "Afspeelsnelheid",
                            onClick = { rateMenuOpen = true },
                        )
                        DropdownMenu(expanded = rateMenuOpen, onDismissRequest = { rateMenuOpen = false }) {
                            // Apple: `maxSupportedRate` is 1 op de live-route; een levende zender zonder
                            // tijdsvenster houdt dus alleen 1× over.
                            val allowedRates = PLAYBACK_RATES.filter { it <= if (request.isLive && !canSeek) 1f else 2f }
                            for (rate in allowedRates) {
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
                                    if (parkedAt != null) togglePlay() else controller?.play()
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

                    // Meer: "Volgende aflevering" (Apple's Mac-balk) en de LGPL-melding van libmpv.
                    Box {
                        PlayerIconButton("Meer", Icons.Default.MoreVert, active = moreMenuOpen) { moreMenuOpen = true }
                        DropdownMenu(expanded = moreMenuOpen, onDismissRequest = { moreMenuOpen = false }) {
                            DropdownMenuItem(onClick = {
                                moreMenuOpen = false
                                showInfo = true
                            }) {
                                Text("Info", color = Color.White, fontSize = 14.sp)
                            }
                            if (!request.isLive && loadFavoriteGuide != null) {
                                DropdownMenuItem(onClick = {
                                    moreMenuOpen = false
                                    showFavoriteGuide = true
                                }) {
                                    Text("Gids van favoriete zenders", color = Color.White, fontSize = 14.sp)
                                }
                            }
                            if (onNextEpisode != null && request.isEpisode) {
                                DropdownMenuItem(enabled = !findingNextEpisode, onClick = {
                                    moreMenuOpen = false
                                    goToNextEpisode()
                                }) {
                                    Column {
                                        Text("Volgende aflevering", color = Color.White, fontSize = 14.sp)
                                        nextEpisodeLabel?.let {
                                            Text(it, color = VeyraColors.secondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                            DropdownMenuItem(onClick = {
                                moreMenuOpen = false
                                showAttribution = true
                            }) {
                                Text("Over de speler (LGPL)", color = Color.White, fontSize = 14.sp)
                            }
                        }
                    }

                    PlayerIconButton("Sluiten", Icons.Default.Close) { closePlayer() }
                }
            }
        }

        // Overslaan en "Volgende aflevering" staan rechtsonder, ook als de balk weg is, en mogen samen in beeld (Apple:
        // `activeSkipSegment` en `nextEpisodeOverlayButton`).
        val nearEpisodeEnd = ended || activeSkip?.type == SkipSegmentType.Credits ||
            NextEpisode.nearEnd(state.positionSeconds, state.durationSeconds)
        val offersNext = onNextEpisode != null && request.isEpisode && nearEpisodeEnd && !nextOfferCancelled &&
            !findingNextEpisode && failure == null && !isFloating
        LaunchedEffect(offersNext, request.contentId) { if (offersNext) onPrepareNextEpisode?.invoke() }
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = if (controlsVisible) 132.dp else 40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (activeSkip != null && !ended && !isFloating && !SkipSegmentLogic.shouldAutoSkip(activeSkip, settings)) {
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
            if (offersNext) {
                if (countdown != null) {
                    PlayerIconButton("Aftellen stoppen", Icons.Default.Close) { cancelNextEpisode() }
                }
                val interaction = remember { MutableInteractionSource() }
                val hovered by interaction.collectIsHoveredAsState()
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Color.Black.copy(alpha = if (hovered) 0.72f else 0.58f), RoundedCornerShape(percent = 50))
                        .border(1.5.dp, VeyraColors.cyan.copy(alpha = if (hovered) 1f else 0.7f), RoundedCornerShape(percent = 50))
                        .hoverable(interaction)
                        .clickable(interactionSource = interaction, indication = null) { goToNextEpisode() }
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Default.SkipNext, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    Text(
                        text = countdown?.let { "Volgende aflevering over ${it}s" } ?: "Volgende aflevering",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Online ondertitels zoeken (Apple: `OpenSubtitlesSearchView` als sheet; hier een venster).
        if (showSubtitleSearch) {
            OnlineSubtitleDialog(
                onActivity = noteUserActivity,
                results = onlineResults,
                loaded = loadedSubtitle,
                status = subtitleStatus,
                searching = searchingSubtitles,
                languageLabel = settings.subtitleLanguage.label,
                onSearch = {
                    noteUserActivity()
                    val active = controller ?: return@OnlineSubtitleDialog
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
                onSelect = { result ->
                    noteUserActivity()
                    val active = controller ?: return@OnlineSubtitleDialog
                    searchingSubtitles = true
                    subtitleStatus = null
                    scope.launch {
                        try {
                            val downloaded = withContext(Dispatchers.IO) {
                                subtitleService.download(result, active.state.value.durationSeconds.takeIf { it > 0 })
                            }
                            active.setSubtitleDelay(subtitleDelay)
                            active.addSubtitle(downloaded.absolutePath, select = true)
                            subtitleSession = subtitleSession.afterUserChoice()
                            loadedSubtitle = LoadedSubtitle(
                                path = downloaded.absolutePath,
                                result = result,
                                displayName = "${result.displayName} · ${result.name}",
                                language = result.language,
                                delaySeconds = subtitleDelay,
                            )
                            if (!request.isLive) {
                                val current = active.state.value
                                trackMemory?.recordSubtitleChosen(
                                    contentId = request.contentId,
                                    language = result.language,
                                    audioLanguage = current.audioTracks
                                        .firstOrNull { it.id == current.selectedAudioId }?.language,
                                )
                            }
                        } catch (failure: Exception) {
                            subtitleStatus = failure.message ?: "Ondertitel downloaden lukte niet."
                        } finally {
                            searchingSubtitles = false
                        }
                    }
                },
                onDismiss = { noteUserActivity(); showSubtitleSearch = false },
            )
        }

        if (showInfo) {
            PlayerInfoDialog(request, infoClient, mdbList, onActivity = noteUserActivity, onDismiss = { showInfo = false })
        }
        val favoriteGuide = loadFavoriteGuide
        if (showFavoriteGuide && favoriteGuide != null) {
            FavoriteGuideDialog(
                load = favoriteGuide,
                onActivity = noteUserActivity,
                onPick = { row, rows ->
                    showFavoriteGuide = false
                    // De titel netjes afsluiten en de bron loslaten voordat de zender opengaat.
                    saveProgress()
                    leavePlayback.value(controller?.state?.value)
                    movingOn = true
                    controller?.stop()
                    onPickFavorite(row, rows)
                },
                onDismiss = { showFavoriteGuide = false },
            )
        }

        if (showAttribution) {
            AttributionDialog(onActivity = noteUserActivity, onClose = { showAttribution = false })
        }

        // "Kijk je nog?" (Apple: `MacPlayerView` / `VeyraPlayerChrome`, 26 december 2026).
        if (stillWatchingPrompt) {
            Dialog(onDismissRequest = noteUserActivity) {
                Column(
                    modifier = Modifier
                        .width(420.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .veyraCard(radius = 20.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Kijk je nog?", style = MaterialTheme.typography.h4, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Afspelen stopt zo als er geen reactie komt.",
                        color = VeyraColors.secondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Spacer(Modifier.height(18.dp))
                    // Zoals Apple's `.alert("Kijk je nog?")`: één knop "Ja, doorgaan"; bij geen
                    // reactie stopt de speler zelf na een minuut (StillWatchingRule).
                    VeyraButton("Ja, doorgaan", noteUserActivity)
                }
            }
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
    rememberedAudio: String? = null,
    rememberedSubtitle: String? = null,
    habit: SubtitleHabit? = null,
    onSubtitle: (LoadedSubtitle?, List<SubtitleResult>, String?) -> Unit,
) {
    val snapshot = controller.state.value
    val audio = snapshot.audioTracks
    var chosenAudio: TrackDescriptor? = null
    if (audio.isNotEmpty()) {
        val descriptors = audio.map { it.toDescriptor() }
        val index = PlaybackLanguages.audioTrackIndex(
            descriptors,
            settings,
            rememberedLanguage = rememberedAudio,
            originalLanguage = request.originalLanguage,
        )
        if (index != null && index in audio.indices) {
            controller.selectAudio(audio[index].id)
            chosenAudio = descriptors.getOrNull(index)
        }
    }
    val audioTrack = audio.firstOrNull { it.selected } ?: audio.firstOrNull()
    val embedded = snapshot.subtitleTracks
    val choice = PlaybackLanguages.subtitleChoice(
        embedded.map { it.toDescriptor() },
        chosenAudio ?: audioTrack?.toDescriptor(),
        settings,
        rememberedSubtitle = rememberedSubtitle,
        habit = habit,
    )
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
    // Geen ingebakken ondertitel die past: zoek er online een en zet de beste op. Valt de hoofdbron af
    // (bijvoorbeeld OpenSubtitles' dagquotum, HTTP 406), dan springt de achtervang in: SubDL en SubSource
    // staan al in dezelfde lijst (Apple's SubtitleService, 27 december 2026, 3036c665).
    try {
        val results = withContext(Dispatchers.IO) { subtitleService.search(request, settings.subtitleLanguage, request.source) }
        if (results.isEmpty()) {
            controller.selectSubtitle(null)
            onSubtitle(null, emptyList(), "Geen online ondertitel gevonden.")
            return
        }
        val ordered = results.filterNot { it.forced } + results.filter { it.forced }
        var quotaReached = false
        var lastError: Exception? = null
        var loaded: Pair<java.io.File, SubtitleResult>? = null
        for (candidate in SubtitleMatch.downloadQueue(ordered)) {
            if (quotaReached && candidate.provider == SubtitleProvider.OpenSubtitles) continue
            try {
                val file = withContext(Dispatchers.IO) {
                    subtitleService.download(candidate, durationSeconds.takeIf { it > 0 })
                }
                loaded = file to candidate
                break
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                lastError = failure
                if ((failure as? SubtitleError.HttpError)?.isDayQuota == true) quotaReached = true
            }
        }
        val found = loaded
        if (found == null) {
            controller.selectSubtitle(null)
            onSubtitle(null, emptyList(), lastError?.message ?: "Geen online ondertitel gevonden.")
            return
        }
        val (file, best) = found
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
/** Zo lang mag een gepauzeerde IPTV-bron zijn verbinding vasthouden (Apple: `pauseReleaseAfter`). */
private const val PAUSE_RELEASE_MS = 15 * 60_000L

/** Hoe lang de kijker moet stilhouden voordat een doorgezapte zender echt opengaat. */
private const val ZAP_SETTLE_MS = 300L

private val PLAYBACK_RATES = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

private fun formatRate(rate: Float): String {
    val text = if (rate == rate.toInt().toFloat()) rate.toInt().toString() else rate.toString().replace('.', ',')
    return "$text×"
}

/** De smalle balk van het kleine venster: titel, pauze, volledig scherm en terug (Apple: het zwevende venster van de Mac). */
@Composable
private fun FloatingPlayerBar(
    title: String,
    playing: Boolean,
    onTogglePlay: () -> Unit,
    onFullscreen: (() -> Unit)?,
    onReturn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        PlayerIconButton(if (playing) "Pauzeren" else "Play", if (playing) Icons.Default.Pause else Icons.Default.PlayArrow) { onTogglePlay() }
        if (onFullscreen != null) PlayerIconButton("Volledig scherm", Icons.Default.Fullscreen) { onFullscreen() }
        PlayerIconButton("Terug naar speler", Icons.Default.FullscreenExit) { onReturn() }
    }
}

/** De klok in de balk: Apple's `.font(.system(size: 14, weight: .medium).monospacedDigit())` (tabellarische cijfers). */
private val playerClockStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")

/** De kleine klok in de programmatijdbalk (Apple: `VeyraHomeFormat.locale`, uur en minuut). */
private val epgClockFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault())

/**
 * Programmatijdbalk van een livezender (Apple: `LivePlayerEPGTimeline`). Bewust niet bedienbaar: een
 * gidsprogramma zegt niets over de zoekmogelijkheden van de stream. De balk leest alleen de gids die
 * bij het openen van de speler meekwam en werkt zichzelf elke 15 seconden bij, net als Apple's
 * `TimelineView(.periodic(from: .now, by: 15))`.
 */
@Composable
internal fun LiveEpgTimeline(programmes: List<IptvProgramme>) {
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            nowMs = System.currentTimeMillis()
        }
    }
    val current = programmes.firstOrNull { it.isOnAir(nowMs) }
    val next = programmes.filter { it.start >= (current?.end ?: nowMs) }.minByOrNull { it.start }
    fun clock(ms: Long): String = epgClockFormatter.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))
    val epgTextStyle = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    val epgClockStyle = epgTextStyle.copy(fontFeatureSettings = "tnum")
    Column(verticalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
        if (current != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("NU", color = VeyraColors.cyan, style = epgTextStyle)
                Text(
                    text = current.title,
                    color = Color.White,
                    style = epgTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "${clock(current.start)}–${clock(current.end)}",
                    color = Color.White.copy(alpha = 0.70f),
                    style = epgClockStyle,
                )
            }
            val duration = (current.end - current.start).toDouble()
            val fraction = if (duration > 0) ((nowMs - current.start) / duration).coerceIn(0.0, 1.0).toFloat() else 0f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.25f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(6.dp)
                        .background(VeyraColors.red),
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(VeyraColors.red),
                )
                Text("LIVE", color = Color.White, style = epgTextStyle)
                if (next == null) {
                    Text(
                        text = "Geen programmainformatie beschikbaar",
                        color = Color.White.copy(alpha = 0.70f),
                        style = epgTextStyle,
                    )
                }
            }
        }
        if (next != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("HIERNA", color = VeyraColors.cyan, style = epgTextStyle)
                Text(
                    text = next.title,
                    color = Color.White,
                    style = epgTextStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = clock(next.start),
                    color = Color.White.copy(alpha = 0.70f),
                    style = epgClockStyle,
                )
            }
        }
    }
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
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .height(32.dp)
            .widthIn(min = 34.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(shape)
            .background(Color.White.copy(alpha = if (hovered && enabled) 0.22f else 0.10f), shape)
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) VeyraColors.cyan.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.16f),
                shape = shape,
            )
            .hoverable(interaction, enabled = enabled)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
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
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    PlayerBarButton(description = description, onClick = onClick, active = active, enabled = enabled) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = Color.White,
            modifier = Modifier.size(15.dp),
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

/**
 * Het audiomenu van de spelerbalk (Apple's Mac-balk: audiotracks, `VeyraAudioDelayMenu` voor de
 * vertraging en `VeyraSoundShapingRows` voor nachtmodus, dialoog versterken en meerkanaals naar
 * stereo). De gekozen track en de aangevinkte schakelaars staan in cyaan met een vinkje; de
 * toggles houden het menu open.
 */
@Composable
private fun AudioMenuContent(
    tracks: List<MpvTrack>,
    selectedId: Int?,
    settings: PlaybackSettings,
    onSelect: (Int) -> Unit,
    onSettingsChange: (PlaybackSettings) -> Unit,
) {
    if (tracks.isEmpty()) {
        DropdownMenuItem(onClick = {}) {
            Text("Deze bron heeft geen aparte audiotracks.", color = VeyraColors.secondary, fontSize = 13.sp)
        }
    }
    tracks.forEach { track ->
        val selected = track.id == selectedId
        DropdownMenuItem(onClick = { onSelect(track.id) }) {
            Text(
                text = if (selected) "✓  ${track.displayName}" else track.displayName,
                color = if (selected) VeyraColors.cyan else Color.White,
                fontSize = 14.sp,
            )
        }
    }
    MenuDivider()
    MenuHeading("Audiovertraging")
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MenuDelayButton(
            label = "−50",
            enabled = settings.audioDelayMs > -AudioShaping.DELAY_LIMIT_MS,
        ) {
            onSettingsChange(
                settings.copy(audioDelayMs = AudioShaping.clampDelay(settings.audioDelayMs - AudioShaping.DELAY_STEP_MS)),
            )
        }
        Text(
            text = AudioShaping.delayLabel(settings.audioDelayMs),
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        MenuDelayButton(
            label = "+50",
            enabled = settings.audioDelayMs < AudioShaping.DELAY_LIMIT_MS,
        ) {
            onSettingsChange(
                settings.copy(audioDelayMs = AudioShaping.clampDelay(settings.audioDelayMs + AudioShaping.DELAY_STEP_MS)),
            )
        }
    }
    MenuDivider()
    MenuToggleItem("Nachtmodus", settings.nightMode) { onSettingsChange(settings.copy(nightMode = !settings.nightMode)) }
    MenuToggleItem("Dialoog versterken", settings.dialogueLift) {
        onSettingsChange(settings.copy(dialogueLift = !settings.dialogueLift))
    }
    MenuToggleItem("Meerkanaals naar stereo", settings.downmixStereo) {
        onSettingsChange(settings.copy(downmixStereo = !settings.downmixStereo))
    }
    if (settings.downmixStereo) {
        MenuToggleItem("Omringend geluid tegengesteld (Lt/Rt)", settings.downmixLtRt) {
            onSettingsChange(settings.copy(downmixLtRt = !settings.downmixLtRt))
        }
    }
}

/** Een aan/uit-schakelaar als menu-item, met een vinkje in cyaan als hij aan staat. */
@Composable
private fun MenuToggleItem(title: String, on: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(onClick = onClick) {
        Text(
            text = if (on) "✓  $title" else title,
            color = if (on) VeyraColors.cyan else Color.White,
            fontSize = 14.sp,
        )
    }
}

/** Een kopje boven een onderdeel van een speler-menu. */
@Composable
private fun MenuHeading(text: String) {
    Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text(text, color = VeyraColors.faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Het lampenmenu van de spelerbalk (Apple: `VeyraHuePlayerMenu`): profiel, helderheid en lampen
 * loslaten of weer volgen. De knoppen passen de gedeelde Hue-instellingen aan, zodat Instellingen >
 * Verlichting en de speler dezelfde stand tonen.
 */
@Composable
private fun LightsMenuContent(
    hue: HueSettings,
    running: Boolean,
    onProfile: (HueAmbientProfile) -> Unit,
    onBrightness: (Double) -> Unit,
    onResume: () -> Unit,
    onRelease: () -> Unit,
) {
    MenuHeading("Profiel")
    val active = hue.activeProfile
    HueAmbientProfile.entries.forEach { profile ->
        val selected = active == profile
        DropdownMenuItem(onClick = { onProfile(profile) }) {
            Text(
                text = if (selected) "✓  ${profile.title}" else profile.title,
                color = if (selected) VeyraColors.cyan else Color.White,
                fontSize = 14.sp,
            )
        }
    }
    MenuDivider()
    MenuHeading("Helderheid")
    for ((label, level) in listOf("25%" to 0.25, "50%" to 0.5, "75%" to 0.75, "100%" to 1.0)) {
        val selected = abs(hue.maxBrightness - level) < 0.01
        DropdownMenuItem(onClick = { onBrightness(level) }) {
            Text(
                text = if (selected) "✓  $label" else label,
                color = if (selected) VeyraColors.cyan else Color.White,
                fontSize = 14.sp,
            )
        }
    }
    MenuDivider()
    if (running) {
        DropdownMenuItem(onClick = onRelease) {
            Text("Lampen loslaten", color = Color.White, fontSize = 14.sp)
        }
    } else {
        DropdownMenuItem(onClick = onResume) {
            Text("Lampen volgen", color = Color.White, fontSize = 14.sp)
        }
    }
}

/**
 * De ondertitels in het menu van de spelerbalk (Apple's Mac-balk: "Uit", de ingebakken sporen, de
 * tweede ondertitel en "Zoek online…"). De vertraging staat als rij eronder en houdt het menu open,
 * zoals Apple's schuifregelaar voor de ondertitelverschuiving.
 */
@Composable
private fun SubtitleMenuContent(
    tracks: List<MpvTrack>,
    selectedId: Int?,
    secondaryId: Int?,
    loaded: LoadedSubtitle?,
    delaySeconds: Double,
    automatic: Boolean,
    onSelectEmbedded: (Int?) -> Unit,
    onSelectSecond: (Int?) -> Unit,
    onToggleOff: () -> Unit,
    onOpenSearch: () -> Unit,
    onDelayChange: (Double) -> Unit,
    onResetDelay: () -> Unit,
) {
    val off = selectedId == null && loaded == null
    DropdownMenuItem(onClick = onToggleOff) {
        Text(
            text = if (off) "✓  Uit" else "Uit",
            color = if (off) VeyraColors.cyan else Color.White,
            fontSize = 14.sp,
        )
    }
    tracks.forEach { track ->
        val selected = track.id == selectedId
        DropdownMenuItem(onClick = { onSelectEmbedded(track.id) }) {
            Text(
                text = if (selected) "✓  ${track.displayName}" else track.displayName,
                color = if (selected) VeyraColors.cyan else Color.White,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (loaded != null) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            Text(loaded.displayName, color = VeyraColors.cyan, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    // Tweede ondertitel (Apple's Mac: submenu "Tweede ondertitel" met `VeyraSecondSubtitleRows`;
    // hier als eigen blok in hetzelfde menu, want Compose kent geen submenu's in een DropdownMenu).
    if (tracks.isNotEmpty()) {
        MenuDivider()
        MenuHeading("Tweede ondertitel")
        DropdownMenuItem(onClick = { onSelectSecond(null) }) {
            Text(
                text = if (secondaryId == null) "✓  Uit" else "Uit",
                color = if (secondaryId == null) VeyraColors.cyan else Color.White,
                fontSize = 14.sp,
            )
        }
        tracks.forEach { track ->
            val selected = track.id == secondaryId
            DropdownMenuItem(onClick = { onSelectSecond(track.id) }) {
                Text(
                    text = if (selected) "✓  ${track.displayName}" else track.displayName,
                    color = if (selected) VeyraColors.cyan else Color.White,
                    fontSize = 14.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    MenuDivider()
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Vertraging", color = VeyraColors.secondary, fontSize = 12.sp)
        Text(formatDelay(delaySeconds), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        MenuDelayButton("−0,5") { onDelayChange(-0.5) }
        MenuDelayButton("+0,5") { onDelayChange(0.5) }
        if (abs(delaySeconds) >= 0.05) {
            MenuDelayButton("0") { onResetDelay() }
        }
    }
    if (automatic) {
        Text(
            text = "Automatisch gelijkgezet",
            color = VeyraColors.cyan,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
    MenuDivider()
    DropdownMenuItem(onClick = onOpenSearch) {
        Text("Zoek online via OpenSubtitles…", color = Color.White, fontSize = 14.sp)
    }
}

/** Een streepje tussen de onderdelen van een speler-menu, met vaste breedte zodat het menu niet uitspant. */
@Composable
private fun MenuDivider() {
    Box(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .width(200.dp)
            .height(1.dp)
            .background(Color.White.copy(alpha = 0.12f)),
    )
}

/** Een kleine knop in een speler-menu; hij sluit het menu niet, zodat je kunt blijven bijstellen. */
@Composable
private fun MenuDelayButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                Color.White.copy(alpha = if (!enabled) 0.04f else if (hovered) 0.22f else 0.10f),
                shape,
            )
            .border(1.dp, Color.White.copy(alpha = if (enabled) 0.16f else 0.08f), shape)
            .hoverable(interaction)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.35f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Het venster voor online ondertitels zoeken (Apple: `OpenSubtitlesSearchView` als sheet op de Mac;
 * op Windows een venster zoals de andere dialogen van de app).
 */
@Composable
private fun OnlineSubtitleDialog(
    onActivity: () -> Unit,
    results: List<SubtitleResult>,
    loaded: LoadedSubtitle?,
    status: String?,
    searching: Boolean,
    languageLabel: String,
    onSearch: () -> Unit,
    onSelect: (SubtitleResult) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF0B1119))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                .pointerInput(onActivity) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            onActivity()
                        }
                    }
                }
                .onPreviewKeyEvent {
                    onActivity()
                    false
                }
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Ondertitels zoeken", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = "Online zoeken stelt voor in de taal van Instellingen > Afspelen en gebruikt de daar ingevulde bronnen.",
                color = VeyraColors.secondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            VeyraButton(
                text = if (searching) "Zoeken…" else "Zoeken in $languageLabel",
                enabled = !searching,
                onClick = onSearch,
            )
            status?.let { message ->
                Text(message, color = VeyraColors.amber, fontSize = 12.sp, lineHeight = 17.sp)
            }
            if (results.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    results.forEach { result ->
                        PanelRow(
                            text = "${result.displayName} · ${result.provider.title}",
                            sub = result.name,
                            note = result.qualityNote,
                            selected = loaded?.result?.id == result.id,
                            onClick = { onSelect(result) },
                        )
                    }
                }
            }
            VeyraButton(text = "Sluiten", onClick = onDismiss, prominent = false)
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
private fun AttributionDialog(onActivity: () -> Unit, onClose: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .pointerInput(onActivity) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        onActivity()
                    }
                }
            }
            .onPreviewKeyEvent {
                onActivity()
                false
            }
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
