package demo

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import top.jayvin.undecoratedwindow.UndecoratedWindow
import javax.swing.JFrame
import javax.swing.SwingUtilities

/**
 * 更严格的原生验证：不只看 gap，还要看窗口样式位与命中测试结果。
 *
 * 三个断言，都是"看起来能用但其实坏了"的典型场景：
 *  1. WS_THICKFRAME 必须还在 —— 否则缩放能力已丢失
 *  2. 标题区命中必须返回 HTCAPTION —— 否则拖不动
 *  3. 非标题区命中必须返回 HTCLIENT —— 否则内容区收不到点击
 *
 * 注意：这个验证脚本自己引入了 JNA，因为要直接问系统。
 * 库本身不要求使用方这么做（JNA 在库内是 implementation 依赖）。
 */
object VerifyNative {

    private const val GWL_STYLE = -16
    private const val WS_THICKFRAME = 0x00040000
    private const val WS_CAPTION = 0x00C00000
    private const val WS_MAXIMIZEBOX = 0x00010000
    private const val WS_MINIMIZEBOX = 0x00020000
    private const val WS_SYSMENU = 0x00080000

    private const val WM_NCHITTEST = 0x0084
    private const val HTCLIENT = 1
    private const val HTCAPTION = 2

    interface User32Ex : StdCallLibrary {
        companion object {
            @JvmField
            val INSTANCE: User32Ex =
                Native.load("user32", User32Ex::class.java, W32APIOptions.DEFAULT_OPTIONS)
        }

        fun GetWindowLongPtrA(h: WinDef.HWND, index: Int): Pointer
        fun SendMessageA(h: WinDef.HWND, msg: Int, w: WinDef.WPARAM, l: WinDef.LPARAM): WinDef.LRESULT
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val frame = JFrame("verify-native")
        SwingUtilities.invokeAndWait {
            frame.setSize(900, 600)
            frame.isVisible = true
        }
        Thread.sleep(600)

        val hwnd = WinDef.HWND(Native.getWindowPointer(frame))

        fun style(): Long =
            Pointer.nativeValue(User32Ex.INSTANCE.GetWindowLongPtrA(hwnd, GWL_STYLE) ?: Pointer.NULL)

        val before = style()
        val handle = UndecoratedWindow.install(frame, 44, emptyList())
        Thread.sleep(600)
        val after = style()

        println("========== native style verification ==========")
        println("WS_CAPTION     before=${bit(before, WS_CAPTION)}  after=${bit(after, WS_CAPTION)}")
        println("WS_THICKFRAME  before=${bit(before, WS_THICKFRAME)}  after=${bit(after, WS_THICKFRAME)}")
        println("WS_MAXIMIZEBOX before=${bit(before, WS_MAXIMIZEBOX)}  after=${bit(after, WS_MAXIMIZEBOX)}")
        println("WS_MINIMIZEBOX before=${bit(before, WS_MINIMIZEBOX)}  after=${bit(after, WS_MINIMIZEBOX)}")
        println("WS_SYSMENU     before=${bit(before, WS_SYSMENU)}  after=${bit(after, WS_SYSMENU)}")

        // 命中测试：直接在屏幕坐标上问系统"这里是什么"
        val wr = WinDef.RECT()
        User32.INSTANCE.GetWindowRect(hwnd, wr)
        val cx = wr.left + 200
        val captionHit = hitTest(hwnd, cx, wr.top + 20)
        val bodyHit = hitTest(hwnd, cx, wr.top + 300)

        println("------------------------------------------------")
        println("hit test @title (y=20)  = ${name(captionHit)}   期望 HTCAPTION(2)")
        println("hit test @body  (y=300) = ${name(bodyHit)}   期望 HTCLIENT(1)")

        // 第三组：排除区。这是"按钮点不动"的根因所在 ——
        // 标题区默认返回 HTCAPTION，系统会把按下事件拿去拖窗口。
        // 传入排除矩形后，同一位置必须变成 HTCLIENT。
        val exclusion = intArrayOf(wr.left + 600, wr.top + 10, 138, 34)
        UndecoratedWindow.updateHitTest(frame, 44, listOf(exclusion))
        Thread.sleep(200)
        val insideHit = hitTest(hwnd, exclusion[0] + 20, exclusion[1] + 15)
        // 紧邻排除区右侧 1px 之外，仍应是拖动区
        val outsideHit = hitTest(hwnd, exclusion[0] + exclusion[2] + 3, exclusion[1] + 15)

        println("------------------------------------------------")
        println("hit test @exclusion 内(按钮) = ${name(insideHit)}   期望 HTCLIENT(1)")
        println("hit test @exclusion 外(标题) = ${name(outsideHit)}   期望 HTCAPTION(2)")

        val styleOk = (after and WS_THICKFRAME.toLong()) != 0L
        val captionOk = captionHit == HTCAPTION
        val bodyOk = bodyHit == HTCLIENT
        val exclusionOk = insideHit == HTCLIENT && outsideHit == HTCAPTION

        println()
        println("thickframe kept    = $styleOk")
        println("caption draggable  = $captionOk")
        println("body interactive   = $bodyOk")
        println("exclusion honored  = $exclusionOk")

        val allOk = styleOk && captionOk && bodyOk && exclusionOk
        println(if (allOk) "RESULT: PASS" else "RESULT: FAIL")

        handle.uninstall()
        System.exit(if (allOk) 0 else 1)
    }

    /** 构造 lParam 并同步发送 WM_NCHITTEST。 */
    private fun hitTest(h: WinDef.HWND, x: Int, y: Int): Int {
        val lp = ((y and 0xFFFF) shl 16) or (x and 0xFFFF)
        val r = User32Ex.INSTANCE.SendMessageA(
            h, WM_NCHITTEST, WinDef.WPARAM(0L), WinDef.LPARAM(lp.toLong())
        )
        return r.toInt()
    }

    private fun bit(style: Long, mask: Int): String =
        if ((style and mask.toLong()) != 0L) "set  " else "clear"

    private fun name(v: Int): String = when (v) {
        HTCLIENT -> "HTCLIENT($v)"
        HTCAPTION -> "HTCAPTION($v)"
        else -> "HT_$v($v)"
    }
}
