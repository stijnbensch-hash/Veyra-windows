package com.veyra.windows.data.lighting

import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Fouten van de bridge, met teksten die de gebruiker kan lezen (Apple: `HueBridgeError`). */
class HueBridgeException(val kind: Kind,message: String): Exception(message) {
 enum class Kind {NotPaired,LinkButtonNotPressed,Http,Transport,UnexpectedReply,CertificateRejected}
 companion object {
  fun notPaired() = HueBridgeException(Kind.NotPaired,"De bridge is nog niet gekoppeld.")
  fun linkButton() = HueBridgeException(Kind.LinkButtonNotPressed,"Druk op de ronde knop op de Hue Bridge en probeer het daarna opnieuw.")
  fun http(code: Int) = HueBridgeException(Kind.Http,"De bridge antwoordde met fout $code.")
  fun transport(reason: String) = HueBridgeException(Kind.Transport,reason)
  fun unexpected() = HueBridgeException(Kind.UnexpectedReply,"Het antwoord van de bridge was niet te lezen.")
  fun certificate() = HueBridgeException(Kind.CertificateRejected,"De bridge op dit adres is niet de bridge die je eerder koppelde.")
 }
}

/**
 * Praten met de bridge op je eigen netwerk: koppelen, uitlezen, scènes, herstellen (Apple: `HueBridgeClient`).
 * De bridge spreekt alleen HTTPS met een eigen certificaat. Bij het koppelen accepteren we het één keer en
 * bewaren de SHA-256-vingerafdruk; daarna wordt een ander certificaat op dat adres geweigerd. De snelle
 * lichtupdates lopen niet hier maar via [HueEntertainmentStream].
 */
class HueBridgeClient(val host: String,private val applicationKey: String?=null,private val pinnedFingerprint: String?=null) {
 @Volatile private var observed: String?=null
 /** Wordt aangeroepen zodra we het certificaat voor het eerst zien. Buiten de hoofdthread. */
 @Volatile var onFingerprint: ((String)->Unit)?=null
 /** De vingerafdruk die deze client bij de bridge zag. Na het koppelen bewaren. */
 val fingerprint: String? get() = observed

 private val trust=object: X509TrustManager {
  override fun checkClientTrusted(chain: Array<X509Certificate>,authType: String) = throw java.security.cert.CertificateException("geen clientcertificaten")
  override fun checkServerTrusted(chain: Array<X509Certificate>,authType: String) {
   val leaf=chain.firstOrNull() ?: throw java.security.cert.CertificateException("geen certificaat")
   val print=fingerprintOf(leaf.encoded)
   val first:Boolean
   synchronized(this@HueBridgeClient) {first=observed == null;if(first) observed=print}
   if(first) onFingerprint?.invoke(print)
   // De bridge is zijn eigen uitgever: precies dit certificaat is de enige goedkeuring, en alleen als het de bewaarde is.
   if(pinnedFingerprint != null && !print.equals(pinnedFingerprint,ignoreCase=true)) throw java.security.cert.CertificateException("andere bridge")
  }
  override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
 }
 private val http: OkHttpClient by lazy {
  val context=SSLContext.getInstance("TLS").apply {init(null,arrayOf(trust),null)}
  OkHttpClient.Builder().sslSocketFactory(context.socketFactory,trust)
   // De bridge heeft een certificaat op zijn id, niet op het adres; de vingerafdruk is de controle.
   .hostnameVerifier {_,_ -> true}
   .connectTimeout(8,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).build()
 }

 // MARK: Koppelen

 /** Vraagt een app-sleutel aan; de gebruiker moet daarvoor op de knop op de bridge drukken. */
 suspend fun pair(deviceName: String="Veyra"): Pair<String,String> {
  val body=JSONObject().put("devicetype","$deviceName#windows").put("generateclientkey",true)
  val array=try {JSONArray(send("POST","/api",body,authorized=false))} catch(e: org.json.JSONException) {throw HueBridgeException.unexpected()}
  for(i in 0 until array.length()) {
   val entry=array.optJSONObject(i) ?: continue
   entry.optJSONObject("success")?.let {success ->
    val key=success.optString("username");val client=success.optString("clientkey")
    if(key.isNotEmpty() && client.isNotEmpty()) return key to client
   }
   entry.optJSONObject("error")?.let {error ->
    // 101 is "link button not pressed": de enige fout die de gebruiker zelf kan oplossen.
    if(error.optInt("type") == 101) throw HueBridgeException.linkButton()
    throw HueBridgeException.transport(error.optString("description").ifEmpty {"Onbekende fout van de bridge."})
   }
  }
  throw HueBridgeException.unexpected()
 }

