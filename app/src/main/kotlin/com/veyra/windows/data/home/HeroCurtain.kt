package com.veyra.windows.data.home

/**
 * Wanneer de gebruiker voor het laatst iets deed (toets, muisklik, beweging). Apple's
 * `Shared/Core/Memory/VeyraUserActivity.swift`: het openen van de app telt niet als bediening,
 * pas een echte handeling maakt `hasBeenTouched` waar.
 */
object UserActivity {
    @Volatile
    var lastInputAt: Long = System.currentTimeMillis()
        private set

    @Volatile
    var hasBeenTouched: Boolean = false
        private set

    @Synchronized
    fun note(now: Long = System.currentTimeMillis()) {
        lastInputAt = now
        hasBeenTouched = true
    }

    /** Bij het openen van de app (of terug uit de achtergrond): opnieuw ongemoeid beginnen. */
    @Synchronized
    fun reopened(now: Long = System.currentTimeMillis()) {
        lastInputAt = now
        hasBeenTouched = false
    }

    /** Alleen voor tests. */
    @Synchronized
    internal fun reset(now: Long, touched: Boolean) {
        lastInputAt = now
        hasBeenTouched = touched
    }
}

/** Wat er van de tekst van de hero te zien is (Apple's `VeyraHeroCurtain`). */
enum class HeroCurtainStage {
    /** Tekst, gegevens, omschrijving en logo. */
    Open,

    /** Net gewisseld of net geopend: alleen het beeld. */
    Picture,

    /** Er wordt niets bediend: alleen het logo, tot de eerste druk. */
    Resting,
}

/**
 * De hero op Home (Apple's `VeyraHeroCinema.swift`, 26-27 december 2026):
 * - na een wissel is eerst 1,2 s alleen het beeld te zien;
 * - daarna staat alles open, tot 8 s zonder bediening: dan blijft alleen het logo staan;
 * - elke druk of beweging brengt alles meteen terug;
 * - bij het openen van de app blijft de knop verborgen tot de eerste bediening, en krijgt de
 *   eerste titel zijn volle seconden beeld.
 */
object HeroCurtain {
    const val PICTURE_MS = 1_200L
    const val REST_AFTER_MS = 8_000L

    fun stand(now: Long, freshSince: Long?, lastInput: Long, touched: Boolean = true): HeroCurtainStage {
        if (!touched) {
            val fresh = freshSince ?: return HeroCurtainStage.Picture
            return if (now - fresh >= PICTURE_MS) HeroCurtainStage.Resting else HeroCurtainStage.Picture
        }
        if (freshSince != null && lastInput <= freshSince && now - freshSince < PICTURE_MS) {
            return HeroCurtainStage.Picture
        }
        return if (now - lastInput >= REST_AFTER_MS) HeroCurtainStage.Resting else HeroCurtainStage.Open
    }

    val HeroCurtainStage.textVisible: Boolean get() = this == HeroCurtainStage.Open
}

/**
 * De sterkte van de schaduw onder de hero (Apple's `VeyraHeroStageShade.poolOpacity`):
 * open 1, alleen beeld 0, in rust 0,5 zodat het donkere vlak achter de verborgen tekst halveert.
 */
val HeroCurtainStage.shadeOpacity: Float
    get() = when (this) {
        HeroCurtainStage.Open -> 1f
        HeroCurtainStage.Picture -> 0f
        HeroCurtainStage.Resting -> 0.5f
    }
