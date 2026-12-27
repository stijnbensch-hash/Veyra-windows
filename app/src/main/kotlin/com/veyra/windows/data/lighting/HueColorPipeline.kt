package com.veyra.windows.data.lighting

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Van beeld naar lichtwaarden, zonder netwerk en zonder speler (Apple: `HueColorPipeline.swift`, Google TV: `lighting/HueColorPipeline.kt`). Alles is puur. */
object HueColorMath {
 /** sRGB-component (0...1) naar lineair licht. */
 fun linear(value: Double): Double {
  val c=value.coerceIn(0.0,1.0)
  return if(c <= 0.04045) c/12.92 else ((c+0.055)/1.055).pow(2.4)
 }
 /** Overheersende kleur als CIE 1931 xy. */
 fun xy(red: Double,green: Double,blue: Double): HueXY = xyLinear(linear(red),linear(green),linear(blue))

 /**
  * Hetzelfde, met waarden die al lineair zijn.
  *
  * Middelen hoort in lineair licht te gebeuren: het gemiddelde van twee gamma-gecodeerde waarden is niet het gemiddelde
  * licht. Een zone half zwart en half wit gaf via de oude route 0,21 in plaats van 0,50 -- de lampen kregen dus minder
  * dan de helft van het licht dat ze hoorden te krijgen.
  */
 fun xyLinear(linearRed: Double,linearGreen: Double,linearBlue: Double): HueXY {
  val x=0.4124*linearRed+0.3576*linearGreen+0.1805*linearBlue
  val y=0.2126*linearRed+0.7152*linearGreen+0.0722*linearBlue
  val z=0.0193*linearRed+0.1192*linearGreen+0.9505*linearBlue
  val total=x+y+z
  // Vrijwel zwart heeft geen betekenisvolle kleur; neutraal is dan het eerlijkst.
  if(total <= 0.0001) return HueXY(0.3227,0.3290)
  return HueXY(x/total,y/total)
 }

 /** Versterking vóór de tooncurve: een gewoon donkere scène dooft de lampen niet meteen.
  *  Van 1,8 naar 2,2 op 4 november 2026: alles mocht een tikkeltje feller. Wit blijft precies 1. */
 const val GAIN=2.2

 /** Waar de tooncurve begint af te vlakken. */
 const val KNEE=0.55

 /**
  * Lineaire helderheid naar lampwaarde, met een zachte knik in plaats van een harde grens.
  *
  * `min(waarde * 1,8, 1)` maakt alles boven 0,55 even fel: een fel verlichte scène leverde één vlakke plaat licht op en
  * verloor al het verschil tussen highlights. Boven de knik vlakt de curve af, zodat fel en heel fel uit elkaar blijven.
  * De curve wordt zo geschaald dat puur wit precies 1 geeft: de lamp hoort bij een witte scène vol te branden.
  */
 fun toneMap(value: Double): Double {
  val scaled=value.coerceIn(0.0,1.0)*GAIN
  if(scaled <= KNEE) return scaled
  val rest=(scaled-KNEE)/(1-KNEE)
  // 1 - e^(-x) nadert 1 maar haalt het niet; monotoon en zonder sprong bij de knik.
  return min((KNEE+(1-KNEE)*(1-exp(-rest)))/TONE_PEAK,1.0)
 }

 /** Wat de curve bij volle sterkte geeft. Delen hierdoor maakt van wit precies 1. */
 val TONE_PEAK: Double by lazy {
  if(GAIN <= KNEE) GAIN else KNEE+(1-KNEE)*(1-exp(-((GAIN-KNEE)/(1-KNEE))))
 }

 /**
  * Wat een donkere scène nog aan licht krijgt.
  *
  * Zonder ondergrens zakte een nachtscène naar bijna nul: de lampen leken uit te gaan terwijl er wel beeld stond, en dan
  * werd de kamer donkerder dan zonder verlichting. 14% blijft zichtbaar maar is duidelijk minder dan een gewone scène.
  */
 const val BLACK_LIFT=0.18

 /** Helderheid met de ondergrens erin: donkere scènes houden een gloed, felle scènes hun verschil. */
 fun lift(tone: Double)=BLACK_LIFT+(1-BLACK_LIFT)*tone.coerceIn(0.0,1.0)

 /** Ondergrens voor de lichtopbrengst waarmee gerekend wordt (diep blauw geeft ruwweg 5-8% van wit). */
 const val COMPENSATION_FLOOR=0.11

 /**
  * Hoeveel de helderheid omhoog moet omdat de lamp in deze kleur minder licht geeft (Apple: `luminanceCompensation`).
  * De helderheid van een lamp is de stand van zijn LED's, niet de hoeveelheid licht; we delen door de wortel van de opbrengst.
  */
 fun luminanceCompensation(maxLuminance: Double): Double = 1/Math.sqrt(max(maxLuminance,COMPENSATION_FLOOR))

 /** Het witpunt waar de kleurtoon omheen draait (D65). */
 val WHITE_POINT=HueXY(0.3127,0.3290)

 // MARK: Niveaus boven "hoog"

 /**
  * De hoogste waarde van een niveau: "extra hoog". Tot 1 is het een grens (een plafond voor de helderheid, een mate van
  * kleurbehoud); wat boven 1 uitkomt is een versterking (Apple: `HueColorMath.maxLevel`).
  */
 const val MAX_LEVEL=1.3

 /** Hoeveel een niveau boven 1 versterkt: 1 bij "hoog" en lager, tot 1,3 bij "extra hoog". */
 fun levelBoost(value: Double): Double = value.coerceIn(1.0,MAX_LEVEL)

 /** Verzadiging opvoeren: de kleur schuift langs dezelfde lijn van het witpunt af. */
 fun saturate(xy: HueXY,by: Double)=HueXY(
  x=WHITE_POINT.x+(xy.x-WHITE_POINT.x)*by,
  y=WHITE_POINT.y+(xy.y-WHITE_POINT.y)*by
 )

