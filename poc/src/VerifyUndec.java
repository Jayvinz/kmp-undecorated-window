import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import javax.swing.*;

/** 对照：setUndecorated(true) 到底丢掉了什么样式位。 */
public class VerifyUndec {
    public interface U32 extends StdCallLibrary {
        U32 I = Native.load("user32", U32.class, W32APIOptions.DEFAULT_OPTIONS);
        Pointer GetWindowLongPtr(WinDef.HWND h, int i);
    }
    public static void main(String[] a) throws Exception {
        final JFrame[] h = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            JFrame f = new JFrame("Undec");
            f.setUndecorated(true);
            f.setSize(800, 500);
            f.setLocationRelativeTo(null);
            f.setContentPane(new JPanel());
            f.setVisible(true);
            h[0] = f;
        });
        JFrame f = h[0];
        Thread.sleep(800);
        WinDef.HWND hwnd = new WinDef.HWND(Native.getWindowPointer(f));
        WinDef.RECT wr = new WinDef.RECT(), cr = new WinDef.RECT();
        User32.INSTANCE.GetWindowRect(hwnd, wr);
        User32.INSTANCE.GetClientRect(hwnd, cr);
        int st = (int) Pointer.nativeValue(U32.I.GetWindowLongPtr(hwnd, -16));
        System.out.println("mode                = setUndecorated(true)");
        System.out.println("isResizable()       = " + f.isResizable());
        System.out.println("client lost height  = " + ((wr.bottom-wr.top)-(cr.bottom-cr.top)) + " px");
        System.out.println("WS_CAPTION          = " + ((st & 0x00C00000) != 0));
        System.out.println("WS_THICKFRAME       = " + ((st & 0x00040000) != 0) + "   <-- 缩放能力来源");
        System.out.println("WS_SYSMENU          = " + ((st & 0x00080000) != 0) + "   <-- Aero Snap / 系统菜单来源");
        System.out.println("WS_MAXIMIZEBOX      = " + ((st & 0x00010000) != 0));
        System.exit(0);
    }
}
