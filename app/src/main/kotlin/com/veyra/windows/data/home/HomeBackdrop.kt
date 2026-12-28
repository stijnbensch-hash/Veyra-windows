package com.veyra.windows.data.home

/**
 * De kleur van de programma-achtergrond op kaarten zonder beeld (Apple: `VeyraProgrammeBackdrop`
 * in `Shared/Components/VeyraProgrammeBackdrop.swift`). De tint volgt uit een zaadje (de titel):
 * elk teken telt mee in dezelfde restberekening als op Apple, zodat dezelfde titel dezelfde
 * kleur krijgt. De tint blijft in het blauw-cyaan-paarse bereik (0,50–0,72), zoals Apple's
 * opmerking "passend bij de rest van de app".
 */
object HomeBackdrop {
    /** Apple: `seed.unicodeScalars.reduce(7) { ($0 &* 31 &+ Int($1.value)) % 1000 }`. */
    fun seedRaw(seed: String): Int =
        seed.fold(7) { acc, ch -> (acc * 31 + ch.code) % 1000 }

    /** De kleurtoets op een schaal van 0..1 (Apple: `0.50 + raw * 0.22`). */
    fun hue(seed: String): Float = 0.50f + (seedRaw(seed) / 1000f) * 0.22f

    /** De toets voor het accent rechtsonder (Apple: `tint + 0.04`). */
    fun accentHue(seed: String): Float = hue(seed) + 0.04f
}