 /**
  * De instellingen intensiteit en maximale helderheid op een kleur zetten (Apple: `applyLevels`).
  *
  * Tot en met "hoog" (1) is dit zoals het was: intensiteit dempt kleur en helderheid, de helderheid heeft een plafond.
  * "Hoog" voelde bij de proef al als midden, omdat de lamp op volle stand niet harder kan. Daarom gaat "extra hoog"
  * (tot 1,3) erboven: de helderheid wordt versterkt voordat het plafond meetelt, en de kleur schuift verder van wit af,
  * binnen wat de lamp kan maken.
  */
 fun applyLevels(color: HueChannelColor,intensity: Double,maxBrightness: Double,gamut: HueGamut?=null): HueChannelColor {
  val intensityValue=max(intensity,0.0)
  val capped=min(intensityValue,1.0)
  val cap=maxBrightness.coerceIn(0.0,1.0)
  var next=color.copy(brightness=min(color.brightness*(0.45+0.55*capped)*levelBoost(maxBrightness),cap))
  if(capped < 1.0) {
   // Bij lage intensiteit trekken we de kleur richting neutraal warm; anders blijven verzadigde scènes onaangenaam fel.
   next=next.copy(x=next.x*capped+0.45*(1-capped),y=next.y*capped+0.41*(1-capped))
  } else if(levelBoost(intensityValue) > 1.0) {
   val pushed=(gamut ?: HueGamut.GAMUT_C).squeezed(saturate(HueXY(next.x,next.y),levelBoost(intensityValue)))
   next=next.copy(x=pushed.x,y=pushed.y)
  }
  return next
 }

 /** Het aantal vakken waarin het histogram de kleurtoon verdeelt (elk 30 graden). */
 const val HUE_BIN_COUNT=12

 /** Kleurtoon en afstand tot wit. */
 fun polar(xy: HueXY): Pair<Double,Double> {
  val dx=xy.x-WHITE_POINT.x;val dy=xy.y-WHITE_POINT.y
  return Math.atan2(dy,dx) to Math.sqrt(dx*dx+dy*dy)
 }

 /** Terug van kleurtoon naar xy. */
 fun xyPolar(hue: Double,radius: Double)=HueXY(WHITE_POINT.x+radius*Math.cos(hue),WHITE_POINT.y+radius*Math.sin(hue))

 /** In welk kleurtoonvak een kleur valt; -1 als hij te dicht bij wit ligt om een toon te hebben. */
 fun hueBin(xy: HueXY): Int {
  val (hue,radius)=polar(xy)
  if(radius <= 0.02) return -1
  var angle=hue
  if(angle < 0) angle+=2*Math.PI
  return ((angle/(2*Math.PI))*HUE_BIN_COUNT).toInt().coerceIn(0,HUE_BIN_COUNT-1)
 }

 /**
  * Een tussenkleur, lopend over de korste boog in kleurtoon.
  *
  * Interpoleren in gewone xy loopt bij twee sterk verschillende kleuren vlak langs het witpunt: je ziet dan even een
  * witte flits die in geen van beide scènes zit. In poolcoördinaten loopt de tussenkleur via de kleuren die er wel zijn.
  */
 fun blend(from: HueXY,to: HueXY,factor: Double): HueXY {
  val f=factor.coerceIn(0.0,1.0)
  val (hueA,radiusA)=polar(from)
  val (hueB,radiusB)=polar(to)
  if(radiusA <= 0.01 || radiusB <= 0.01) return HueXY(from.x+(to.x-from.x)*f,from.y+(to.y-from.y)*f)
  var delta=hueB-hueA
  while(delta > Math.PI) delta-=2*Math.PI
  while(delta < -Math.PI) delta+=2*Math.PI
  return xyPolar(hueA+delta*f,radiusA+(radiusB-radiusA)*f)
 }
}

/**
 * De kleuren driehoek die een lamp echt kan weergeven (Apple: `HueGamut`).
 *
 * De bridge meldt per lamp een gamut. Een xy-kleur buiten die driehoek kan de lamp niet maken; de bridge past hem dan
 * zelf aan, op een manier die per firmware kan verschillen. Door hem hier al naar de rand te schuiven, krijg je de kleur
 * die je vroeg in plaats van een verrassing.
 */
data class HueGamut(val red: HueXY,val green: HueXY,val blue: HueXY) {
 /** Ligt deze kleur binnen de driehoek? Barycentrische coördinaten: alle drie positief. */
 fun contains(xy: HueXY): Boolean {
  val d=(green.y-blue.y)*(red.x-blue.x)+(blue.x-green.x)*(red.y-blue.y)
  if(abs(d) <= 0.000001) return true
  val u=((green.y-blue.y)*(xy.x-blue.x)+(blue.x-green.x)*(xy.y-blue.y))/d
  val v=((blue.y-red.y)*(xy.x-blue.x)+(red.x-blue.x)*(xy.y-blue.y))/d
  val w=1-u-v
  return u >= -0.001 && v >= -0.001 && w >= -0.001
 }

 /** De dichtstbijzijnde kleur binnen de driehoek. */
 fun clamp(xy: HueXY): HueXY {
  if(contains(xy)) return xy
  val edges=listOf(red to green,green to blue,blue to red)
  var best=xy;var bestDistance=Double.MAX_VALUE
  for((a,b) in edges) {
   val candidate=closestPoint(a,b,xy)
   val dx=candidate.x-xy.x;val dy=candidate.y-xy.y
   val distance=dx*dx+dy*dy
   if(distance < bestDistance) {bestDistance=distance;best=candidate}
  }
  return best
 }

