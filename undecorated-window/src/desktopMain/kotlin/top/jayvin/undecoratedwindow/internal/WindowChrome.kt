package top.jayvin.undecoratedwindow.internal

import java.awt.Window

/**
 * 各平台的窗口 chrome 实现统一契约。
 *
 * 刻意只暴露 JDK 类型 —— 实现类里会用到 JNA，
 * 但 JNA 类型不能出现在这里的签名上，否则会泄漏到库的使用方。
 */
internal interface WindowChrome {

    /** 该实现能否在当前运行时生效。 */
    fun isSupported(): Boolean

    /**
     * 安装原生 chrome。
     *
     * @param params 命中测试参数容器。安装后调用方仍持有它，
     *        布局变化时直接改字段即可，无需重装（WndProc 链不会越套越深）。
     */
    fun install(window: Window, params: ChromeParams): Handle
}

/** 卸载句柄。重复卸载必须安全。 */
public interface Handle {
    public fun uninstall()
}
