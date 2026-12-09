package top.jayvin.undecoratedwindow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.rememberWindowState
import top.jayvin.undecoratedwindow.internal.Handle

/**
 * 无边框窗口，保留各平台原生的拖动、缩放、边缘吸附与双击最大化。
 *
 * 这是本库推荐的主入口 —— 平台差异全部在内部消化，
 * 业务代码只需要提供一个标题栏外观。
 *
 * ```kotlin
 * FramelessWindow(onCloseRequest = ::exitApplication, title = "My App") {
 *     AppContent()
 * }
 * ```
 *
 * 不想自定义标题栏时，用 [WindowTitleBar] 作为默认样式；
 * 想完全自己画，就只放内容，拖动区由 [captionHeight] 决定。
 *
 * @param title 窗口标题（macOS 上会被隐藏，用于任务栏/辅助功能）
 * @param captionHeight 顶部可拖动区高度。设为 [Dp.Unspecified] 则整窗不可拖
 * @param showControls 是否绘制最小化/最大化/关闭按钮。macOS 保留系统三键，
 *        传 true 也不会重复绘制
 */
@Composable
public fun FramelessWindow(
    onCloseRequest: () -> Unit,
    title: String = "",
    state: WindowState = rememberWindowState(width = 900.dp, height = 600.dp),
    captionHeight: Dp = 44.dp,
    showControls: Boolean = true,
    content: @Composable WindowScope.() -> Unit
) {
    // 只有 Linux 需要 undecorated；Windows/macOS 必须保持 false，否则丢失样式位
    val undecorated = UndecoratedWindow.requiresUndecorated

    Window(
        onCloseRequest = onCloseRequest,
        title = title,
        undecorated = undecorated,
        state = state
    ) {
        val w = window
        val scale = w.graphicsConfiguration.defaultTransform.scaleX
        val captionPx = if (captionHeight == Dp.Unspecified) 0
                        else (captionHeight.value * scale).toInt()

        // 三键的实际占位，由 WindowControlsOverlay 测量后回填。
        // 这是命中测试排除区的唯一来源 —— 拿不到就会"按钮点不动"。
        var controlsRect by remember(w) { mutableStateOf<IntArray?>(null) }

        val handle: Handle = remember(w, captionPx) {
            UndecoratedWindow.install(w, captionPx)
        }

        // 位置或高度变化只刷新命中测试参数，复用已装的 WndProc
        DisposableEffect(w, captionPx, controlsRect) {
            UndecoratedWindow.updateHitTest(w, captionPx, listOfNotNull(controlsRect))
            onDispose { }
        }

        DisposableEffect(handle) {
            onDispose { handle.uninstall() }
        }

        Box(Modifier.fillMaxSize()) {
            content()
            if (showControls && UndecoratedWindow.backend.needsCustomControls) {
                WindowControlsOverlay(
                    captionHeight = captionHeight,
                    onBoundsChanged = { controlsRect = it }
                )
            }
            // LinuxResizeGrips 是 WindowScope 扩展，这里仍在 WindowScope 内
            LinuxResizeGrips()
        }
    }
}