 /**
  * Zacht samenknijpen in plaats van hard klemmen (Apple: `squeezed`): de afstand tot het referentiepunt wordt begrensd op
  * `margin` van de rand, langs dezelfde lijn. De kleurtoon blijft exact en kleuren buiten de driehoek blijven uit elkaar.
  */
 fun squeezed(xy: HueXY,margin: Double=0.92): HueXY {
  val white=referencePoint
  val dx=xy.x-white.x;val dy=xy.y-white.y
  val distance=Math.sqrt(dx*dx+dy*dy)
  if(distance <= 0.000001) return xy
  val ux=dx/distance;val uy=dy/distance
  var boundary=Double.MAX_VALUE
  for((a,b) in listOf(red to green,green to blue,blue to red)) {
   val ex=b.x-a.x;val ey=b.y-a.y
   val det=-ux*ey+ex*uy
   if(abs(det) <= 0.0000001) continue
   val ox=a.x-white.x;val oy=a.y-white.y
   val t=(ox*-ey+ex*oy)/det
   val u=(ux*oy-uy*ox)/det
   if(t > 0 && u >= -0.0001 && u <= 1.0001) boundary=min(boundary,t)
  }
  if(boundary == Double.MAX_VALUE) return xy
  val limit=boundary*margin
  if(distance <= limit) return xy
  return HueXY(white.x+ux*limit,white.y+uy*limit)
 }

 /** Het witpunt, tenzij dat bijna op de rand ligt (gamut B); dan schuift het referentiepunt naar het midden van de driehoek. */
 val referencePoint: HueXY get() {
  val white=HueColorMath.WHITE_POINT
  val cx=(red.x+green.x+blue.x)/3;val cy=(red.y+green.y+blue.y)/3
  for(step in 0..10) {
   val f=step/10.0
   val candidate=HueXY(white.x+(cx-white.x)*f,white.y+(cy-white.y)*f)
   if(barycentricMinimum(candidate) >= 0.04) return candidate
  }
  return HueXY(cx,cy)
 }

 private fun barycentricMinimum(xy: HueXY): Double {
  val d=(green.y-blue.y)*(red.x-blue.x)+(blue.x-green.x)*(red.y-blue.y)
  if(abs(d) <= 0.000001) return 1.0
  val u=((green.y-blue.y)*(xy.x-blue.x)+(blue.x-green.x)*(xy.y-blue.y))/d
  val v=((blue.y-red.y)*(xy.x-blue.x)+(red.x-blue.x)*(xy.y-blue.y))/d
  return min(u,min(v,1-u-v))
 }

 /** Hoeveel licht deze lamp op volle sterkte in deze kleur geeft, ten opzichte van wit (= 1) (Apple: `relativeLuminance`). */
 fun relativeLuminance(xy: HueXY): Double {
  if(xy.y <= 0.0001) return 1.0
  fun column(p: HueXY)=doubleArrayOf(p.x/p.y,1.0,(1-p.x-p.y)/p.y)
  val cols=listOf(column(red),column(green),column(blue))
  val scales=solve(cols,column(HueColorMath.WHITE_POINT)) ?: return 1.0
  val scaled=cols.mapIndexed {i,c -> DoubleArray(3) {c[it]*scales[i]}}
  val drive=solve(scaled,column(xy)) ?: return 1.0
  val peak=drive.max()
  if(peak <= 0.000001) return 1.0
  return (1/peak).coerceIn(0.0,1.0)
 }

 /** Lost a·x0 + b·x1 + c·x2 = d op (regel van Cramer); null bij een ontaarde driehoek. */
 private fun solve(columns: List<DoubleArray>,d: DoubleArray): DoubleArray? {
  fun cross(u: DoubleArray,v: DoubleArray)=doubleArrayOf(u[1]*v[2]-u[2]*v[1],u[2]*v[0]-u[0]*v[2],u[0]*v[1]-u[1]*v[0])
  fun dot(u: DoubleArray,v: DoubleArray)=u[0]*v[0]+u[1]*v[1]+u[2]*v[2]
  val a=columns[0];val b=columns[1];val c=columns[2]
  val det=dot(a,cross(b,c))
  if(abs(det) <= 0.0000001) return null
  return doubleArrayOf(dot(d,cross(b,c))/det,dot(a,cross(d,c))/det,dot(a,cross(b,d))/det)
 }

 private fun closestPoint(a: HueXY,b: HueXY,p: HueXY): HueXY {
  val dx=b.x-a.x;val dy=b.y-a.y
  val length=dx*dx+dy*dy
  if(length <= 0.0000001) return a
  val t=(((p.x-a.x)*dx+(p.y-a.y)*dy)/length).coerceIn(0.0,1.0)
  return HueXY(a.x+t*dx,a.y+t*dy)
 }

 companion object {
  val GAMUT_A=HueGamut(HueXY(0.704,0.296),HueXY(0.2151,0.7106),HueXY(0.138,0.08))
  val GAMUT_B=HueGamut(HueXY(0.675,0.322),HueXY(0.4091,0.518),HueXY(0.167,0.04))
  val GAMUT_C=HueGamut(HueXY(0.6915,0.3083),HueXY(0.17,0.7),HueXY(0.1532,0.0475))

  /** De gamut die de bridge bij een `gamut_type` bedoelt. */
  fun ofType(type: String?): HueGamut? = when(type?.uppercase()) {
   "A" -> GAMUT_A
   "B" -> GAMUT_B
   "C" -> GAMUT_C
   else -> null
  }
 }
}

object HueZoneLayout {
 /**
  * Deel van het beeld dat bij één kanaal hoort, op de rangorde van de posities (niet de absolute afstand).
  * Hooguit drie kolommen; verticaal splitsen alleen als de hoogtes meer dan 0.05 verschillen, anders de volle hoogte.
  */
 fun zones(channels: List<HueEntertainmentChannel>): Map<Int,HueZone> {
  if(channels.isEmpty()) return emptyMap()
  if(channels.size == 1) return mapOf(channels[0].id to HueZone.FULL)
  val xs=channels.map {it.x};val zs=channels.map {it.z}
  val xMin=xs.min();val zMin=zs.min()
  val xSpread=xs.max()-xMin;val zSpread=zs.max()-zMin
  val splitVertically=zSpread > 0.05
  val columns=channels.size.coerceIn(1,3)
  val width=1.0/columns
  val height=if(splitVertically) 1.0/3.0 else 1.0
  return channels.associate {channel ->
   val nx=if(xSpread > 0.0001) (channel.x-xMin)/xSpread else 0.5
   val ny=if(splitVertically && zSpread > 0.0001) (channel.z-zMin)/zSpread else 0.5
   val cx=nx.coerceIn(width/2,1-width/2);val cy=ny.coerceIn(height/2,1-height/2)
   channel.id to HueZone(cx-width/2,cx+width/2,cy-height/2,cy+height/2).clamped()
  }
 }

