package demo

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.application
import top.jayvin.undecoratedwindow.ChromeBackend
import top.jayvin.undecoratedwindow.FramelessWindow
import top.jayvin.undecoratedwindow.UndecoratedWindow
import top.jayvin.undecoratedwindow.WindowTitleBar

/**
 * 最小可用示例。
 *
 * 注意 business code 里没有任何平台判断 ——
 * undecorated 取值、原生 chrome、按钮该不该画，库内部都处理了。
 */
fun main() = application {
    FramelessWindow(
        onCloseRequest = ::exitApplication,
        title = "Undecorated Window Demo"
    ) {
        MaterialTheme {
            Surface {
                Column(Modifier.fillMaxSize()) {
                    WindowTitleBar("Undecorated Window Demo")
                    Content()
                }
            }
        }
    }
}

@Composable
private fun Content() {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("拖四边缩放 · 拖标题栏移动 · 拖到屏幕边缘吸附", fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))
        Text(describe(), fontSize = 12.sp, color = MaterialTheme.colorScheme.outline)
    }
}

private fun describe(): String = when (val b = UndecoratedWindow.backend) {
    ChromeBackend.WINDOWS -> "Windows · WM_NCCALCSIZE（DefWindowProc 负责拖动缩放）"
    ChromeBackend.MACOS -> "macOS · fullWindowContent（AppKit 负责，保留系统三键）"
    ChromeBackend.LINUX_EWMH -> "Linux · _NET_WM_MOVERESIZE（窗口管理器负责）"
    ChromeBackend.LINUX_FALLBACK -> "Linux · undecorated + 手写热区（有损）"
    ChromeBackend.UNSUPPORTED -> "unsupported platform"
}
