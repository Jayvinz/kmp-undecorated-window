package top.jayvin.undecoratedwindow

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowScope

/**
 * 一个开箱即用的标题栏：左侧标题，右侧三键，整体可拖动。
 *
 * ```kotlin
 * FramelessWindow(onCloseRequest = ::exitApplication, title = "My App") {
 *     Column {
 *         WindowTitleBar("My App")
 *         AppContent()
 *     }
 * }
 * ```
 *
 * macOS 上不会绘制三键（系统自带），但标题仍会显示 ——
 * 如果希望完全透出系统标题栏，把 [title] 传空字符串。
 */
@Composable
public fun WindowScope.WindowTitleBar(
    title: String,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    showControls: Boolean = true
) {
    val backend = UndecoratedWindow.backend
    val controlsWidth = if (showControls && backend.needsCustomControls) 46.dp * 3 else 0.dp

    DragArea(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.weight(1f))
            // 给三键留位，避免标题文字被遮住
            Spacer(Modifier.width(controlsWidth))
        }
    }
}