 /**
  * Het hart van elke zone; de zachte verdeling hieronder gebruikt ze. Tot drie lampen is een zone een derde van het beeld.
  * Bij meer lampen kregen meerdere lampen hetzelfde hart en zag je één kleur over de hele muur; dan krijgt elke lamp een
  * eigen plek op zijn echte positie, verdeeld over bijna de volle breedte (Apple: `centers`).
  */
 fun centers(channels: List<HueEntertainmentChannel>): Map<Int,HueXY> {
  val base=zones(channels).entries.associate { (id,zone) ->
   id to HueXY((zone.minX+zone.maxX)/2,(zone.minY+zone.maxY)/2)
  }
  if(channels.size <= 3) return base
  val xMin=channels.minOf {it.x};val spread=channels.maxOf {it.x}-xMin
  if(spread <= 0.0001) return base
  return channels.associate {channel ->
   channel.id to HueXY(0.08+0.84*((channel.x-xMin)/spread),base[channel.id]?.y ?: 0.5)
  }
 }

 /** De breedte van de overgang voor deze verdeling: tot drie lampen de vaste waarde, daarboven zo breed dat de twee dichtstbijzijnde lampen mengen. */
 fun softnessFor(centers: Map<Int,HueXY>): Double {
  if(centers.size <= 3) return SOFTNESS
  val xs=centers.values.map {it.x}.sorted()
  val gaps=xs.zipWithNext {a,b -> b-a}.filter {it > 0.0001}.sorted()
  if(gaps.isEmpty()) return SOFTNESS
  return (0.7*gaps[gaps.size/2]).coerceIn(0.05,SOFTNESS)
 }

 /**
  * Hoe breed de overgang tussen twee zones is, in beeldbreedte.
  *
  * Met een harde grens springt een fel voorwerp dat over de grens schuift van de ene lamp naar de andere. Met een aflopende
  * weging krijgt de ene lamp geleidelijk minder en de andere meer. 0,35 is ongeveer de halve afstand tussen twee buurlampen.
  */
 const val SOFTNESS=0.35

 /** De weging van één cel voor één kanaal: 1 in het hart van de zone, naar 0 verder weg. */
 fun weight(cx: Double,cy: Double,center: HueXY,softness: Double=SOFTNESS): Double {
  val dx=cx-center.x;val dy=cy-center.y
  val sigma=max(softness,0.0001)
  return exp(-(dx*dx+dy*dy)/(2*sigma*sigma))
 }
}

/**
 * Dempt kleurovergangen per kanaal.
 *
 * Drie dingen worden tegengehouden: het naschommelen van kleur bij een nieuwe scène, fel flikkeren, en het door de
 * tussenkleuren schuiven bij een montage. De demping is niet in beide richtingen even sterk: feller wordt snel
 * overgenomen (een flits hoor je te zien), doffer zakt langzaam.
 */
class HueColorSmoother(var timeConstant: Double=0.12,var maxBrightnessStep: Double=0.35,var maxColorStep: Double=0.06) {
 /** Tijdconstante voor het omhoog gaan: sneller, zodat een flits niet wordt uitgesmeerd. */
 var riseTimeConstant: Double=0.05

 /** Schaal voor beide tijdconstanten: rustig beeld mag rustiger, een snelle pan sneller (`HueMotionTracker`). */
 var timeScale: Double=1.0

 /** Grotere kleursprong dan dit is een montage: meteen overnemen. Alleen naar de kleur kijken is met opzet: een flits
  * verandert de helderheid, een montage verandert de kleur. */
 var cutColorDistance: Double=0.18

 /** Een uitschieter moet dit aantal frames aanhouden voordat hij doorkomt. */
 var spikeFrames: Int=2

 /** Vanaf dit verschil telt een helderheidswijziging als uitschieter. */
 var spikeThreshold: Double=0.4

 private val state=HashMap<Int,HueChannelColor>()
 private val stableBrightness=HashMap<Int,Double>()
 private val streak=HashMap<Int,Int>()

 fun reset() {state.clear();stableBrightness.clear();streak.clear()}

 /** Zet de beginstand, zodat de eerstvolgende waarde er geleidelijk naartoe beweegt. */
 fun seed(colors: List<HueChannelColor>) {for(c in colors) {state[c.channelId]=c;stableBrightness[c.channelId]=c.brightness;streak[c.channelId]=0}}

 /**
  * `isNewSample` is onwaar voor de tussenstappen naar hetzelfde beeld en voor een raster dat al gelezen was: die tellen
  * niet als bevestiging van een uitschieter, anders kwam een enkele flits er alsnog door (Apple: `HueColorSmoother`).
  */
 fun smooth(targets: List<HueChannelColor>,deltaTime: Double,isNewSample: Boolean=true): List<HueChannelColor> {
  val dt=deltaTime.coerceIn(0.001,1.0)
  return targets.map {target ->
   val previous=state[target.channelId]
   if(previous == null) {
    // Eerste waarde meteen overnemen; anders begint elke scène bij zwart.
    state[target.channelId]=target;stableBrightness[target.channelId]=target.brightness;streak[target.channelId]=0
    return@map target
   }
   // Een montage: de lampen horen bij het nieuwe beeld te staan, niet halverwege. Dit gaat vóór het uitschieter-filter --
   // een nieuwe scène is geen flits, en anders zou de helderheid een frame achterblijven terwijl de kleur al sprong.
   val dx=target.x-previous.x
   val dy=target.y-previous.y
   if(dx*dx+dy*dy > cutColorDistance*cutColorDistance) {
    state[target.channelId]=target;stableBrightness[target.channelId]=target.brightness;streak[target.channelId]=0
    return@map target
   }
   val wanted=target.copy(brightness=confirmedBrightness(target,isNewSample))
   val rising=wanted.brightness > previous.brightness
   val constant=if(rising) riseTimeConstant else timeConstant
   val factor=1-exp(-dt/max(constant*timeScale,0.001))
   // Over de korste boog in kleurtoon mengen, en de stap als afstand begrenzen: per component
   // begrenzen knipt de beweging in een rechthoek (schuin oversteken ging sneller).
   val blended=HueColorMath.blend(HueXY(previous.x,previous.y),HueXY(wanted.x,wanted.y),factor)
   val limited=limitStep(HueXY(previous.x,previous.y),blended,maxColorStep)
   val next=previous.copy(
    x=limited.x,
    y=limited.y,
    brightness=move(previous.brightness,wanted.brightness,factor,maxBrightnessStep))
   state[target.channelId]=next;next
  }
 }

