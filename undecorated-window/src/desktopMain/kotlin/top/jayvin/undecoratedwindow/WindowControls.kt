package top.jayvin.undecoratedwindow

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowScope
import java.awt.Frame

/**
 * 最小化 / 最大化 / 关闭 三键，Windows 与 Linux 使用。
 *
 * 图标用 Canvas 现画，不依赖 material-icons-extended ——
 * 库的依赖越少越好，三个 10px 的图形不值得引入几 MB 的图标包。
 *
 * macOS 上不绘制：系统自带红黄绿三键，重复画会冲突。
 * [FramelessWindow] 会按 backend 自动判断，一般不需要直接调用。
 *
 * 三个按钮**不画不透明底**（[background] 默认透明）。原因：
 * 这个 overlay 位于调用方内容之外，拿不到调用方的配色；
 * 若按窗口级 MaterialTheme 填一块 surface 色，压在深色沉浸界面上
 * 就是一条突兀的白条 —— 这是实测发现的问题。
 *
 * @param background 三键区域的底色，默认透明（透出下方内容）
 * @param iconColor 图标颜色，null 则取当前主题的 onSurfaceVariant
 * @param onBoundsChanged 三键整体的位置与尺寸（窗口坐标，物理像素），
 *        回调给 [FramelessWindow] 用于生成命中测试排除区。
 *        不接这个回调，按钮点击会被标题栏拖动区吃掉 —— 这是最容易踩的坑。
 */
@Composable
public fun WindowScope.WindowControlsOverlay(
    captionHeight: Dp = 44.dp,
    buttonWidth: Dp = 46.dp,
    iconSize: Dp = 10.dp,
    background: Color = Color.Transparent,
    iconColor: Color? = null,
    onBoundsChanged: ((IntArray) -> Unit)? = null
) {
    val frame = window as? Frame
    val fg = iconColor ?: MaterialTheme.colorScheme.onSurfaceVariant
    // 悬停底必须是半透明的：底下的内容是什么颜色事先不知道，
    // 只有叠加一层才会在任何背景下都成立。浅色底配黑、深色底配白。
    val hover = if (isDark(background)) Color.White.copy(alpha = 0.10f)
                else Color.Black.copy(alpha = 0.08f)
    val danger = Color(0xFFC42B1C)

    // 外层撑满宽度并靠右 —— 直接丢进父 Box 会贴左上角，
    // 而三键必须在右上，且位置要和 WindowTitleBar 预留的空白对上。
    Box(
        Modifier.fillMaxWidth().height(captionHeight),
        contentAlignment = Alignment.CenterEnd
    ) {
        Row(
            modifier = Modifier
                .width(buttonWidth * 3)
                .height(captionHeight)
                .background(background)
                .onGloballyPositioned { coords ->
                    // positionInWindow 给的是窗口内坐标，无边框时与客户区原点一致，
                    // 正是 WM_NCHITTEST 需要的参考系
                    val p = coords.positionInWindow()
                    onBoundsChanged?.invoke(
                        intArrayOf(
                            p.x.toInt(),
                            p.y.toInt(),
                            coords.size.width,
                            coords.size.height
                        )
                    )
                },
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ControlButton(background, hover, Color.White, fg, { minimize(frame) },
                iconSize, captionHeight, buttonWidth, Glyph.MINIMIZE)
            ControlButton(background, hover, Color.White, fg, { toggleMaximize(frame) },
                iconSize, captionHeight, buttonWidth, Glyph.MAXIMIZE)
            // 关闭键：悬停整块转红、图标转白，Windows 的通用约定
            ControlButton(background, danger, Color.White, fg, { close(frame) },
                iconSize, captionHeight, buttonWidth, Glyph.CLOSE)
        }
    }
}

/** 判断一个颜色是否偏暗，用于决定悬停遮罩用白还是用黑。 */
private fun isDark(c: Color): Boolean {
    if (c.alpha < 0.5f) return true
    val l = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
    return l < 0.5f
}

private enum class Glyph { MINIMIZE, MAXIMIZE, CLOSE }

@Composable
private fun ControlButton(
    barBg: Color,
    hoverBg: Color,
    hoverFg: Color,
    fg: Color,
    onClick: () -> Unit,
    iconSize: Dp,
    height: Dp,
    width: Dp,
    glyph: Glyph
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()

    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .background(barBg)
            // 悬停效果用叠加层，不替换底色 —— 底色可能是透明的，
            // 换成不透明色会把下方内容挡住
            .then(
                if (hovered) Modifier.background(hoverBg) else Modifier
            )
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val tint = if (hovered) hoverFg else fg
        Canvas(Modifier.size(iconSize)) {
            val s = size.minDimension
            when (glyph) {
                Glyph.MINIMIZE -> drawLine(
                    start = Offset(0f, s / 2f),
                    end = Offset(s, s / 2f),
                    color = tint,
                    strokeWidth = 1.2f,
                    cap = StrokeCap.Round
                )
                Glyph.MAXIMIZE -> drawRect(
                    color = tint,
                    topLeft = Offset(0.6f, 0.6f),
                    size = Size(s - 1.2f, s - 1.2f),
                    style = Stroke(width = 1.2f)
                )
                Glyph.CLOSE -> {
                    drawLine(
                        start = Offset(0f, 0f), end = Offset(s, s),
                        color = tint, strokeWidth = 1.2f, cap = StrokeCap.Round
                    )
                    drawLine(
                        start = Offset(s, 0f), end = Offset(0f, s),
                        color = tint, strokeWidth = 1.2f, cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

private fun minimize(frame: Frame?) {
    frame?.extendedState = Frame.ICONIFIED
}

private fun toggleMaximize(frame: Frame?) {
    frame ?: return
    val max = frame.extendedState and Frame.MAXIMIZED_BOTH == Frame.MAXIMIZED_BOTH
    frame.extendedState = if (max) Frame.NORMAL else Frame.MAXIMIZED_BOTH
}

private fun close(frame: Frame?) {
    frame ?: return
    frame.dispatchEvent(
        java.awt.event.WindowEvent(frame, java.awt.event.WindowEvent.WINDOW_CLOSING)
    )
}
