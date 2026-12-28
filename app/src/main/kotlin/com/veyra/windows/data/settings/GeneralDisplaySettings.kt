package com.veyra.windows.data.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Instellingen > Algemeen > Weergave (Apple: `GeneralSettingsDefaults`): releasejaar tonen,
 * titels onder posters verbergen en resterende afleveringen verbergen. De stand staat in
 * snapshot-state, zodat elke poster, kaart en badge meteen bijtekent zodra je een schakelaar omzet.
 */
object GeneralDisplaySettings {
    /** Apple: `showReleaseYearKey`, standaard aan. */
    var showReleaseYear by mutableStateOf(true)
    /** Apple: `hideTitlesUnderPostersKey`, standaard uit. */
    var hideTitlesUnderPosters by mutableStateOf(false)
    /** Apple: `hideEpisodesRemainingKey`, standaard uit: het aantal verbergen, niet de toestand. */
    var hideEpisodesRemaining by mutableStateOf(false)
    /** Apple: `hideEpisodeSpoilersKey`, standaard uit: beeld en beschrijving van ongeziene afleveringen vervagen. */
    var hideEpisodeSpoilers by mutableStateOf(false)
    /** Apple: `hideScoreSpoilersKey`, standaard uit: wedstrijdstanden vervagen tot je erop tikt. */
    var hideScoreSpoilers by mutableStateOf(false)
    /** Apple: `pulseBadgesKey`, standaard aan: contextuele labels als icoon + tekst in een glazen pil. */
    var showPulseBadges by mutableStateOf(true)
    /** Apple: `showReviewsKey`, standaard aan: TMDB-recensies onderaan het detailscherm. */
    var showReviews by mutableStateOf(true)

    fun configure(
        showReleaseYear: Boolean,
        hideTitlesUnderPosters: Boolean,
        hideEpisodesRemaining: Boolean,
        hideEpisodeSpoilers: Boolean,
        showReviews: Boolean = true,
        hideScoreSpoilers: Boolean = false,
        showPulseBadges: Boolean = true,
    ) {
        this.showReleaseYear = showReleaseYear
        this.hideTitlesUnderPosters = hideTitlesUnderPosters
        this.hideEpisodesRemaining = hideEpisodesRemaining
        this.hideEpisodeSpoilers = hideEpisodeSpoilers
        this.showReviews = showReviews
        this.hideScoreSpoilers = hideScoreSpoilers
        this.showPulseBadges = showPulseBadges
    }
}
