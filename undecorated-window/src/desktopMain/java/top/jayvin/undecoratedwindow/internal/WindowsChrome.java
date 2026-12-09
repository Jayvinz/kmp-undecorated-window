package top.jayvin.undecoratedwindow.internal;

import com.sun.jna.CallbackReference;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

import java.awt.Window;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Windows：保留窗口样式位，只把非客户区压成 0。
 *
 * 为什么不能 setUndecorated(true)：
 * 它移除了 WS_THICKFRAME，Windows 不再把客户区边缘当作缩放热区，
 * 缩放能力随之消失（isResizable() 仍返回 true，但那是 Swing 的记账，原生层不认）。
 *
 * 所以这里保持 undecorated = false，用两条消息改写行为：
 *   WM_NCCALCSIZE  非客户区归零 → 标题栏视觉消失
 *   WM_NCHITTEST   边缘/标题区交回系统 → 拖动、缩放、Aero Snap 全部原生
 */
public final class WindowsChrome implements WindowChrome {

    private static final int WM_NCCALCSIZE = 0x0083;
    private static final int WM_NCHITTEST = 0x0084;
    private static final int WM_NCACTIVATE = 0x0086;
    private static final int WM_SETTINGCHANGE = 0x001A;

    private static final int HTCLIENT = 1;
    private static final int HTCAPTION = 2;
    private static final int HTTRANSPARENT = -1;
    private static final int HTLEFT = 10;
    private static final int HTRIGHT = 11;
    private static final int HTTOP = 12;
    private static final int HTTOPLEFT = 13;
    private static final int HTTOPRIGHT = 14;
    private static final int HTBOTTOM = 15;
    private static final int HTBOTTOMLEFT = 16;
    private static final int HTBOTTOMRIGHT = 17;

    private static final int GWLP_WNDPROC = -4;

    /**
     * SWP_NOSIZE | SWP_NOMOVE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_FRAMECHANGED
     *
     * SWP_FRAMECHANGED 是必须的：只带前四个标志时系统不会重算非客户区，
     * WM_NCCALCSIZE 不会被触发，客户区尺寸保持原样 —— 表现为"安装成功但没效果"。
     */
    private static final int SWP_FRAMECHANGED_FLAGS =
            0x0001 | 0x0002 | 0x0004 | 0x0010 | 0x0020;
    private static final int SM_CXSIZEFRAME = 32;
    private static final int SM_CXPADDEDBORDER = 92;

    public interface WndProcCallback extends StdCallLibrary.StdCallCallback {
        WinDef.LRESULT callback(WinDef.HWND h, int msg, WinDef.WPARAM w, WinDef.LPARAM l);
    }

    public interface User32Ex extends StdCallLibrary {
        User32Ex INSTANCE = Native.load("user32", User32Ex.class, W32APIOptions.DEFAULT_OPTIONS);

        WinDef.LRESULT CallWindowProc(Pointer prev, WinDef.HWND h, int m, WinDef.WPARAM w, WinDef.LPARAM l);
        Pointer SetWindowLongPtr(WinDef.HWND h, int i, Pointer p);
        Pointer GetWindowLongPtr(WinDef.HWND h, int i);
        int GetSystemMetrics(int i);
        boolean IsZoomed(WinDef.HWND h);
    }

    /** JNA 未内置 WM_NCCALCSIZE 的参数结构，需自行声明。 */
    public static class NcCalcSizeParams extends Structure {
        public WinDef.RECT rgrc0 = new WinDef.RECT();
        public WinDef.RECT rgrc1 = new WinDef.RECT();
        public WinDef.RECT rgrc2 = new WinDef.RECT();
        public Pointer lppos;

        @Override
        protected List<String> getFieldOrder() {
            return Arrays.asList("rgrc0", "rgrc1", "rgrc2", "lppos");
        }
    }

