package de.musikplayer.desktop

import com.sun.jna.Callback
import com.sun.jna.Function
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.Guid.CLSID
import com.sun.jna.platform.win32.Guid.IID
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef.HICON
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.LPARAM
import com.sun.jna.platform.win32.WinDef.LRESULT
import com.sun.jna.platform.win32.WinDef.WPARAM
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.awt.Color
import java.awt.Window
import java.awt.image.BufferedImage
import javax.swing.SwingUtilities

/** Zurück · Abspielen/Pause · Weiter in der Fenstervorschau der Windows-Taskleiste (ITaskbarList3). Fehler schalten nur die Knöpfe ab. */
object TaskbarButtons {
    @Structure.FieldOrder("dwMask", "iId", "iBitmap", "hIcon", "szTip", "dwFlags")
    class ThumbButton : Structure() {
        @JvmField var dwMask = 0
        @JvmField var iId = 0
        @JvmField var iBitmap = 0
        @JvmField var hIcon: HICON? = null
        @JvmField var szTip = CharArray(260)
        @JvmField var dwFlags = 0
    }

    private interface WndProc : StdCallLibrary.StdCallCallback {
        fun callback(hwnd: HWND, msg: Int, w: WPARAM, l: LPARAM): LRESULT
    }

    private interface Win : StdCallLibrary {
        fun SetWindowLongPtrW(hwnd: HWND, index: Int, proc: Callback): Pointer?
        fun CallWindowProcW(prev: Pointer, hwnd: HWND, msg: Int, w: WPARAM, l: LPARAM): LRESULT
        fun RegisterWindowMessageW(name: com.sun.jna.WString): Int
        fun CreateIcon(inst: Pointer?, w: Int, h: Int, planes: Byte, bits: Byte, and: ByteArray, xor: ByteArray): HICON?
    }

    private val win by lazy { Native.load("user32", Win::class.java, W32APIOptions.DEFAULT_OPTIONS) }
    private var hwnd: HWND? = null
    private var taskbar: Pointer? = null
    private var oldProc: Pointer? = null
    private var proc: WndProc? = null   // Referenz halten, sonst räumt die JVM den Rückruf weg
    private var createdMsg = 0
    private var playing = false
    private val icons by lazy { listOf("prev", "play", "pause", "next").associateWith { icon(it) } }

    fun install(window: Window, prev: () -> Unit, toggle: () -> Unit, next: () -> Unit) {
        if (hwnd != null || !System.getProperty("os.name").startsWith("Windows")) return
        try {
            val h = HWND(Native.getWindowPointer(window))
            Ole32.INSTANCE.CoInitializeEx(null, Ole32.COINIT_APARTMENTTHREADED)
            val out = PointerByReference()
            val hr = Ole32.INSTANCE.CoCreateInstance(
                CLSID("{56FDF344-FD6D-11D0-958A-006097C9A090}"), null, 1 /* im Prozess */,
                IID("{EA1AFB91-9E28-4B86-90E9-9E9F8A5EEFAF}"), out
            )
            if (hr.toInt() != 0) return
            taskbar = out.value
            call(3)   // HrInit
            hwnd = h
            createdMsg = win.RegisterWindowMessageW(com.sun.jna.WString("TaskbarButtonCreated"))
            val p = object : WndProc {
                override fun callback(hwnd: HWND, msg: Int, w: WPARAM, l: LPARAM): LRESULT {
                    val v = w.toLong()
                    // WM_COMMAND mit THBN_CLICKED
                    if (msg == 0x0111 && ((v shr 16) and 0xFFFF) == 0x1800L) {
                        val action = when ((v and 0xFFFF).toInt()) { 1 -> prev; 2 -> toggle; 3 -> next; else -> null }
                        if (action != null) { SwingUtilities.invokeLater(action); return LRESULT(0) }
                    }
                    // Explorer neu gestartet: Knöpfe neu anlegen
                    if (msg == createdMsg) SwingUtilities.invokeLater { buttons(add = true) }
                    val old = oldProc ?: return User32.INSTANCE.DefWindowProc(hwnd, msg, w, l)
                    return win.CallWindowProcW(old, hwnd, msg, w, l)
                }
            }
            proc = p
            oldProc = win.SetWindowLongPtrW(h, -4 /* GWLP_WNDPROC */, p)
            buttons(add = true)
        } catch (e: Throwable) { AppLog.e("Taskleiste", "Mediensteuerung", e) }
    }

    fun update(isPlaying: Boolean) {
        playing = isPlaying
        if (hwnd != null) try { buttons(add = false) } catch (e: Throwable) { AppLog.e("Taskleiste", "Mediensteuerung", e) }
    }

    private fun call(index: Int, vararg args: Any?): Int {
        val self = taskbar ?: return -1
        val vtable = self.getPointer(0)
        val f = Function.getFunction(vtable.getPointer(index.toLong() * Native.POINTER_SIZE), Function.ALT_CONVENTION)
        return f.invokeInt(arrayOf(self, *args))
    }

    @Suppress("UNCHECKED_CAST")
    private fun buttons(add: Boolean) {
        val h = hwnd ?: return
        val list = ThumbButton().toArray(3) as Array<ThumbButton>
        val spec = listOf("prev" to "Zurück", (if (playing) "pause" else "play") to (if (playing) "Pause" else "Abspielen"), "next" to "Weiter")
        list.forEachIndexed { i, b ->
            b.dwMask = 0x2 or 0x4   // Symbol und Hinweistext
            b.iId = i + 1
            b.hIcon = icons[spec[i].first]
            spec[i].second.toCharArray().copyInto(b.szTip)
            b.write()
        }
        call(if (add) 15 else 16, h, 3, list[0].pointer)   // ThumbBarAddButtons / ThumbBarUpdateButtons
    }

    /** Orangefarbenes 32×32-Symbol als Windows-Icon. */
    private fun icon(kind: String): HICON? {
        val img = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
        g.color = Color(0xFF, 0x8C, 0x00)
        g.scale(2.0, 2.0)
        when (kind) {
            "play" -> g.fillPolygon(intArrayOf(4, 14, 4), intArrayOf(2, 8, 14), 3)
            "pause" -> { g.fillRect(3, 2, 4, 12); g.fillRect(9, 2, 4, 12) }
            "next" -> { g.fillPolygon(intArrayOf(2, 11, 2), intArrayOf(2, 8, 14), 3); g.fillRect(11, 2, 3, 12) }
            else -> { g.fillPolygon(intArrayOf(14, 5, 14), intArrayOf(2, 8, 14), 3); g.fillRect(2, 2, 3, 12) }
        }
        g.dispose()
        val bgra = ByteArray(32 * 32 * 4)
        for (y in 0 until 32) for (x in 0 until 32) {
            val c = img.getRGB(x, y); val o = (y * 32 + x) * 4
            bgra[o] = c.toByte(); bgra[o + 1] = (c shr 8).toByte(); bgra[o + 2] = (c shr 16).toByte(); bgra[o + 3] = (c ushr 24).toByte()
        }
        return win.CreateIcon(null, 32, 32, 1, 32, ByteArray(128), bgra)
    }
}
