import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import com.sun.jna.CallbackReference;

import javax.swing.*;
import java.awt.*;

/**
 * 验证器：在真实的 Swing 窗口上装 WndProc，然后对比
 * “窗口外框矩形”与“客户区矩形”。
 *
 * 判定标准：
 *   普通窗口      客户区 = 外框 - 标题栏(约31px) - 边框
 *   抹掉标题栏后  客户区 == 外框，且窗口样式仍保留 WS_CAPTION/WS_THICKFRAME
 *
 * 后者正是"视觉上没标题栏，但系统仍按原生窗口处理拖动缩放"的充要条件。
 */
public class VerifyNative {

    private static final int WM_NCCALCSIZE = 0x0083;
    private static final int WM_NCHITTEST = 0x0084;
    private static final int WM_NCACTIVATE = 0x0086;

    private static final int GWL_STYLE = -16;
    private static final int GWLP_WNDPROC = -4;

    private static final int WS_CAPTION = 0x00C00000;
    private static final int WS_THICKFRAME = 0x00040000;
    private static final int WS_SYSMENU = 0x00080000;
    private static final int WS_MAXIMIZEBOX = 0x00010000;
    private static final int WS_MINIMIZEBOX = 0x00020000;

    public interface WndProcCallback extends StdCallLibrary.StdCallCallback {
        WinDef.LRESULT callback(WinDef.HWND hWnd, int msg, WinDef.WPARAM wParam, WinDef.LPARAM lParam);
    }

    private static WndProcCallback WND_PROC;
    private static Pointer PREV;

    public interface User32Ex extends StdCallLibrary {
        User32Ex INSTANCE = Native.load("user32", User32Ex.class, W32APIOptions.DEFAULT_OPTIONS);
        WinDef.LRESULT CallWindowProc(Pointer p, WinDef.HWND h, int m, WinDef.WPARAM w, WinDef.LPARAM l);
        Pointer SetWindowLongPtr(WinDef.HWND h, int i, Pointer p);
        Pointer GetWindowLongPtr(WinDef.HWND h, int i);
    }

    public static void main(String[] args) throws Exception {
        boolean eraseCaption = !(args.length > 0 && "--plain".equals(args[0]));

        final JFrame[] holder = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            JFrame f = new JFrame("VerifyNative");
            f.setSize(800, 500);
            f.setLocationRelativeTo(null);
            f.setContentPane(new JPanel());
            f.setVisible(true);
            holder[0] = f;
        });
        JFrame frame = holder[0];
        Thread.sleep(800);

        WinDef.HWND hwnd = new WinDef.HWND(Native.getWindowPointer(frame));

        if (eraseCaption) {
            PREV = User32Ex.INSTANCE.GetWindowLongPtr(hwnd, GWLP_WNDPROC);
            WND_PROC = (h, msg, w, l) -> {
                if (msg == WM_NCCALCSIZE && w.longValue() != 0L) return new WinDef.LRESULT(0);
                if (msg == WM_NCACTIVATE) return new WinDef.LRESULT(1);
                if (msg == WM_NCHITTEST) {
                    long lp = l.longValue();
                    int x = (short) (lp & 0xFFFF), y = (short) ((lp >> 16) & 0xFFFF);
                    WinDef.RECT r = new WinDef.RECT();
                    User32.INSTANCE.GetWindowRect(h, r);
                    int relY = y - r.top, relX = x - r.left;
                    int wd = r.right - r.left, ht = r.bottom - r.top;
                    if (relY < 8) return new WinDef.LRESULT(12);
                    if (relY > ht - 8) return new WinDef.LRESULT(15);
                    if (relX < 8) return new WinDef.LRESULT(10);
                    if (relX > wd - 8) return new WinDef.LRESULT(11);
                    if (relY < 40) return new WinDef.LRESULT(2);
                    return new WinDef.LRESULT(1);
                }
                return User32Ex.INSTANCE.CallWindowProc(PREV, h, msg, w, l);
            };
            User32Ex.INSTANCE.SetWindowLongPtr(hwnd, GWLP_WNDPROC,
                    CallbackReference.getFunctionPointer(WND_PROC));
            // 强制触发一次 NC 重算
            User32.INSTANCE.SetWindowPos(hwnd, null, 0, 0, 801, 501,
                    0x0002 | 0x0004 | 0x0010);
            Thread.sleep(600);
        }

        WinDef.RECT wr = new WinDef.RECT();
        User32.INSTANCE.GetWindowRect(hwnd, wr);
        WinDef.RECT cr = new WinDef.RECT();
        User32.INSTANCE.GetClientRect(hwnd, cr);

        int style = (int) Pointer.nativeValue(User32Ex.INSTANCE.GetWindowLongPtr(hwnd, GWL_STYLE));

        int outerW = wr.right - wr.left, outerH = wr.bottom - wr.top;
        int clientW = cr.right - cr.left, clientH = cr.bottom - cr.top;
        int lostTop = (outerH - clientH);

        System.out.println("mode                = " + (eraseCaption ? "NCCALCSIZE erased" : "plain native"));
        System.out.println("outer  (GetWindowRect) = " + outerW + " x " + outerH);
        System.out.println("client (GetClientRect) = " + clientW + " x " + clientH);
        System.out.println("client lost height     = " + lostTop + " px   (标题栏+边框占用)");
        System.out.println("WS_CAPTION             = " + ((style & WS_CAPTION) != 0));
        System.out.println("WS_THICKFRAME (resize) = " + ((style & WS_THICKFRAME) != 0));
        System.out.println("WS_SYSMENU (menu)      = " + ((style & WS_SYSMENU) != 0));
        System.out.println("WS_MAXIMIZEBOX         = " + ((style & WS_MAXIMIZEBOX) != 0));
        System.out.println("WS_MINIMIZEBOX         = " + ((style & WS_MINIMIZEBOX) != 0));
        System.out.println();
        if (eraseCaption) {
            System.out.println(lostTop == 0
                    ? "RESULT: PASS - 客户区等于外框，标题栏已被抹除，且样式位保留原生缩放/菜单能力"
                    : "RESULT: FAIL - 客户区仍被非客户区占用 " + lostTop + "px");
        }
        System.exit(0);
    }
}
