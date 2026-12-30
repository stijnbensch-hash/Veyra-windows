package com.veyra.windows.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.veyra.windows.data.AppPaths
import com.veyra.windows.data.sources.SourceBadge
import com.veyra.windows.theme.VeyraColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** De maten van één badge-pil (Apple: `sourceBadgeChip`, Google TV: `BadgeSizes`). */
data class SourceBadgeSizes(
    val text: TextUnit,
    val horizontal: Dp,
    val vertical: Dp,
    val border: Dp,
    val gap: Dp,
    val imageHeight: Dp,
) {
    companion object {
        fun forSourceRow(wide: Boolean): SourceBadgeSizes = if (wide) {
            SourceBadgeSizes(text = 15.sp, horizontal = 11.dp, vertical = 5.dp, border = 1.3.dp, gap = 9.dp, imageHeight = 22.dp)
        } else {
            SourceBadgeSizes(text = 12.sp, horizontal = 8.dp, vertical = 4.dp, border = 1.3.dp, gap = 6.dp, imageHeight = 17.dp)
        }

        val preview = SourceBadgeSizes(text = 12.sp, horizontal = 8.dp, vertical = 4.dp, border = 1.dp, gap = 6.dp, imageHeight = 18.dp)
    }
}

/**
 * Eén badge-pil in de kleuren van de badge zelf; zonder leesbare kleur cyaan, geen rand en witte tekst,
 * net als op Apple. Een badge met een afbeelding toont die afbeelding: stilstaand via [rememberRemoteBitmap]
 * en een geanimeerde WebP/GIF via [SourceBadgeAnimationStore], zodat FR-Badges' bewegende stijlen echt spelen.
 */
