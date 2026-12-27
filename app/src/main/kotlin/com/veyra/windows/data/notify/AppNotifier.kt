package com.veyra.windows.data.notify

import com.veyra.windows.data.personal.NowReminder
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.awt.Color
import java.awt.Graphics2D
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDate
import javax.imageio.ImageIO

/** Eén melding die de planner vandaag wil tonen. */
data class NotificationItem(
    val key: String,
    val title: String,
    val body: String,
)

/**
 * Bepaalt welke herinneringen vandaag een melding verdienen (Apple: de lokale meldingen van
 * Veyra Now). Alleen op de dag zelf en één keer per herinnering; titels die je als privé hebt
 * gemarkeerd blijven ongenoemd, ook in de melding.
 */
object NotificationPlanner {
    fun dueReminders(
        reminders: List<NowReminder>,
        today: LocalDate,
        alreadyNotified: Set<String>,
        hidden: (String) -> Boolean = { false },
    ): List<NotificationItem> = reminders.mapNotNull { reminder ->
        val date = reminder.date ?: return@mapNotNull null
        if (date != today) return@mapNotNull null
        if (hidden(reminder.title)) return@mapNotNull null
        val key = reminderKey(reminder, date)
        if (key in alreadyNotified) return@mapNotNull null
        val detail = listOfNotNull(
            reminder.episodeCode,
            reminder.episodeName?.takeIf { it.isNotBlank() },
            reminder.note?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        NotificationItem(
            key = key,
            title = reminder.title,
            body = detail.ifBlank { if (reminder.isMovie) "Vandaag verschenen" else "Vandaag een nieuwe aflevering" },
        )
    }

    fun reminderKey(reminder: NowReminder, date: LocalDate): String = "reminder:${reminder.titleKey}:$date"
}

/** Onthoudt welke meldingen al getoond zijn, zodat een herstart niet opnieuw meldt. */
class NotificationLogStore(private val file: Path) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val entries: MutableSet<String> = runCatching {
        if (!Files.exists(file)) emptySet()
        else json.decodeFromString<List<String>>(Files.readString(file)).toSet()
    }.getOrDefault(emptySet()).toMutableSet()

    @Synchronized
    fun all(): Set<String> = entries.toSet()

    @Synchronized
    fun mark(key: String) {
        if (!entries.add(key)) return
        while (entries.size > MAX_ENTRIES) {
            entries.remove(entries.first())
        }
        runCatching {
            file.parent?.let { Files.createDirectories(it) }
            Files.writeString(file, json.encodeToString(entries.toList()))
        }
    }

    companion object {
        const val MAX_ENTRIES = 200
    }
}

/**
 * Systeemmeldingen via het systeemvak (AWT [SystemTray]), net als een gewone Windows-melding.
 * Geen extra bibliotheek en geen ondertekende installatie nodig. In een omgeving zonder
 * systeemvak (hoofdloos, of in een test) doet hij niets.
 */
class DesktopNotifier(private val onActivate: () -> Unit = {}) {
    private var trayIcon: TrayIcon? = null

    init {
        runCatching {
            if (SystemTray.isSupported()) {
                val tray = SystemTray.getSystemTray()
                val image = iconImage()
                val icon = TrayIcon(image, "Veyra")
                icon.isImageAutoSize = true
                val menu = PopupMenu()
                val show = MenuItem("Veyra tonen")
                show.addActionListener { onActivate() }
                menu.add(show)
                icon.popupMenu = menu
                icon.addActionListener { onActivate() }
                tray.add(icon)
                trayIcon = icon
            }
        }
    }

    fun notify(item: NotificationItem) {
        runCatching {
            trayIcon?.displayMessage(item.title, item.body, TrayIcon.MessageType.NONE)
        }
    }

    fun dispose() {
        runCatching {
            trayIcon?.let { SystemTray.getSystemTray().remove(it) }
        }
        trayIcon = null
    }

    /** Het goedgekeurde Veyra-icoon uit de hulpbronnen, geschaald naar systeemvakformaat. */
    private fun brandIcon(): BufferedImage? = runCatching {
        val stream = Thread.currentThread().contextClassLoader
            ?.getResourceAsStream("icons/veyra-icon-256.png")
            ?: return@runCatching null
        stream.use { input ->
            val source = ImageIO.read(input) ?: return@runCatching null
            val scaled = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
            val graphics = scaled.createGraphics()
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
                graphics.drawImage(source, 0, 0, 32, 32, null)
            } finally {
                graphics.dispose()
            }
            scaled
        }
    }.getOrNull()

    private fun iconImage(): BufferedImage = brandIcon() ?: fallbackIconImage()

    /** Terugval als de hulpbron ontbreekt (bijvoorbeeld in een losse test): een eenvoudig getekend merk. */
    private fun fallbackIconImage(): BufferedImage {
        val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val graphics: Graphics2D = image.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            graphics.color = Color(8, 20, 34)
            graphics.fillRoundRect(0, 0, 16, 16, 6, 6)
            graphics.color = Color(20, 214, 255)
            graphics.fillRoundRect(3, 6, 8, 4, 4, 4)
            graphics.color = Color(255, 33, 69)
            graphics.fillOval(10, 5, 6, 6)
        } finally {
            graphics.dispose()
        }
        return image
    }
}

/** Houdt de datum bij voor meldingen, los van de klok van de pc in tests. */
fun interface TodayProvider {
    fun today(): LocalDate
}

/** Standaard vandaag in de lokale tijdzone, voor de meldingslus. */
class NotificationRunner(
    private val reminders: () -> List<NowReminder>,
    private val log: NotificationLogStore,
    private val notifier: () -> DesktopNotifier?,
    private val today: TodayProvider = TodayProvider { LocalDate.now() },
    private val hidden: (String) -> Boolean = { false },
) {
    fun tick(): List<NotificationItem> {
        val now = today.today()
        val due = NotificationPlanner.dueReminders(reminders(), now, log.all(), hidden)
        due.forEach { item ->
            notifier()?.notify(item)
            log.mark(item.key)
        }
        return due
    }
}
