import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;

import javax.swing.*;
import java.awt.*;

/**
 * 验证最大化时客户区不会溢出屏幕、不会盖住任务栏。
 * 判据：最大化后 GetWindowRect 与所在显示器工作区高度一致（容差 8px 边框）。
 */
public class VerifyMaximize {

    public static void main(String[] args) throws Exception {
        final JFrame[] h = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            JFrame f = new JFrame("VerifyMaximize");
            f.setSize(900, 600);
            f.setLocationRelativeTo(null);
            f.setContentPane(new JPanel());
            f.setVisible(true);
            h[0] = f;
        });
        JFrame f = h[0];
        Thread.sleep(700);

        // 装原生支持
        NativeCaptionSupport support = new NativeCaptionSupport(f, 38);
        Thread.sleep(500);

        final int[] before = new int[4];
        SwingUtilities.invokeAndWait(() -> {
            WinDef.HWND hwnd = new WinDef.HWND(Native.getWindowPointer(f));
            WinDef.RECT r = new WinDef.RECT();
            User32.INSTANCE.GetWindowRect(hwnd, r);
            before[0] = r.left; before[1] = r.top;
            before[2] = r.right - r.left; before[3] = r.bottom - r.top;
        });

        // 最大化
        SwingUtilities.invokeAndWait(() -> f.setExtendedState(JFrame.MAXIMIZED_BOTH));
        Thread.sleep(900);

        WinDef.HWND hwnd = new WinDef.HWND(Native.getWindowPointer(f));
        WinDef.RECT wr = new WinDef.RECT(), cr = new WinDef.RECT();
        User32.INSTANCE.GetWindowRect(hwnd, wr);
        User32.INSTANCE.GetClientRect(hwnd, cr);

        // 工作区（去掉任务栏）
        WinDef.RECT work = new WinDef.RECT();
        System.getProperty("os.name");
        com.sun.jna.platform.win32.WinUser.MONITORINFO mi =
                new com.sun.jna.platform.win32.WinUser.MONITORINFO();
        mi.cbSize = mi.size();
        User32.INSTANCE.GetMonitorInfo(
                User32.INSTANCE.MonitorFromWindow(hwnd, 2), mi);
        work = mi.rcWork;

        int workW = work.right - work.left;
        int workH = work.bottom - work.top;
        int winW = wr.right - wr.left;
        int winH = wr.bottom - wr.top;
        int cliH = cr.bottom - cr.top;

        System.out.println("normal size         = " + before[2] + " x " + before[3]);
        System.out.println("maximized window    = " + winW + " x " + winH
                + "  at (" + wr.left + "," + wr.top + ")");
        System.out.println("monitor work area   = " + workW + " x " + workH
                + "  at (" + work.left + "," + work.top + ")");
        System.out.println("client height       = " + cliH);
        System.out.println("zoom                = " + NativeCaptionSupport.User32Ex.INSTANCE
                .IsZoomed(hwnd));
        System.out.println();
        boolean fitsW = Math.abs(winW - workW) <= 16;
        boolean fitsH = Math.abs(winH - workH) <= 16;
        boolean notOverTaskbar = wr.bottom <= work.bottom + 8;
        System.out.println((fitsW && fitsH && notOverTaskbar)
                ? "RESULT: PASS - 最大化后与工作区对齐，未遮挡任务栏"
                : "RESULT: CHECK - 尺寸偏差，可能溢出（win=" + winW + "x" + winH
                  + " work=" + workW + "x" + workH + "）");
        System.exit(0);
    }
}
