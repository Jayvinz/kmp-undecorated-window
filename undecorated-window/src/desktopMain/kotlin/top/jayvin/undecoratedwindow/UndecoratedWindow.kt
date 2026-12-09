package top.jayvin.undecoratedwindow

import top.jayvin.undecoratedwindow.internal.ChromeParams
import top.jayvin.undecoratedwindow.internal.Handle
import top.jayvin.undecoratedwindow.internal.LinuxChrome
import top.jayvin.undecoratedwindow.internal.MacChrome
import top.jayvin.undecoratedwindow.internal.RectPxProxy
import top.jayvin.undecoratedwindow.internal.WindowsChrome
import top.jayvin.undecoratedwindow.internal.WindowChrome
import java.awt.Window
import java.util.concurrent.ConcurrentHashMap

/**
 * 平台能力探测与原生 chrome 安装的唯一入口。
 *
 * 公共 API 只暴露 JDK 类型（[Window]、[Int]），不泄漏 JNA ——
 * 使用方编译期不需要 JNA，运行时由本库自带。
 *
 * 线程约束：[install]、[updateHitTest] 应在 AWT 事件线程调用（Compose 的组合线程即是）。
 */
public object UndecoratedWindow {

    private val chrome: WindowChrome? by lazy { createChrome() }

    /** 当前平台使用哪种机制。 */
    public val backend: ChromeBackend
        get() {
            val impl = chrome ?: return ChromeBackend.UNSUPPORTED
            return when (impl) {
                is WindowsChrome -> ChromeBackend.WINDOWS
                is MacChrome -> ChromeBackend.MACOS
                is LinuxChrome ->
                    if (LinuxChrome.canDelegateToWindowManager()) ChromeBackend.LINUX_EWMH
                    else ChromeBackend.LINUX_FALLBACK
                else -> ChromeBackend.UNSUPPORTED
            }
        }

    /**
     * 该平台是否必须把窗口设为 undecorated。
     *
     * Windows / macOS 必须 false —— 一旦 undecorated，样式位在 realize 时
     * 就被摘掉，之后装什么都救不回来。
     * Linux 必须 true —— 否则窗口管理器会一直画自己的标题栏。
     */
    public val requiresUndecorated: Boolean
        get() = backend == ChromeBackend.LINUX_EWMH || backend == ChromeBackend.LINUX_FALLBACK

    /** 是否支持"无标题栏且保住原生拖动缩放"。 */
    public val isSupported: Boolean
        get() = backend.isNative

    /**
     * 安装原生 chrome。返回的句柄需在窗口销毁时调用 [Handle.uninstall]。
     *
     * 重复对同一窗口调用是安全的：若已安装，只更新命中测试参数、复用现有 WndProc，
     * 不会让 WndProc 链越套越深。
     *
     * @param captionHeightPx 顶部可拖动区高度（物理像素）
     * @param exclusionRectsPx 需从拖动区排除的矩形 `[x, y, w, h]`（物理像素，窗口坐标），
     *        通常是自绘的最小化/最大化/关闭按钮。漏传会导致按钮点不动 ——
     *        因为 HTCAPTION 会把按下事件交给系统去做窗口拖动。
     * @param minResizeBandPx 边缘缩放热区的最小宽度（物理像素）。
     *        系统给出的边框宽度可能只有 5px，那样上边缘几乎点不中，
     *        鼠标一偏就变成拖动窗口。传 0 表示只信系统值。
     */
    public fun install(
        window: Window,
        captionHeightPx: Int,
        exclusionRectsPx: List<IntArray> = emptyList(),
        minResizeBandPx: Int = 0
    ): Handle {
        val impl = chrome ?: return NoopHandle

        // 已装过：只刷新参数，省掉一次 SetWindowLongPtr 往返，也不叠 WndProc
        val existing = installed[window]
        if (existing != null) {
            existing.params.captionHeightPx = captionHeightPx
            existing.params.exclusionRects = toRaw(exclusionRectsPx)
            existing.params.minResizeBandPx = minResizeBandPx
            return existing.handle
        }

        val params = ChromeParams(captionHeightPx, toRaw(exclusionRectsPx), minResizeBandPx)
        val raw = impl.install(window, params)

        val guarded = object : Handle {
            @Volatile private var done = false
            override fun uninstall() {
                if (done) return
                done = true
                runCatching { raw.uninstall() }
            }
        }
        installed[window] = Entry(guarded, params)
        return guarded
    }

    /**
     * 只更新命中测试参数，不重装 WndProc。
     *
     * 窗口缩放、切换页面、改字号导致自绘按钮位置变化时调这个，
     * 比重新 [install] 便宜，也不会在 WndProc 链上留残骸。未安装时是空操作。
     */
    public fun updateHitTest(
        window: Window,
        captionHeightPx: Int,
        exclusionRectsPx: List<IntArray> = emptyList(),
        minResizeBandPx: Int = 0
    ) {
        val entry = installed[window] ?: return
        entry.params.captionHeightPx = captionHeightPx
        entry.params.exclusionRects = toRaw(exclusionRectsPx)
        entry.params.minResizeBandPx = minResizeBandPx
    }

    /** 主动卸载某窗口的 chrome。 */
    public fun uninstall(window: Window) {
        installed.remove(window)?.handle?.uninstall()
    }

    /** Linux 专用：把一次移动/缩放委托给窗口管理器。其它平台返回 false。 */
    public fun startMoveResize(window: Window, direction: Int, button: Int = 1): Boolean {
        if (backend != ChromeBackend.LINUX_EWMH) return false
        return runCatching { LinuxChrome.startMoveResize(window, direction, button) }
            .getOrDefault(false)
    }

    /** Linux 专用：窗口管理器是否支持委托。 */
    public val canDelegateMoveResize: Boolean
        get() = backend == ChromeBackend.LINUX_EWMH

    /**
     * 诊断用：窗口外框高度与客户区高度之差。
     *
     * Windows 上返回 0 表示客户区已吃满整个窗口（标题栏被抹除）。
     * 之所以不直接用 Frame.getInsets()：insets 是 Swing 侧缓存，
     * WM_NCCALCSIZE 生效后未必同步更新，用它判断会误判。
     *
     * 其它平台或读取失败时返回 -1。
     */
    public fun clientAreaGap(window: Window): Int = when (backend) {
        ChromeBackend.WINDOWS -> runCatching { WindowsChrome.clientGap(window) }.getOrDefault(-1)
        else -> -1
    }

    internal fun isLinux(): Boolean {
        val o = osName()
        return o.contains("nix") || o.contains("nux") || o.contains("aix")
    }

    private class Entry(val handle: Handle, val params: ChromeParams)

    private val installed = ConcurrentHashMap<Window, Entry>()

    private fun toRaw(rects: List<IntArray>): Array<IntArray> = rects.toTypedArray()

    private fun createChrome(): WindowChrome? = try {
        when {
            osName().contains("win") -> WindowsChrome()
            osName().contains("mac") || osName().contains("darwin") -> MacChrome()
            isLinux() -> LinuxChrome()
            else -> null
        }
    } catch (t: Throwable) {
        // 原生能力不可用必须优雅退化，不能让应用起不来
        System.err.println("[undecorated-window] chrome unavailable: $t")
        null
    }

    private fun osName(): String = System.getProperty("os.name", "").lowercase()
}

/** 空实现，用于不支持的平台。 */
internal object NoopHandle : Handle {
    override fun uninstall() { }
}
