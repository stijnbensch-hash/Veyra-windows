package com.veyra.windows.data.lighting

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** Hoe lang er tussen twee automatische herstarts van een weggevallen stream zit. */
private const val STREAM_RETRY_PAUSE_MILLIS=60_000L

/**
 * De lichtsessie die bij één kijkbeurt hoort (Apple: `HueLightSession`, Google TV: `lighting/HueLightSession.kt`).
 * Alles wat het netwerk raakt loopt via de bridge-client (IO) of de eigen draad van de stream; de lus zelf draait
 * op een achtergronddraad en meldt voortgang via StateFlow aan de instellingen.
 *
 * Wat hier vastligt:
 * - Er wordt niets aangeraakt voordat er echt beeld staat; bladeren of een bron laden verandert de verlichting nooit.
 * - De oorspronkelijke toestand wordt één keer vastgelegd, bij de eerste overname; zappen, bufferen en doorspoelen raken hem niet.
 * - Elk herstelcommando draagt het nummer van zijn sessie; is er intussen een nieuwe, dan gaat een oud herstel niet de deur uit.
 * - Lukt er iets niet met de bridge, dan speelt het beeld gewoon door; de fout blijft in deze sessie hangen.
 */
object HueLightSession: VeyraLightCoordinating {
 /** De app sluit: de sessie stopt zonder de oude stand terug te zetten, want de lampen gaan daarna uit (Apple: `closesLights`). */
 @Volatile var closesLights=false
 sealed class Phase {
  object Idle: Phase()
  /** We wachten tot de speler echt beeld toont; de lampen zijn nog niet aangeraakt. */
  object WaitingForPicture: Phase()
  object Streaming: Phase()
  object Paused: Phase()
  data class Failed(val reason: String): Phase()
  val isRunning: Boolean get()=this is Streaming || this is Paused
 }

 private val phaseFlow=MutableStateFlow<Phase>(Phase.Idle)
 private val errorFlow=MutableStateFlow<String?>(null)
 private val nameFlow=MutableStateFlow<String?>(null)
 private val fixedFlow=MutableStateFlow(false)
 private val testDescriptionFlow=MutableStateFlow<String?>(null)
 /** Wat de lamp-voor-lamp-controle nu laat zien ("Lamp 2 van 5"), of null als er niets loopt. */
 val testDescription: StateFlow<String?> get()=testDescriptionFlow
 val phase: StateFlow<Phase> get()=phaseFlow
 val lastError: StateFlow<String?> get()=errorFlow
 /** Naam van de ruimte waaraan we hangen, voor de knop "stop lichtsynchronisatie". */
 val activeConfigurationName: StateFlow<String?> get()=nameFlow
 /** Het beeld bleek niet te lezen: dan valt de sessie terug op de vaste filmstand in plaats van de lampen met rust te laten. */
 val usesFixedColors: StateFlow<Boolean> get()=fixedFlow

