package com.veyra.windows.data.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.veyra.windows.data.StreamingProvider
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path

/**
 * Je eigen lijst streamingdiensten voor de rij bovenaan Home, bewaard in `streaming.json`
 * (Apple: `VeyraStreamingStore` in `Shared/Bento/VeyraBentoCatalog.swift`). Geen bestand = de
 * standaardlijst van je kijkregio uit TMDB. Volgorde, naam, eigen logo (https-adres) en het land
 * waaruit een dienst is toegevoegd staan per dienst in de lijst; een eigen lijst vervangt de
 * standaardlijst volledig, net als op Apple (verwijderen kan dus ook een vaste dienst raken).
 */
class StreamingStore(val file: Path) {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    /** De eigen lijst, of null als de standaardlijst gebruikt wordt. */
    var entries: List<StreamingProvider>? by mutableStateOf(load())
        private set

    private fun load(): List<StreamingProvider>? = runCatching {
        if (!Files.exists(file)) return@runCatching null
        val text = Files.readString(file)
        runCatching { json.decodeFromString<List<StreamingProvider>>(text) }.getOrElse {
            runCatching { Files.writeString(file.resolveSibling("${file.fileName}.unreadable"), text) }
            null
        }
    }.getOrNull()?.filter { it.id > 0 && it.name.isNotBlank() }

    fun save(list: List<StreamingProvider>) {
        entries = list
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, json.encodeToString(list))
        }
    }

    /** Terug naar de standaardlijst: het bestand gaat weg, net als Apple's `VeyraStreamingStore.reset()`. */
    fun reset() {
        entries = null
        runCatching { Files.deleteIfExists(file) }
    }
}
