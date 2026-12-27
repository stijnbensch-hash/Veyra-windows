package com.veyra.windows.data.lighting

import java.net.DatagramSocket
import java.net.InetAddress
import java.security.SecureRandom
import org.bouncycastle.tls.CipherSuite
import org.bouncycastle.tls.DTLSClientProtocol
import org.bouncycastle.tls.DTLSTransport
import org.bouncycastle.tls.PSKTlsClient
import org.bouncycastle.tls.ProtocolVersion
import org.bouncycastle.tls.UDPTransport
import org.bouncycastle.tls.BasicTlsPSKIdentity
import org.bouncycastle.tls.crypto.impl.bc.BcTlsCrypto

/** Het streampakket (versie 2) van de Hue-entertainmentstream, los van het netwerk zodat de bytes te controleren zijn (Apple: `HueEntertainmentStream.packet`, Google TV: `lighting/HueEntertainmentStream.kt`). */
object HuePacket {
 /** Met 0x00 leest de bridge de xy-waarden als rood, groen en blauw en worden de kleuren onzin. */
 const val COLOR_SPACE_XY=0x01
 /** De bridge neemt per pakket hooguit twintig kanalen aan. */
 const val MAX_CHANNELS_PER_PACKET=20
 /** De clientsleutel van de bridge is 32 tekens hexadecimaal; de PSK zelf zijn de 16 bytes. `null` als het geen hexadecimale sleutel is. */
 fun clientKeyBytes(hex: String): ByteArray? {
  val h=hex.trim()
  if(h.length != 32) return null
  return ByteArray(16) {i -> h.substring(i*2,i*2+2).toIntOrNull(16)?.toByte() ?: return null}
 }
 /**
  * "HueStream" (9), versie 2.0 (2), volgnummer (1), gereserveerd (2), kleurruimte (1: 0x00 = RGB, 0x01 = xy met helderheid; wij rekenen in xy), gereserveerd (1),
  * configuratie-id (36, UTF-8, met nullen aangevuld); daarna per kanaal 7 bytes: kanaal (1), x, y, helderheid (elk 16 bits big-endian).
  */
 fun build(configurationId: String,colors: List<HueChannelColor>,sequence: Int): ByteArray {
  val out=java.io.ByteArrayOutputStream(52+colors.size*7)
  out.write("HueStream".toByteArray(Charsets.UTF_8))
  out.write(0x02);out.write(0x00)
  out.write(sequence and 0xFF)
  out.write(0x00);out.write(0x00)
  out.write(COLOR_SPACE_XY)
  out.write(0x00)
  val id=configurationId.toByteArray(Charsets.UTF_8).copyOf(minOf(36,configurationId.toByteArray(Charsets.UTF_8).size))
  out.write(id.copyOf(36))
  for(color in colors.take(MAX_CHANNELS_PER_PACKET)) {
   out.write(color.channelId.coerceIn(0,255))
   for(value in doubleArrayOf(color.x,color.y,color.brightness)) {
    val v=Math.round(value*65535).toInt().coerceIn(0,65535)
    out.write(v shr 8);out.write(v and 0xFF)
   }
  }
  return out.toByteArray()
 }
}

/**
 * De snelle lichtstream naar de bridge: DTLS 1.2 over UDP poort 2100 met een vooraf gedeelde sleutel
 * (identity = app-sleutel, psk = de 16 bytes van de client-sleutel). Android kent geen DTLS in de platformbibliotheek; de
 * handdruk loopt via BouncyCastle. Aan deze kant geen certificaatcontrole: de sleutel is de beveiliging.
 */
class HueEntertainmentStream {
 class StreamException(message: String): Exception(message)
 @Volatile var isRunning=false
  private set
 /** Meldt een weggevallen verbinding. De sessie beslist wat er dan gebeurt; dit kanaal beëindigt nooit zelf de weergave. */
 @Volatile var onFailure: ((String)->Unit)?=null
 private var socket: DatagramSocket?=null
 private var transport: DTLSTransport?=null
 private var sequence=0
 private val lock=Any()
 // Eigen draad voor alles wat het netwerk raakt: de sessie draait op de hoofdthread, waar een socket niet mag.
 private val io=java.util.concurrent.Executors.newSingleThreadExecutor {Thread(it,"veyra-hue-stream").apply {isDaemon=true}}

 /** Zet de DTLS-verbinding op. Blokkeert tot de handdruk klaar is: aanroepen buiten de hoofdthread. */
 fun start(host: String,identity: String,psk: String,configurationId: String) {
  stop()
  if(configurationId.toByteArray(Charsets.UTF_8).size > 36) throw StreamException("De entertainmentruimte heeft een id dat niet in een streampakket past.")
  try {
   val pskBytes=HuePacket.clientKeyBytes(psk) ?: throw StreamException("De bridge gaf geen bruikbare clientsleutel. Koppel opnieuw.")
   val udp=DatagramSocket().apply {connect(InetAddress.getByName(host),PORT);soTimeout=0}
   val client=object: PSKTlsClient(BcTlsCrypto(SecureRandom()),BasicTlsPSKIdentity(identity.toByteArray(Charsets.UTF_8),pskBytes)) {
    override fun getSupportedCipherSuites() = IMPLEMENTED_SUITES
    override fun getSupportedVersions() = ProtocolVersion.DTLSv12.only()
   }
   val dtls=DTLSClientProtocol().connect(client,UDPTransport(udp,MTU))
   synchronized(lock) {socket=udp;transport=dtls;sequence=0;isRunning=true}
  } catch(e: Exception) {
   stop()
   throw StreamException("De lichtstream kon niet starten: ${e.message ?: e.javaClass.simpleName}")
  }
 }

 fun stop() {
  synchronized(lock) {
   isRunning=false
   val t=transport;val u=socket
   transport=null;socket=null
   // De DTLS-afsluiting stuurt nog een pakket; dat hoort niet op de aanroepende (mogelijk hoofd)thread.
   if(t != null || u != null) io.execute {runCatching {t?.close()};runCatching {u?.close()}}
  }
 }

 /** Zet één beeldmoment op de lampen; kanalen die ontbreken blijven staan waar ze stonden. */
 fun send(colors: List<HueChannelColor>,configurationId: String) {
  val t:DTLSTransport
  val packet:ByteArray
  synchronized(lock) {
   t=transport ?: return
   if(!isRunning) return
   packet=HuePacket.build(configurationId,colors,sequence)
   sequence=(sequence+1) and 0xFF
  }
  io.execute {
   try {t.send(packet,0,packet.size)} catch(e: Exception) {
    val was=isRunning
    isRunning=false
    if(was) onFailure?.invoke(e.message ?: e.javaClass.simpleName)
   }
  }
 }

 companion object {
  const val PORT=2100
  private const val MTU=1500
  /** Wat een bridge met een vooraf gedeelde sleutel aankan: RFC 5487 (GCM) en RFC 4279 (CBC). */
  val PSK_CIPHER_SUITE_NUMBERS=intArrayOf(0x00A8,0x00A9,0x008C,0x008D)
  /** Wat deze implementatie ook echt kan spreken. De bridge kiest TLS_PSK_WITH_AES_128_GCM_SHA256 (0x00A8); de andere drie bieden we niet aan zolang we ze niet kunnen afhandelen. */
  private val IMPLEMENTED_SUITES=intArrayOf(CipherSuite.TLS_PSK_WITH_AES_128_GCM_SHA256)
 }
}