 /** Het bridge-id, om later te weten dat we met dezelfde bridge praten. */
 suspend fun bridgeId(key: String): String {
  val o=try {JSONObject(send("GET","/api/$key/config",authorized=false))} catch(e: org.json.JSONException) {throw HueBridgeException.unexpected()}
  return o.optString("bridgeid").ifEmpty {throw HueBridgeException.unexpected()}
 }

 // MARK: Lezen

 suspend fun lights(): List<HueLightRecord> = parse(send("GET","/clip/v2/resource/light")) {d ->
  val color=d.optJSONObject("color")?.optJSONObject("xy")?.let {HueXY(it.optDouble("x"),it.optDouble("y"))}
  val ct=d.optJSONObject("color_temperature")
  // `mirek_valid` false: de lamp staat nu niet in wit. Terugzetten zou een kleurlamp naar wit schakelen, dus laten we de waarde weg.
  val mirek=if(ct == null || ct.has("mirek_valid") && !ct.optBoolean("mirek_valid")) null else ct.optInt("mirek").takeIf {ct.has("mirek") && !ct.isNull("mirek")}
  val caps=d.optJSONObject("capabilities")
  HueLightRecord(d.getString("id"),d.optJSONObject("metadata")?.optString("name")?.ifEmpty {null} ?: "Lamp",
   HueLightState(d.optJSONObject("on")?.optBoolean("on") ?: false,d.optJSONObject("dimming")?.optDouble("brightness")?.takeIf {!it.isNaN()},color,mirek),
   supportsColor=d.has("color") || caps?.has("color") == true,
   supportsColorTemperature=d.has("color_temperature") || caps?.has("color_temperature") == true,gradientPoints=d.optJSONObject("gradient")?.optJSONArray("points")?.length(),
   gamut=parseGamut(d.optJSONObject("color")))
 }

 /**
  * De kleurendriehoek van een lamp uit de bridge halen.
  *
  * De CLIP-v2-API geeft `color.gamut` met drie xy-punten en `gamut_type`. Ontbreekt een van beide, dan clampen we niets
  * en laat de bridge het zelf uitzoeken -- beter dan een verkeerde driehoek gebruiken.
  */
 private fun parseGamut(color: JSONObject?): HueGamut? {
  val g=color?.optJSONObject("gamut") ?: return HueGamut.ofType(color?.optString("gamut_type"))
  fun point(name: String): HueXY? {
   val p=g.optJSONObject(name) ?: return null
   if(!p.has("x") || !p.has("y")) return null
   return HueXY(p.optDouble("x"),p.optDouble("y"))
  }
  val red=point("red") ?: return null
  val green=point("green") ?: return null
  val blue=point("blue") ?: return null
  return HueGamut(red,green,blue)
 }

 suspend fun entertainmentConfigurations(): List<HueEntertainmentConfiguration> = parse(send("GET","/clip/v2/resource/entertainment_configuration")) {d ->  val channels=d.optJSONArray("channels") ?: JSONArray()
  HueEntertainmentConfiguration(d.getString("id"),d.optJSONObject("metadata")?.optString("name")?.ifEmpty {null} ?: "Ruimte",d.optString("status","inactive"),
   (0 until channels.length()).mapNotNull {i ->
    val c=channels.optJSONObject(i) ?: return@mapNotNull null
    if(!c.has("channel_id")) return@mapNotNull null
    val p=c.optJSONObject("position");val members=c.optJSONArray("members") ?: JSONArray()
    HueEntertainmentChannel(c.getInt("channel_id"),p?.optDouble("x",0.0) ?: 0.0,p?.optDouble("y",0.0) ?: 0.0,p?.optDouble("z",0.0) ?: 0.0,
     (0 until members.length()).mapNotNull {m -> members.optJSONObject(m)?.optJSONObject("service")?.optString("rid")?.ifEmpty {null}})
   })
 }

 suspend fun scenes(): List<HueSceneRecord> = parse(send("GET","/clip/v2/resource/scene")) {d -> HueSceneRecord(d.getString("id"),d.optJSONObject("metadata")?.optString("name")?.ifEmpty {null} ?: "Scène")}

 /**
  * De scène die nu actief is en de meeste van deze lampen aanstuurt, of `null`. Een automatisering van de Hue-app
  * zet een scène aan die als "actief" gemeld blijft staan; die moet na het kijken terugkomen (Apple: `activeSceneID`).
  */
 suspend fun activeSceneId(lightIds: Set<String>): String? = HueActiveScene.pick(parse(send("GET","/clip/v2/resource/scene")) {d ->
  val actions=d.optJSONArray("actions") ?: JSONArray()
  HueActiveScene.Candidate(d.getString("id"),d.optJSONObject("status")?.optString("active")?.ifEmpty {null},
   (0 until actions.length()).mapNotNull {a -> actions.optJSONObject(a)?.optJSONObject("target")?.optString("rid")?.ifEmpty {null}}.toSet())
 },lightIds)

