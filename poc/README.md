# JVM 窗口去标题栏 · 保留原生拖动缩放

## 结论

`setUndecorated(true)` 不是"隐藏标题栏"，而是**移除窗口样式位**。
它连带去掉了 `WS_THICKFRAME`，Windows 因此不再把客户区边缘视为缩放热区，
`isResizable()` 仍返回 true 只是 Swing 的记账，原生层已失效。

正确做法：**不 undecorate**，只让非客户区高度归零。

## 实测对照

| 窗口状态 | 客户区比外框少 | WS_THICKFRAME | WS_SYSMENU |
|---|---|---|---|
| 原生窗口 | 39 px | true | true |
| setUndecorated(true) | 0 px | **false** | true |
| 接管 WM_NCCALCSIZE | 0 px | **true** | true |

## 两个方案

### 方案 A：FlatLaf fullWindowContent

```java
FlatLightLaf.setup();                       // 必须在建窗口前
JRootPane root = frame.getRootPane();
root.putClientProperty(FlatClientProperties.FULL_WINDOW_CONTENT, true);
```

- 标题 + 图标隐藏，右上角三键保留
- 细粒度开关：`TITLE_BAR_SHOW_TITLE` / `TITLE_BAR_SHOW_ICONIFY`
  / `TITLE_BAR_SHOW_MAXIMIZE` / `TITLE_BAR_SHOW_CLOSE` / `TITLE_BAR_HEIGHT` / `TITLE_BAR_SHOW_ICON`
- **仅 Windows 10/11**。macOS 用 `apple.awt.fullWindowContent`
  + `apple.awt.transparentTitleBar`；Linux 无原生支持，会退化为自定义装饰

### 方案 B：接管 WndProc（不绑定 L&F）

见 `src/NativeCaptionSupport.java`，三件事：

1. 保留样式，绝不 `setUndecorated(true)`
2. `WM_NCCALCSIZE` 返回 0 → 标题栏视觉消失
3. `WM_NCHITTEST` 把边缘翻译为 `HTLEFT`/`HTTOP`/… 交回系统

附带处理：
- 最大化时按 `SM_CXSIZEFRAME + SM_CXPADDEDBORDER` 内缩，否则溢出屏幕、盖住任务栏
- `WM_NCACTIVATE` 返回 1，阻止标题栏闪回
- JNA 未内置 `NCCALCSIZE_PARAMS`，已自行声明结构体

## 常见坑

- **回调被 GC**：`WndProcCallback` 必须用静态字段强引用，否则进程直接崩
- **`JRootPane.setWindowDecorationStyle(NONE)`** 是纯 Swing 自定义装饰，
  同样拿不到原生缩放，不要与方案 B 混淆
- `setUndecorated` 必须在 `setVisible` / `pack` 之前调用，否则抛
  `IllegalComponentStateException`

## 编译与运行

```
javac -encoding UTF-8 -cp "lib/flatlaf.jar;lib/jna.jar;lib/jna-platform.jar" -d out src/*.java

java -cp "out;lib/*" FinalDemo              # 最终演示
java -cp "out;lib/*" VerifyNative --plain   # 基线：原生窗口
java -cp "out;lib/*" VerifyNative           # 抹标题栏后
java -cp "out;lib/*" VerifyUndec            # 对照：setUndecorated
java -cp "out;lib/*" VerifyMaximize         # 最大化边界
```

## 位置提示

方案 B 的 `HTMAXBUTTON` 返回能让 Windows 11 弹出 Snap Layouts 悬停菜单，
但按钮图标需要自己在右上角绘制。若不想做，方案 A 直接省掉这一步。
