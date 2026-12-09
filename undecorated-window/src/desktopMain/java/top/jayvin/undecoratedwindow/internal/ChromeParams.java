package top.jayvin.undecoratedwindow.internal;

/**
 * 命中测试所需的可变参数，多线程共享（AWT 事件线程写、WndProc 线程读）。
 *
 * 为什么不把这些值当 install 的普通参数传下去：
 * 标题栏高度和自绘按钮位置都会随布局变化（窗口缩放、改字体、内容切换），
 * 而 WndProc 是在系统线程上被回调的，必须能看到"最新的"值。
 * 所以传一个长期存活的容器，装好之后只改字段，不必重装 WndProc。
 */
public final class ChromeParams {

    /** 顶部可拖动区高度，物理像素。0 表示整窗不可拖。 */
    public volatile int captionHeightPx;

    /**
     * 需从拖动区排除的矩形，窗口坐标（左上角为原点），物理像素。
     * 每项格式 {@code {x, y, width, height}}，通常是自绘的最小化/最大化/关闭按钮。
     */
    public volatile int[][] exclusionRects;

    public ChromeParams(int captionHeightPx, int[][] exclusionRects) {
        this.captionHeightPx = captionHeightPx;
        this.exclusionRects = exclusionRects == null ? new int[0][] : exclusionRects;
    }

    /** 由 {@code List<RectPxProxy>} 转成裸数组，省掉回调里的一次装箱遍历。 */
    public static ChromeParams of(int captionHeightPx, java.util.List<RectPxProxy> rects) {
        int[][] out = new int[rects.size()][];
        for (int i = 0; i < rects.size(); i++) {
            RectPxProxy r = rects.get(i);
            out[i] = new int[]{r.x, r.y, r.width, r.height};
        }
        return new ChromeParams(captionHeightPx, out);
    }
}