 private const val FIRST_FRAME_TIMEOUT_MILLIS=15_000L
 /** Hoogste tempo waarop beelden worden gelezen en gestuurd. */
 private const val MAX_SAMPLES_PER_SECOND=25
 /** Zo vaak gaat er een stand naar de lampen. Het beeld wordt minder vaak gelezen; de stappen ertussen laten de kleur vloeien. */
 private const val SEND_INTERVAL_MILLIS=HUE_SEND_INTERVAL_MILLIS
 private const val PAUSE_RESTORE_MILLIS=20_000L
 /** Hoe lang we na het stoppen wachten tot de bridge de ruimte heeft losgelaten. */
 private const val TEARDOWN_TIMEOUT_MILLIS=8_000L
 /** Hoeveel van de helderheid per ronde overblijft bij "Langzaam dimmen" tijdens pauzeren. */
 private const val PAUSE_DIM_STEP=0.95
 /** De ondergrens daarvan: een zichtbare gloed, geen bijna-uit. */
 private const val PAUSE_DIM_FLOOR=0.20
 /** Wanneer we het terugzetten opnieuw proberen, in milliseconden na de vorige poging. */
 private val RESTORE_SCHEDULE_MILLIS=longArrayOf(0L,1_000L,2_500L)
 /** Hoe vaak de bridge gevraagd wordt of de ruimte nog speelt. */
 private const val STATUS_INTERVAL_MILLIS=5_000L
 private const val CARRY_WINDOW_MILLIS=30_000L
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Default)

 private var generation=0
 private var job: Job?=null
 private var stream: HueEntertainmentStream?=null
 private var client: HueBridgeClient?=null
 private var configuration: HueEntertainmentConfiguration?=null
 private var frameSource: HueFrameSource?=null
 private var isPlaying: ()->Boolean={false}
 private val smoother=HueColorSmoother()
 /** Houdt snel flitsen binnen de grens van drie per seconde. */
 private val flashLimiter=HueFlashLimiter()
 /** Houdt het gekozen kleurtoonvak per kanaal rustig. */
 private val binTracker=HueBinTracker()
 /** Laat de lampen bij het begin van hun oude stand naar het beeld glijden. */
 private val fadeIn=HueFadeIn()
 /** Meet hoeveel het beeld beweegt: tempo, demping en aftiteling. */
 private val motion=HueMotionTracker()
 /** Het ingestelde tempo en het tempo van dit moment (rustig beeld wordt trager gelezen), in milliseconden. */
 private var baseIntervalMillis=100L
 private var loopIntervalMillis=100L
 /** Wanneer het laatst een nieuw beeld is gevraagd; `null` betekent meteen bij de volgende ronde. */
 private var lastSampleAt: Long?=null
 /** Het laatst gelezen raster: een hergebruikt raster is geen nieuw frame en telt niet als flitsbevestiging. */
 private var lastGrid: HueFrameGrid?=null
 /** Het laatst berekende doel per kanaal; tussen twee leesmomenten glijden de lampen hiernaartoe. */
 private var lastTargets: List<HueChannelColor> = emptyList()
 /** De sprongteller van de beeldbron die we het laatst zagen. */
 private var lastJumpVersion=0L
 /** Houdt de uitsnede rustig als een scène wegzakt of er even iets in beeld komt. */
 private var areaTracker=HueAreaTracker()
 /** Welke kleurendriehoek bij welk kanaal hoort; gevuld bij de start van de sessie. */
 private var channelGamuts: Map<Int,HueGamut> = emptyMap()
 private val lastColors=LinkedHashMap<Int,HueChannelColor>()
 private var snapshot: HueSnapshot?=null
 /** Nummer van de kijkbeurt waarvoor de ruimtes nog worden opgehaald; een einde of nieuwe beurt maakt het ongeldig. */
 private var playbackToken=0
 /** Is er sinds het starten al een leesbaar beeld geweest? Zo niet, dan valt de sessie na de wachttijd terug op de vaste filmkleur. */
 private var receivedPicture=false
 /** Is voor deze kijkbeurt al beslist of het tijd is voor de verlichting? Eén keer per beurt, bij het begin. */
 private var whenChecked=false
 private val whenNoteFlow=MutableStateFlow<String?>(null)
 /** Waarom de verlichting nu niet meedoet ("het is nog niet donker"), of null. */
 val whenNote: StateFlow<String?> get()=whenNoteFlow
 private var startedAt: Long?=null
 private var pausedSince: Long?=null
 private val handoff=HueChannelHandoff()
 private var handoffToken=0
 /** Loopt er al een afronding? Een tweede mag die niet onderbreken. */
 /** Running endings. A second one for the same viewing must not interrupt the first. */
 private var endings=0
 private val isEnding get()=endings > 0
 /** The state from before watching that is not back on the lamps yet. A viewing that starts right away begins from
  *  it: what the lamps show at that moment are still the film colours. */
 private var carried: HueSnapshot?=null
 private var carriedUntil=0L
 private fun carriedSnapshot(configurationId: String?): HueSnapshot? =
  carried?.takeIf {now() < carriedUntil && it.configurationId == configurationId}
 private var lastHeartbeat=0L
 /** Laatste automatische herstart na een weggevallen verbinding; hoogstens één per minuut, zodat een lange film meer
  *  dan één hapering overleeft en een bridge die meteen weer wegvalt niet eindeloos opnieuw probeert. */
 private var streamRetriedAt=0L
 /** De bridge liet de ruimte los terwijl er gespeeld werd: opnieuw aanzetten, hooguit drie keer per kijkbeurt. */
 private var reclaims=0
 private var lastReclaimAt=0L
 private var lastStatusAt=0L
 /** Er loopt al een vraag naar de stand van de ruimte; geen tweede ernaast. */
 private var statusPending=false
 private val settings get()=HueLightStore.settings.value
 private fun now()=System.nanoTime()/1_000_000L

 // MARK: Koppeling met de speler

 override fun beginPlayback(frameSourceProvider: () -> HueFrameSource?,isPlaying: ()->Boolean) {
  val s=settings
  val client=HueLightStore.makeClient()
  if(!s.isEnabled || !HueLightStore.isPaired || client == null) return
  playbackToken++
  val token=playbackToken
  val configuration=HueLightStore.selectedConfiguration
  // De speler op Windows levert zelf zijn HueFrameSource; is die er niet, dan doen we niets.
  if(configuration != null) {
   val source=frameSourceProvider() ?: return
   prepare(client,configuration,source,isPlaying)
   return
  }
  // De ruimtes werden anders pas geladen als Instellingen openging: na een herstart van de app was de lijst leeg en deed de
  // verlichting stil niets. Eerst ophalen dus, en alleen starten als de kijkbeurt intussen niet is geëindigd of vervangen.
  val provider=frameSourceProvider;val playing=isPlaying
  scope.launch {
   HueLightStore.refresh()
   val fresh=HueLightStore.selectedConfiguration
   val source=provider()
   if(playbackToken == token && fresh != null && source != null) prepare(client,fresh,source,playing)
  }
 }

 /** "Lampen volgen" nadat de kijker de lampen zelf had losgelaten (Apple: `VeyraLights.resumeAfterForeground`). */
 override fun resumePlayback(frameSourceProvider: () -> HueFrameSource?,isPlaying: ()->Boolean) {
  val s=settings
  val client=HueLightStore.makeClient()
  if(!s.isEnabled || !HueLightStore.isPaired || client == null || phaseFlow.value.isRunning) return
  val configuration=HueLightStore.selectedConfiguration
  if(configuration != null) {
   val source=frameSourceProvider() ?: return
   source.attach()
   prepare(client,configuration,source,isPlaying)
   return
  }
  // Zoals bij beginPlayback: na een herstart van de app kunnen de ruimtes nog niet geladen zijn.
  scope.launch {
   HueLightStore.refresh()
   if(phaseFlow.value.isRunning) return@launch
   val fresh=HueLightStore.selectedConfiguration ?: return@launch
   val source=frameSourceProvider() ?: return@launch
   source.attach()
   prepare(client,fresh,source,isPlaying)
  }
 }

 override fun endPlayback() {
  playbackToken++
  if(phaseFlow.value == Phase.Idle) return
  scope.launch {end(HueSessionEndReason.PlaybackStopped)}
 }

 /**
  * Begint een zenderwissel binnen dezelfde kijkbeurt. De stream blijft doorlopen; de lampen houden hun laatste kleur
  * tot het nieuwe beeld er is. Aanroepen vlak vóór de speler wordt vervangen, niet bij het openen van de speler zelf.
  */
 override fun beginChannelHandoff() {
  // Ook wanneer het eerste beeld van de oude zender nog niet binnen was: de lampen zijn dan misschien al overgenomen.
  if(!isActiveSession()) return
  handoff.begin(now())
  handoffToken++
  val token=handoffToken
  scope.launch {
   delay(HueChannelHandoff.WINDOW_MILLIS+HueChannelHandoff.MARGIN_MILLIS)
   // Na het venster is de wissel niet meer 'actief' maar wel onopgelost: dan stopt het kijken echt.
   if(handoffToken != token || !handoff.isPending() || !isActiveSession()) return@launch
   // Er kwam geen nieuwe zender: dan stopt het kijken hier echt.
   handoff.cancel()
   end(HueSessionEndReason.PlaybackStopped)
  }
 }

 private fun isActiveSession() = phaseFlow.value.let {it is Phase.Streaming || it is Phase.Paused || it is Phase.WaitingForPicture}

 // MARK: Starten

 /** Koppelt de lichtsessie aan de kijkbeurt die nu begint. Doet nog niets met de lampen. Loopt er al een sessie, dan blijft die staan. */
 fun prepare(client: HueBridgeClient,configuration: HueEntertainmentConfiguration,frameSource: HueFrameSource,isPlaying: ()->Boolean) {
  // De nieuwe zender is er: de overdracht is geslaagd.
  handoff.cancel()
  handoffToken++
  val current=phaseFlow.value
  if(current is Phase.Streaming || current is Phase.Paused) {
   if(this.frameSource !== frameSource) this.frameSource?.detach()
   this.frameSource=frameSource
   this.isPlaying=isPlaying
   // Nieuwe zender: uitsnede, kleurtoonvak, beweging en het oude doel horen bij de vorige zender. De verzachting en de
   // laatste kleur blijven staan, zodat de lampen rustig overgaan en de oude kleur blijft hangen tot er nieuw beeld is.
   // Een vaste filmstand van de vorige zender mag niet blijven plakken: de nieuwe zender krijgt opnieuw de volle wachttijd.
   binTracker.reset();areaTracker.reset();motion.reset()
   lastTargets=emptyList();lastGrid=null;lastSampleAt=null;lastJumpVersion=frameSource.jumpVersion
   receivedPicture=false;fixedFlow.value=false;startedAt=now()
   return
  }
  generation++
  val gen=generation
  if(this.frameSource !== frameSource) this.frameSource?.detach()
  this.client=client;this.configuration=configuration;this.frameSource=frameSource;this.isPlaying=isPlaying
  smoother.reset();flashLimiter.reset();binTracker.reset();whenChecked=false;fadeIn.reset();motion.reset();smoother.timeScale=1.0;areaTracker.reset();lastColors.clear()
  lastTargets=emptyList();lastGrid=null;lastSampleAt=null;lastJumpVersion=frameSource.jumpVersion
  receivedPicture=false;fixedFlow.value=false
  pausedSince=null;startedAt=null;streamRetriedAt=0L
  // Een nieuwe kijkbeurt: de teller van herstelde ruimtes en de standvraag beginnen opnieuw.
  reclaims=0;lastReclaimAt=0L;lastStatusAt=0L;statusPending=false
  errorFlow.value=null;nameFlow.value=configuration.name;phaseFlow.value=Phase.WaitingForPicture
  // De bridge verwerkt in de praktijk 10 tot 20 pakketten per seconde; boven 25 verdrinkt hij.
  val interval=1000L/settings.samplesPerSecond.coerceIn(2,MAX_SAMPLES_PER_SECOND)
  baseIntervalMillis=interval;loopIntervalMillis=interval
  job?.cancel()
  job=scope.launch {run(gen,interval)}
 }

 // MARK: Stoppen

 /** Beëindigt de sessie en zet de oude toestand terug (of activeert de herstelscène). `restore == false` laat de lampen staan. */
 suspend fun end(reason: HueSessionEndReason,restore: Boolean=true) {
  // Een zenderwissel: dezelfde kijkbeurt loopt door. Alleen de oude speler losmaken.
  if(handoff.isActive(now()) && reason == HueSessionEndReason.PlaybackStopped && !closesLights) {
   frameSource?.detach();frameSource=null
   return
  }
  handoff.cancel()
  // Alleen de eerste afronding telt. Een tweede aanroep zou de generatie ophogen, en dan slaat
  // het herstel dat net loopt zijn eigen controle over: de lampen blijven dan staan terwijl de
  // app denkt dat er niets meer te doen is (4 november 2026).
  // A new viewing (the phase left idle) must be able to stop, even while the previous one is still restoring.
  if(isEnding && phaseFlow.value == Phase.Idle) return
  endings++
  try {
  val shouldRestore=restore && !closesLights && (reason == HueSessionEndReason.PlaybackStopped || reason == HueSessionEndReason.StoppedByViewer)
  val finishingClient=client;val finishingConfiguration=configuration;
  // A viewing that stops before it took its own state puts back the one of the previous viewing.
  val finishingSnapshot=snapshot ?: carriedSnapshot(finishingConfiguration?.id)
  if(!shouldRestore) carried=null
  else if(finishingSnapshot != null) {carried=finishingSnapshot;carriedUntil=now()+CARRY_WINDOW_MILLIS}
  generation++
  val expected=generation
  // De lus stoppen zonder hem af te breken: hij controleert zelf de generatie. Annuleren vóór het
  // herstel zou de netwerkopdracht meetrekken -- `end` draait soms in dezelfde coroutine als de
  // lus, en dan werd de aanvraag geannuleerd en bleven de lampen staan (4 november 2026).
  val finishingJob=job
  job=null
  frameSource?.detach();frameSource=null
  stream?.stop();stream=null
  pausedSince=null;startedAt=null
  fixedFlow.value=false
  phaseFlow.value=Phase.Idle;nameFlow.value=null;snapshot=null
  // De bridge netjes laten weten dat de stream klaar is, en wachten tot hij de ruimte echt heeft
  // losgelaten. Zonder dat wachten valt het herstel in het gat waarin de bridge schrijfopdrachten
  // naar de lampen nog negeert.
  if(finishingClient != null && finishingConfiguration != null) {
   runCatching {finishingClient.stopEntertainment(finishingConfiguration.id)}
   finishingClient.waitUntilEntertainmentEnds(finishingConfiguration.id,TEARDOWN_TIMEOUT_MILLIS)
  }
  var didRestore=false
  if(shouldRestore && finishingClient != null && finishingSnapshot != null) didRestore=applyRestore(finishingClient,finishingSnapshot,expected)
  if(didRestore) carried=null
  // Pas nu de lus afbreken; het herstel is klaar.
  finishingJob?.cancel()
  // De bewaarde stand pas wissen als hij ook echt teruggezet is. Lukte het niet, dan blijft de
  // stand staan zodat "Vorige verlichting alsnog terugzetten" blijft werken.
  // A new viewing started meanwhile: the saved state is hers.
  if(generation == expected && (didRestore || !shouldRestore || finishingSnapshot == null)) HuePendingSession.clear()
  } finally {endings--}
 }

 fun stopByViewer() {scope.launch {end(HueSessionEndReason.StoppedByViewer)}}
 /** Bij een overname door de Hue-app of een schakelaar: niet tegenvechten. */
 fun stopBecauseTakenOver() {scope.launch {end(HueSessionEndReason.TakenOver,restore=false)}}

 // MARK: Herstel

 /**
  * Zet de oude toestand terug. Geeft `true` als de lampen daarna ook echt in die stand staan.
  *
  * Na het stoppen van de stream bouwt de bridge de entertainmentruimte nog even af. Een
  * schrijfopdracht die in dat gat valt kan naast zich neer worden gelegd zonder dat wij een fout
  * zien. Daarom wordt er teruggelezen en opnieuw gezet, met een oplopende wachttijd: één poging na
  * 700 ms was te kort, want de bridge deed er soms seconden over (4 november 2026).
  */
 private suspend fun applyRestore(client: HueBridgeClient,snapshot: HueSnapshot,expected: Int): Boolean {
  // Intussen een nieuwe sessie begonnen, of de app sluit en de lampen gaan uit? Dan is dit herstel te laat.
  if(generation != expected || closesLights) return false
  val scene=HueLightStore.selectedRestoreScene
  if(settings.restoreBehavior == HueRestoreBehavior.Scene && scene != null) {
   if(runCatching {client.recallScene(scene.id)}.isSuccess) return true
   // Valt door naar het herstel van de lampwaarden hieronder.
  }
  // Gekozen om de Hue-automatisering te laten overnemen: haar slimme scène weer activeren; de bridge kiest dan zelf het tijdvak
  // dat nu geldt. Was er geen slimme scène actief, of weigert de bridge, dan valt het terug op het herstel hieronder.
  if(settings.restoreBehavior == HueRestoreBehavior.Automation) {
   snapshot.activeSmartSceneId?.let {smartId -> if(runCatching {client.recallSmartScene(smartId)}.isSuccess) return true}
  }
  // De automatisering die actief was gaat voor. De scène staat bij de bridge al als actief (het streamen verandert die status
  // niet), dus de status zegt niets over het resultaat: de vaste lampwaarden opnieuw zetten ("static") en teruglezen of de
  // lampen echt bij de scène staan. Een scène zonder vaste waarden (dynamisch) geldt als gelukt zodra de bridge de opdracht aannam.
  snapshot.activeSceneId?.let {sceneId ->
   val targets=runCatching {client.sceneTargets(sceneId)}.getOrDefault(emptyMap())
   val sceneSnapshot=HueSnapshot(snapshot.bridgeId,snapshot.configurationId,snapshot.createdAt,targets)
   for((attempt,delayMillis) in RESTORE_SCHEDULE_MILLIS.withIndex()) {
    if(attempt > 0) delay(delayMillis)
    if(generation != expected) return false
    if(runCatching {client.recallScene(sceneId,"static")}.isFailure) continue
    if(targets.isEmpty()) return true
    delay(700)
    if(generation != expected) return false
    if(runCatching {sceneSnapshot.lightsThatDiffer(client.lights()).isEmpty()}.getOrDefault(false)) return true
   }
  }
  var lastError: String?=null
  for((attempt,delayMillis) in RESTORE_SCHEDULE_MILLIS.withIndex()) {
   if(attempt > 0) delay(delayMillis)
   if(generation != expected) return false
   try {
    val lights=client.lights()
    if(generation != expected) return false
    client.restore(snapshot,lights)
    if(generation != expected) return false
    if(snapshot.lightsThatDiffer(client.lights()).isEmpty()) return true
    // Nog niet gelukt: de bridge was waarschijnlijk nog bezig.
    lastError=null
   } catch(e: Exception) {lastError=e.message ?: e.javaClass.simpleName}
  }
  errorFlow.value=lastError
   ?: "De oude verlichting is niet helemaal teruggezet. Probeer het opnieuw met 'Vorige verlichting alsnog terugzetten'."
  return false
 }

 /** Zet een achtergebleven sessie alsnog terug (na een crash of geforceerd stoppen); nooit automatisch. */
 suspend fun restoreLeftover() {
  val s=HuePendingSession.load() ?: return
  val c=client ?: HueLightStore.makeClient() ?: return
  if(applyRestore(c,s,generation)) HuePendingSession.clear()
 }
 val hasLeftover: Boolean get()=HuePendingSession.load() != null

 // MARK: De lus

 private suspend fun run(gen: Int,interval: Long) {
  var ticks=0
  var lastTick=now()
  while(scope.isActive && gen == generation) {
   val t=now()
   val delta=(t-lastTick)/1000.0
   lastTick=t;ticks++
   when(phaseFlow.value) {
    Phase.WaitingForPicture -> {
     startIfPictureIsVisible(gen)
     val started=startedAt
     if(phaseFlow.value == Phase.WaitingForPicture && started != null && t-started > FIRST_FRAME_TIMEOUT_MILLIS) {
      // Er speelt wel iets maar er komt geen leesbaar beeld: dan de vaste filmstand in plaats van opgeven.
      // Beschermd beeld is hier al eerder uitgesloten (zie startIfPictureIsVisible).
      when(HueStartupDecision.afterTimeout(isPlaying(),settings.followsPicture,fixedFlow.value)) {
       HueStartupDecision.UseFixedColors -> fixedFlow.value=true
       HueStartupDecision.GiveUp -> {
        // Er speelt niets: dan ook geen lampen. Stil opgeven, zonder iets te herstellen.
        phaseFlow.value=Phase.Idle;nameFlow.value=null
        frameSource?.detach();frameSource=null;job=null
        return
       }
      }
     }
    }
    Phase.Streaming,Phase.Paused -> {
     // Komt er beveiligde inhoud in beeld, dan stopt de verlichting en gaat de oude stand terug.
     if(frameSource?.isProtectedContent == true) {end(HueSessionEndReason.PlaybackStopped);return}
     val began=startedAt
     if(!receivedPicture && settings.followsPicture && !fixedFlow.value && isPlaying() && began != null && t-began > FIRST_FRAME_TIMEOUT_MILLIS) {
      // Het beeld bleef onleesbaar: de vaste filmkleur die al brandt, blijft.
      fixedFlow.value=true
     }
     if(handoff.isActive(t)) {
      // Een zenderwissel is geen pauze: niet dimmen, niet herstellen; alleen de laatste kleur blijven sturen.
      val c=configuration;val st=stream
      if(c != null && st != null) sendHeartbeat(c,st)
     } else if(!isPlaying()) {
      if(phaseFlow.value == Phase.Streaming) {phaseFlow.value=Phase.Paused;pausedSince=t}
      if(handlePause(ticks)) return
     } else {
      if(phaseFlow.value == Phase.Paused) {phaseFlow.value=Phase.Streaming;pausedSince=null}
      sendFrame(gen,delta)
     }
     // Elke vijf seconden: houdt de bridge de ruimte nog vast? Een bridge die hem losliet — een netwerk dat even
     // wegviel, een bridge die herstartte — laat de lampen anders stil staan voor de rest van de film, terwijl het
     // beeld gewoon doorspeelt. Dezelfde regel als op Apple.
     if(!statusPending && t-lastStatusAt >= STATUS_INTERVAL_MILLIS) {
      lastStatusAt=t
      checkArea(gen)
     }
    }
    Phase.Idle,is Phase.Failed -> return
   }
   // Tijdens het spelen op het zendtempo, zodat de kleur tussen twee leesmomenten doorvloeit; wachten en pauze houden hun eigen tempo.
   val wait=if(phaseFlow.value is Phase.Streaming && !fixedFlow.value) SEND_INTERVAL_MILLIS else loopIntervalMillis.coerceAtLeast(20)
   delay(wait)
  }
 }

 /** Doet de verlichting nu mee volgens de instelling? Vraagt de bridge naar zijn sensoren; lukt dat niet, dan geldt het tijdschema. */
 private suspend fun isTimeForLighting(client: HueBridgeClient): Boolean {
  val mode=settings.whenMode
  if(mode == HueWhenMode.Always) return true
  val readings=if(mode != HueWhenMode.Schedule) runCatching {client.sensorReadings()}.getOrDefault(HueSensorReadings()) else HueSensorReadings()
  val now=java.util.Calendar.getInstance()
  return HueDarkness.shouldRun(mode,readings,now.get(java.util.Calendar.HOUR_OF_DAY)*60+now.get(java.util.Calendar.MINUTE),settings.scheduleStart,settings.scheduleEnd)
 }

 /** Legt de oude toestand vast, start de stream en zet het eerste beeld op de lampen. */
 private suspend fun startIfPictureIsVisible(gen: Int) {
  if(startedAt == null) startedAt=now()
  val source=frameSource ?: return
  val client=client ?: return
  val configuration=configuration ?: return
  // Beveiligde inhoud: de lampen blijven met rust. Geen vastlegging, geen stream, dus ook niets te herstellen.
  if(source.isProtectedContent) {
   phaseFlow.value=Phase.Idle;nameFlow.value=null
   source.detach();frameSource=null;startedAt=null
   return
  }
  // Is het tijd voor de verlichting? Eén keer per kijkbeurt, vóór de lampen worden aangeraakt.
  if(!whenChecked) {
   whenChecked=true
   if(isTimeForLighting(client)) whenNoteFlow.value=null
   else {
    if(gen != generation) return
    whenNoteFlow.value=if(settings.whenMode == HueWhenMode.Schedule) "Buiten het tijdschema: de verlichting blijft uit." else "Het is nog niet donker: de verlichting wacht."
    phaseFlow.value=Phase.Idle;nameFlow.value=null
    source.detach();frameSource=null;startedAt=null
    return
   }
  }
  var grid: HueFrameGrid?=null
  // Niet op het eerste beeld wachten: de lampen horen te beginnen zodra er iets speelt. Is er nog geen leesbaar beeld,
  // dan begint de stream met de vaste filmkleur en glijdt het beeld erheen zodra het er is.
  if(settings.followsPicture && !fixedFlow.value) grid=source.sample()
  try {
   val all=client.lights()
   if(gen != generation) return
   channelGamuts=gamuts(configuration,all)
   if(snapshot == null) carriedSnapshot(configuration.id)?.let {snapshot=it;HuePendingSession.save(it)}
   if(snapshot == null) {
    val wanted=configuration.lightIds.toSet()
    val states=all.filter {wanted.isEmpty() || it.id in wanted}.associate {it.id to it.state}
    // Welke scène stuurde deze lampen aan (een automatisering)? Een fout hierbij houdt het kijken niet tegen.
    val sceneId=runCatching {client.activeSceneId(wanted)}.getOrNull()
    val smartSceneId=runCatching {client.activeSmartSceneId(wanted)}.getOrNull()
    val s=HueSnapshot(HueLightStore.credentials.value?.bridgeId.orEmpty(),configuration.id,System.currentTimeMillis(),states,sceneId,smartSceneId)
    // The viewing may have stopped during these questions; its state must not linger for the next one.
    if(gen != generation) return
    snapshot=s
    HuePendingSession.save(s)
   }
   client.startEntertainment(configuration.id)
   if(gen != generation) {releaseIfUnused(client,configuration.id);return}
  } catch(e: Exception) {
   errorFlow.value=e.message ?: e.javaClass.simpleName
   phaseFlow.value=Phase.Failed(errorFlow.value.orEmpty());nameFlow.value=null
   source.detach();frameSource=null
   return
  }
  val credentials=HueLightStore.credentials.value ?: return
  val st=HueEntertainmentStream()
  st.onFailure={reason -> scope.launch {streamFailed(reason,gen)}}
  try {
   withContext(Dispatchers.IO) {st.start(credentials.host,credentials.applicationKey,credentials.clientKey,configuration.id)}
  } catch(e: Exception) {
   errorFlow.value=e.message ?: e.javaClass.simpleName
   phaseFlow.value=Phase.Failed(errorFlow.value.orEmpty());nameFlow.value=null
   return
  }
  if(gen != generation) {st.stop();return}
  stream=st
  // Meteen het eerste beeld sturen, anders blijft de bridge wachten.
  var colors:List<HueChannelColor>
  if(grid != null && settings.followsPicture && !fixedFlow.value) {
   colors=bounded(grid.colors(configuration.channels,channelGamuts,areaTracker.resolve(grid.activeArea()),binTracker))
  }
  else {
   colors=fixedColors(configuration.channels)
   // Zonder beeldanalyse is de aftakking nergens voor nodig; volgen we het beeld wel, dan blijft hij staan.
   if(!settings.followsPicture || fixedFlow.value) source.detach()
  }
  receivedPicture=grid != null
  // Begonnen op de vaste filmkleur: het eerste echte beeld glijdt erheen in plaats van te springen.
  if(grid == null) smoother.seed(colors)
  // Van de oude stand naar het beeld (of de vaste kleur) glijden in plaats van springen.
  snapshot?.let {fadeIn.begin(it.fadeSeeds(configuration.channels,settings.maxBrightness));colors=fadeIn.apply(colors,0.0)}
  st.send(colors,configuration.id)
  colors.forEach {lastColors[it.channelId]=it}
  lastHeartbeat=now()
  phaseFlow.value=Phase.Streaming
 }

 /** De kleurendriehoek per kanaal. Een kanaal kan meerdere lampen bevatten; de eerste met een bekende gamut geldt. */
 private fun gamuts(configuration: HueEntertainmentConfiguration,lights: List<HueLightRecord>): Map<Int,HueGamut> {
  if(lights.isEmpty()) return emptyMap()
  val byId=lights.mapNotNull {light -> light.gamut?.let {light.id to it}}.toMap()
  if(byId.isEmpty()) return emptyMap()
  val out=HashMap<Int,HueGamut>()
  for(channel in configuration.channels) {
   for(lightId in channel.lightIds) {
    val gamut=byId[lightId] ?: continue
    out[channel.id]=gamut;break
   }
  }
  return out
 }

 /** De bridge laat de lampen los als er te lang geen pakket binnenkomt; eens per seconde de laatste kleur sturen houdt de stream in leven. */
 private fun sendHeartbeat(c: HueEntertainmentConfiguration,st: HueEntertainmentStream) {
  if(lastColors.isEmpty() || now()-lastHeartbeat < 1_000) return
  lastHeartbeat=now()
  st.send(lastColors.values.toList(),c.id)
 }

 /** Tijdens het inglijden naar de vaste kleur blijven de tussenstanden lopen; daarna alleen de hartslag. */
 private fun sendFixedOrHeartbeat(c: HueEntertainmentConfiguration,st: HueEntertainmentStream,delta: Double) {
  if(!fadeIn.isRunning) {sendHeartbeat(c,st);return}
  val faded=fadeIn.apply(fixedColors(c.channels),delta)
  faded.forEach {lastColors[it.channelId]=it}
  lastHeartbeat=now()
  st.send(faded,c.id)
 }

 private fun sendFrame(gen: Int,delta: Double) {
  val c=configuration;val st=stream
  if(gen != generation || c == null || st == null) return
  // Vaste filmstand: geen beeldanalyse, maar wel de hartslag.
  if(!settings.followsPicture || fixedFlow.value) {sendFixedOrHeartbeat(c,st,delta);return}
  val source=frameSource
  if(source == null) {if(handoff.isActive(now())) sendHeartbeat(c,st);return}
  // Na een zoekopdracht of terug naar live horen de uitsnede, het kleurtoonvak en de beweging niet meer bij het beeld.
  val jump=source.jumpVersion
  if(jump != lastJumpVersion) {
   lastJumpVersion=jump
   binTracker.reset();areaTracker.reset();motion.reset()
   lastSampleAt=null;lastGrid=null
  }
  // Alleen op het leestempo een nieuw beeld; daartussen glijden de lampen verder naar het laatste doel.
  var isNewSample=false
  val t=now()
  val sinceSample=lastSampleAt?.let {t-it}
  if(sinceSample == null || sinceSample >= loopIntervalMillis) {
   lastSampleAt=t
   val grid=source.sample()
   if(grid == null) {
    // Bufferen, een stilstaand beeld of een net begonnen zender: het laatste doel blijft staan en de stream blijft in leven.
    // Loopt het inglijden nog (het beeld was er bij de start nog niet), dan glijdt het naar de vaste kleur.
    loopIntervalMillis=baseIntervalMillis
   } else if(grid !== lastGrid) {
    lastGrid=grid
    isNewSample=true
    receivedPicture=true
    // Beweging bepaalt het tempo, de demping en of het aftiteling lijkt.
    motion.update(grid,delta)
    smoother.timeScale=motion.timeScale
    loopIntervalMillis=(motion.interval(baseIntervalMillis/1000.0)*1000).toLong()
    // Eerst de uitsnede bijwerken, dan pas de kleuren: één uitsnede voor alle kanalen, en hij
    // verspringt alleen als een nieuwe stand een paar frames aanhoudt.
    val area=areaTracker.resolve(grid.activeArea())
    lastTargets=bounded(grid.colors(c.channels,channelGamuts,area,binTracker))
   }
  }
  val targets=lastTargets
  // Nog geen beeld gehad, of een zwart beeld zonder kleuren. Dan niet zwijgen: zonder teken van leven laat de bridge
  // de ruimte na zo'n tien seconden los. Loopt het inglijden nog, dan glijdt het naar de vaste kleur.
  if(targets.isEmpty()) {sendFixedOrHeartbeat(c,st,delta);return}
  val smoothed=fadeIn.apply(flashLimiter.apply(smoother.smooth(targets,delta,isNewSample),delta),delta)
  smoothed.forEach {lastColors[it.channelId]=it}
  lastHeartbeat=now()
  st.send(smoothed,c.id)
 }

 /** Een weggevallen stream. Hoogstens één herstart per minuut, na twee seconden; lukt dat niet, dan speelt het beeld
  *  door en blijven de lampen staan. De herstart draagt het nummer van zijn kijkbeurt, zodat een late fout geen nieuwe
  *  beurt raakt. */
 private fun streamFailed(reason: String,gen: Int) {
  if(gen != generation) return
  val phase=phaseFlow.value
  val c=client;val configuration=configuration;val credentials=HueLightStore.credentials.value
  if(now()-streamRetriedAt < STREAM_RETRY_PAUSE_MILLIS || !(phase is Phase.Streaming || phase is Phase.Paused) || c == null || configuration == null || credentials == null) {failLighting(reason);return}
  streamRetriedAt=now()
  errorFlow.value=reason
  stream?.stop();stream=null
  scope.launch {
   delay(2_000)
   val p=phaseFlow.value
   if(gen != generation || !(p is Phase.Streaming || p is Phase.Paused)) return@launch
   try {
    // De bridge kan de sessie hebben losgelaten; eerst opnieuw aanzetten.
    c.startEntertainment(configuration.id)
    if(gen != generation) {releaseIfUnused(c,configuration.id);return@launch}
    val fresh=HueEntertainmentStream()
    // Met het nummer van deze kijkbeurt: een late fout mag een nieuwe beurt niet raken en hoeft de verlichting ook niet
    // meteen op te geven (zie `streamFailed`).
    fresh.onFailure={r -> scope.launch {streamFailed(r,gen)}}
    withContext(Dispatchers.IO) {fresh.start(credentials.host,credentials.applicationKey,credentials.clientKey,configuration.id)}
    if(gen != generation) {
     fresh.stop()
     // Gestopt terwijl de ruimte opnieuw werd aangezet: niet in de streamstand achterlaten.
     if(phaseFlow.value == Phase.Idle) runCatching {c.stopEntertainment(configuration.id)}
     return@launch
    }
    stream=fresh;errorFlow.value=null
   } catch(e: Exception) {failLighting(e.message ?: e.javaClass.simpleName)}
  }
 }

 /** Vraagt de bridge of de ruimte nog speelt. Loopt naast de lus, zodat een trage bridge het sturen niet ophoudt. */
 private fun checkArea(gen: Int) {
  val c=client ?: return
  val configuration=configuration ?: return
  if(statusPending) return
  statusPending=true
  scope.launch {
   try {
    val status=try {
     withContext(Dispatchers.IO) {c.entertainmentStatus(configuration.id)}
    } catch(e: Exception) {null}
    if(gen == generation && status == "inactive") reclaimArea(gen)
   } finally {
    statusPending=false
   }
  }
 }

 /**
  * De bridge heeft de ruimte losgelaten terwijl er gespeeld wordt: eerst opnieuw aanzetten en een nieuwe stream
  * openen. Hooguit drie keer per kijkbeurt, met vijftien seconden ertussen, zodat wie het in de Hue-app zelf stopt
  * niet tegengewerkt blijft worden.
  */
 private fun reclaimArea(gen: Int) {
  val c=client ?: return
  val configuration=configuration ?: return
  val credentials=HueLightStore.credentials.value ?: return
  if(gen != generation || phaseFlow.value !is Phase.Streaming || reclaims >= 3 ||
     now()-lastReclaimAt < 15_000 || handoff.isActive(now())) return
  reclaims++;lastReclaimAt=now()
  scope.launch {
   try {
    c.startEntertainment(configuration.id)
    if(gen != generation) {releaseIfUnused(c,configuration.id);return@launch}
    val fresh=HueEntertainmentStream()
    fresh.onFailure={r -> scope.launch {streamFailed(r,gen)}}
    withContext(Dispatchers.IO) {fresh.start(credentials.host,credentials.applicationKey,credentials.clientKey,configuration.id)}
    if(gen != generation || phaseFlow.value !is Phase.Streaming) {fresh.stop();return@launch}
    stream?.stop()
    stream=fresh
    errorFlow.value=null
   } catch(e: Exception) {
    // Niet opgeven: bij de volgende standvraag mag het opnieuw.
   }
  }
 }

 /** A request to switch the area on arrived after the viewing was over: let go again, or the bridge ignores the
  *  restore. With a new viewing running the area is hers. */
 private suspend fun releaseIfUnused(client: HueBridgeClient,configurationId: String) {
  if(phaseFlow.value == Phase.Idle) runCatching {client.stopEntertainment(configurationId)}
 }

 private fun failLighting(reason: String) {
  val p=phaseFlow.value
  if(!(p is Phase.Streaming || p is Phase.Paused)) return
  errorFlow.value=reason
  phaseFlow.value=Phase.Failed(reason);nameFlow.value=null
 }

 /** Houdt de stream in leven tijdens pauzeren en beslist of de sessie moet eindigen. `true` als de lus moet stoppen. */
 private suspend fun handlePause(ticks: Int): Boolean {
  // Geen stream betekent even geen verbinding; de lus moet blijven lopen, anders kan een herstart nooit meer landen.
  val c=configuration ?: return false
  val st=stream ?: return false
  val pausedFor=pausedSince?.let {now()-it} ?: 0L
  when(settings.pauseBehavior) {
   HuePauseBehavior.Restore -> if(pausedFor > PAUSE_RESTORE_MILLIS) {end(HueSessionEndReason.PlaybackStopped);return true}
   HuePauseBehavior.Dim -> {
    // In een paar seconden naar een rustige gloed; niet in één sprong. De ondergrens is bewust
    // niet lager: op 8% leek het licht uit te gaan. 20% blijft een zichtbare gloed (4 november 2026).
    for((channel,color) in lastColors.entries.toList()) lastColors[channel]=color.copy(brightness=max(color.brightness*PAUSE_DIM_STEP,PAUSE_DIM_FLOOR))
    if(ticks%5 == 0) st.send(lastColors.values.toList(),c.id)
   }
   HuePauseBehavior.Hold -> if(ticks%5 == 0) st.send(lastColors.values.toList(),c.id)
  }
  return false
 }

 /** Eén warme filmkleur voor alle kanalen, voor als het beeld niet gevolgd wordt. */
 private fun fixedColors(channels: List<HueEntertainmentChannel>): List<HueChannelColor> {
  // Tot en met "hoog" (1) een plafond; "extra hoog" (1,3) versterkt de vaste stand (Apple: `levelBoost`).
  val brightness=min(settings.maxBrightness.coerceIn(0.0,1.0)*0.6*HueColorMath.levelBoost(settings.maxBrightness),1.0)
  return channels.map {HueChannelColor(it.id,0.4595,0.4105,brightness)}
 }

 /** Beeldkleur naar lampwaarde: intensiteit, kleurbehoud en de harde helderheidsgrens (Apple: `applyLevels`). */
 private fun bounded(colors: List<HueChannelColor>): List<HueChannelColor> =
  colors.map {HueColorMath.applyLevels(it,settings.intensity,settings.maxBrightness,channelGamuts[it.channelId])}

 // MARK: Testen zonder video

 /** Zet de lampen een paar seconden in een rustige kleurwisseling en herstelt daarna: de test van de hele keten. */
 suspend fun runDiagnostic(seconds: Int=6,pattern: HueTestPattern=HueTestPattern.ColorWheel) {
  val credentials=HueLightStore.credentials.value
  val c=HueLightStore.makeClient()
  val configuration=HueLightStore.selectedConfiguration
  if(credentials == null || c == null || configuration == null) {errorFlow.value="Koppel eerst een bridge en kies een ruimte.";return}
  // De test neemt zelf een beginstand; naast een lopende sessie of achtergebleven spoor zou hij de stand van vóór het kijken overschrijven.
  if(isActiveSession()) {errorFlow.value="Stop eerst de lichtsynchronisatie voordat je test.";return}
  if(hasLeftover) {errorFlow.value="Zet eerst de vorige verlichting terug voordat je test.";return}
  generation++
  val gen=generation
  phaseFlow.value=Phase.Streaming;nameFlow.value=configuration.name;errorFlow.value=null
  var st:HueEntertainmentStream?=null
  try {
   val wanted=configuration.lightIds.toSet()
   val states=c.lights().filter {wanted.isEmpty() || it.id in wanted}.associate {it.id to it.state}
   val testSceneId=runCatching {c.activeSceneId(wanted)}.getOrNull()
   val testSmartSceneId=runCatching {c.activeSmartSceneId(wanted)}.getOrNull()
   val s=HueSnapshot(credentials.bridgeId,configuration.id,System.currentTimeMillis(),states,testSceneId,testSmartSceneId)
   HuePendingSession.save(s)
   c.startEntertainment(configuration.id)
   val stream=HueEntertainmentStream()
   withContext(Dispatchers.IO) {stream.start(credentials.host,credentials.applicationKey,credentials.clientKey,configuration.id)}
   st=stream
   // Lamp voor lamp: elke lamp krijgt drie seconden, van links naar rechts zoals de posities in de Hue-app.
   val order=HueTestPattern.leftToRight(configuration.channels)
   val steps=if(pattern == HueTestPattern.LampByLamp) max(1,order.size*HueTestPattern.STEPS_PER_LAMP) else max(1,seconds*5)
   for(step in 0 until steps) {
    if(gen != generation) break
    val colors=when(pattern) {
     HueTestPattern.ColorWheel -> {
      // Rustige, volledig verzadigde kleuren rond de kleurencirkel.
      val angle=step.toDouble()/steps*2*Math.PI
      val xy=HueColorMath.xy(0.5+0.5*cos(angle),0.5+0.5*cos(angle+2*Math.PI/3),0.5+0.5*cos(angle+4*Math.PI/3))
      configuration.channels.map {HueChannelColor(it.id,xy.x,xy.y,min(0.9,settings.maxBrightness))}
     }
     HueTestPattern.LampByLamp -> {
      val lamp=min(step/HueTestPattern.STEPS_PER_LAMP,order.size-1)
      testDescriptionFlow.value="Lamp ${lamp+1} van ${order.size}, van links naar rechts"
      HueTestPattern.colors(configuration.channels,order[lamp],lamp,min(0.9,settings.maxBrightness))
     }
    }
    stream.send(colors,configuration.id)
    delay(200)
   }
   stream.stop();st=null
   runCatching {c.stopEntertainment(configuration.id)}
   c.waitUntilEntertainmentEnds(configuration.id,TEARDOWN_TIMEOUT_MILLIS)
   // De bewaarde stand pas wissen als hij echt teruggezet is (4 november 2026).
   if(gen == generation && applyRestore(c,s,gen)) HuePendingSession.clear()
  } catch(e: Exception) {
   errorFlow.value=e.message ?: e.javaClass.simpleName
   st?.stop()
  } finally {
   testDescriptionFlow.value=null
   if(gen == generation) {phaseFlow.value=Phase.Idle;nameFlow.value=null}
  }
 }
}