 /** Houdt een eenmalige uitschieter tegen en laat een echte verandering na één frame door. */
 private fun confirmedBrightness(target: HueChannelColor,isNewSample: Boolean): Double {
  val stable=stableBrightness.getOrPut(target.channelId) {target.brightness}
  if(abs(target.brightness-stable) <= spikeThreshold) {
   stableBrightness[target.channelId]=target.brightness;streak[target.channelId]=0
   return target.brightness
  }
  // Wijkt af. Eén frame is nog een uitschieter; twee frames is het nieuwe beeld. Een tussenstap of een hergebruikt
  // raster is geen bevestiging van een nieuw frame.
  if(!isNewSample) return stable
  val count=(streak[target.channelId] ?: 0)+1
  if(count >= spikeFrames) {
   stableBrightness[target.channelId]=target.brightness;streak[target.channelId]=0
   return target.brightness
  }
  streak[target.channelId]=count
  return stable
 }

 private fun move(old: Double,new: Double,factor: Double,limit: Double) = old+((new-old)*factor).coerceIn(-limit,limit)

 /** Houdt de stap in het kleurendiagram binnen een afstand in plaats van per component. */
 private fun limitStep(start: HueXY,end: HueXY,maxDistance: Double): HueXY {
  val dx=end.x-start.x;val dy=end.y-start.y
  val distance=Math.sqrt(dx*dx+dy*dy)
  if(distance <= maxDistance || distance <= 0.0000001) return end
  val scale=maxDistance/distance
  return HueXY(start.x+dx*scale,start.y+dy*scale)
 }
}

/**
 * Beschermt tegen snel flitsen (Apple: `HueFlashLimiter`).
 *
 * Wisselt de gemiddelde helderheid van het beeld zes of meer keer per seconde met minstens een vijfde, dan worden de
 * uitslagen van elk kanaal teruggebracht tot een derde rond zijn eigen gemiddelde (grens: drie flitsen per seconde).
 * Pas bij vier of minder wissels per seconde komt de volle uitslag terug. Het meet het beeld zelf, niet het gedempte resultaat.
 */
class HueFlashLimiter {
 companion object {
  const val WINDOW=1.0;const val THRESHOLD=0.2;const val ENGAGE_COUNT=6;const val RELEASE_COUNT=4
  const val DAMPING=0.35;const val MEAN_TIME_CONSTANT=0.5
  /** Een kleurwissel zo groot als dit telt, bij voldoende licht, ook als de helderheid gelijk blijft (rood/blauw). */
  const val COLOR_THRESHOLD=0.12;const val COLOR_MINIMUM_BRIGHTNESS=0.15
 }
 private var clock=0.0
 private var reference: Double?=null
 private var colorReference: HueXY?=null
 private val transitions=ArrayList<Double>()
 private val means=HashMap<Int,Double>()
 private val colorMeans=HashMap<Int,HueXY>()
 var isLimiting=false
  private set

 fun reset() {clock=0.0;reference=null;colorReference=null;transitions.clear();means.clear();colorMeans.clear();isLimiting=false}

 fun apply(colors: List<HueChannelColor>,deltaTime: Double): List<HueChannelColor> {
  if(colors.isEmpty()) return colors
  val dt=deltaTime.coerceIn(0.001,1.0)
  clock+=dt
  val average=colors.sumOf {it.brightness}/colors.size
  val averageColor=HueXY(colors.sumOf {it.x}/colors.size,colors.sumOf {it.y}/colors.size)
  // Een frame telt hoogstens één keer, ook als helderheid én kleur tegelijk wisselen.
  var triggered=false
  val ref=reference
  if(ref == null) reference=average
  else if(Math.abs(average-ref) >= THRESHOLD) {triggered=true;reference=average}
  val colorRef=colorReference
  if(colorRef == null) colorReference=averageColor
  else {
   val dx=averageColor.x-colorRef.x;val dy=averageColor.y-colorRef.y
   if(average >= COLOR_MINIMUM_BRIGHTNESS && Math.sqrt(dx*dx+dy*dy) >= COLOR_THRESHOLD) {triggered=true;colorReference=averageColor}
  }
  if(triggered) transitions.add(clock)
  transitions.removeAll {clock-it > WINDOW}
  if(transitions.size >= ENGAGE_COUNT) isLimiting=true else if(transitions.size <= RELEASE_COUNT) isLimiting=false
  val factor=1-exp(-dt/MEAN_TIME_CONSTANT)
  return colors.map {c ->
   val previous=means[c.channelId] ?: c.brightness
   val mean=previous+(c.brightness-previous)*factor
   means[c.channelId]=mean
   val previousColor=colorMeans[c.channelId] ?: HueXY(c.x,c.y)
   val colorMean=HueXY(previousColor.x+(c.x-previousColor.x)*factor,previousColor.y+(c.y-previousColor.y)*factor)
   colorMeans[c.channelId]=colorMean
   if(isLimiting) c.copy(x=colorMean.x+(c.x-colorMean.x)*DAMPING,y=colorMean.y+(c.y-colorMean.y)*DAMPING,brightness=mean+(c.brightness-mean)*DAMPING) else c
  }
 }
}

