package com.veyra.windows.data.personal

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Collecties exporteren en inlezen als JSON-bestand (Apple: `VeyraCollectionExport`, gedeeld in
 * `Shared/Core/Collections/VeyraCollectionExport.swift`). Windows gebruikt dezelfde vorm als
 * `collections.json`, zodat een bestand dat de app bewaart ook door de app zelf weer ingelezen
 * kan worden. Een collectie bewaart alleen identiteit (TMDB/IMDb) en eigen velden, geen titels,
 * beelden of adressen van een bron.
 */
object CollectionsExport {
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    /** De collecties als JSON, mooi ingesprongen zoals `collections.json`. */
    fun encode(collections: List<VeyraCollection>): String = json.encodeToString(collections)

    /** Leest een eerdere export terug; `null` als het bestand geen collectielijst is. */
    fun decode(text: String): List<VeyraCollection>? = runCatching {
        json.decodeFromString<List<VeyraCollection>>(text)
    }.getOrNull()

    /**
     * Bestandsnaam zoals Apple's `fileName(for:)`: één collectie krijgt "Veyra-collectie-<naam>"
     * zonder tekens die een bestandssysteem weigert, meerdere "Veyra-collecties".
     */
    fun fileName(collections: List<VeyraCollection>): String {
        if (collections.size != 1) return "Veyra-collecties"
        val name = collections.firstOrNull()?.name.orEmpty()
        val cleaned = name.replace(Regex("[/\\\\:?*\"<>|]"), "-").trim()
        return if (cleaned.isEmpty()) "Veyra-collectie" else "Veyra-collectie-$cleaned"
    }

    /** Schrijft de collecties naar [target]; voegt `.json` toe als de naam dat nog niet heeft. */
    fun write(target: Path, collections: List<VeyraCollection>): Result<Path> = runCatching {
        val path = if (target.fileName.toString().lowercase(Locale.ROOT).endsWith(".json")) {
            target
        } else {
            target.resolveSibling("${target.fileName}.json")
        }
        path.parent?.let { Files.createDirectories(it) }
        Files.writeString(path, encode(collections))
        path
    }
}
