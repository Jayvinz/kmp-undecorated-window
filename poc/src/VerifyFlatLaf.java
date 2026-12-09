import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatLightLaf;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;

import javax.swing.*;

/** 验证 FlatLaf fullWindowContent 是否等价于"抹掉标题栏但保留原生样式"。 */
public class VerifyFlatLaf {

    public interface U32 extends StdCallLibrary {
        U32 I = Native.load("user32", U32.class, W32APIOptions.DEFAULT_OPTIONS);
        Pointer GetWindowLongPtr(WinDef.HWND h, int i);
    }

    public static void main(String[] a) throws Exception {
        boolean fwc = !(a.length > 0 && "--plain".equals(a[0]));
        FlatLightLaf.setup();

        final JFrame[] h = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            JFrame f = new JFrame("VerifyFlatLaf");
            f.setSize(800, 500);
            f.setLocationRelativeTo(null);
            if (fwc) f.getRootPane().putClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT, true);
            f.setContentPane(new JPanel());
            f.setVisible(true);
            h[0] = f;
        });
        JFrame f = h[0];
        Thread.sleep(900);

        WinDef.HWND hwnd = new WinDef.HWND(Native.getWindowPointer(f));
        WinDef.RECT wr = new WinDef.RECT(), cr = new WinDef.RECT();
        User32.INSTANCE.GetWindowRect(hwnd, wr);
        User32.INSTANCE.GetClientRect(hwnd, cr);
        int st = (int) Pointer.nativeValue(U32.I.GetWindowLongPtr(hwnd, -16));

        int oW = wr.right - wr.left, oH = wr.bottom - wr.top;
        int cW = cr.right - cr.left, cH = cr.bottom - cr.top;

        System.out.println("mode                = " + (fwc ? "FlatLaf fullWindowContent" : "FlatLaf plain"));
        System.out.println("undecorated         = " + f.isUndecorated());
        System.out.println("outer               = " + oW + " x " + oH);
        System.out.println("client              = " + cW + " x " + cH);
        System.out.println("client lost height  = " + (oH - cH) + " px");
        System.out.println("WS_CAPTION          = " + ((st & 0x00C00000) != 0));
        System.out.println("WS_THICKFRAME       = " + ((st & 0x00040000) != 0));
        System.out.println("buttonsBounds       = " + f.getRootPane()
                .getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT_BUTTONS_BOUNDS));
        System.out.println();
        System.out.println((fwc && (oH - cH) == 0 && !f.isUndecorated())
                ? "RESULT: PASS - 无标题栏视觉，窗口未 undecorate，原生缩放样式仍在"
                : "(baseline)");
        System.exit(0);
    }
}
