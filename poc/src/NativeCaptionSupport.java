import com.sun.jna.CallbackReference;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

import javax.swing.*;
import java.awt.*;

/**
 * 生产可用的"无标题栏 + 保住原生拖动缩放"工具类。
 *
 * 不调用 setUndecorated(true)。窗口样式位完整保留（WS_THICKFRAME / WS_SYSMENU /
 * WS_MAXIMIZEBOX / WS_MINIMIZEBOX），只是用 WM_NCCALCSIZE 把非客户区高度归零，
 * 让标题栏在视觉上消失。所有拖动、缩放、Aero Snap、双击最大化、Alt+Space 系统菜单
 * 仍然由 Windows 的 DefWindowProc 处理。
 *
 * 相比"自己监听鼠标算坐标"的土办法，收益：
 *   - 缩放跟手，不抖、不飘、不掉帧
 *   - 支持 Aero Snap（拖到屏幕边缘分屏）、Win+方向键
 *   - 支持双击最大化 / 从最大化状态拖下来还原
 *   - 支持高 DPI 缩放
 *   - 窗口阴影、圆角、贴边吸附全部保留
 */
public final class NativeCaptionSupport {

    private static final int WM_NCCALCSIZE = 0x0083;
    private static final int WM_NCHITTEST = 0x0084;
    private static final int WM_NCACTIVATE = 0x0086;
    private static final int WM_GETMINMAXINFO = 0x0024;
    private static final int WM_SETTINGCHANGE = 0x001A;

    private static final int HTCLIENT = 1;
    private static final int HTCAPTION = 2;
    private static final int HTMINBUTTON = 8;
    private static final int HTMAXBUTTON = 9;
    private static final int HTLEFT = 10;
    private static final int HTRIGHT = 11;
    private static final int HTTOP = 12;
    private static final int HTTOPLEFT = 13;
    private static final int HTTOPRIGHT = 14;
    private static final int HTBOTTOM = 15;
    private static final int HTBOTTOMLEFT = 16;
    private static final int HTBOTTOMRIGHT = 17;

    private static final int GWLP_WNDPROC = -4;
    private static final int SM_CXSIZEFRAME = 32;
    private static final int SM_CYSIZEFRAME = 33;
    private static final int SM_CXPADDEDBORDER = 92;

    public interface WndProcCallback extends StdCallLibrary.StdCallCallback {
        WinDef.LRESULT callback(WinDef.HWND hWnd, int msg, WinDef.WPARAM wParam, WinDef.LPARAM lParam);
    }

    public interface User32Ex extends StdCallLibrary {
        User32Ex INSTANCE = Native.load("user32", User32Ex.class, W32APIOptions.DEFAULT_OPTIONS);

        WinDef.LRESULT CallWindowProc(Pointer prev, WinDef.HWND h, int m, WinDef.WPARAM w, WinDef.LPARAM l);
        Pointer SetWindowLongPtr(WinDef.HWND h, int i, Pointer p);
        Pointer GetWindowLongPtr(WinDef.HWND h, int i);
        int GetSystemMetrics(int index);
        boolean IsZoomed(WinDef.HWND h);
    }

    /** WM_NCCALCSIZE 的 lParam 结构。JNA 未内置，需自己声明。 */
    public static class NCCALCSIZE_PARAMS extends Structure {
        public WinDef.RECT rgrc0 = new WinDef.RECT();
        public WinDef.RECT rgrc1 = new WinDef.RECT();
        public WinDef.RECT rgrc2 = new WinDef.RECT();
        public Pointer lppos;

        @Override
        protected java.util.List<String> getFieldOrder() {
            return java.util.Arrays.asList("rgrc0", "rgrc1", "rgrc2", "lppos");
        }
    }

    private final JFrame frame;
    private final WinDef.HWND hwnd;
    private final int captionHeight;
    private WndProcCallback wndProc;   // 必须强引用，否则被 GC 掉会崩进程
    private Pointer prevWndProc;

    /**
     * @param captionHeight 顶部可拖动区域的高度（像素），通常等于你的自定义标题栏高度
     */
    public NativeCaptionSupport(JFrame frame, int captionHeight) {
        this.frame = frame;
        this.captionHeight = captionHeight;
        this.hwnd = new WinDef.HWND(Native.getWindowPointer(frame));
        install();
    }

