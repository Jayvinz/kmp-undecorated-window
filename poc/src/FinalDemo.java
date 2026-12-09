import javax.swing.*;
import java.awt.*;

/**
 * 最终演示：无标题栏 + 原生拖动缩放，且带最大化边界处理。
 *
 * 运行：java -cp "out;lib/*" FinalDemo
 */
public class FinalDemo {

    private static final int CAPTION_H = 38;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("FinalDemo");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setSize(960, 620);
            frame.setMinimumSize(new Dimension(520, 360));
            frame.setLocationRelativeTo(null);

            // ---- 自定义标题栏（内容区第一行，不需要任何拖动监听）----
            JPanel caption = new JPanel(new BorderLayout());
            caption.setOpaque(true);
            caption.setBackground(new Color(0xF7F8FA));
            caption.setPreferredSize(new Dimension(0, CAPTION_H));
            caption.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(0xE3E5E9)));

            JLabel title = new JLabel("  我的应用");
            title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
            caption.add(title, BorderLayout.WEST);

            // 右侧留出 138px 给系统的三个按钮（由 NativeCaptionSupport 之外的
            // 绘制层负责，这里只做视觉避让）
            caption.add(Box.createHorizontalStrut(140), BorderLayout.EAST);

            JPanel body = new JPanel(new GridBagLayout());
            body.setBackground(Color.WHITE);
            JLabel tip = new JLabel("<html><div style='text-align:center;line-height:1.9'>"
                    + "标题栏没了，但拖动和缩放还活着<br><br>"
                    + "· 拖顶部 38px 移动窗口<br>"
                    + "· 拖四边 / 四角缩放<br>"
                    + "· 双击顶部最大化<br>"
                    + "· 拖到屏幕左/右边缘试试 Snap<br>"
                    + "· 最大化后拖下来可还原"
                    + "</div></html>");
            tip.setFont(tip.getFont().deriveFont(13f));
            body.add(tip);

            JPanel root = new JPanel(new BorderLayout());
            root.add(caption, BorderLayout.NORTH);
            root.add(body, BorderLayout.CENTER);
            frame.setContentPane(root);

            // 隐藏原生标题栏文字/图标（FlatLaf 的 TITLE_BAR_SHOW_TITLE 只对
            // FlatLaf 装饰生效；用原生方案时标题本来就被 NCCALCSIZE 裁掉了）
            frame.setVisible(true);

            // 关键：装原生窗口过程
            new NativeCaptionSupport(frame, CAPTION_H);

            System.out.println("FinalDemo started. caption=" + CAPTION_H + "px");
        });
    }
}