/**
 * Houdt het gekozen kleurtoonvak per kanaal rustig (Apple: `HueBinTracker`). Het huidige vak blijft staan tenzij een
 * uitdager twee frames achter elkaar minstens 25% sterker is; een aangrenzend vak boven 65% wordt meegemengd.
 */
class HueBinTracker {
 companion object {const val CHALLENGER_RATIO=1.25;const val CHALLENGER_FRAMES=2;const val MIX_RATIO=0.65}
 private class Entry(var current: Int,var challenger: Int=-1,var streak: Int=0)
 private val entries=HashMap<Int,Entry>()

 fun reset() {entries.clear()}

 /** Geeft het vak dat telt en eventueel een aangrenzend vak dat meegemengd wordt; `first == -1` als er niets te kiezen valt. */
 fun resolve(channel: Int,weights: DoubleArray): Pair<Int,Int?> {
  var best=-1;var bestWeight=0.0
  for((bin,weight) in weights.withIndex()) if(weight > bestWeight) {bestWeight=weight;best=bin}
  if(best < 0 || bestWeight <= 0.0001) return -1 to null
  var entry=entries[channel] ?: Entry(best)
  if(weights[entry.current] <= 0.0001) entry=Entry(best)
  else if(best != entry.current) {
   if(bestWeight >= CHALLENGER_RATIO*weights[entry.current]) {
    if(entry.challenger == best) entry.streak++ else {entry.challenger=best;entry.streak=1}
    if(entry.streak >= CHALLENGER_FRAMES) entry=Entry(best)
   } else {entry.challenger=-1;entry.streak=0}
  } else {entry.challenger=-1;entry.streak=0}
  entries[channel]=entry
  val count=weights.size
  val neighbours=listOf((entry.current+1)%count,(entry.current+count-1)%count)
  val second=neighbours.maxByOrNull {weights[it]}
  if(second != null && second != entry.current && weights[second] >= MIX_RATIO*weights[entry.current]) return entry.current to second
  return entry.current to null
 }
}

/**
 * Meet hoeveel het beeld beweegt (het verschil tussen twee rasters) en leidt daar tempo, demping en aftiteling uit af
 * (Apple: `HueMotionTracker`). Stil beeld zakt naar ongeveer 2 per seconde; de demping schaalt mee (1,5 bij stil, 0,5 bij
 * een snelle pan); een donker, schaars beeld met bewegende lichte cellen dat drie seconden aanhoudt (aftiteling) krijgt een
 * veel rustiger demping. Bewust geen "vasthouden": een donkere scène met bewegende lichtjes mag niet doodvallen.
 */
class HueMotionTracker {
 companion object {
  const val STILL_DIFFERENCE=0.005;const val FAST_DIFFERENCE=0.10
  const val DARK_LUMA=0.08;const val BRIGHT_LUMA=0.30
  const val SPARSE_SHARE=0.75;const val CREDITS_SECONDS=3.0
  // Nooit trager dan vijf per seconde: trager liep de lamp merkbaar achter het beeld aan (zoals Apple).
  const val SLOWEST_INTERVAL=0.2
 }
 private var previous: HueFrameGrid?=null
 private var sparseTime=0.0
 var level=0.0
  private set
 var isCredits=false
  private set

 fun reset() {previous=null;sparseTime=0.0;level=0.0;isCredits=false}

 fun update(grid: HueFrameGrid,deltaTime: Double) {
  val count=grid.red.size
  val before=previous
  previous=grid
  if(count == 0) return
  var dark=0;var bright=0
  for(i in 0 until count) {
   val luma=0.2126*grid.red[i]+0.7152*grid.green[i]+0.0722*grid.blue[i]
   if(luma < DARK_LUMA) dark++ else if(luma >= BRIGHT_LUMA) bright++
  }
  if(before != null && before.red.size == count) {
   var total=0.0
   for(i in 0 until count) total+=(abs(grid.red[i]-before.red[i])+abs(grid.green[i]-before.green[i])+abs(grid.blue[i]-before.blue[i]))/3
   val difference=total/count
   val raw=((difference-STILL_DIFFERENCE)/(FAST_DIFFERENCE-STILL_DIFFERENCE)).coerceIn(0.0,1.0)
   level+=(raw-level)*(if(raw > level) 0.6 else 0.15)
  }
  val sparse=dark.toDouble()/count >= SPARSE_SHARE && bright >= 1
  sparseTime=if(sparse && level > 0.03) sparseTime+max(deltaTime,0.0) else 0.0
  isCredits=sparseTime >= CREDITS_SECONDS
 }

 /** Schaal voor de tijdconstanten van de verzachting: 1,5 bij stil, 0,5 bij een snelle pan, 3 bij aftiteling. */
 val timeScale: Double get()=if(isCredits) 3.0 else 1.5-level

 /** Het tempo (in seconden) waarop het volgende beeld gelezen wordt, gegeven het ingestelde tempo. */
 fun interval(base: Double): Double = min(base*(1+(1-level)),max(base,SLOWEST_INTERVAL))
}

/** Laat de lampen bij het begin van het kijken van hun oude stand naar de beeldkleur glijden (Apple: `HueFadeIn`). */
class HueFadeIn {
 companion object {const val DURATION=0.6}
 private var seeds: Map<Int,HueChannelColor> = emptyMap()
 private var elapsed=0.0
 private var done=true

 /** Loopt het inglijden nog? */
 val isRunning: Boolean get()=!done

 fun begin(colors: List<HueChannelColor>) {seeds=colors.associateBy {it.channelId};elapsed=0.0;done=colors.isEmpty()}
 fun reset() {seeds=emptyMap();elapsed=0.0;done=true}

