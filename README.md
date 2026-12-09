# kmp-undecorated-window

给 Compose Multiplatform 桌面应用去掉标题栏，同时**保住各平台原生的拖动、缩放、边缘吸附与双击最大化**。

![原生标题栏 vs 沉浸式无边框](docs/compare.png)

左边是系统的原生标题栏：那条灰条把界面的渐变横切开，内容只能从它下方开始。
右边是主流的"沉浸式"效果：渐变直达窗口顶边，内容延伸到每一条边。
两窗跑的是同一份 Compose 代码，唯一差别是标题栏是否存在。

## 为什么不能直接 `setUndecorated(true)`

这是最关键的一点，也是本库存在的理由。

`setUndecorated(true)` 不是"隐藏标题栏"，而是**移除窗口样式位** ——
`WS_CAPTION` 和 `WS_THICKFRAME` 一起被摘掉。`WS_THICKFRAME` 正是
Windows 识别"这个窗口可以拖边缘缩放"的依据。摘掉之后：

```kotlin
frame.isUndecorated  // true
frame.isResizable    // true   ← 只是 Swing 自己的记账
// 但拖边缘毫无反应，窗口再也放不大
```

`isResizable()` 返回 `true` 是个陷阱：它反映 Swing 侧的状态，原生层已经不认识这个窗口的边框了。

所以本库在 Windows / macOS 上**要求 `undecorated = false`**，转而改写两条窗口消息：

| 消息 | 作用 |
| --- | --- |
| `WM_NCCALCSIZE` | 把非客户区压成 0 —— 标题栏视觉消失，但样式位全部保留 |
| `WM_NCHITTEST` | 边缘返回 `HTLEFT`/`HTTOP`…、标题区返回 `HTCAPTION` —— 系统自己去缩放和拖动 |

系统仍然认为这是一个带边框的普通窗口，只是不再绘制它。所有原生行为（拖动、四边缩放、
Aero Snap、双击最大化、贴边吸附）因此原样保留。

## 快速开始

```kotlin
fun main() = application {
    FramelessWindow(onCloseRequest = ::exitApplication, title = "My App") {
        Column {
            WindowTitleBar("My App")   // 可选：用内置标题栏
            AppContent()
        }
    }
}
```

完全不自定义标题栏也行——只放内容，拖动区由 `captionHeight` 决定：

```kotlin
FramelessWindow(
    onCloseRequest = ::exitApplication,
    title = "My App",
    captionHeight = 40.dp
) {
    AuroraHome()   // 渐变可以一直铺到窗口顶端
}
```

## 平台差异

`undecorated` 的取值在 Linux 上**必须相反**，这是最容易踩的坑，库内部已按平台处理：

| 平台 | `undecorated` | 机制 | 三键 |
| --- | --- | --- | --- |
| Windows | `false` | `WM_NCCALCSIZE` + `WM_NCHITTEST`，`DefWindowProc` 处理拖动缩放 | 需自绘 |
| macOS | `false` | `apple.awt.fullWindowContent` + `transparentTitleBar`，AppKit 处理 | 保留系统红黄绿 |
| Linux | `true` | `_NET_WM_MOVERESIZE` 委托给窗口管理器 | 需自绘 |
| Linux（无 EWMH） | `true` | 叠透明热区 + 自行计算几何（有损兜底） | 需自绘 |

业务代码不需要任何 `when (osName)` 判断：

```kotlin
val backend = UndecoratedWindow.backend   // 想展示实现路径时读一下即可
```

## 自绘按钮必须声明为交互区

Windows 上标题区返回 `HTCAPTION`，系统会把鼠标按下事件当成"开始拖动窗口"。
如果在这一区域放了自己的按钮，点击会**毫无反应**——这是接入本库最容易踩的第二个坑。

用 `InteractiveArea` 包住它，该区域就会被从拖动区排除：

```kotlin
FramelessWindow(showControls = false) {
    Box(Modifier.fillMaxWidth().height(44.dp)) {
        // 拖动的部分
        Spacer(Modifier.fillMaxSize())

        InteractiveArea(Modifier.align(Alignment.CenterEnd)) {
            Row {
                IconButton(onClick = { }) { /* 自定义按钮 */ }
            }
        }
    }
}
```

macOS / Linux 上它是空操作，可以放心写进跨平台 UI。

## 参数

| 参数 | 默认 | 说明 |
| --- | --- | --- |
| `captionHeight` | `44.dp` | 顶部可拖动区高度。`Dp.Unspecified` 表示整窗不可拖 |
| `showControls` | `true` | 是否自绘三键。macOS 传 `true` 也不会重复绘制 |
| `controlsBackground` | 透明 | 三键底色。默认透明才能浮在渐变上 |
| `controlsIconColor` | 主题色 | 三键图标颜色 |
| `alwaysOnTop` | `false` | 窗口置顶 |
| `resizeBorder` | `8.dp` | 边缘缩放热区最小宽度，见下 |

### 关于 `resizeBorder`

系统给出的边框宽度不一定能用作命中宽度。实测在某些 DPI 与渲染组合下
`SM_CXSIZEFRAME + SM_CXPADDEDBORDER` 只有 5px，于是上边缘只有 5px 能缩放，
鼠标稍偏一点就被判成拖动窗口——表现为"上边缘拖不动，窗口反而被移走了"。
所以取"系统值"与 `resizeBorder` 的较大者，保证四边手感一致。

## 依赖

```kotlin
implementation("top.jayvin.kmp:undecorated-window:0.1.1")
```

要求 Kotlin 2.x + Compose Multiplatform 1.7+、JDK 17。
JNA 是 `implementation` 依赖，不会出现在你的编译期 classpath 上。

## 验证

库的每个结论都由真实测试支撑，而不是"看起来能用"。在 `demo` 模块里有四组验证：

```bash
./gradlew :demo:verify              # 客户区 gap 归零、卸载后恢复、isResizable
./gradlew :demo:verifyNative        # 样式位保留、命中测试返回值、排除区生效
./gradlew :demo:verifyResize        # 纯 JFrame：四边真实鼠标拖动缩放
./gradlew :demo:verifyResizeCompose # Compose 窗口：同样的四边拖动（含子 HWND 场景）
./gradlew :demo:run                 # 并排对比 demo
```

之所以要同时有纯 `JFrame` 和 Compose 两套缩放验证：Compose 的 SkiaLayer 会创建
一个覆盖整个客户区的子 HWND（`SunAwtCanvas`），系统只向**子窗口**询问命中测试。
纯 `JFrame` 没有这个子窗口，测不出该问题。库的做法是让子窗口对非客户区返回
`HTTRANSPARENT`，把问询交还给父窗口。