 /**
  * De slimme scène (tijdgestuurde automatisering) die nu actief is en de meeste van deze lampen aanstuurt, of `null`. Een slimme
  * scène kent zelf geen lampen: die volgen uit de scènes waar haar tijdvakken naar wijzen (Apple: `activeSmartSceneID`).
  */
 suspend fun activeSmartSceneId(lightIds: Set<String>): String? {
  val lightsByScene=parse(send("GET","/clip/v2/resource/scene")) {d ->
   val actions=d.optJSONArray("actions") ?: JSONArray()
   d.getString("id") to (0 until actions.length()).mapNotNull {a -> actions.optJSONObject(a)?.optJSONObject("target")?.optString("rid")?.ifEmpty {null}}.toSet()
  }.toMap()
  return HueActiveScene.pick(parse(send("GET","/clip/v2/resource/smart_scene")) {d ->
   val weeks=d.optJSONArray("week_timeslots") ?: JSONArray()
   val sceneIds=HashSet<String>()
   for(w in 0 until weeks.length()) {
    val slots=weeks.optJSONObject(w)?.optJSONArray("timeslots") ?: continue
    for(s in 0 until slots.length()) slots.optJSONObject(s)?.optJSONObject("target")?.optString("rid")?.ifEmpty {null}?.let {sceneIds.add(it)}
   }
   HueActiveScene.Candidate(d.getString("id"),d.optString("state").ifEmpty {null},sceneIds.flatMap {lightsByScene[it] ?: emptySet()}.toSet())
  },lightIds)
 }

 /** Zet een slimme scène weer aan: de bridge kiest zelf het tijdvak dat nu geldt. */
 suspend fun recallSmartScene(smartSceneId: String) {send("PUT","/clip/v2/resource/smart_scene/$smartSceneId",JSONObject().put("recall",JSONObject().put("action","activate")))}

 /**
  * Wat de scène per lamp instelt, om na het terugzetten te kunnen controleren of de lampen er ook naartoe zijn gegaan.
  * De status "actief" zegt daar niets over: tijdens het streamen blijft de scène als actief gemeld staan terwijl de lampen
  * iets anders doen. Een scène zonder vaste lampwaarden (dynamisch) geeft een lege map; die is niet te controleren.
  */
 suspend fun sceneTargets(sceneId: String): Map<String,HueLightState> {
  val out=LinkedHashMap<String,HueLightState>()
  parse(send("GET","/clip/v2/resource/scene/$sceneId")) {d -> d.optJSONArray("actions") ?: JSONArray()}.firstOrNull()?.let {actions ->
   for(i in 0 until actions.length()) {
    val a=actions.optJSONObject(i) ?: continue
    val rid=a.optJSONObject("target")?.optString("rid")?.ifEmpty {null} ?: continue
    val detail=a.optJSONObject("action") ?: continue
    val xy=detail.optJSONObject("color")?.optJSONObject("xy")
    out[rid]=HueLightState(detail.optJSONObject("on")?.optBoolean("on",true) ?: true,
     detail.optJSONObject("dimming")?.takeIf {it.has("brightness")}?.optDouble("brightness"),
     xy?.let {HueXY(it.optDouble("x"),it.optDouble("y"))},
     detail.optJSONObject("color_temperature")?.takeIf {it.has("mirek")}?.optInt("mirek"))
   }
  }
  return out
 }

 /**
  * Wat de lichtsensoren van de bridge melden. De sensoren staan alleen in de oudere API (v1), die dezelfde app-sleutel
  * gebruikt. De sleutel zit daar in het pad; hij komt nergens in een logregel of melding.
  */
 suspend fun sensorReadings(): HueSensorReadings {
  val key=applicationKey ?: throw HueBridgeException.notPaired()
  return HueDarkness.readings(send("GET","/api/$key/sensors",authorized=false))
 }

 // MARK: Entertainment aan en uit

 suspend fun startEntertainment(configurationId: String) {send("PUT","/clip/v2/resource/entertainment_configuration/$configurationId",JSONObject().put("action","start"))}
 suspend fun stopEntertainment(configurationId: String) {send("PUT","/clip/v2/resource/entertainment_configuration/$configurationId",JSONObject().put("action","stop"))}

