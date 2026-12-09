package top.jayvin.undecoratedwindow

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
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
 * @param controlsBackground 三键区域底色，默认透明。
 *        overlay 在调用方内容之外，拿不到调用方的配色，
 *        所以底色要显式给，才能和沉浸式界面融为一体
 * @param controlsIconColor 三键图标颜色，null 则取窗口级 MaterialTheme
 * @param alwaysOnTop 窗口置顶
 * @param resizeBorder 边缘缩放热区的最小宽度，默认 8dp。
 *        系统边框宽度在无边框窗口上可能只有 5px，上边缘几乎点不中，
 *        鼠标稍偏就变成拖动窗口。给一个下限才能保证四边都好拖。
 */
@Composable
public fun FramelessWindow(
    onCloseRequest: () -> Unit,
    title: String = "",
    state: WindowState = rememberWindowState(width = 900.dp, height = 600.dp),
    captionHeight: Dp = 44.dp,
    showControls: Boolean = true,
    controlsBackground: Color = Color.Transparent,
    controlsIconColor: Color? = null,
    alwaysOnTop: Boolean = false,
    resizeBorder: Dp = 8.dp,
    content: @Composable WindowScope.() -> Unit
) {
    // 只有 Linux 需要 undecorated；Windows/macOS 必须保持 false，否则丢失样式位
    val undecorated = UndecoratedWindow.requiresUndecorated

    Window(
        onCloseRequest = onCloseRequest,
        title = title,
        undecorated = undecorated,
        state = state,
        alwaysOnTop = alwaysOnTop
    ) {
        val w = window
        val scale = w.graphicsConfiguration.defaultTransform.scaleX
        val captionPx = if (captionHeight == Dp.Unspecified) 0
                        else (captionHeight.value * scale).toInt()
        val resizeBandPx = (resizeBorder.value * scale).toInt()

        // 三键的实际占位，由 WindowControlsOverlay 测量后回填。
        // 这是命中测试排除区的唯一来源 —— 拿不到就会"按钮点不动"。
        var controlsRect by remember(w) { mutableStateOf<IntArray?>(null) }
        // 调用方自绘的交互区（关掉 showControls 后自己画按钮时用）。
        // 存状态而不是存取值：区域随布局移动时不需要重新注册。
        val customAreas = remember(w) { mutableStateListOf<MutableState<IntArray>>() }

        val handle: Handle = remember(w, captionPx, resizeBandPx) {
            UndecoratedWindow.install(w, captionPx, emptyList(), resizeBandPx)
        }

        // 在 composition 里读取全部状态，布局变化才会重跑这个 effect。
        // key 用内容的字符串签名 —— IntArray 的 equals 是引用比较，
        // 直接塞进 key 会让每次重组都重装命中参数。
        val areaRects = customAreas.map { it.value }
        val hitTestKey = buildString {
            append(controlsRect?.joinToString(","))
            areaRects.forEach { append('|'); append(it.joinToString(",")) }
        }

        // 位置或高度变化只刷新命中测试参数，复用已装的 WndProc
        DisposableEffect(w, captionPx, hitTestKey) {
            UndecoratedWindow.updateHitTest(
                w,
                captionPx,
                listOfNotNull(controlsRect) + areaRects,
                resizeBandPx
            )
            onDispose { }
        }

        DisposableEffect(handle) {
            onDispose { handle.uninstall() }
        }

        CompositionLocalProvider(
            LocalInteractiveAreaRegistrar provides { area -> customAreas.add(area) }
        ) {
            Box(Modifier.fillMaxSize()) {
                content()
                if (showControls && UndecoratedWindow.backend.needsCustomControls) {
                    WindowControlsOverlay(
                        captionHeight = captionHeight,
                        background = controlsBackground,
                        iconColor = controlsIconColor,
                        onBoundsChanged = { controlsRect = it }
                    )
                }
                // LinuxResizeGrips 是 WindowScope 扩展，这里仍在 WindowScope 内
                LinuxResizeGrips()
            }
        }
    }
}

/**
 * 声明一块"要接收点击"的区域，使其不被标题栏拖动区吞掉。
 *
 * 只在 `showControls = false`、自己画三键或其它可点元素时需要用。
 * Windows 上标题区返回 `HTCAPTION`，系统会把按下事件当作"开始拖动窗口"，
 * 于是自绘按钮毫无反应 —— 这是接入本库最容易踩的坑。
 *
 * ```kotlin
 * FramelessWindow(showControls = false, ...) {
 *     Column {
 *         MyTitleBar()   // 内部用 InteractiveArea 包住按钮
 *         Content()
 *     }
 * }
 * ```
 *
 * 其它平台（macOS / Linux）上是空操作，可以放心写进跨平台 UI。
 */
@Composable
public fun InteractiveArea(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val registrar = LocalInteractiveAreaRegistrar.current
    // 每块区域只注册一次，之后由同一份状态承载位置更新，
    // 否则每次布局都会往父级列表里塞一条新记录。
    val rect = remember { mutableStateOf(IntArray(4)) }
    DisposableEffect(registrar) {
        registrar?.invoke(rect)
        onDispose { }
    }
    Box(
        modifier.onGloballyPositioned { coords ->
            val p = coords.positionInWindow()
            rect.value = intArrayOf(p.x.toInt(), p.y.toInt(), coords.size.width, coords.size.height)
        },
        content = content
    )
}

private val LocalInteractiveAreaRegistrar =
    staticCompositionLocalOf<((MutableState<IntArray>) -> Unit)?> { null }