    /**
     * 诊断用：外框高度 - 客户区高度。
     * 0 表示客户区吃满整个窗口，即标题栏已被抹除。
     * 之所以暴露这个，是因为 Frame.getInsets() 反映的是 Swing 侧缓存，
     * WM_NCCALCSIZE 生效后未必同步更新 —— 用 insets 判断会误判。
     */
    public static int clientGap(Window window) {
        try {
            WinDef.HWND hwnd = new WinDef.HWND(Native.getWindowPointer(window));
            WinDef.RECT wr = new WinDef.RECT();
            WinDef.RECT cr = new WinDef.RECT();
            User32.INSTANCE.GetWindowRect(hwnd, wr);
            User32.INSTANCE.GetClientRect(hwnd, cr);
            return (wr.bottom - wr.top) - (cr.bottom - cr.top);
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 强引用所有已安装的 WndProc，防止被 GC 回收（否则进程会崩）。 */
    private static final List<WndProcCallback> LIVE = new CopyOnWriteArrayList<>();

    @Override
    public boolean isSupported() {
        String os = System.getProperty("os.name", "").toLowerCase();
        return os.contains("win");
    }

    @Override
    public Handle install(Window window, ChromeParams params) {
        WinDef.HWND hwnd = new WinDef.HWND(Native.getWindowPointer(window));
        Pointer prev = User32Ex.INSTANCE.GetWindowLongPtr(hwnd, GWLP_WNDPROC);

        AtomicBoolean alive = new AtomicBoolean(true);

        // 必须强引用，被 GC 回收会导致 JVM 崩溃
        WndProcCallback proc = (h, msg, w, l) -> {
            switch (msg) {
                case WM_NCCALCSIZE:
                    if (w.longValue() == 0L) {
                        return User32Ex.INSTANCE.CallWindowProc(prev, h, msg, w, l);
                    }
                    NcCalcSizeParams p = new NcCalcSizeParams();
                    p.lppos = l.toPointer();
                    p.read();
                    if (User32Ex.INSTANCE.IsZoomed(h)) {
                        // 最大化时必须内缩，否则客户区溢出屏幕、盖住任务栏
                        int b = borderPx();
                        p.rgrc0.left += b;
                        p.rgrc0.top += b;
                        p.rgrc0.right -= b;
                        p.rgrc0.bottom -= b;
                        p.write();
                    }
                    return new WinDef.LRESULT(0);

                case WM_NCACTIVATE:
                    return new WinDef.LRESULT(1);   // 阻止系统重绘非客户区（否则标题栏闪回）

                case WM_NCHITTEST: {
                    long lp = l.longValue();
                    // WM_NCHITTEST 的坐标是 16 位带符号的屏幕坐标
                    int sx = (short) (lp & 0xFFFF);
                    int sy = (short) ((lp >> 16) & 0xFFFF);
                    return new WinDef.LRESULT(hitTest(hwnd, sx, sy, params));
                }

                case WM_SETTINGCHANGE:
                    // DPI / 主题变化后系统会重置非客户区，需要重新触发一次计算
                    User32.INSTANCE.SetWindowPos(h, null, 0, 0, 0, 0, SWP_FRAMECHANGED_FLAGS);
                    break;

                default:
                    break;
            }
            return User32Ex.INSTANCE.CallWindowProc(prev, h, msg, w, l);
        };

        User32Ex.INSTANCE.SetWindowLongPtr(hwnd, GWLP_WNDPROC,
                CallbackReference.getFunctionPointer(proc));

        // 立即触发一次 NC 重算，避免首帧残留原生标题栏。
        // SWP_FRAMECHANGED(0x0020) 是必需的：不带它系统不会重新计算非客户区，
        // 客户区尺寸保持原样，看起来像"没生效"。
        User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 0, 0, SWP_FRAMECHANGED_FLAGS);

        LIVE.add(proc);

        // 关键：把子窗口也接管。
        // Compose 的 SkiaLayer 会创建覆盖整个客户区的 SunAwtCanvas 子 HWND，
        // 真实鼠标事件落在子窗口上，系统只问子窗口的 WM_NCHITTEST。
        // 不接管子窗口，父窗口算得再对也永远收不到问询 ——
        // 这正是"命中测试单独问是 HTTOP、真实拖动却完全没反应"的原因。
        ChildHitTest children = new ChildHitTest(hwnd, params);
        children.install();
        // SkiaLayer 可能晚于窗口创建，装完再补扫几次
        children.scheduleRescan();

        return () -> {
            if (alive.compareAndSet(true, false)) {
                children.uninstall();
                User32Ex.INSTANCE.SetWindowLongPtr(hwnd, GWLP_WNDPROC, prev);
                LIVE.remove(proc);
                // 恢复原 WndProc 后必须再触发一次 NC 重算，
                // 否则客户区尺寸仍停留在被压成 0 的状态，标题栏不会回来。
                // （这不是可选项：漏掉它，uninstall 就只是"看起来执行了"）
                User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 0, 0, SWP_FRAMECHANGED_FLAGS);
            }
        };
    }

