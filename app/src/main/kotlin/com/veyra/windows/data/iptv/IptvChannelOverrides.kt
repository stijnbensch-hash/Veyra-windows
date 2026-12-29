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
}
