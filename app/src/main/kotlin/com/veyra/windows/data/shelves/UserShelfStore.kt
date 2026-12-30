package com.veyra.windows.data.shelves

import com.veyra.windows.data.AppPaths
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/**
 * `shelves.json` in de gegevensmap: dezelfde indeling als Apple en Google TV, zodat de boom
 * uit een iCloud-synchronisatie of reservekopie één op één over te nemen is (Apple:
 * `UserShelfPersistence`, Google TV: `UserShelfStore`). Bij een onleesbaar bestand verhuist
 * de oude inhoud naar `shelves.unreadable.json` in plaats van hem stil weg te gooien.
 */
class UserShelfStore(
    private val file: Path = AppPaths.dataDir().resolve("shelves.json"),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        classDiscriminator = "type"
    }

    fun load(): List<UserShelf> {
        if (!Files.isRegularFile(file)) return emptyList()
        val text = runCatching { Files.readString(file) }.getOrNull() ?: return emptyList()
        if (text.isBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(text).jsonArray }.getOrNull()
        if (root == null) {
            backUpUnreadable()
            return emptyList()
        }
        // Eén kapotte plank mag de rest niet meenemen.
        return root.mapNotNull { element -> runCatching { json.decodeFromJsonElement<UserShelf>(element) }.getOrNull() }
            .take(UserShelfLogic.MAX_TOTAL)
    }

    fun save(shelves: List<UserShelf>) {
        runCatching {
            Files.createDirectories(file.parent)
            val temp = file.resolveSibling("shelves.json.tmp")
            Files.writeString(temp, json.encodeToString(shelves))
            runCatching { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) }
                .onFailure { Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING) }
        }
    }

    private fun backUpUnreadable() {
        runCatching {
            Files.move(file, file.resolveSibling("shelves.unreadable.json"), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
