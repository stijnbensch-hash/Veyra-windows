package com.veyra.windows.data.settings

/**
 * Wanneer een bewaard geheim zijn oogje krijgt (Apple: `VeyraSecretField`, 28 december 2026).
 * Een wachtwoord of sleutel dat bij het openen van het formulier al bewaard was, blijft verborgen
 * tot de kijker het veld leegt of opnieuw begint te typen; een pincode krijgt helemaal geen oog.
 */
object SecretRevealRule {
    /** Een bewaard geheim is alleen te tonen als het veld leeg was of opnieuw is ingevuld. */
    fun canReveal(saved: String, typedAnew: Boolean): Boolean = saved.isEmpty() || typedAnew

    /**
     * Houdt [typedAnew] bij na een wijziging van [old] naar [new]. Leegmaken telt, en één teken
     * over telt ook als leeg (zo wist een beveiligd veld zich op iPhone bij de eerste letter).
     */
    fun afterChange(old: String, new: String, typedAnew: Boolean): Boolean =
        typedAnew || (old.isNotEmpty() && new.length <= 1)
}
