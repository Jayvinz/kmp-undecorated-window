package top.jayvin.undecoratedwindow.internal;

import javax.swing.JFrame;
import javax.swing.JRootPane;
import java.awt.Window;

/**
 * macOS：JDK 原生支持，不需要 JNA，也不需要 setUndecorated。
 *
 * 这四个客户端属性由 JDK 的 CPlatformWindow 读取，直接作用于 NSWindow：
 *   fullWindowContent       → NSWindowStyleMaskFullSizeContentView
 *   transparentTitleBar     → NSWindow.titlebarAppearsTransparent
 *   windowTitleVisible      → 隐藏标题文字
 *   draggableWindowBackground → 允许在"无控件区域"拖动窗口
 *
 * 效果：内容区延伸到标题栏，标题透明化，但红黄绿三键、系统缩放、
 * 全屏、双击最大化、窗口阴影全部保留 —— 完全由 AppKit 负责，
 * 不需要自己实现任何手势。
 *
 * 关键约束：必须在 window peer 创建之前设置，否则需要重建 peer 才生效。
 * 因此 install 应尽早调用（在组合函数里，而不是窗口显示之后）。
 */
public final class MacChrome implements WindowChrome {

    private static final String P_FULL_CONTENT = "apple.awt.fullWindowContent";
    private static final String P_TRANSPARENT_TITLE = "apple.awt.transparentTitleBar";
    private static final String P_TITLE_VISIBLE = "apple.awt.windowTitleVisible";
    private static final String P_DRAGGABLE_BG = "apple.awt.draggableWindowBackground";

    @Override
    public boolean isSupported() {
        String os = System.getProperty("os.name", "").toLowerCase();
        // 注意区分 "mac os x" 与 darwin
        return os.contains("mac") || os.contains("darwin");
    }

    @Override
    public Handle install(Window window, ChromeParams params) {
        if (!(window instanceof JFrame)) {
            return () -> { };
        }
        JRootPane root = ((JFrame) window).getRootPane();

        root.putClientProperty(P_FULL_CONTENT, Boolean.TRUE);
        root.putClientProperty(P_TRANSPARENT_TITLE, Boolean.TRUE);
        root.putClientProperty(P_TITLE_VISIBLE, Boolean.FALSE);
        root.putClientProperty(P_DRAGGABLE_BG, Boolean.TRUE);

        return () -> {
            root.putClientProperty(P_FULL_CONTENT, Boolean.FALSE);
            root.putClientProperty(P_TRANSPARENT_TITLE, Boolean.FALSE);
            root.putClientProperty(P_TITLE_VISIBLE, Boolean.TRUE);
            root.putClientProperty(P_DRAGGABLE_BG, null);
        };
    }
}
