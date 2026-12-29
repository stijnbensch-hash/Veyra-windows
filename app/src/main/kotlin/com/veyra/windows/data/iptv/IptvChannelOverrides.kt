package com.veyra.windows.data.iptv

/**
 * De regels voor verborgen zenders en (later) eigen namen en logo's op een kanaal-ID, zoals Apple's
 * `IPTVProviderPreferences.hiddenLiveChannelIDs` en `ChannelNameOverrideStore`/`ChannelLogoOverrideStore`.
 * Puur, zodat dezelfde regels te toetsen zijn zonder Compose of netwerk.
 */
object IptvChannelOverrides {
    /**
     * Of [channelId] zichtbaar is: verborgen zenders en zenders in een verborgen categorie horen
     * niet in de gids, de kanalenlijst, op Home of als fallback-zender.
     */
    fun isVisible(
        channelId: String,
        hiddenChannelIds: Collection<String>,
        categoryKey: String? = null,
        hiddenCategoryKeys: Collection<String> = emptyList(),
    ): Boolean = channelId !in hiddenChannelIds &&
        (categoryKey == null || categoryKey !in hiddenCategoryKeys)

    /** De verbergsleutel van een categorie: de Xtream-category-id of anders de groepnaam van de playlist. */
    fun categoryKey(channel: IptvChannel): String? =
        channel.categoryId?.let { "${channel.providerId}:$it" }
            ?: channel.group?.let { "${channel.providerId}:$it" }

    /** Of deze zender zichtbaar is voor de kijker volgens de bewaarde voorkeuren (Apple: `IPTVProviderPreferences`). */
    fun isVisible(channel: IptvChannel, state: IptvPersistedState): Boolean = isVisible(
        channelId = channel.id,
        hiddenChannelIds = state.hiddenChannelIds,
        categoryKey = categoryKey(channel),
        hiddenCategoryKeys = state.hiddenCategories,
    )

    /**
     * De naam die de kijker ziet: de eigen naam ongewijzigd (Apple laat een eigen naam niet door de
     * landcodestreep van `ChannelNameOverrideStore` halen), anders de standaardnaam van [IptvPlayback].
     */
    fun effectiveName(channel: IptvChannel, overrides: Map<String, String>): String {
        val own = overrides[channel.id]?.trim()
        return if (!own.isNullOrEmpty()) own else IptvPlayback.channelName(channel.name)
    }

    /** Het eigen logo als dat is ingesteld, anders het logo uit de zenderlijst. */
    fun effectiveLogoUrl(channel: IptvChannel, overrides: Map<String, String>): String? {
        val own = overrides[channel.id]?.trim()
        return if (!own.isNullOrEmpty()) own else channel.logoUrl?.takeIf { it.isNotBlank() }
    }

    /**
     * De zender met eigen naam en logo toegepast. Een kopie, zodat de ruwe lijst (voor gids en
     * prioriteit) en zoeken op de standaardnaam blijven werken naast wat de kijker ziet.
     */
    fun apply(channel: IptvChannel, state: IptvPersistedState): IptvChannel = channel.copy(
        name = effectiveName(channel, state.channelNames),
        logoUrl = effectiveLogoUrl(channel, state.channelLogos),
    )
}
