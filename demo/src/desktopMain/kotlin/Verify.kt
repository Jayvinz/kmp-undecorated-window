package demo

import top.jayvin.undecoratedwindow.ChromeBackend
import top.jayvin.undecoratedwindow.UndecoratedWindow
import javax.swing.JFrame
import javax.swing.SwingUtilities

/**
 * 程序化验证。只用 JDK 类型 + 库的公共 API ——
 * 这本身也证明库没有把 JNA 泄漏成使用方的编译期依赖。
 */
object Verify {

    @JvmStatic
    fun main(args: Array<String>) {
        val frame = JFrame("verify")
        SwingUtilities.invokeAndWait {
            frame.setSize(800, 500)
            frame.isVisible = true
        }
        Thread.sleep(800)

        val before = UndecoratedWindow.clientAreaGap(frame)
        val handle = UndecoratedWindow.install(frame, 44)
        Thread.sleep(800)

        val backend = UndecoratedWindow.backend
        val after = UndecoratedWindow.clientAreaGap(frame)

        println("========== undecorated-window verification ==========")
        println("backend             = $backend")
        println("requiresUndecorated = ${UndecoratedWindow.requiresUndecorated}")
        println("isSupported         = ${UndecoratedWindow.isSupported}")
        println("needsCustomControls = ${backend.needsCustomControls}")
        println("-----------------------------------------------------")
        println("client gap before   = $before px  (标题栏+边框占用)")
        println("client gap after    = $after px  (0 = 标题栏已抹除)")
        println("isResizable         = ${frame.isResizable}")
        println("isUndecorated       = ${frame.isUndecorated}")

        require(backend != ChromeBackend.UNSUPPORTED) {
            "backend resolved to UNSUPPORTED - implementation failed to load"
        }

        val ok = when (backend) {
            // Windows：客户区吃满外框，且未被 undecorate（缩放能力保留）
            ChromeBackend.WINDOWS -> after == 0 && !frame.isUndecorated
            // macOS：由 AppKit 布局，不做硬断言
            ChromeBackend.MACOS -> !frame.isUndecorated
            else -> true
        }

        println()
        println(if (ok) "RESULT: PASS" else "RESULT: FAIL")

        handle.uninstall()
        Thread.sleep(300)
        val restored = UndecoratedWindow.clientAreaGap(frame)
        println("after uninstall gap = $restored px  (Windows 应恢复为 $before)")

        // 卸载必须真的把标题栏还回来。只恢复 WndProc 而不重算非客户区，
        // gap 会停在 0 —— 这是"看起来卸载了、其实没恢复"的典型表现。
        val restoreOk = when (backend) {
            ChromeBackend.WINDOWS -> restored == before
            else -> true
        }
        if (!restoreOk) {
            println("RESULT: FAIL (uninstall did not restore native frame)")
            System.exit(1)
        }
        System.exit(if (ok) 0 else 1)
    }
}
