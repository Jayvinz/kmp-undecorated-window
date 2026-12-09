import com.sun.jna.CallbackReference;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

import javax.swing.*;
import java.awt.*;

/**
 * 方案二：纯 JNA 接管 WndProc（不依赖任何 LookAndFeel）
 *
 * 核心思路（与 FlatLaf 同源，但自己实现）：
 *  1. 保留窗口装饰，绝不调用 setUndecorated(true)
 *  2. WM_NCCALCSIZE 把非客户区压成 0 —— 标题栏在视觉上被"吃掉"
 *  3. WM_NCHITTEST 亲手把鼠标命中翻译成系统语义：
 *       边缘 -> HTLEFT/HTRIGHT/... 由 Windows 执行缩放
 *       标题区 -> HTCAPTION 由 Windows 执行拖动（含 Aero Snap、双击最大化、右键系统菜单）
 *       其余 -> HTCLIENT 交回 Swing
 *
 * 于是全程没有一条手写 mouseDragged 的轨迹计算。
 */
public class JnaUndecoratedDemo {

    private static final int WM_NCCALCSIZE = 0x0083;
    private static final int WM_NCHITTEST = 0x0084;
    private static final int WM_NCACTIVATE = 0x0086;

    private static final int HTCLIENT = 1;
    private static final int HTCAPTION = 2;
    private static final int HTLEFT = 10;
    private static final int HTRIGHT = 11;
    private static final int HTTOP = 12;
    private static final int HTTOPLEFT = 13;
    private static final int HTTOPRIGHT = 14;
    private static final int HTBOTTOM = 15;
    private static final int HTBOTTOMLEFT = 16;
    private static final int HTBOTTOMRIGHT = 17;

    private static final int BORDER = 8;
    private static final int CAPTION_HEIGHT = 40;

    public interface WndProcCallback extends StdCallLibrary.StdCallCallback {
        WinDef.LRESULT callback(WinDef.HWND hWnd, int msg, WinDef.WPARAM wParam, WinDef.LPARAM lParam);
    }

    /** 必须强引用，否则回调被 GC 掉会直接崩进程。 */
    private static WndProcCallback WND_PROC;
    private static Pointer PREV_WND_PROC;

    public interface User32Ex extends StdCallLibrary {
        User32Ex INSTANCE = Native.load("user32", User32Ex.class, W32APIOptions.DEFAULT_OPTIONS);

        WinDef.LRESULT CallWindowProc(Pointer lpPrevWndFunc, WinDef.HWND hWnd,
                                      int msg, WinDef.WPARAM wParam, WinDef.LPARAM lParam);

        /** JNA 会自动把 Callback 形参转成函数指针。 */
        Pointer SetWindowLongPtr(WinDef.HWND hWnd, int nIndex, Pointer lpNewLong);

        Pointer GetWindowLongPtr(WinDef.HWND hWnd, int nIndex);
    }

    private static final int GWLP_WNDPROC = -4;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("JnaUndecoratedDemo");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setSize(900, 600);
            frame.setLocationRelativeTo(null);
            frame.setMinimumSize(new Dimension(480, 320));

            JPanel content = new JPanel(new BorderLayout());
            JLabel header = new JLabel("  拖动这里移动 · 拖四边缩放 · 双击最大化 · 拖到屏幕边缘试试 Snap");
            header.setOpaque(true);
            header.setBackground(new Color(0xF2F3F5));
            header.setPreferredSize(new Dimension(0, CAPTION_HEIGHT));
            header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0xDCDEE2)));
            content.add(header, BorderLayout.NORTH);
            content.add(new JLabel("  内容区：注意这里没有任何手写的拖动逻辑"), BorderLayout.CENTER);
            frame.setContentPane(content);

            frame.setVisible(true);

            WinDef.HWND hwnd = new WinDef.HWND(Native.getWindowPointer(frame));
            install(hwnd);
            System.out.println("hwnd=" + hwnd);
            System.out.println("OK: caption erased by WM_NCCALCSIZE, resize/drag delegated to Windows");
        });
    }

    private static void install(WinDef.HWND hwnd) {
        User32Ex u = User32Ex.INSTANCE;
        PREV_WND_PROC = u.GetWindowLongPtr(hwnd, GWLP_WNDPROC);

        WND_PROC = (hWnd, msg, wParam, lParam) -> {
            switch (msg) {
                case WM_NCCALCSIZE:
                    if (wParam.longValue() != 0L) {
                        // 返回 0 且不修改 rect：客户区覆盖整个窗口，标题栏消失
                        return new WinDef.LRESULT(0);
                    }
                    break;

                case WM_NCACTIVATE:
                    // 阻止系统重绘非客户区，否则标题栏会闪现
                    return new WinDef.LRESULT(1);

                case WM_NCHITTEST: {
                    long lp = lParam.longValue();
                    int x = (short) (lp & 0xFFFF);
                    int y = (short) ((lp >> 16) & 0xFFFF);

                    WinDef.RECT wr = new WinDef.RECT();
                    User32.INSTANCE.GetWindowRect(hWnd, wr);

                    int relX = x - wr.left;
                    int relY = y - wr.top;
                    int w = wr.right - wr.left;
                    int h = wr.bottom - wr.top;

                    boolean left = relX < BORDER;
                    boolean right = relX > w - BORDER;
                    boolean top = relY < BORDER;
                    boolean bottom = relY > h - BORDER;

                    if (top && left) return new WinDef.LRESULT(HTTOPLEFT);
                    if (top && right) return new WinDef.LRESULT(HTTOPRIGHT);
                    if (bottom && left) return new WinDef.LRESULT(HTBOTTOMLEFT);
                    if (bottom && right) return new WinDef.LRESULT(HTBOTTOMRIGHT);
                    if (left) return new WinDef.LRESULT(HTLEFT);
                    if (right) return new WinDef.LRESULT(HTRIGHT);
                    if (top) return new WinDef.LRESULT(HTTOP);
                    if (bottom) return new WinDef.LRESULT(HTBOTTOM);

                    // 标题区：交给系统拖动，附带 Snap / 双击最大化 / 右键系统菜单
                    if (relY < CAPTION_HEIGHT) return new WinDef.LRESULT(HTCAPTION);

                    return new WinDef.LRESULT(HTCLIENT);
                }

                default:
                    break;
            }
            return User32Ex.INSTANCE.CallWindowProc(PREV_WND_PROC, hWnd, msg, wParam, lParam);
        };

        Pointer fp = CallbackReference.getFunctionPointer(WND_PROC);
        u.SetWindowLongPtr(hwnd, GWLP_WNDPROC, fp);
    }
}
