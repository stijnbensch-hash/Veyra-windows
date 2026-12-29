package com.veyra.windows.data.iptv

import java.net.URI
import java.text.Normalizer
import java.util.Locale

/** Waar een herstelpoging vandaan komt (Apple: `VeyraLiveFallbackKind`). */
enum class LiveFallbackKind { BackupHost, OtherProvider, SameChannel }

/** Wie een bron is, voor het oordeel of een kandidaat echt een andere weg naar dezelfde zender is. */
data class LiveSourceIdentity(
    val channelKey: String,
    val host: String,
    val providerName: String,
    val epgChannelId: String,
)

sealed interface LiveFallbackVerdict {
    data class Recovery(val kind: LiveFallbackKind) : LiveFallbackVerdict
    data class NoRecovery(val reason: String) : LiveFallbackVerdict

    val isRecovery: Boolean get() = this is Recovery
}

/**
 * Port van Apple's `VeyraLiveFallbackRule`: een herkansing die naar precies dezelfde dode stroom of
 * dezelfde host wijst, is geen herstel. Alleen een andere provider of een echt ander (reserve)adres
 * van dezelfde aanbieder telt.
 */
object LiveFallbackRule {
    private val accents = Regex("\\p{Mn}+")
    private val quality = Regex("\\b(4k|uhd|fhd|hd|sd|hevc)\\b")
    private val nonAlphanumeric = Regex("[^a-z0-9]+")

    /** De zendernaam als sleutel: kleine letters, zonder accenten, kwaliteitssuffix en leestekens. */
    fun channelKey(name: String): String {
        val base = name.substringBefore(" · ")
        val plain = Normalizer.normalize(base, Normalizer.Form.NFD).replace(accents, "").lowercase(Locale.ROOT)
        return plain.replace(quality, "").replace(nonAlphanumeric, "")
    }

    fun assess(
        failed: LiveSourceIdentity,
        candidate: LiveSourceIdentity,
        kind: LiveFallbackKind,
        hostGone: Boolean = false,
    ): LiveFallbackVerdict {
        val sameChannel = failed.channelKey.isNotEmpty() && failed.channelKey == candidate.channelKey
        val sameHost = failed.host.isNotEmpty() && failed.host == candidate.host
        val sameProvider = failed.providerName.isNotEmpty() && failed.providerName == candidate.providerName
        val sameEpg = failed.epgChannelId.isNotEmpty() && failed.epgChannelId == candidate.epgChannelId

        if (sameHost && (sameChannel || sameEpg || kind == LiveFallbackKind.SameChannel)) {
            return LiveFallbackVerdict.NoRecovery("same_channel")
        }
        if (kind == LiveFallbackKind.BackupHost && sameHost) {
            return LiveFallbackVerdict.NoRecovery("same_host")
        }
        if (hostGone && kind == LiveFallbackKind.BackupHost && sameProvider &&
            failed.host.isNotEmpty() && candidate.host.isNotEmpty()
        ) {
            return LiveFallbackVerdict.Recovery(LiveFallbackKind.BackupHost)
        }
        if (sameChannel && sameProvider) {
            return LiveFallbackVerdict.NoRecovery("same_provider_same_channel")
        }
        if (failed.channelKey.isEmpty() || candidate.channelKey.isEmpty()) {
            return LiveFallbackVerdict.NoRecovery("no_identity")
        }
        if (!sameProvider && candidate.providerName.isNotEmpty()) {
            return LiveFallbackVerdict.Recovery(LiveFallbackKind.OtherProvider)
        }
        if (sameProvider && !sameHost && failed.host.isNotEmpty() && candidate.host.isNotEmpty()) {
            return LiveFallbackVerdict.Recovery(LiveFallbackKind.BackupHost)
        }
        return LiveFallbackVerdict.Recovery(
            if (kind == LiveFallbackKind.SameChannel || kind == LiveFallbackKind.OtherProvider || kind == LiveFallbackKind.BackupHost) {
                kind
            } else {
                LiveFallbackKind.OtherProvider
            },
        )
    }

    /** Archief: een andere timeshift-route is herstel, hetzelfde pad opnieuw niet. */
    fun assessArchive(failedPath: String, candidatePath: String): LiveFallbackVerdict {
        val failed = archivePath(failedPath)
        val candidate = archivePath(candidatePath)
        if (failed.isEmpty() || candidate.isEmpty()) return LiveFallbackVerdict.NoRecovery("no_identity")
        if (failed == candidate) return LiveFallbackVerdict.NoRecovery("same_archive_route")
        return LiveFallbackVerdict.Recovery(LiveFallbackKind.SameChannel)
    }

    /** Het pad van een archiefadres zonder host en query: hetzelfde pad met andere query is geen nieuwe weg. */
    private fun archivePath(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching { URI(trimmed).rawPath }.getOrNull()?.trim().orEmpty().ifEmpty { trimmed }
    }
}

/**
 * De zenderadressen die net niet speelden (Apple: `VeyraLiveFallbackTrail`). Een tweede poging
 * daarop is geen andere weg, ook niet als een andere aanbieder ertussen zat. Na twee minuten mag
 * het weer: dan kan een server terug zijn.
 */
class LiveFallbackTrail(
    private val memoryMs: Long = MEMORY_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val failures = HashMap<String, Long>()

    /** Onthoudt deze mislukking en geeft alles terug wat nu nog overgeslagen wordt. */
    @Synchronized
    fun note(url: String, now: Long = clock()): Set<String> {
        failures.entries.removeIf { (_, at) -> now - at >= memoryMs }
        failures[url] = now
        return failures.keys.toSet()
    }

    @Synchronized
    fun clear() {
        failures.clear()
    }

    companion object {
        const val MEMORY_MS: Long = 120_000L
        val shared: LiveFallbackTrail by lazy { LiveFallbackTrail() }
    }
}