    /**
     * 给顶层窗口的所有子 HWND 挂上 WM_NCHITTEST 转发。
     *
     * 为什么必须这么做：AWT/Swing 的 heavyweight 组件（这里是 SkiaLayer 的
     * SunAwtCanvas）是真正的子窗口，鼠标事件由它接收，
     * 系统向**子窗口**发 WM_NCHITTEST，父窗口的 WndProc 不会被调用。
     */
    private static final class ChildHitTest {

        private final WinDef.HWND top;
        private final ChromeParams params;
        /** 子 HWND -> 原 WndProc，卸载时逐个还原。 */
        private final Map<Long, Pointer> originals = new ConcurrentHashMap<>();
        /** 强引用，防止回调被 GC（否则进程会崩）。 */
        private final List<WndProcCallback> procs = new CopyOnWriteArrayList<>();
        private volatile boolean alive = true;

        ChildHitTest(WinDef.HWND top, ChromeParams params) {
            this.top = top;
            this.params = params;
        }

        void install() {
            rescan();
        }

        /** 少数情况下子窗口是异步创建的，多扫几轮兜底。 */
        void scheduleRescan() {
            for (long delay : new long[]{60, 200, 600, 1500}) {
                new Thread(() -> {
                    try {
                        Thread.sleep(delay);
                    } catch (InterruptedException ignored) {
                        return;
                    }
                    if (alive) {
                        rescan();
                    }
                }, "undecorated-window-childscan").start();
            }
        }

        private void rescan() {
            if (!alive) return;
            try {
                User32.INSTANCE.EnumChildWindows(top, new WinUser.WNDENUMPROC() {
                    @Override
                    public boolean callback(WinDef.HWND child, Pointer data) {
                        hook(child);
                        return true;
                    }
                }, null);
            } catch (Throwable t) {
                // 扫描失败不该影响主功能
                System.err.println("[undecorated-window] child scan failed: " + t);
            }
        }

        private void hook(WinDef.HWND child) {
            long key = Pointer.nativeValue(child.getPointer());
            if (originals.containsKey(key)) return;   // 已接管

            Pointer prev = User32Ex.INSTANCE.GetWindowLongPtr(child, GWLP_WNDPROC);
            if (prev == null) return;

            WndProcCallback proc = (h, msg, w, l) -> {
                if (msg == WM_NCHITTEST) {
                    long lp = l.longValue();
                    int sx = (short) (lp & 0xFFFF);
                    int sy = (short) ((lp >> 16) & 0xFFFF);
                    // 用顶层窗口的矩形做参考系，子窗口自身坐标不能用
                    int hit = hitTest(top, sx, sy, params);

                    // 关键：子窗口绝不能直接返回 HTTOP/HTCAPTION。
                    // 系统只对顶层窗口执行缩放循环与拖动，
                    // 子窗口返回这些值等于石沉大海 —— 实测确实毫无反应。
                    // 正确做法是返回 HTTRANSPARENT(-1)，让系统继续向下询问，
                    // 交给父窗口去返回真正的命中值。
                    if (hit == HTCLIENT) {
                        return new WinDef.LRESULT(HTCLIENT);   // 内容区正常收点击
                    }
                    return new WinDef.LRESULT(HTTRANSPARENT);
                }
                return User32Ex.INSTANCE.CallWindowProc(prev, h, msg, w, l);
            };

            User32Ex.INSTANCE.SetWindowLongPtr(child, GWLP_WNDPROC,
                    CallbackReference.getFunctionPointer(proc));
            originals.put(key, prev);
            procs.add(proc);
            LIVE.add(proc);
        }

