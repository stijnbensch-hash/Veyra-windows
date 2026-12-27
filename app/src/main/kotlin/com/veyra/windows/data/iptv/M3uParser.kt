package com.veyra.windows.data.iptv

import java.net.URI

/** Leest M3U-playlists (Apple: `M3UParser`, Google TV: `M3uParser`). Alleen http(s)-stromen blijven over. */
object M3uParser {
    fun parse(content: String, providerId: String = "", providerName: String = ""): List<IptvChannel> =
        parse(content.lineSequence(), providerId, providerName)

    fun parse(
        lines: Sequence<String>,
        providerId: String = "",
        providerName: String = "",
        keep: (IptvChannel) -> Boolean = { true },
        limit: Int = Int.MAX_VALUE,
        onItem: (IptvChannel) -> Unit = {},
    ): List<IptvChannel> {
        val channels = ArrayList<IptvChannel>()
        var pending: Meta? = null
        val used = HashSet<String>()
        for (raw in lines) {
            val line = raw.trim().trimStart('\uFEFF')
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                pending = meta(line)
                continue
            }
            if (line.startsWith("#")) continue
            val meta = pending
            pending = null
            if (meta == null || !isHttp(line)) continue
            val candidate = IptvChannel(
                id = "",
                name = meta.name,
                streamUrl = line,
                logoUrl = meta.logoUrl,
                group = meta.group,
                tvgId = meta.tvgId,
                providerId = providerId,
                providerName = providerName,
                sourceType = IptvSourceType.M3u,
                catchUp = meta.catchUp,
            )
            if (!keep(candidate)) continue
            var id = "m3u-$providerId-${meta.tvgId ?: line}"
            var duplicate = 1
            while (!used.add(id)) id = "m3u-$providerId-${meta.tvgId ?: line}-${++duplicate}"
            val stored = candidate.copy(id = id)
            channels += stored
            onItem(stored)
            if (channels.size >= limit) break
        }
        return channels
    }

    /** De `url-tvg` / `x-tvg-url` van de `#EXTM3U`-kop; alleen de eerste feed wordt gebruikt. */
    fun epgSource(content: String): String? {
        val header = content.lineSequence()
            .map { it.trim().trimStart('\uFEFF') }
            .firstOrNull { it.uppercase().startsWith("#EXTM3U") } ?: return null
        val value = Regex("""(?i)(?:url-tvg|x-tvg-url)\s*=\s*["']([^"']+)["']""")
            .find(header)?.groupValues?.get(1)?.substringBefore(',')?.trim()
        return value?.takeIf { isHttp(it) }
    }

    fun isHttp(value: String): Boolean = runCatching {
        val uri = URI(value.trim())
        uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrEmpty()
    }.getOrDefault(false)

    private data class Meta(
        val name: String,
        val tvgId: String?,
        val logoUrl: String?,
        val group: String?,
        val catchUp: IptvCatchUpRule?,
    )

    private fun meta(line: String): Meta {
        // De naam staat na de eerste komma buiten aanhalingstekens.
        var inQuotes = false
        var comma = -1
        line.forEachIndexed { index, c ->
            if (c == '"') inQuotes = !inQuotes
            else if (c == ',' && !inQuotes && comma < 0) comma = index
        }
        val name = if (comma >= 0) line.substring(comma + 1).trim().ifEmpty { null } else null
        val logo = attribute("tvg-logo", line)?.takeIf { isHttp(it) }
        val group = attribute("group-title", line)
        val mode = attribute("catchup", line)?.lowercase()
        val source = attribute("catchup-source", line)
        val daysText = attribute("catchup-days", line) ?: attribute("timeshift", line)
        val days = daysText?.toIntOrNull()?.coerceIn(0, 30) ?: 0
        val catchUp = when {
            mode != null && mode != "0" && mode != "false" -> IptvCatchUpRule(mode, source, if (days > 0) days else 1)
            days > 0 -> IptvCatchUpRule("append", source, days)
            else -> null
        }
        return Meta(
            name = name ?: "Onbekende zender",
            tvgId = attribute("tvg-id", line),
            logoUrl = logo,
            group = group,
            catchUp = catchUp,
        )
    }

    private fun attribute(name: String, line: String): String? {
        val marker = "$name=\""
        val start = line.indexOf(marker, ignoreCase = true).takeIf { it >= 0 } ?: return null
        val from = start + marker.length
        val end = line.indexOf('"', from).takeIf { it >= 0 } ?: return null
        return line.substring(from, end).trim().ifEmpty { null }
    }
}
