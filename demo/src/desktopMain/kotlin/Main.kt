package demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.GraphicsEnvironment
import top.jayvin.undecoratedwindow.ChromeBackend
import top.jayvin.undecoratedwindow.FramelessWindow
import top.jayvin.undecoratedwindow.InteractiveArea
import top.jayvin.undecoratedwindow.UndecoratedWindow

/**
 * 并排对比 demo —— 用来说明这个库到底解决了什么。
 *
 * 左边是系统的原生标题栏，右边是同一个界面去掉标题栏之后的样子。
 * 两个窗口跑的是完全相同的 [AuroraApp]，唯一差别是 [AppChrome] 取值，
 * 所以画面上任何差异都只能来自"标题栏是否存在"。
 *
 * 把两个窗口拖到一起，会看到最关键的差别：
 * 原生窗口的渐变被一条系统灰条横切，沉浸窗口的渐变与窗口顶边严丝合缝。
 */
fun main() = application {
    val pw = 620
    val ph = 520
    val gap = 28

    // 两个窗口居中摆放会完全重叠，所以先算屏幕尺寸再各偏一格，
    // 并排放在屏幕中央 —— 这才是"对比"该有的初始位置。
    val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment()
        .defaultScreenDevice.defaultConfiguration.bounds
    val totalW = pw * 2 + gap
    val originX = bounds.x + ((bounds.width - totalW) / 2).coerceAtLeast(0)
    val originY = bounds.y + ((bounds.height - ph) / 2).coerceAtLeast(0)

    val leftState = rememberWindowState(
        width = pw.dp,
        height = ph.dp,
        position = WindowPosition(originX.dp, originY.dp)
    )
    val rightState = rememberWindowState(
        width = pw.dp,
        height = ph.dp,
        position = WindowPosition((originX + pw + gap).dp, originY.dp)
    )

    // 原生窗口：故意保持 undecorated = false，让系统画标题栏
    Window(
        onCloseRequest = ::exitApplication,
        title = "原生标题栏 · Native Chrome",
        state = leftState,
        undecorated = false,
        // 对比 demo 要一直看得见，否则很容易被别的窗口盖住一半
        alwaysOnTop = true
    ) {
        // 把自己的屏幕矩形打出来，截图脚本照这个裁，不用猜窗口在哪
        ReportBounds(window, "left")
        PanelHost(
            badge = "原生标题栏",
            note = "系统绘制 · 渐变被截断",
            accent = Color(0xFF7A8FA3)
        ) {
            AuroraApp(AppChrome.NATIVE)
        }
    }

    // 沉浸窗口：库负责 undecorated 取值、拖动、缩放、三键命中
    FramelessWindow(
        onCloseRequest = ::exitApplication,
        title = "沉浸式无边框 · Frameless",
        state = rightState,
        // 三键浮在深色渐变上：底色保持透明，图标用浅灰，
        // 这样和左边原生标题栏的黑字形成对比，一眼看出差别
        controlsIconColor = Color(0xFFD5E3EC),
        alwaysOnTop = true
    ) {
        ReportBounds(window, "right")
        PanelHost(
            badge = "沉浸式无边框",
            note = "渐变直达窗口顶边",
            accent = Color(0xFF7CE0D6)
        ) {
            AuroraApp(AppChrome.IMMERSIVE)
        }
    }
}

/**
 * 把窗口在屏幕上的矩形打印到 stdout（格式 `BOUNDS <name> x y w h`）。
 *
 * 只有一个用处：写文档时要截一张干净的并排对比图，
 * 靠图像识别找窗口边缘会在深色窗口压在深色桌面上时失效。
 * 让窗口自己报坐标最可靠，而且这段代码不影响任何视觉。
 */
@Composable
private fun ReportBounds(window: java.awt.Window, name: String) {
    LaunchedEffect(window, name) {
        // 等窗口真正完成布局并显示，否则拿到的是初始的 0x0
        withFrameMillis { }
        val b = window.bounds
        println("BOUNDS $name ${b.x} ${b.y} ${b.width} ${b.height}")
        System.out.flush()
    }
}

/**
 * 窗口外壳：右下角的说明角标 + 实际内容。
 *
 * 角标用 [InteractiveArea] 包裹，因为它压在可拖动区上 ——
 * 不声明成交互区，鼠标按下会被系统当成"开始拖窗口"。
 */
@Composable
private fun PanelHost(
    badge: String,
    note: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(color = Color(0xFF0B1220)) {
            Box(Modifier.fillMaxWidth()) {
                content()

                InteractiveArea(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                ) {
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xCC0E1622))
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .height(11.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(accent)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                badge,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFD5E3EC)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(note, fontSize = 10.sp, color = Color(0xFF6E869A))
                    }
                }
            }
        }
    }
}

/** 当前平台走了哪条实现路径 —— 嵌进文档时一并展示，省得读者猜。 */
@Suppress("unused")
internal fun backendLabel(): String = when (val b = UndecoratedWindow.backend) {
    ChromeBackend.WINDOWS -> "Windows · WM_NCCALCSIZE（DefWindowProc 负责拖动缩放）"
    ChromeBackend.MACOS -> "macOS · fullWindowContent（AppKit 负责，保留系统三键）"
    ChromeBackend.LINUX_EWMH -> "Linux · _NET_WM_MOVERESIZE（窗口管理器负责）"
    ChromeBackend.LINUX_FALLBACK -> "Linux · undecorated + 手写热区（有损）"
    ChromeBackend.UNSUPPORTED -> "unsupported platform"
}