        void uninstall() {
            alive = false;
            for (Map.Entry<Long, Pointer> e : originals.entrySet()) {
                try {
                    User32Ex.INSTANCE.SetWindowLongPtr(
                            new WinDef.HWND(Pointer.createConstant(e.getKey())),
                            GWLP_WNDPROC, e.getValue());
                } catch (Throwable ignored) {
                    // 子窗口可能已随窗口销毁，忽略
                }
            }
            LIVE.removeAll(procs);
            originals.clear();
            procs.clear();
        }
    }

    /**
     * 计算某个屏幕坐标应返回的命中值。
     *
     * 注意参考系是**顶层窗口**的矩形，与哪个 HWND 收到消息无关 ——
     * 子窗口（Compose 的 SkiaLayer）也要用父窗口的矩形来算，
     * 否则边缘热区会错位。
     *
     * @param topHwnd 顶层窗口句柄
     * @param sx sy 屏幕坐标
     */
    private static int hitTest(WinDef.HWND topHwnd, int sx, int sy, ChromeParams params) {
        WinDef.RECT wr = new WinDef.RECT();
        User32.INSTANCE.GetWindowRect(topHwnd, wr);
        int rx = sx - wr.left;
        int ry = sy - wr.top;
        int ww = wr.right - wr.left;
        int wh = wr.bottom - wr.top;

        int captionH = params.captionHeightPx;
        int[][] boxes = params.exclusionRects;
        boolean zoomed = User32Ex.INSTANCE.IsZoomed(topHwnd);

        // 自绘按钮必须先于"标题区"判断，否则 HTCAPTION 会吃掉点击。
        // 但排在"边框"判断之后：贴边 b 像素仍是缩放热区，与原生行为一致。
        // 注意这里不能因为 zoomed 就跳过按钮判断 —— 最大化时按钮仍在，
        // 早先的写法把 zoomed 分支提到最前面，导致最大化后三键全部点不动。
        int b = resizeBand(params);
        boolean inBorder = !zoomed
                && (rx < b || rx > ww - b || ry < b || ry > wh - b);
        if (!inBorder && hitAny(boxes, rx, ry)) {
            return HTCLIENT;
        }

        if (zoomed) {
            // 最大化时没有可缩放边框，但标题拖动区仍需保留，
            // 否则已最大化的窗口拖不动（Windows 允许拖下来还原）
            return ry < captionH ? HTCAPTION : HTCLIENT;
        }

        boolean left = rx < b, right = rx > ww - b;
        boolean top = ry < b, bottom = ry > wh - b;

        if (top && left) return HTTOPLEFT;
        if (top && right) return HTTOPRIGHT;
        if (bottom && left) return HTBOTTOMLEFT;
        if (bottom && right) return HTBOTTOMRIGHT;
        if (left) return HTLEFT;
        if (right) return HTRIGHT;
        if (top) return HTTOP;
        if (bottom) return HTBOTTOM;

        if (ry < captionH) return HTCAPTION;
        return HTCLIENT;
    }

    private static int borderPx() {
        return User32Ex.INSTANCE.GetSystemMetrics(SM_CXSIZEFRAME)
                + User32Ex.INSTANCE.GetSystemMetrics(SM_CXPADDEDBORDER);
    }

    /**
     * 实际的边缘缩放热区宽度。
     *
     * 不能直接用 {@link #borderPx()}：它反映的是"系统画了多宽的边框"，
     * 而窗口客户区已被 WM_NCCALCSIZE 压成 0，系统不再画边框。
     * 实测该值在 100% 缩放下只有 5px，导致上边缘只有 5px 可缩放，
     * 鼠标稍偏一点就被判成 HTCAPTION，窗口被拖动而不是缩放 ——
     * 这是"去掉标题栏后上边缘拖不动"的真正原因。
     *
     * 所以取系统值与调用方给定下限的较大者，手感才和原生窗口一致。
     */
    private static int resizeBand(ChromeParams params) {
        int system = borderPx();
        int min = params == null ? 0 : params.minResizeBandPx;
        return Math.max(system, min);
    }

    private static boolean hitAny(int[][] boxes, int x, int y) {
        for (int[] box : boxes) {
            if (x >= box[0] && x < box[0] + box[2]
                    && y >= box[1] && y < box[1] + box[3]) {
                return true;
            }
        }
        return false;
    }
}