 /**
  * De stand van de entertainmentruimte zoals de bridge hem meldt: "active" of "inactive".
  *
  * Nodig na het stoppen: de bridge bouwt de ruimte niet meteen af. Een schrijfopdracht naar de lampen die in dat gat
  * valt wordt naast zich neergelegd, en dan blijft de verlichting staan waar de stream hem liet (4 november 2026).
  */
 suspend fun entertainmentStatus(configurationId: String): String =
  parse(send("GET","/clip/v2/resource/entertainment_configuration/$configurationId")) {it.optString("status","inactive")}.firstOrNull() ?: "inactive"

 /** Wacht tot de bridge de ruimte heeft losgelaten; `false` als dat binnen de tijd niet gebeurde. */
 suspend fun waitUntilEntertainmentEnds(configurationId: String,timeoutMillis: Long): Boolean {
  val deadline=System.nanoTime()/1_000_000L+timeoutMillis
  while(System.nanoTime()/1_000_000L < deadline) {
   if(runCatching {entertainmentStatus(configurationId)}.getOrNull() == "inactive") return true
   delay(250)
  }
  return runCatching {entertainmentStatus(configurationId)}.getOrNull() == "inactive"
 }

 // MARK: Terugzetten

 /** Zet de vastgelegde toestand terug: lampen die uit stonden gaan weer uit, de rest krijgt helderheid en kleur of temperatuur terug. */
 suspend fun restore(snapshot: HueSnapshot,lights: List<HueLightRecord>) {
  val byId=lights.associateBy {it.id}
  var firstError:Exception?=null
  for((id,state) in snapshot.lights) {
   val body=JSONObject().put("on",JSONObject().put("on",state.isOn))
   if(state.isOn) {
    state.brightness?.let {body.put("dimming",JSONObject().put("brightness",it))}
    val xy=state.xy
    if(state.mirek != null && byId[id]?.supportsColorTemperature == true) body.put("color_temperature",JSONObject().put("mirek",state.mirek))
    else if(xy != null && byId[id]?.supportsColor == true) body.put("color",JSONObject().put("xy",JSONObject().put("x",xy.x).put("y",xy.y)))
   }
   // Eén lamp die niet meewerkt mag de rest van het herstel niet tegenhouden.
   try {send("PUT","/clip/v2/resource/light/$id",body)} catch(e: Exception) {if(firstError == null) firstError=e}
  }
  firstError?.let {throw it}
 }

 /** Zet één lamp aan of uit. Zonder helderheid laat de bridge kleur en helderheid staan (Apple: `setLight`). */
 suspend fun setLight(id: String,on: Boolean,brightness: Double?=null) {
  val body=JSONObject().put("on",JSONObject().put("on",on))
  if(brightness != null) body.put("dimming",JSONObject().put("brightness",brightness))
  send("PUT","/clip/v2/resource/light/$id",body)
 }

 /** `action`: "active" (de scène zoals hij hoort te lopen) of "static" (de vaste lampwaarden opnieuw zetten, ook als de bridge de scène al als actief kent). */
 suspend fun recallScene(sceneId: String,action: String="active") {send("PUT","/clip/v2/resource/scene/$sceneId",JSONObject().put("recall",JSONObject().put("action",action)))}

 // MARK: Transport

 private fun <T> parse(raw: String,map: (JSONObject)->T): List<T> {
  val data=try {JSONObject(raw).getJSONArray("data")} catch(e: org.json.JSONException) {throw HueBridgeException.unexpected()}
  return try {(0 until data.length()).map {map(data.getJSONObject(it))}} catch(e: org.json.JSONException) {throw HueBridgeException.unexpected()}
 }

 private suspend fun send(method: String,path: String,body: JSONObject?=null,authorized: Boolean=true): String = withContext(Dispatchers.IO) {
  val builder=Request.Builder().url("https://$host$path")
  if(authorized) builder.header("hue-application-key",applicationKey ?: throw HueBridgeException.notPaired())
  val payload=body?.toString()?.toRequestBody("application/json".toMediaType())
  builder.method(method,payload ?: if(method == "GET") null else "".toRequestBody())
  try {
   http.newCall(builder.build()).execute().use {response ->
    if(!response.isSuccessful) throw HueBridgeException.http(response.code)
    response.body?.string().orEmpty()
   }
  } catch(e: HueBridgeException) {throw e}
  catch(e: javax.net.ssl.SSLException) {throw if(pinnedFingerprint != null) HueBridgeException.certificate() else HueBridgeException.transport(e.message ?: "Beveiligde verbinding mislukt.")}
  catch(e: java.io.IOException) {throw HueBridgeException.transport(e.message ?: "De bridge is niet bereikbaar.")}
 }

 companion object {
  /** SHA-256 van het certificaat, kleine letters hexadecimaal; gelijk aan Apple's `fingerprint(of:)`. */
  fun fingerprintOf(der: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(der).joinToString("") {"%02x".format(it)}
 }
}
