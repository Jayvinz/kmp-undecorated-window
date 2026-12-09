package top.jayvin.undecoratedwindow.internal;

import java.awt.Frame;
import java.awt.Window;

/**
 * Linux：AWT 在 X11/Wayland 上一律使用服务端装饰（WM 画标题栏），
 * 没有"隐藏 WM 标题栏但保住 WM 缩放"的标准做法。
 *
 * 所以只能 undecorated = true，然后自己补。补的方式按优先级：
 *
 *  1. EWMH 的 _NET_WM_MOVERESIZE（X11 且有 WM 支持）
 *     给根窗口发 ClientMessage，把移动/缩放交给 WM 执行。
 *     GTK3 的 CSD 就是这么干的。跟手性、边缘吸附、系统快捷键全部一致。
 *
 *  2. 手写热区（WM 不支持 / 纯 Wayland）
 *     只能自己算坐标改 window.location / setSize，效果差一些。
 *
 * 本类只负责"委托"这一层的判定与调用；手写热区在 Compose 层
 * （需要鼠标事件），见 LinuxResizeGrips。
 */
public final class LinuxChrome implements WindowChrome {

    /** EWMH 方向编码。 */
    static final int DIR_TOPLEFT = 0;
    static final int DIR_TOP = 1;
    static final int DIR_TOPRIGHT = 2;
    static final int DIR_RIGHT = 3;
    static final int DIR_BOTTOMRIGHT = 4;
    static final int DIR_BOTTOM = 5;
    static final int DIR_BOTTOMLEFT = 6;
    static final int DIR_LEFT = 7;
    static final int DIR_MOVE = 8;

    private static Boolean delegateAvailable;

    @Override
    public boolean isSupported() {
        String os = System.getProperty("os.name", "").toLowerCase();
        return os.contains("nix") || os.contains("nux") || os.contains("aix");
    }

    @Override
    public Handle install(Window window, ChromeParams params) {
        // Linux 上"AWT 层"没有可安装的东西：装饰由 WM 提供，
        // 去掉装饰靠 undecorated = true（由调用方设置）。
        // 这里只做能力探测的预热，避免第一次拖拽时才卡一下。
        canDelegateToWindowManager();
        return () -> { };
    }

    /** 当前能否把移动/缩放委托给窗口管理器。结果缓存。 */
    public static boolean canDelegateToWindowManager() {
        if (delegateAvailable != null) return delegateAvailable;
        boolean ready = false;
        try {
            ready = isX11() && X11Native.probeMoveResize();
        } catch (Throwable t) {
            System.err.println("[undecorated-window] EWMH probe failed: " + t);
        }
        delegateAvailable = ready;
        return ready;
    }

    static boolean isX11() {
        String type = System.getenv("XDG_SESSION_TYPE");
        String display = System.getenv("DISPLAY");
        // Wayland 会话通常也带 DISPLAY（XWayland）；XDG_SESSION_TYPE 更可信
        if (type != null) return "x11".equalsIgnoreCase(type);
        return display != null && !display.isEmpty();
    }

    /** 发起一次移动或缩放。返回 false 表示需要退回手写实现。 */
    public static boolean startMoveResize(Window window, int direction, int button) {
        if (!canDelegateToWindowManager()) return false;
        try {
            return X11Native.sendMoveResize(window, direction, button);
        } catch (Throwable t) {
            System.err.println("[undecorated-window] _NET_WM_MOVERESIZE failed: " + t);
            return false;
        }
    }

    static void toggleMaximize(Window window) {
        if (!(window instanceof Frame)) return;
        Frame f = (Frame) window;
        f.setExtendedState(f.getExtendedState() == Frame.MAXIMIZED_BOTH
                ? Frame.NORMAL : Frame.MAXIMIZED_BOTH);
    }
}