    private void install() {
        prevWndProc = User32Ex.INSTANCE.GetWindowLongPtr(hwnd, GWLP_WNDPROC);

        wndProc = (h, msg, w, l) -> {
            switch (msg) {
                case WM_NCCALCSIZE:
                    return handleNcCalcSize(h, w, l);

                case WM_NCACTIVATE:
                    // 阻止系统重绘非客户区，否则标题栏激活时会闪一下
                    return new WinDef.LRESULT(1);

                case WM_NCHITTEST:
                    return handleNcHitTest(h, l);

                case WM_SETTINGCHANGE:
                    // 主题/DPI 变化时让系统重算一次，避免残留旧边框
                    User32.INSTANCE.SetWindowPos(h, null, 0, 0, 0, 0,
                            0x0001 | 0x0002 | 0x0004 | 0x0010);
                    break;

                default:
                    break;
            }
            return User32Ex.INSTANCE.CallWindowProc(prevWndProc, h, msg, w, l);
        };

        User32Ex.INSTANCE.SetWindowLongPtr(hwnd, GWLP_WNDPROC,
                CallbackReference.getFunctionPointer(wndProc));

        // 应用一次尺寸，让 NCCALCSIZE 立即生效
        User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 0, 0,
                0x0001 | 0x0002 | 0x0004 | 0x0010);
    }

    private WinDef.LRESULT handleNcCalcSize(WinDef.HWND h, WinDef.WPARAM w, WinDef.LPARAM l) {
        if (w.longValue() == 0L) {
            // wParam == FALSE：没有建议矩形，交给系统默认处理
            return User32Ex.INSTANCE.CallWindowProc(prevWndProc, h, WM_NCCALCSIZE, w, l);
        }

        NCCALCSIZE_PARAMS p = new NCCALCSIZE_PARAMS();
        p.lppos = l.toPointer();
        p.read();

        if (User32Ex.INSTANCE.IsZoomed(h)) {
            // 最大化时必须把客户区向内缩，否则会溢出到屏幕外、盖住任务栏
            int border = getResizeBorderThickness();
            p.rgrc0.left += border;
            p.rgrc0.top += border;
            p.rgrc0.right -= border;
            p.rgrc0.bottom -= border;
            p.write();
        }
        // 非最大化：不动 rgrc0，客户区覆盖整个窗口，标题栏消失

        return new WinDef.LRESULT(0);
    }

    private WinDef.LRESULT handleNcHitTest(WinDef.HWND h, WinDef.LPARAM l) {
        long lp = l.longValue();
        int screenX = (short) (lp & 0xFFFF);
        int screenY = (short) ((lp >> 16) & 0xFFFF);

        WinDef.RECT wr = new WinDef.RECT();
        User32.INSTANCE.GetWindowRect(h, wr);

        int relX = screenX - wr.left;
        int relY = screenY - wr.top;
        int w = wr.right - wr.left;
        int hgt = wr.bottom - wr.top;

        // 最大化时不允许拖拽缩放，否则会破坏还原逻辑
        if (User32Ex.INSTANCE.IsZoomed(h)) {
            return relY < captionHeight
                    ? new WinDef.LRESULT(HTCAPTION) : new WinDef.LRESULT(HTCLIENT);
        }

        int b = getResizeBorderThickness();
        boolean left = relX < b;
        boolean right = relX > w - b;
        boolean top = relY < b;
        boolean bottom = relY > hgt - b;

        if (top && left) return new WinDef.LRESULT(HTTOPLEFT);
        if (top && right) return new WinDef.LRESULT(HTTOPRIGHT);
        if (bottom && left) return new WinDef.LRESULT(HTBOTTOMLEFT);
        if (bottom && right) return new WinDef.LRESULT(HTBOTTOMRIGHT);
        if (left) return new WinDef.LRESULT(HTLEFT);
        if (right) return new WinDef.LRESULT(HTRIGHT);
        if (top) return new WinDef.LRESULT(HTTOP);
        if (bottom) return new WinDef.LRESULT(HTBOTTOM);

        // 顶部标题区交给系统：拖动 / 双击最大化 / 右键系统菜单全部原生
        if (relY < captionHeight) return new WinDef.LRESULT(HTCAPTION);

        return new WinDef.LRESULT(HTCLIENT);
    }

    private static int getResizeBorderThickness() {
        return User32Ex.INSTANCE.GetSystemMetrics(SM_CXSIZEFRAME)
                + User32Ex.INSTANCE.GetSystemMetrics(SM_CXPADDEDBORDER);
    }

    /** 卸载时恢复原始窗口过程。 */
    public void uninstall() {
        if (prevWndProc != null) {
            User32Ex.INSTANCE.SetWindowLongPtr(hwnd, GWLP_WNDPROC, prevWndProc);
            prevWndProc = null;
            wndProc = null;
        }
    }
}
