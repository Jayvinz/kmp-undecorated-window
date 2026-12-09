package top.jayvin.undecoratedwindow.internal;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.NativeLongByReference;

import java.awt.Frame;
import java.awt.Window;

/**
 * X11 的最小封装。只做两件事：探测 WM 是否支持 _NET_WM_MOVERESIZE，以及发送它。
 *
 * 用 libX11 而不是 xcb：JDK 的 AWT 在 Linux 上就是基于 Xlib，
 * 直接拿同一个 Display 连接最省事，也不用管线程安全。
 *
 * 注意：这里刻意不缓存 Display 指针（由 JDK 持有），
 * 通过 XOpenDisplay(null) 拿独立连接，用完关闭，避免和 AWT 抢事件队列。
 */
final class X11Native {

    private static final int ClientMessage = 33;
    private static final int ZPixmap = 2;
    private static final NativeLong AnyPropertyType = new NativeLong(0L);

    interface Xlib extends Library {
        Xlib INSTANCE = Native.load("X11", Xlib.class);

        Pointer XOpenDisplay(String name);
        int XCloseDisplay(Pointer display);
        NativeLong XDefaultRootWindow(Pointer display);
        NativeLong XInternAtom(Pointer display, String name, boolean onlyIfExists);

        int XGetWindowProperty(Pointer display, NativeLong w, NativeLong property,
                               NativeLong longOffset, NativeLong longLength,
                               boolean delete, NativeLong reqType,
                               NativeLongByReference actualType,
                               com.sun.jna.ptr.IntByReference actualFormat,
                               NativeLongByReference nitems,
                               NativeLongByReference bytesAfter,
                               com.sun.jna.ptr.PointerByReference prop);

        int XFree(Pointer data);

        int XSendEvent(Pointer display, NativeLong w, boolean propagate,
                       NativeLong eventMask, Pointer event);

        int XFlush(Pointer display);
    }

    /** 对齐 XClientMessageEvent 的内存布局。 */
    @com.sun.jna.Structure.FieldOrder({"type", "serial", "send_event", "display",
            "window", "message_type", "format", "data", "pad"})
    public static class XClientMessageEvent extends com.sun.jna.Structure {
        public int type;
        public NativeLong serial = new NativeLong(0);
        public int send_event;
        public Pointer display;
        public NativeLong window = new NativeLong(0);
        public NativeLong message_type = new NativeLong(0);
        public int format;
        public NativeLong[] data = new NativeLong[5];
        public NativeLong[] pad = new NativeLong[0];

        public XClientMessageEvent() {
            for (int i = 0; i < data.length; i++) data[i] = new NativeLong(0);
        }
    }

    private X11Native() { }

    static boolean probeMoveResize() {
        Pointer dpy = Xlib.INSTANCE.XOpenDisplay(null);
        if (dpy == null) return false;
        try {
            NativeLong root = Xlib.INSTANCE.XDefaultRootWindow(dpy);
            NativeLong supported = Xlib.INSTANCE.XInternAtom(dpy, "_NET_SUPPORTED", true);
            NativeLong moveResize = Xlib.INSTANCE.XInternAtom(dpy, "_NET_WM_MOVERESIZE", true);
            if (supported.longValue() == 0L || moveResize.longValue() == 0L) return false;

            NativeLongByReference actualType = new NativeLongByReference();
            com.sun.jna.ptr.IntByReference actualFormat = new com.sun.jna.ptr.IntByReference();
            NativeLongByReference nitems = new NativeLongByReference();
            NativeLongByReference bytesAfter = new NativeLongByReference();
            com.sun.jna.ptr.PointerByReference prop = new com.sun.jna.ptr.PointerByReference();

            int rc = Xlib.INSTANCE.XGetWindowProperty(dpy, root, supported,
                    new NativeLong(0), new NativeLong(1024), false,
                    new NativeLong(4), // XA_ATOM
                    actualType, actualFormat, nitems, bytesAfter, prop);
            if (rc != 0 || prop.getValue() == null) return false;

            try {
                long n = nitems.getValue().longValue();
                // 每个 Atom 是 4 字节
                int[] atoms = prop.getValue().getIntArray(0, (int) n);
                for (int a : atoms) {
                    if (a == (int) moveResize.longValue()) return true;
                }
                return false;
            } finally {
                Xlib.INSTANCE.XFree(prop.getValue());
            }
        } finally {
            Xlib.INSTANCE.XCloseDisplay(dpy);
        }
    }

    static boolean sendMoveResize(Window window, int direction, int button) {
        Pointer dpy = Xlib.INSTANCE.XOpenDisplay(null);
        if (dpy == null) return false;
        try {
            long xid = nativeWindowId(window);
            if (xid == 0L) return false;

            XClientMessageEvent ev = new XClientMessageEvent();
            ev.type = ClientMessage;
            ev.display = dpy;
            ev.window = new NativeLong(xid);
            ev.message_type = Xlib.INSTANCE.XInternAtom(dpy, "_NET_WM_MOVERESIZE", false);
            ev.format = 32;
            ev.data[0] = new NativeLong(0);              // x_root（WM 只用 direction）
            ev.data[1] = new NativeLong(0);              // y_root
            ev.data[2] = new NativeLong(direction);
            ev.data[3] = new NativeLong(button);
            ev.data[4] = new NativeLong(1);              // source indication: application
            ev.write();

            // SubstructureNotifyMask | SubstructureRedirectMask 发给根窗口
            long mask = (1L << 19) | (1L << 20);
            NativeLong root = Xlib.INSTANCE.XDefaultRootWindow(dpy);
            Xlib.INSTANCE.XSendEvent(dpy, root, false, new NativeLong(mask), ev.getPointer());
            Xlib.INSTANCE.XFlush(dpy);
            return true;
        } finally {
            Xlib.INSTANCE.XCloseDisplay(dpy);
        }
    }

    static boolean toggleMaximize(Frame frame) {
        long xid = nativeWindowId(frame);
        if (xid == 0L) return false;
        // 交给 AWT 即可，它在 X11 上会正确发 EWMH 的 maximize 请求
        frame.setExtendedState(frame.getExtendedState() == Frame.MAXIMIZED_BOTH
                ? Frame.NORMAL : Frame.MAXIMIZED_BOTH);
        return true;
    }

    /** 通过 AWT 暴露的 X11 window id。JDK 的 XWindowPeer 有 getWindow()。 */
    private static long nativeWindowId(Window w) {
        try {
            java.lang.reflect.Method m = w.getClass().getMethod("getX11Window");
            Object v = m.invoke(w);
            return v instanceof Long ? (Long) v : 0L;
        } catch (Throwable ignore) {
            // 反射失败时退到 sun.awt.X11 的路径
        }
        try {
            java.lang.reflect.Field peerField = java.awt.Component.class.getDeclaredField("peer");
            peerField.setAccessible(true);
            Object peer = peerField.get(w);
            if (peer == null) return 0L;
            java.lang.reflect.Method m = peer.getClass().getMethod("getWindow");
            Object v = m.invoke(peer);
            return v instanceof Long ? (Long) v : (v instanceof Integer ? ((Integer) v).longValue() : 0L);
        } catch (Throwable t) {
            return 0L;
        }
    }
}
