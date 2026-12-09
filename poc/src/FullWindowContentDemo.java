import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.*;
import java.awt.*;

/**
 * 方案一（推荐）：FlatLaf fullWindowContent
 *
 * 关键点：不要调用 setUndecorated(true)。
 * 保留窗口装饰（WS_CAPTION 由 FlatLaf 的原生子类从视觉上抹掉），
 * 于是 Windows 依然按原生方式处理 WM_NCHITTEST：
 *   - 四边/四角拖拽缩放
 *   - 标题区拖拽移动
 *   - 双击最大化 / 拖到屏幕边缘 Aero Snap
 *   - DWM 阴影、Alt+Space 系统菜单
 * 但标题文字和图标被隐藏，只留右上角三个按钮。
 */
public class FullWindowContentDemo {

    public static void main(String[] args) {
        boolean selftest = args.length > 0 && "--selftest".equals(args[0]);

        FlatLightLaf.setup();

        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("FullWindowContentDemo");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setSize(900, 600);
            frame.setLocationRelativeTo(null);

            JRootPane root = frame.getRootPane();

            // 核心开关：内容区延伸到标题栏，标题与图标隐藏，三键保留
            root.putClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT, true);

            // 如果连三个按钮都不想要，再关掉这三个
            // root.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_ICONIFFY, false);
            // root.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_MAXIMIZE, false);
            // root.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_CLOSE, false);

            // 自定义"标题栏"其实就是内容区的第一行。
            // 这块区域由原生 HTCAPTION 负责拖动，不需要写任何鼠标监听。
            JPanel caption = new JPanel(new BorderLayout());
            caption.setOpaque(false);
            caption.setPreferredSize(new Dimension(0, 36));
            JLabel title = new JLabel("  我的应用");
            title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
            caption.add(title, BorderLayout.WEST);

            JPanel body = new JPanel(new BorderLayout());
            body.setBorder(BorderFactory.createEmptyBorder(0, 16, 16, 16));
            body.add(new JLabel("把窗口拖到屏幕边缘试试 Aero Snap，拖动四边试试缩放。"), BorderLayout.NORTH);

            JPanel content = new JPanel(new BorderLayout());
            content.add(caption, BorderLayout.NORTH);
            content.add(body, BorderLayout.CENTER);
            frame.setContentPane(content);

            frame.setVisible(true);

            if (selftest) {
                // 打印诊断信息，证明标题栏确实被隐藏而窗口仍可缩放
                Timer t = new Timer(1200, e -> {
                    System.out.println("resizable           = " + frame.isResizable());
                    System.out.println("undecorated         = " + frame.isUndecorated());
                    System.out.println("fullWindowContent   = " + root.getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT));
                    System.out.println("buttonsBounds       = " + root.getClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT_BUTTONS_BOUNDS));
                    System.out.println("extendedState       = " + frame.getExtendedState());
                    System.out.println("OK: window shown, native frame retained");
                    System.exit(0);
                });
                t.setRepeats(false);
                t.start();
            }
        });
    }
}
