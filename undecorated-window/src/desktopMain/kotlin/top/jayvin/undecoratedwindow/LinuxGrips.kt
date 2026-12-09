package top.jayvin.undecoratedwindow

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowScope
import java.awt.Point

/**
 * Linux 兜底热区：只在窗口管理器不支持 _NET_WM_MOVERESIZE 时才会渲染。
 *
 * 叠 8 个透明条（四边 + 四角），按下即把方向交给 WM 或自己改窗口几何。
 * 支持委托时走 EWMH，跟手性和系统一致；不支持时才退回手动计算。
 *
 * 其它平台调用无副作用。
 */
@Composable
internal fun WindowScope.LinuxResizeGrips(grip: Dp = 5.dp) {
    if (UndecoratedWindow.backend != ChromeBackend.LINUX_FALLBACK) return
    val w = window
    val g = grip

    Box(Modifier.fillMaxWidth().height(g).gripGesture(w, 1)) { }
    Box(Modifier.fillMaxWidth().height(g).gripGesture(w, 5)) { }
    Box(Modifier.fillMaxHeight().width(g).gripGesture(w, 7)) { }
    Box(Modifier.fillMaxHeight().width(g).gripGesture(w, 3)) { }
}

/**
 * 让整块区域可以拖动窗口。Linux 上必需；其它平台是空操作（由系统负责）。
 *
 * Windows / macOS 调用本方法不会产生任何手势，可以放心写进跨平台 UI。
 */
@Composable
public fun WindowScope.DragArea(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val w = window
    val dragModifier = if (UndecoratedWindow.backend == ChromeBackend.LINUX_EWMH ||
        UndecoratedWindow.backend == ChromeBackend.LINUX_FALLBACK
    ) {
        modifier
            .pointerInput(w) {
                detectTapGestures(onDoubleTap = { LinuxDoubleClickMaximize.toggle(w) })
            }
            .pointerInput(w) {
                detectDragGestures(
                    onDragStart = { UndecoratedWindow.startMoveResize(w, 8) }
                ) { change, delta ->
                    change.consume()
                    if (!UndecoratedWindow.canDelegateMoveResize) {
                        val loc = w.location
                        w.location = Point(loc.x + delta.x.toInt(), loc.y + delta.y.toInt())
                    }
                }
            }
    } else {
        modifier
    }
    Box(dragModifier, content = content)
}

private fun Modifier.gripGesture(w: java.awt.Window, direction: Int): Modifier =
    this.pointerInput(w, direction) {
        detectDragGestures(
            onDragStart = { UndecoratedWindow.startMoveResize(w, direction) }
        ) { change, _ -> change.consume() }
    }

/** Linux 双击标题栏 = 最大化/还原，和 Windows 惯例一致。 */
private object LinuxDoubleClickMaximize {
    fun toggle(w: java.awt.Window) {
        val f = w as? java.awt.Frame ?: return
        f.extendedState = if (f.extendedState and java.awt.Frame.MAXIMIZED_BOTH ==
            java.awt.Frame.MAXIMIZED_BOTH
        ) java.awt.Frame.NORMAL else java.awt.Frame.MAXIMIZED_BOTH
    }
}
