package demo

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.awt.Window

/**
 * 测试专用的原生查询小工具：窗口矩形 + 命中测试名。
 *
 * 只给 demo 的验证程序用，库本身不依赖这些。
 */
object WinProbe {

    private const val WM_NCHITTEST = 0x0084

    interface U32Ex : StdCallLibrary {
        companion object {
            @JvmField
            val I: U32Ex = Native.load("user32", U32Ex::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }

        fun SendMessageA(h: WinDef.HWND, msg: Int, w: WinDef.WPARAM, l: WinDef.LPARAM): WinDef.LRESULT
        fun GetWindowLongPtrA(h: WinDef.HWND, index: Int): Pointer
        fun GetClassNameW(h: WinDef.HWND, buf: CharArray, max: Int): Int
        fun GetWindowTextW(h: WinDef.HWND, buf: CharArray, max: Int): Int
    }

    fun windowRect(w: Window): String {
        val hwnd = WinDef.HWND(Native.getWindowPointer(w))
        val r = WinDef.RECT()
        User32.INSTANCE.GetWindowRect(hwnd, r)
        return "[${r.left},${r.top} - ${r.right},${r.bottom}] ${r.right - r.left}x${r.bottom - r.top}"
    }

    /** 窗口样式位，用来确认 WS_THICKFRAME 是否还在。 */
    fun styleHex(w: Window): String {
        val hwnd = WinDef.HWND(Native.getWindowPointer(w))
        val p = U32Ex.I.GetWindowLongPtrA(hwnd, -16)
        return String.format("0x%08X", Pointer.nativeValue(p))
    }

    /** 递归统计子窗口数量。SkiaLayer 会创建一个覆盖客户区的 SunAwtCanvas。 */
    fun countChildren(w: Window): Int {
        val root = WinDef.HWND(Native.getWindowPointer(w))
        val n = intArrayOf(0)
        val cb = object : WinUser.WNDENUMPROC {
            override fun callback(child: WinDef.HWND, lParam: Pointer?): Boolean {
                n[0]++
                return true
            }
        }
        User32.INSTANCE.EnumChildWindows(root, cb, null)
        keepAlive.add(cb)
        return n[0]
    }

    /** 递归打印子窗口：类名、相对根窗口的位置、是否可见。 */
    fun dumpChildren(w: Window) {
        val root = WinDef.HWND(Native.getWindowPointer(w))
        val origin = WinDef.RECT()
        User32.INSTANCE.GetWindowRect(root, origin)
        dump(root, origin, 0)
    }

    private fun dump(parent: WinDef.HWND, origin: WinDef.RECT, depth: Int) {
        if (depth > 4) return
        val cb = object : WinUser.WNDENUMPROC {
            override fun callback(child: WinDef.HWND, lParam: Pointer?): Boolean {
                val cls = CharArray(256)
                U32Ex.I.GetClassNameW(child, cls, 256)
                val txt = CharArray(256)
                U32Ex.I.GetWindowTextW(child, txt, 256)
                val title = Native.toString(txt)
                val r = WinDef.RECT()
                User32.INSTANCE.GetWindowRect(child, r)
                val vis = if (User32.INSTANCE.IsWindowVisible(child)) "visible" else "hidden"
                val pos = "${r.left - origin.left},${r.top - origin.top} " +
                        "${r.right - r.left}x${r.bottom - r.top}"
                println("  ".repeat(depth + 1) + "${Native.toString(cls)} [$vis] $pos"
                        + if (title.isNotEmpty()) "  '$title'" else "")
                dump(child, origin, depth + 1)
                return true
            }
        }
        // 必须强引用到调用结束，否则回调可能在枚举途中被回收
        User32.INSTANCE.EnumChildWindows(parent, cb, null)
        keepAlive.add(cb)
    }

    private val keepAlive = mutableListOf<Any>()

    fun hitTestName(w: Window, screenX: Int, screenY: Int): String {
        val hwnd = WinDef.HWND(Native.getWindowPointer(w))
        val lp = ((screenY.toLong() and 0xFFFF) shl 16) or (screenX.toLong() and 0xFFFF)
        val v = U32Ex.I.SendMessageA(hwnd, WM_NCHITTEST, WinDef.WPARAM(0), WinDef.LPARAM(lp)).toInt()
        return name(v)
    }

    private fun name(v: Int): String = when (v) {
        1 -> "HTCLIENT(1)"
        2 -> "HTCAPTION(2)"
        10 -> "HTLEFT(10)"
        11 -> "HTRIGHT(11)"
        12 -> "HTTOP(12)"
        13 -> "HTTOPLEFT(13)"
        14 -> "HTTOPRIGHT(14)"
        15 -> "HTBOTTOM(15)"
        16 -> "HTBOTTOMLEFT(16)"
        17 -> "HTBOTTOMRIGHT(17)"
        else -> "HT_$v"
    }

    @Suppress("unused")
    private fun hex(h: WinDef.HWND): String =
        String.format("%08x", Pointer.nativeValue(h.pointer))
}
