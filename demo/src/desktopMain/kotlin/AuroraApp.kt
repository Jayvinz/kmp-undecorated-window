package demo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Aurora —— 一个虚构的产品界面，专门用来暴露"标题栏是否存在"这件事。
 *
 * 设计要点：顶部 Hero 区的渐变必须从窗口最顶端开始。
 * 原生标题栏会把它拦腰切断（在渐变中间横插一条灰色条），
 * 沉浸模式下渐变与窗口边缘无缝相接。
 * 这个差别不需要任何文字解释就能看见，正是演示要的效果。
 */

// 品牌色：冷青 → 靛紫，与常见的"科技感"调性一致
internal val AuroraColors = listOf(
    Color(0xFF0B1220),
    Color(0xFF13294B),
    Color(0xFF1B4B6B),
    Color(0xFF2D6E7E),
)

@Composable
fun AuroraApp(state: AppChrome) {
    Column(Modifier.fillMaxSize().background(Color(0xFF0B1220))) {
        HeroSection(state)
        BodySection()
    }
}

/**
 * Hero 区：渐变从窗口顶边开始，一直铺到内容区。
 *
 * @param state 决定顶部是否留出原生标题栏的空间
 */
@Composable
private fun HeroSection(state: AppChrome) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(196.dp)
    ) {
        // 渐变铺满整块，不留 padding —— 这正是"沉浸"的视觉来源
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = AuroraColors,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
            )
            // 右上角一团柔光，让渐变有层次而不是一条死板的斜线
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x5566E0D6),
                        Color(0x0066E0D6)
                    ),
                    center = Offset(size.width * 0.78f, size.height * 0.18f),
                    radius = size.width * 0.42f
                ),
                radius = size.width * 0.42f,
                center = Offset(size.width * 0.78f, size.height * 0.18f)
            )
        }

        // 内容需要避开原生标题栏；沉浸模式下从最顶端开始
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = 32.dp,
                    end = 32.dp,
                    bottom = 28.dp,
                    top = if (state == AppChrome.NATIVE) 44.dp else 0.dp
                )
        ) {
            Text(
                "Aurora",
                fontSize = 34.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "沉浸式工作台 · 让内容延伸到窗口的每一条边",
                fontSize = 13.sp,
                color = Color(0xFFB9CBD6)
            )
        }

        // 沉浸模式下在左上角画产品标记，测试排除区是否正确工作
        if (state == AppChrome.IMMERSIVE) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 20.dp, top = 16.dp)
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0x33FFFFFF))
            ) {
                Canvas(Modifier.fillMaxSize().padding(7.dp)) {
                    val s = size.minDimension
                    drawCircle(
                        color = Color(0xFF7CE0D6),
                        radius = s * 0.34f,
                        center = Offset(s / 2f, s / 2f),
                        style = Stroke(width = 1.6f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BodySection() {
    Row(
        Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StatCard("Projects", "12", "3 active", Modifier.weight(1f))
        StatCard("Deploys", "248", "+14 today", Modifier.weight(1f))
        StatCard("Uptime", "99.98%", "last 30d", Modifier.weight(1f))
    }
}

@Composable
private fun StatCard(title: String, value: String, hint: String, modifier: Modifier) {
    Column(
        modifier
            .fillMaxHeight(0.42f)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF141C2B))
            .padding(16.dp)
    ) {
        Text(title, fontSize = 11.sp, color = Color(0xFF7A8FA3))
        Spacer(Modifier.height(8.dp))
        Text(
            value,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFE8F0F5)
        )
        Spacer(Modifier.weight(1f))
        Text(hint, fontSize = 10.sp, color = Color(0xFF4E6B80))
    }
}

/** 窗口 chrome 状态。 */
enum class AppChrome {
    /** 系统原生标题栏，内容从标题栏下方开始。 */
    NATIVE,

    /** 无标题栏，渐变直达窗口顶边。 */
    IMMERSIVE
}
