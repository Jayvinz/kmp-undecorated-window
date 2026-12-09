package top.jayvin.undecoratedwindow.internal;

/**
 * Java 侧可见的矩形值类型。
 * 与 Kotlin 的 RectPx 分工：Kotlin 数据类不能直接给 Java 构造用，
 * 这里用最朴素的字段类，避免跨语言互相构造。
 */
public final class RectPxProxy {
    public final int x;
    public final int y;
    public final int width;
    public final int height;

    public RectPxProxy(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }
}