 fun apply(colors: List<HueChannelColor>,deltaTime: Double): List<HueChannelColor> {
  if(done) return colors
  elapsed+=max(deltaTime,0.0)
  val t=min(elapsed/DURATION,1.0)
  if(t >= 1.0) {done=true;return colors}
  val eased=t*t*(3-2*t)
  return colors.map {c ->
   val seed=seeds[c.channelId] ?: return@map c
   val xy=HueColorMath.blend(HueXY(seed.x,seed.y),HueXY(c.x,c.y),eased)
   HueChannelColor(c.channelId,xy.x,xy.y,seed.brightness+(c.brightness-seed.brightness)*eased)
  }
 }
}

/** Het actieve deel van het raster: zwarte balken zijn weggelaten. */
data class HueArea(val minX: Int,val maxX: Int,val minY: Int,val maxY: Int)

/**
 * Houdt de uitsnede rustig.
 *
 * `activeArea` bepaalt per frame opnieuw waar het beeld ophoudt. Zakt een scène weg in het donker of komt er een briefje
 * in beeld, dan schuift die grens mee en verspringen de lampen. Deze tracker neemt een nieuwe uitsnede pas over als hij
 * een paar frames stabiel is; tot die tijd blijft de oude staan (hysterese, zoals bij een thermostaat).
 */
class HueAreaTracker(var confirmFrames: Int=3) {
 private var current: HueArea?=null
 private var candidate: HueArea?=null
 private var streak=0

 fun reset() {current=null;candidate=null;streak=0}

 /** `null` betekent: het hele beeld is donker. Dan houden we de laatste uitsnede. */
 fun resolve(observed: HueArea?): HueArea? {
  if(observed == null) return current
  if(current == null) {current=observed;candidate=null;streak=0;return observed}
  if(observed == current) {candidate=null;streak=0;return current}
  if(observed == candidate) streak++ else {candidate=observed;streak=1}
  if(streak >= confirmFrames) {current=observed;candidate=null;streak=0}
  // Het frame dat de nieuwe uitsnede bevestigt gebruikt hem ook meteen; anders loopt de wissel
  // een frame achter.
  return current
 }
}

/** Een klein raster van het beeld (16×9): genoeg om zones te middelen, veel te weinig om iets te herkennen. Er gaat niets van het toestel af. */
class HueFrameGrid(columns: Int,rows: Int) {
 val columns=max(columns,1)
 val rows=max(rows,1)
 val red=DoubleArray(this.columns*this.rows)
 val green=DoubleArray(this.columns*this.rows)
 val blue=DoubleArray(this.columns*this.rows)
 fun index(column: Int,row: Int) = row.coerceIn(0,rows-1)*columns+column.coerceIn(0,columns-1)
 fun set(column: Int,row: Int,r: Double,g: Double,b: Double) {val i=index(column,row);red[i]=r;green[i]=g;blue[i]=b}

 /** Zwarte balken boven/onder en links/rechts weglaten. `null` als meer dan de helft van het beeld balk is: dan valt er niets te volgen en volgt de vaste stand. */
 fun activeArea(threshold: Double=0.06): HueArea? {
  fun rowDark(row: Int): Boolean {var sum=0.0;for(c in 0 until columns){val i=row*columns+c;sum+=max(red[i],max(green[i],blue[i]))};return sum/columns < threshold}
  fun columnDark(column: Int): Boolean {var sum=0.0;for(r in 0 until rows){val i=r*columns+column;sum+=max(red[i],max(green[i],blue[i]))};return sum/rows < threshold}
  var top=0;while(top < rows-1 && rowDark(top)) top++
  var bottom=rows-1;while(bottom > top && rowDark(bottom)) bottom--
  var left=0;while(left < columns-1 && columnDark(left)) left++
  var right=columns-1;while(right > left && columnDark(right)) right--
  if((bottom-top+1).toDouble() < rows/2.0 || (right-left+1).toDouble() < columns/2.0) return null
  return HueArea(left,right,top,bottom)
 }

