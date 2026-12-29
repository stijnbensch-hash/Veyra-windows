package com.veyra.windows.ui

import java.io.File
import java.nio.file.Path
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Bestandskeuze in het venster van Windows (Apple: `fileExporter` / `fileImporter`). De app
 * gebruikte voor collecties een tekstveld voor het pad (W1424); hier kiest de kijker het bestand
 * zoals in elke Windows-app. `JFileChooser` is dezelfde keuze die de kijkgeschiedenis al gebruikt
 * en werkt ook waar de app via CrossOver draait.
 */
object FileDialogs {
    /** Kiest een plek om te bewaren; zonder extensie krijgt de naam de gevraagde extensie erbij. */
    fun chooseSaveFile(title: String, defaultName: String, extension: String, startDir: Path? = null): Path? =
        runCatching {
            val cleanExt = extension.removePrefix(".").lowercase()
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileSelectionMode = JFileChooser.FILES_ONLY
                isAcceptAllFileFilterUsed = false
                fileFilter = FileNameExtensionFilter("${cleanExt.uppercase()}-bestanden (*.$cleanExt)", cleanExt)
                val dir = startDir?.toFile()?.takeIf { it.isDirectory }
                if (dir != null) currentDirectory = dir
                selectedFile = File(dir ?: File("."), defaultName)
            }
            if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null
            val chosen = chooser.selectedFile ?: return null
            if (chosen.extension.equals(cleanExt, ignoreCase = true)) {
                chosen.toPath()
            } else {
                Path.of("${chosen.absolutePath}.$cleanExt")
            }
        }.getOrNull()

    /** Laat de kijker een bestaand bestand met de gevraagde extensie kiezen. */
    fun chooseOpenFile(title: String, extension: String, startDir: Path? = null): Path? =
        runCatching {
            val cleanExt = extension.removePrefix(".").lowercase()
            val chooser = JFileChooser().apply {
                dialogTitle = title
                fileSelectionMode = JFileChooser.FILES_ONLY
                isAcceptAllFileFilterUsed = false
                fileFilter = FileNameExtensionFilter("${cleanExt.uppercase()}-bestanden (*.$cleanExt)", cleanExt)
                startDir?.toFile()?.takeIf { it.isDirectory }?.let { currentDirectory = it }
            }
            if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return null
            chooser.selectedFile?.toPath()
        }.getOrNull()
}
