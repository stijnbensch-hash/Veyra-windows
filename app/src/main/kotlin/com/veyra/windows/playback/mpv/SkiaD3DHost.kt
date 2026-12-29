package com.veyra.windows.playback.mpv

import com.sun.jna.Pointer
import org.jetbrains.skia.DirectContext
import java.awt.Component
import java.awt.Container
import java.awt.KeyboardFocusManager
import java.awt.Window
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import javax.swing.SwingUtilities

/**
 * Koppelt de mpv-renderer aan de Direct3D 12-apparaten die Skiko (JetBrains Compose Desktop) al
 * gebruikt voor het tekenen van het venster. Zo kunnen we een D3D11-textuur delen met Skia zonder
 * kopie naar de CPU (alleen de NT-handle van de textuur wordt overgedragen).
 */
internal class SkiaD3DHostSession(
    val directContext: DirectContext,
    val d3d12Device: Pointer,
    val adapter: Pointer?,
    val describe: String,
)

internal object SkiaD3DHost {
    const val IID_IDXGI_RESOURCE1: String = "A8BE2AC4-199F-4946-B331-795076C9D4DC"

    fun isWindows(): Boolean = runCatching {
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
    }.getOrDefault(false)

    /**
     * Zoekt het actieve Compose-venster en haalt daar het D3D12-apparaat en de Skia-context uit.
     * Geeft null als Skiko niet met Direct3D 12 draait (bijvoorbeeld OpenGL- of softwaremodus).
     */
    fun resolve(): SkiaD3DHostSession? = runCatching {
        if (!isWindows()) return null
        onEdtTimed(2000L) {
            val showing = Window.getWindows().filter { it.isShowing }
            val active = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? Window
            val ordered = buildList {
                if (active != null && active.isShowing) add(active)
                for (window in showing) if (window !== active) add(window)
            }
            val layer = ordered.firstNotNullOfOrNull { findSkiaLayer(it) } ?: return@onEdtTimed null
            val redrawer = findRedrawer(layer) ?: return@onEdtTimed null
            if (redrawer.javaClass.name != "org.jetbrains.skiko.redrawer.Direct3DRedrawer") {
                return@onEdtTimed null
            }

            val deviceField = redrawer.javaClass.getDeclaredField("device").apply { isAccessible = true }
            val deviceNative = deviceField.getLong(redrawer)
            if (deviceNative == 0L) return@onEdtTimed null

            val nativeDevice = Pointer(deviceNative)
            val adapterPtr = nativeDevice.getPointer(8)
            val d3d12DevicePtr = nativeDevice.getPointer(16)
            if (d3d12DevicePtr == null || d3d12DevicePtr == Pointer.NULL) return@onEdtTimed null

            val contextHandler = redrawer.javaClass.getDeclaredField("contextHandler").apply {
                isAccessible = true
            }.get(redrawer) ?: return@onEdtTimed null
            val context = getContextFromHandler(contextHandler) ?: return@onEdtTimed null

            val adapterName = runCatching {
                val m = redrawer.javaClass.getMethod("getAdapterName")
                m.invoke(redrawer) as? String
            }.getOrNull().orEmpty()

            SkiaD3DHostSession(
                directContext = context,
                d3d12Device = d3d12DevicePtr,
                adapter = adapterPtr?.takeIf { Pointer.nativeValue(it) != 0L },
                describe = "Direct3D 12 (Skiko${if (adapterName.isNotBlank()) " · $adapterName" else ""})",
            )
        }
    }.getOrNull()

    /**
     * Voert Skia-werk uit op de AWT/Swing event-dispatchthread (dezelfde thread als waarop Skiko
     * zijn DirectContext gebruikt), zodat de gedeelde context niet vanuit twee threads wordt
     * aangeroepen. Wordt direct aangeroepen als we al op de EDT zitten.
     */
    fun <T> onEdt(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) return block()
        var result: Any? = null
        var failure: Throwable? = null
        try {
            SwingUtilities.invokeAndWait {
                try {
                    result = block()
                } catch (t: Throwable) {
                    failure = t
                }
            }
        } catch (e: InvocationTargetException) {
            failure = e.cause ?: e
        }
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    /**
     * Zoals [onEdt], maar met een tijdslimiet zodat de renderthread nooit vastloopt als de UI-thread
     * even bezet is (bijvoorbeeld tijdens het sluiten van de speler). Geeft null bij time-out.
     */
    fun <T> onEdtTimed(timeoutMs: Long, block: () -> T): T? {
        if (SwingUtilities.isEventDispatchThread()) return runCatching(block).getOrNull()
        val task = FutureTask<T> { block() }
        SwingUtilities.invokeLater(task)
        return try {
            task.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            task.cancel(false)
            null
        } catch (_: CancellationException) {
            null
        } catch (_: ExecutionException) {
            null
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            task.cancel(false)
            null
        }
    }

    private fun findSkiaLayer(component: Component): Any? {
        if (component.javaClass.name == "org.jetbrains.skiko.SkiaLayer") return component
        if (component is Container) {
            for (child in component.components) {
                findSkiaLayer(child)?.let { return it }
            }
        }
        return null
    }

    private fun findRedrawer(layer: Any): Any? {
        var cls: Class<*>? = layer.javaClass
        while (cls != null) {
            val method = cls.declaredMethods.firstOrNull {
                it.name.startsWith("getRedrawer") && it.parameterCount == 0
            }
            if (method != null) {
                method.isAccessible = true
                return method.invoke(layer)
            }
            cls = cls.superclass
        }
        return null
    }

    private fun getContextFromHandler(handler: Any): DirectContext? {
        var cls: Class<*>? = handler.javaClass
        while (cls != null) {
            val method = cls.declaredMethods.firstOrNull {
                it.name == "getContext" && it.parameterCount == 0
            }
            if (method != null) {
                method.isAccessible = true
                return method.invoke(handler) as? DirectContext
            }
            cls = cls.superclass
        }
        return null
    }
}
