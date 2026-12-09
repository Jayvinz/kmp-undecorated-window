package demo

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import top.jayvin.undecoratedwindow.UndecoratedWindow
import java.awt.Robot
import java.awt.event.InputEvent

/**
 * Compose 窗口里的边缘缩放验证。
 *
 * 这个用例存在的理由：库的命中测试曾经"单独问是对的、真实拖动却毫无反应"。
 * 原因是 Compose 的 SkiaLayer 创建了一个覆盖整个客户区的 SunAwtCanvas 子 HWND，
 * 鼠标事件落在子窗口上，系统只问子窗口的 WM_NCHITTEST。
 *
 * 纯 JFrame 测不出这个问题（没有子 HWND），所以必须用真实 Compose 窗口验证。
 * 这也解释了为什么断言要基于"真实鼠标拖动 + 窗口尺寸变化"，
 * 而不是只看 WM_NCHITTEST 的返回值。
 */
object VerifyResizeCompose {

    @JvmStatic
    fun main(args: Array<String>) {
        var ok: Boolean? = null

        application(exitProcessOnExit = false) {
            Window(
                onCloseRequest = { },
                title = "verify-resize-compose",
                state = rememberWindowState(
                    width = Dp(620f),
                    height = Dp(520f),
                    position = WindowPosition(Dp(560f), Dp(260f))
                ),
                undecorated = false
            ) {
                val w = window
                val handle = UndecoratedWindow.install(w, 44, emptyList(), 8)
                Box(Modifier.fillMaxSize()) { Text("resize me") }

                androidx.compose.runtime.LaunchedEffect(Unit) {
                    Thread {
                        Thread.sleep(2000)
                        ok = run(w)
                        handle.uninstall()
                        System.exit(if (ok == true) 0 else 1)
                    }.start()
                }
            }
        }
    }

    private fun run(w: java.awt.Window): Boolean {
        val robot = Robot().apply { autoDelay = 40 }
        val b0 = w.bounds

        println("========== compose edge resize verification ==========")
        println("backend     = ${UndecoratedWindow.backend}")
        println("before      = ${b0.x},${b0.y} ${b0.width}x${b0.height}")

        // 记录子窗口，确认 SkiaLayer 的存在（这是曾经失效的根源）
        println("child hwnds = ${WinProbe.countChildren(w)}")

        println("hit@top+2   = ${WinProbe.hitTestName(w, b0.x + b0.width / 2, b0.y + 2)}")

        // 上边缘：向下拖，窗口应变高
        drag(robot, b0.x + b0.width / 2, b0.y + 2, b0.x + b0.width / 2, b0.y + 62)
        Thread.sleep(700)
        val b1 = w.bounds
        println("after top   = ${b1.x},${b1.y} ${b1.width}x${b1.height}")

        // 左边缘：向左拖，窗口应变宽
        drag(robot, b1.x + 2, b1.y + 200, b1.x - 58, b1.y + 200)
        Thread.sleep(700)
        val b2 = w.bounds
        println("after left  = ${b2.x},${b2.y} ${b2.width}x${b2.height}")

        val topOk = b1.height != b0.height
        val leftOk = b2.width != b1.width
        println("top  resizable = $topOk")
        println("left resizable = $leftOk")

        val all = topOk && leftOk
        println(if (all) "RESULT: PASS" else "RESULT: FAIL")
        return all
    }

    private fun drag(robot: Robot, x1: Int, y1: Int, x2: Int, y2: Int) {
        robot.mouseMove(x1, y1)
        robot.delay(200)
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
        robot.delay(200)
        // 分步移动，模拟真实拖拽
        for (i in 1..12) {
            robot.mouseMove(x1 + (x2 - x1) * i / 12, y1 + (y2 - y1) * i / 12)
            robot.delay(30)
        }
        robot.delay(120)
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
    }
}
