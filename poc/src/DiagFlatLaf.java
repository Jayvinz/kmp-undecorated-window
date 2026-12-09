import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.util.SystemInfo;
import javax.swing.*;

public class DiagFlatLaf {
    public static void main(String[] a) throws Exception {
        System.out.println("isWindows10OrLater = " + SystemInfo.isWindows_10_orLater);
        FlatLightLaf.setup();
        System.out.println("TitlePane.useWindowDecorations = " + UIManager.get("TitlePane.useWindowDecorations"));

        final JFrame[] h = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            JFrame f = new JFrame("D");
            f.setSize(900, 600);
            f.getRootPane().putClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT, true);
            f.setContentPane(new JPanel());
            f.setVisible(true);
            h[0] = f;
        });
        Thread.sleep(1500);
        System.out.println("rootPaneUI     = " + h[0].getRootPane().getUI().getClass().getName());
        System.out.println("has TitlePane  = " + findTitlePane(h[0]));
        System.out.println("buttonsBounds  = " + h[0].getRootPane()
            .getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT_BUTTONS_BOUNDS));
        System.exit(0);
    }
    static boolean findTitlePane(JFrame f) {
        for (java.awt.Component c : f.getRootPane().getLayeredPane().getComponents())
            if (c.getClass().getName().contains("TitlePane")) return true;
        return false;
    }
}