@Composable
fun SourceBadgeChip(badge: SourceBadge, sizes: SourceBadgeSizes = SourceBadgeSizes.preview) {
    val fill = SourceBadge.argb(badge.tagColor)?.let { Color(it) } ?: VeyraColors.cyan.copy(alpha = 0.6f)
    val border = SourceBadge.argb(badge.borderColor)?.let { Color(it) } ?: Color.Transparent
    val text = SourceBadge.argb(badge.textColor)?.let { Color(it) } ?: Color.White
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(fill, shape)
            .border(sizes.border, border, shape)
            .padding(horizontal = sizes.horizontal, vertical = sizes.vertical),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val url = badge.imageUrl
        if (url != null) {
            SourceBadgePicture(
                url = url,
                name = badge.name,
                height = sizes.imageHeight,
                color = text,
                fontSize = sizes.text,
                fontWeight = FontWeight.Bold,
            )
        } else {
            Text(
                text = badge.name,
                color = text,
                fontSize = sizes.text,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

/** Alle badges van een set naast elkaar in de instellingen; LazyRow laadt alleen wat zichtbaar is. */
@Composable
fun SourceBadgePreview(badges: List<SourceBadge>, modifier: Modifier = Modifier) {
    val sizes = SourceBadgeSizes.preview
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(sizes.gap),
    ) {
        items(badges) { badge -> SourceBadgeChip(badge, sizes) }
    }
}

@Composable
private fun SourceBadgePicture(
    url: String,
    name: String,
    height: Dp,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
) {
    // FR-Badges' geanimeerde stijlen zetten textColor op #00000000 omdat de tekst in het WebP-beeld
    // zelf zit. Valt het beeld weg (laden of netwerk), dan moet de naam leesbaar blijven.
    val fallbackText = if (color.alpha > 0f) color else Color.White
    if (SourceBadgeAnimationStore.isAnimated(url)) {
        var resource by remember(url) { mutableStateOf(SourceBadgeAnimationStore.peek(url)) }
        var frameIndex by remember(url) { mutableIntStateOf(0) }
        LaunchedEffect(url) {
            val loaded = SourceBadgeAnimationStore.load(url)
            resource = loaded
            frameIndex = 0
            if (loaded != null && loaded.frames.size > 1) {
                var index = 0
                while (true) {
                    delay(loaded.delays.getOrElse(index) { 100L }.coerceAtLeast(16L))
                    index = (index + 1) % loaded.frames.size
                    frameIndex = index
                }
            }
        }
        val loaded = resource
        val frame = loaded?.frames?.getOrNull(frameIndex)
        if (loaded != null && frame != null) {
            val ratio = (loaded.width.toFloat() / loaded.height.coerceAtLeast(1)).coerceIn(0.2f, 12f)
            Image(
                bitmap = frame,
                contentDescription = name,
                modifier = Modifier
                    .height(height)
                    .aspectRatio(ratio, matchHeightConstraintsFirst = true),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(text = name, color = fallbackText, fontSize = fontSize, fontWeight = fontWeight, maxLines = 1)
        }
    } else {
        val bitmap = rememberRemoteBitmap(url)
        if (bitmap != null) {
            val ratio = (bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)).coerceIn(0.2f, 12f)
            Image(
                bitmap = bitmap,
                contentDescription = name,
                modifier = Modifier
                    .height(height)
                    .aspectRatio(ratio, matchHeightConstraintsFirst = true),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(text = name, color = fallbackText, fontSize = fontSize, fontWeight = fontWeight, maxLines = 1)
        }
    }
}

data class AnimatedSourceBadge(
    val frames: List<ImageBitmap>,
    val delays: List<Long>,
    val width: Int,
    val height: Int,
    val cost: Long,
)

/**
 * Haalt geanimeerde badge-afbeeldingen (WebP/GIF) op en decodeert alle frames met Skia's `Codec`.
 * De frames staan in een begrensde geheugencache; een badge van 180 frames op 160×72 is ongeveer
 * 8 MB. Wie buiten de cache valt wordt opnieuw van schijf of net gelezen. Een tweede vraag om
 * hetzelfde adres wacht op dezelfde download.
 */
object SourceBadgeAnimationStore {
    private const val MAX_FRAMES = 400
    private const val MAX_BYTES = 3 * 1024 * 1024
    private const val MEMORY_LIMIT = 64L * 1024 * 1024
    private const val MEMORY_COUNT = 12
    private const val DISK_LIMIT = 64L * 1024 * 1024

    private val lock = Any()
    private val memory = LinkedHashMap<String, AnimatedSourceBadge>(16, 0.75f, true)
    private var memoryCost = 0L
    private val inFlight = HashMap<String, kotlinx.coroutines.Deferred<AnimatedSourceBadge?>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .build()

    fun isAnimated(url: String): Boolean {
        val path = url.substringBefore('?').substringBefore('#').lowercase()
        return path.endsWith(".webp") || path.endsWith(".gif")
    }

    fun peek(url: String): AnimatedSourceBadge? = synchronized(lock) { memory[url] }

    suspend fun load(url: String): AnimatedSourceBadge? {
        peek(url)?.let { return it }
        val job = synchronized(lock) {
            inFlight[url] ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    val loaded = loadUncached(url)
                    if (loaded != null) putMemory(url, loaded)
                    loaded
                } finally {
                    synchronized(lock) { inFlight.remove(url) }
                }
            }.also { created ->
                inFlight[url] = created
                created.start()
            }
        }
        return runCatching { job.await() }.getOrNull()
    }

    private fun putMemory(url: String, value: AnimatedSourceBadge) {
        synchronized(lock) {
            memory.remove(url)?.let { memoryCost -= it.cost }
            memory[url] = value
            memoryCost += value.cost
            val iterator = memory.entries.iterator()
            while ((memory.size > MEMORY_COUNT || memoryCost > MEMORY_LIMIT) && iterator.hasNext()) {
                val entry = iterator.next()
                if (entry.key == url) continue
                iterator.remove()
                memoryCost -= entry.value.cost
            }
        }
    }

    private fun loadUncached(url: String): AnimatedSourceBadge? {
        val bytes = readDisk(url) ?: fetch(url)?.also { writeDisk(url, it) } ?: return null
        return decode(bytes)
    }

    private fun fetch(url: String): ByteArray? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "image/webp,image/gif,image/*;q=0.8")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body ?: return@use null
            if (body.contentLength() > MAX_BYTES) return@use null
            val source = body.source()
            source.request(MAX_BYTES.toLong() + 1L)
            if (source.buffer.size > MAX_BYTES) return@use null
            val bytes = source.readByteArray()
            bytes.takeIf { it.isNotEmpty() && it.size <= MAX_BYTES }
        }
    }.getOrNull()

    private fun decode(bytes: ByteArray): AnimatedSourceBadge? {
        var data: Data? = null
        var codec: Codec? = null
        try {
            val openedData = Data.makeFromBytes(bytes, 0, bytes.size)
            data = openedData
            val openedCodec = Codec.makeFromData(openedData)
            codec = openedCodec
            val width = openedCodec.width
            val height = openedCodec.height
            if (width <= 0 || height <= 0) return null
            val count = min(openedCodec.frameCount, MAX_FRAMES)
            if (count <= 0) return null
            val info = openedCodec.imageInfo
                .withColorType(ColorType.BGRA_8888)
                .withColorAlphaType(ColorAlphaType.PREMUL)
            val frames = ArrayList<ImageBitmap>(count)
            val delays = ArrayList<Long>(count)
            for (index in 0 until count) {
                val bitmap = Bitmap()
                if (!bitmap.allocPixels(info)) {
                    bitmap.close()
                    continue
                }
                val ok = runCatching { openedCodec.readPixels(bitmap, index); true }.getOrDefault(false)
                if (!ok) {
                    bitmap.close()
                    continue
                }
                frames.add(bitmap.asComposeImageBitmap())
                val duration = runCatching { openedCodec.getFrameInfo(index).duration }.getOrDefault(0).toLong()
                delays.add(if (duration < 20L) 100L else duration.coerceAtMost(5_000L))
            }
            if (frames.isEmpty()) return null
            return AnimatedSourceBadge(
                frames = frames,
                delays = delays,
                width = width,
                height = height,
                cost = width.toLong() * height * 4L * frames.size,
            )
        } catch (_: Throwable) {
            return null
        } finally {
            codec?.let { runCatching { it.close() } }
            data?.let { runCatching { it.close() } }
        }
    }

    private fun cacheDirectory(): Path? = runCatching {
        Files.createDirectories(AppPaths.cacheDir().resolve("badges"))
    }.getOrNull()

    private fun diskFile(url: String): Path? {
        val directory = cacheDirectory() ?: return null
        var hash = 1469598103934665603L
        for (byte in url.toByteArray(Charsets.UTF_8)) {
            hash = hash xor byte.toLong()
            hash *= 1099511628211L
        }
        return directory.resolve("${java.lang.Long.toHexString(hash)}.img")
    }

    private fun readDisk(url: String): ByteArray? {
        val file = diskFile(url) ?: return null
        return runCatching {
            if (!Files.exists(file)) return@runCatching null
            val size = Files.size(file)
            if (size <= 0L || size > MAX_BYTES) return@runCatching null
            val bytes = Files.readAllBytes(file)
            runCatching { Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis())) }
            bytes
        }.getOrNull()
    }

    private fun writeDisk(url: String, bytes: ByteArray) {
        val file = diskFile(url) ?: return
        runCatching {
            val temp = file.resolveSibling(file.fileName.toString() + ".tmp")
            Files.write(temp, bytes)
            Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        }
        pruneDisk()
    }

    private fun pruneDisk() {
        val directory = cacheDirectory() ?: return
        runCatching {
            val entries = Files.newDirectoryStream(directory).use { stream ->
                stream.toList().mapNotNull { path ->
                    val size = runCatching { Files.size(path) }.getOrDefault(0L)
                    val modified = runCatching { Files.getLastModifiedTime(path).toMillis() }.getOrDefault(0L)
                    if (size <= 0L) null else Triple(path, modified, size)
                }
            }
            var total = entries.sumOf { it.third }
            if (total <= DISK_LIMIT) return
            for ((path, _, size) in entries.sortedBy { it.second }) {
                if (total <= DISK_LIMIT) break
                runCatching { Files.deleteIfExists(path) }
                total -= size
            }
        }
    }
}
