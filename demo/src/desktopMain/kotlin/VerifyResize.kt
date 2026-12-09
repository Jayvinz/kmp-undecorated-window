package demo

import top.jayvin.undecoratedwindow.UndecoratedWindow
import java.awt.Robot
import java.awt.event.InputEvent
import javax.swing.JFrame
import javax.swing.SwingUtilities

/**
 * 实测边缘缩放：装好 chrome 之后，用真实鼠标事件拖窗口边缘，看尺寸变不变。
 *
 * 为什么必须测这个：WM_NCHITTEST 返回 HTTOP 只说明"告诉系统这里是边框"，
 * 系统是否真的进入缩放循环是另一回事。之前只验证了返回值，
 * 于是漏掉了"返回值对、但拖不动"的真实缺陷。
 *
 * 用纯 JFrame 而不是 Compose 窗口，是为了把库自身的问题
 * 和 Compose/WindowState 的干扰分开。
 */
object VerifyResize {

    private data class Box(val x: Int, val y: Int, val w: Int, val h: Int)

    @JvmStatic
    fun main(args: Array<String>) {
        val frame = JFrame("verify-resize")
        SwingUtilities.invokeAndWait {
            frame.setSize(620, 520)
            frame.setLocation(300, 200)
            frame.isResizable = true
            frame.isVisible = true
        }
        Thread.sleep(500)

        // 装 chrome：caption 44px，无排除区，缩放热区下限 8px（与 FramelessWindow 默认一致）
        val bandPx = args.firstOrNull()?.toIntOrNull() ?: 8
        val handle = UndecoratedWindow.install(frame, 44, emptyList(), bandPx)
        Thread.sleep(600)
        println("minResizeBandPx = $bandPx")

        val robot = Robot()
        robot.autoDelay = 40

        println("========== edge resize verification ==========")
        println("backend = ${UndecoratedWindow.backend}")

        val before = box(frame)
        println("before        = ${before.x},${before.y} ${before.w}x${before.h}")
        // 关键交叉验证：Java 的 frame 坐标 vs 系统窗口矩形 vs 命中结果。
        // 上边缘"拖成了移动"说明按下点被判成 HTCAPTION 而不是 HTTOP，
        // 先确认按下点换算成窗口坐标后到底落在哪。
        println("windowRect    = ${WinProbe.windowRect(frame)}")
        val px = before.x + before.w / 2
        val py = before.y
        println("press point   = ($px,$py)")

        // 逐像素扫过顶部前 16 行，打印"窗口内 y 偏移 -> 命中结果"，
        // 用来确认可缩放带有多宽（原生 Windows 是 8px 左右）
        var band = 0
        for (dy in 0 until 16) {
            val n = WinProbe.hitTestName(frame, px, py + dy)
            println("  ry=$dy -> $n")
            if (n.startsWith("HTTOP")) band = dy + 1
        }
        println("resize band   = ${band}px")

        // 上边缘：按下点紧贴边缘（y+2），这是用户真实的手感位置
        drag(robot, before.x + before.w / 2, before.y + 2,
            before.x + before.w / 2, before.y - 58)
        Thread.sleep(500)
        val afterTop = box(frame)
        println("after top     = ${afterTop.x},${afterTop.y} ${afterTop.w}x${afterTop.h}")

        // 左边缘
        drag(robot, afterTop.x + 3, afterTop.y + 200,
            afterTop.x - 77, afterTop.y + 200)
        Thread.sleep(500)
        val afterLeft = box(frame)
        println("after left    = ${afterLeft.x},${afterLeft.y} ${afterLeft.w}x${afterLeft.h}")

        // 下边缘
        drag(robot, afterLeft.x + afterLeft.w / 2, afterLeft.y + afterLeft.h - 3,
            afterLeft.x + afterLeft.w / 2, afterLeft.y + afterLeft.h + 57)
        Thread.sleep(500)
        val afterBottom = box(frame)
        println("after bottom  = ${afterBottom.x},${afterBottom.y} ${afterBottom.w}x${afterBottom.h}")

        // 右边缘
        drag(robot, afterBottom.x + afterBottom.w - 3, afterBottom.y + 200,
            afterBottom.x + afterBottom.w + 57, afterBottom.y + 200)
        Thread.sleep(500)
        val afterRight = box(frame)
        println("after right   = ${afterRight.x},${afterRight.y} ${afterRight.w}x${afterRight.h}")

        println("------------------------------------------------")
        val topOk = afterTop.h != before.h
        val leftOk = afterLeft.w != afterTop.w
        val bottomOk = afterBottom.h != afterLeft.h
        val rightOk = afterRight.w != afterBottom.w
        println("top edge resizable    = $topOk")
        println("left edge resizable   = $leftOk")
        println("bottom edge resizable = $bottomOk")
        println("right edge resizable  = $rightOk")

        val all = topOk && leftOk && bottomOk && rightOk
        println(if (all) "RESULT: PASS" else "RESULT: FAIL")

        handle.uninstall()
        System.exit(if (all) 0 else 1)
    }

    private fun box(f: JFrame): Box = Box(f.x, f.y, f.width, f.height)

    private fun drag(robot: Robot, x1: Int, y1: Int, x2: Int, y2: Int) {
        robot.mouseMove(x1, y1)
        robot.delay(150)
        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK)
        robot.delay(150)
        // 分步移动：一次跳变有时不会被识别为拖动
        val steps = 12
        for (i in 1..steps) {
            robot.mouseMove(x1 + (x2 - x1) * i / steps, y1 + (y2 - y1) * i / steps)
            robot.delay(25)
        }
        robot.delay(100)
        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK)
    }
}
