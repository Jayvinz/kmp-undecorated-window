package top.jayvin.undecoratedwindow

/**
 * 当前运行平台的窗口 chrome 机制。
 *
 * 不同平台能做的事不一样，这个枚举让调用方能判断
 * "拖拽缩放到底由谁负责"，便于写跨平台 UI（例如 macOS 不画三键）。
 */
public enum class ChromeBackend {
    /** Windows：WM_NCCALCSIZE 抹掉标题栏，拖动缩放由 DefWindowProc 负责。 */
    WINDOWS,

    /** macOS：fullWindowContent + 透明标题栏，由 AppKit 负责，红黄绿三键保留。 */
    MACOS,

    /** Linux：undecorated + 把移动缩放委托给窗口管理器（_NET_WM_MOVERESIZE）。 */
    LINUX_EWMH,

    /** Linux：窗口管理器不支持委托，退回手写热区，效果有损。 */
    LINUX_FALLBACK,

    /** 不支持的平台，窗口保持原生装饰。 */
    UNSUPPORTED;

    /** 是否有真正的原生实现（不需要手写手势）。 */
    public val isNative: Boolean
        get() = this == WINDOWS || this == MACOS || this == LINUX_EWMH

    /** 是否需要应用自己绘制窗口控制按钮。macOS 保留系统三键，不用画。 */
    public val needsCustomControls: Boolean
        get() = this == WINDOWS || this == LINUX_EWMH || this == LINUX_FALLBACK
}