 /**
  * Kleur per kanaal, vóór het begrenzen op de gebruikersinstellingen. Leeg als er geen actief beeld is.
  *
  * Twee dingen anders dan een gewoon gemiddelde:
  * - Er wordt gemiddeld in *lineair* licht, niet in de gamma-gecodeerde waarden.
  * - De kleur is de *dominante* kleur, niet de gemiddelde. Een gemiddelde laat een klein fel rood lampje in een donkere
  *   kamer verdrinken tot bruin; een weging op helderheid en verzadiging laat het doorkomen. In een scène zonder
  *   verzadiging valt hij terug op het gewone gemiddelde, want dan is er geen dominante kleur.
  *
  * `gamuts` is optioneel: per kanaal de driehoek die de lamp kan weergeven.
  */
 fun colors(
  channels: List<HueEntertainmentChannel>,
  gamuts: Map<Int,HueGamut> = emptyMap(),
  resolvedArea: HueArea? = null,
  tracker: HueBinTracker? = null
 ): List<HueChannelColor> {
  if(channels.isEmpty()) return emptyList()
  val area=resolvedArea ?: activeArea() ?: return emptyList()
  val ids=channels.map {it.id}
  val centers=HueZoneLayout.centers(channels)
  val zoneSoftness=HueZoneLayout.softnessFor(centers)
  val count=channels.size
  val bins=HueColorMath.HUE_BIN_COUNT
  val share=DoubleArray(count);val lumaSum=DoubleArray(count)
  val plainR=DoubleArray(count);val plainG=DoubleArray(count);val plainB=DoubleArray(count)
  // Eén blok per kanaal voor alle kleurtoonvakken, plat in het geheugen.
  val binR=DoubleArray(count*bins);val binG=DoubleArray(count*bins);val binB=DoubleArray(count*bins)
  val binWeight=DoubleArray(count*bins)
  // Eén buffer voor alle kanalen, hergebruikt per cel: geen duizend toewijzingen per seconde.
  val weights=DoubleArray(count)

  for(row in area.minY..area.maxY) {
   val cy=(row+0.5)/rows
   for(column in area.minX..area.maxX) {
    val cx=(column+0.5)/columns
    val i=index(column,row)
    val r=HueColorMath.linear(red[i]);val g=HueColorMath.linear(green[i]);val b=HueColorMath.linear(blue[i])
    val cellLuma=0.2126*r+0.7152*g+0.0722*b
    // Verzadiging in lineair licht: hoe verder van grijs, hoe meer deze cel over de kleur van de zone te zeggen heeft.
    val highest=max(r,max(g,b));val lowest=min(r,min(g,b))
    val saturation=if(highest > 0.0001) (highest-lowest)/highest else 0.0
    // Fel en verzadigd weegt zwaarst. Beide machten liggen onder 2 zodat een fel wit vlak (verzadiging 0) de kleur niet overneemt.
    val salience=max(cellLuma,0.0).pow(1.5)*saturation.pow(0.75)
    // Alleen cellen met een echte kleur horen in het histogram; grijs zou anders een vak vullen.
    val hueBin=if(saturation > 0.12) HueColorMath.hueBin(HueColorMath.xyLinear(r,g,b)) else -1

    var total=0.0
    for(k in 0 until count) {
     val w=HueZoneLayout.weight(cx,cy,centers[ids[k]] ?: HueXY(0.5,0.5),zoneSoftness)
     weights[k]=w;total+=w
    }
    if(total <= 0.000001) continue
    for(k in 0 until count) {
     val s=weights[k]/total
     if(s <= 0.0001) continue
     share[k]+=s
     lumaSum[k]+=s*cellLuma
     plainR[k]+=s*r;plainG[k]+=s*g;plainB[k]+=s*b
     if(hueBin < 0) continue
     val index=k*bins+hueBin
     val weighted=s*salience
     binR[index]+=weighted*r;binG[index]+=weighted*g;binB[index]+=weighted*b
     binWeight[index]+=weighted
    }
   }
  }

  val out=ArrayList<HueChannelColor>(count)
  for(k in 0 until count) {
   // Een kanaal zonder cellen (de zone ligt buiten het actieve beeld) slaan we over.
   if(share[k] <= 0.0001) continue
   var lr=plainR[k]/share[k];var lg=plainG[k]/share[k];var lb=plainB[k]/share[k]
   // Het zwaarste kleurtoonvak wint; alleen binnen dat vak wordt gemiddeld. Met een tracker blijft het gekozen vak
   // rustig staan en wordt een sterk buurvak meegemengd.
   val base=k*bins
   var primary=-1;var secondary: Int?=null
   if(tracker != null) {
    val resolved=tracker.resolve(ids[k],DoubleArray(bins) {binWeight[base+it]})
    primary=resolved.first;secondary=resolved.second
   } else {
    var bestWeight=0.0
    for(bin in 0 until bins) if(binWeight[base+bin] > bestWeight) {bestWeight=binWeight[base+bin];primary=bin}
   }
   if(primary >= 0 && binWeight[base+primary] > 0.0001) {
    var sumR=binR[base+primary];var sumG=binG[base+primary];var sumB=binB[base+primary];var weight=binWeight[base+primary]
    if(secondary != null) {sumR+=binR[base+secondary];sumG+=binG[base+secondary];sumB+=binB[base+secondary];weight+=binWeight[base+secondary]}
    lr=sumR/weight;lg=sumG/weight;lb=sumB/weight
   }
   var xy=HueColorMath.xyLinear(lr,lg,lb)
   val gamut=gamuts[ids[k]]
   if(gamut != null) xy=gamut.squeezed(xy)
   // Een blauwe lamp geeft veel minder licht dan een witte op dezelfde stand; zonder bekende gamut rekenen we met de
   // ruimste (C), zodat de correctie niet wegvalt.
   val compensation=HueColorMath.luminanceCompensation((gamut ?: HueGamut.GAMUT_C).relativeLuminance(xy))
   val lifted=HueColorMath.lift(HueColorMath.toneMap(lumaSum[k]/share[k]))
   // De helderheid komt uit het gemiddelde licht van de zone, niet uit de dominante kleur: anders zou een klein fel
   // lichtje de hele kamer verhelderen.
   out.add(HueChannelColor(ids[k],xy.x,xy.y,min(lifted*compensation,1.0)))
  }
  return out
 }

 companion object {
  const val COLUMNS=16;const val ROWS=9
  /** Hoeveel punten per cel in elke richting worden gelezen en gemiddeld (gelijk aan Apple: `samplesPerCell`). */
  const val SAMPLES_PER_CELL=3

  /**
   * Bouwt het raster uit een beeld dat SAMPLES_PER_CELL keer fijner is dan het raster.
   *
   * Eén punt per cel liet een lampje, een ster of een raam een negende van de beeldhoogte bepalen; dat gaf zenuwachtig
   * gedrag bij fijne details. Hier worden de 3×3 punten van elke cel gemiddeld. Middelen in sRGB mag: het zijn naburige
   * beeldpunten, en de kleurberekening linearisert het resultaat zelf.
   */
  fun fromSuperSampled(pixels: IntArray,samplesPerCell: Int=SAMPLES_PER_CELL): HueFrameGrid {
   val s=samplesPerCell.coerceAtLeast(1)
   val width=COLUMNS*s
   require(pixels.size >= width*ROWS*s) {"te weinig beeldpunten"}
   val grid=HueFrameGrid(COLUMNS,ROWS)
   val perCell=(s*s).toDouble()
   for(row in 0 until ROWS) for(column in 0 until COLUMNS) {
    var r=0.0;var g=0.0;var b=0.0
    for(sy in 0 until s) for(sx in 0 until s) {
     val p=pixels[(row*s+sy)*width+column*s+sx]
     r+=((p shr 16) and 0xFF)/255.0;g+=((p shr 8) and 0xFF)/255.0;b+=(p and 0xFF)/255.0
    }
    grid.set(column,row,r/perCell,g/perCell,b/perCell)
   }
   return grid
  }
 }
}
