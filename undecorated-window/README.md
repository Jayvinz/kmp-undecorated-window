# undecorated-window

Compose Multiplatform 桌面端无边框窗口，**保留**各平台原生的拖动、缩放、边缘吸附、双击最大化。

不是"去掉标题栏再手写一套手势"，而是让系统继续负责它本来负责的事。

```kotlin
fun main() = application {
    FramelessWindow(onCloseRequest = ::exitApplication, title = "My App") {
        MaterialTheme {
            Column {
                WindowTitleBar("My App")
                AppContent()
            }
        }
    }
}
```

业务代码里没有一行平台判断。

---

## 为什么需要这个库

`Window(undecorated = true)` 看起来只是"隐藏标题栏"，实际上它摘掉的是**窗口样式位**：

| 样式位 | 作用 | undecorated 后 |
| --- | --- | --- |
| `WS_CAPTION` | 标题栏 | 消失 ✅ 正是想要的 |
| `WS_THICKFRAME` | **可缩放边框** | 消失 ❌ 缩放能力一起没了 |
| `WS_MAXIMIZEBOX` / `WS_MINIMIZEBOX` | 最大化/最小化按钮 | 消失 |
| `WS_SYSMENU` | 系统菜单 | 消失 |

`WS_THICKFRAME` 一走，系统就不再把客户区边缘当作缩放热区。`frame.isResizable()` 依然返回 `true`——那是 Swing 自己的记账，原生层完全不认。所以你拿到的是一扇**拖不动、拉不小、吸不了边**的窗。

`WindowDraggableArea` 只能补回拖动，补不回缩放。

本库的做法是：**不摘样式位**，只把非客户区压成 0。系统认为"这窗有标题栏"（所以缩放、吸附、双击最大化全部照常），但视觉上它高 0 像素。

---

## 三平台各用什么机制

三个平台没有统一解法，因为窗口装饰的归属方不同。

| 平台 | 机制 | `undecorated` | 拖动/缩放由谁做 | 自绘三键 |
| --- | --- | --- | --- | --- |
| Windows | `WM_NCCALCSIZE` 把非客户区归零 | **必须 false** | `DefWindowProc`（原生） | 需要 |
| macOS | `fullWindowContent` + 透明标题栏 | **必须 false** | AppKit（原生） | 不需要 |
| Linux (X11 + EWMH) | `undecorated` + `_NET_WM_MOVERESIZE` | **必须 true** | 窗口管理器 | 需要 |
| Linux (兜底) | `undecorated` + 手写热区 | **必须 true** | 本库（有损） | 需要 |

注意 `undecorated` 的取值在 Linux 和另外两个平台之间是**相反**的。这就是为什么库要接管这个参数——写死任何一个值都会在另一半平台上坏掉。

### Windows：为什么不 undecorate

保持 `undecorated = false` 让样式位完整保留，然后替换 `WndProc` 接管两条消息：

- `WM_NCCALCSIZE` —— 非客户区算成 0，标题栏视觉消失
- `WM_NCHITTEST` —— 边缘返回 `HTLEFT`/`HTTOP`/…，标题区返回 `HTCAPTION`，其余 `HTCLIENT`

于是缩放、拖动、Aero Snap、双击最大化、系统菜单、贴边分屏全部走原生代码，跟手性和普通窗口完全一致。

四个必须注意的点：

1. **`SetWindowPos` 必须带 `SWP_FRAMECHANGED`**。只带 `SWP_NOSIZE | SWP_NOMOVE` 时系统不会重算非客户区，`WM_NCCALCSIZE` 根本不触发，表现为"安装成功但没效果"。
2. **最大化时要内缩** `SM_CXSIZEFRAME + SM_CXPADDEDBORDER`。不缩的话客户区会溢出到屏幕外，盖住任务栏。
3. **只钩顶层窗口的 `WndProc` 不够**，见下节。
4. **系统给的边框宽度不能直接当热区宽度**，见「关于 `resizeBorder`」。

### 子 HWND 会吞掉命中问询

这是最隐蔽的一个坑，纯 `JFrame` 测不出来。

Compose 的 `SkiaLayer` 会在客户区里创建一个**子 HWND**（实测类名 `SunAwtCanvas`，尺寸等于整个客户区）。真实鼠标落在这个子窗口上，于是系统只向**子窗口**发 `WM_NCHITTEST`，根本不会问父窗口。

结果是一组极具欺骗性的现象：

| 检查方式 | 结果 | 真相 |
| --- | --- | --- |
| 直接给父窗口 `SendMessage(WM_NCHITTEST)` | 返回 `HTTOP` | 假象：父窗口的返回值没被系统采纳 |
| 真的按住上边缘拖 | 毫无反应 | 系统问的是子窗口，子窗口按默认行为返回了 `HTCLIENT` |
| 只钩顶层 `WndProc` 的库 | 缩放、拖动全失效 | 钩子装对了，但事件根本不流经它 |

修复是让子窗口**主动让位**：对客户区返回 `HTCLIENT`，其余一律返回 `HTTRANSPARENT(-1)`。

```java
int hit = hitTest(topHwnd, sx, sy, params);   // 注意：用顶层窗口的矩形算
if (hit == HTCLIENT) return new LRESULT(HTCLIENT);
return new LRESULT(HTTRANSPARENT);            // 系统把问询继续传给下方同线程窗口
```

`HTTRANSPARENT` 的语义正是"我不认这笔，你问下一个"。同线程的父窗口会接着被问，于是 `HTTOP`/`HTCAPTION` 由父窗口给出，系统按正常路径处理缩放与拖动。

两个配套细节：

- 子窗口做命中判断时，**必须传顶层窗口的矩形**。子窗口自己的坐标从 `(0,0)` 起，用它的矩形算出来的边带全错。
- 子窗口是**延迟创建**的，`install()` 那一刻可能还不存在。所以要在 60/200/600/1500 ms 各补扫一次 `EnumChildWindows`，新出现的子窗口当场挂钩，卸载时逐个还原原 `WndProc`。

`WM_NCHITTEST` 的 `lParam` 是**屏幕坐标**，不需要从子窗口坐标换算——这点帮了忙，父子两套 `WndProc` 可以共用同一个 `hitTest` 实现。

### 关于 `resizeBorder`

系统给出的边框宽度不一定能用作命中宽度。实测在某些 DPI 与渲染组合下
`SM_CXSIZEFRAME + SM_CXPADDEDBORDER` 只有 **5 px**，于是上边缘只有 5 px 能缩放，
鼠标稍偏 1 像素就被判成 `HTCAPTION`，表现为"想拖上边缘，窗口反而被移走了"。

所以实际热区取 `max(系统边框宽, resizeBorder)`，默认 8 dp 并按 DPI 换算成像素。
下边缘和左右两边通常没这个问题（系统热区本来就宽），但统一取较大值能保证四边手感一致。

### macOS：JDK 原生支持

四个客户端属性，由 JDK 的 `CPlatformWindow` 读走并作用于 `NSWindow`：

```java
root.putClientProperty("apple.awt.fullWindowContent",       Boolean.TRUE);  // 内容延伸到标题栏
root.putClientProperty("apple.awt.transparentTitleBar",     Boolean.TRUE);  // 标题栏透明
root.putClientProperty("apple.awt.windowTitleVisible",      Boolean.FALSE); // 隐藏标题文字
root.putClientProperty("apple.awt.draggableWindowBackground", Boolean.TRUE); // 空白区可拖
```

红黄绿三键、缩放、全屏、双击最大化、窗口阴影全部由 AppKit 负责，一行手势代码都不用写。**必须在 peer 创建前设置**，所以库在组合时就装。

### Linux：把操作委托回窗口管理器

AWT 在 Linux 上一律用服务端装饰，没有"隐藏 WM 标题栏但保住 WM 缩放"的选项。所以只能 `undecorated = true`，然后通过 EWMH 把移动/缩放**委托回** WM：

```java
// _NET_WM_MOVERESIZE，发给根窗口
data[2] = direction;  // 0=左上 1=上 2=右上 3=右 4=右下 5=下 6=左下 7=左 8=移动
```

GTK3 的 CSD 就是这么干的。先探测 `_NET_SUPPORTED` 里有没有这个 atom，有就走委托（跟手性、吸附、系统快捷键全部一致），没有才退回手写热区。

---

## 安装

```kotlin
repositories {
    mavenCentral()
}

dependencies {
    implementation("top.jayvin.kmp:undecorated-window:0.1.2")
}
```

坐标里 `kmp` 放在 group 而非 artifact —— 写成 `top.jayvin.kmp:undecorated-window-kmp` 会让 `kmp` 重复两遍。artifact 保持库名，将来同组下加别的 KMP 库也不会重复。

在 `commonMain` 里引用即可：KMP 会按平台自动选到 `undecorated-window-desktop`。目前仅支持 `jvm("desktop")` 目标，Android/iOS 不在范围内。

JNA 是 `implementation` 依赖，**不会**泄漏到你的编译期 classpath——你的代码里不会出现 `com.sun.jna.*`。

要求：Compose Multiplatform 1.7+、Kotlin 2.1+、JDK 17+。

---

## 用法

### 开箱即用

```kotlin
FramelessWindow(onCloseRequest = ::exitApplication, title = "My App") {
    MaterialTheme {
        Column(Modifier.fillMaxSize()) {
            WindowTitleBar("My App")   // 标题 + 三键 + 可拖动
            AppContent()
        }
    }
}
```

### 完全自定义标题栏

只放内容，拖动区高度由 `captionHeight` 决定；三键自己画。

```kotlin
FramelessWindow(
    onCloseRequest = ::exitApplication,
    title = "My App",
    captionHeight = 40.dp,
    showControls = false          // 关掉内置三键
) {
    Column {
        MyOwnTitleBar()           // 用 DragArea 包住需要可拖的部分
        AppContent()
    }
}
```

`DragArea` 在 Windows/macOS 上是空操作（系统负责拖动），在 Linux 上接管手势。写进跨平台 UI 是安全的。

### 只要底层能力，不要 Composable

```kotlin
val window = JFrame("My App")
window.isVisible = true

val handle = UndecoratedWindow.install(
    window,
    captionHeightPx = 44,
    exclusionRectsPx = listOf(intArrayOf(x, y, w, h))  // 自绘按钮，必须排除
)

// 布局变化后只刷参数，不重装
UndecoratedWindow.updateHitTest(window, captionHeightPx = 44, exclusionRectsPx = newRects)

handle.uninstall()
```

> **最容易踩的坑**：忘了传 `exclusionRectsPx`。那样标题区整个返回 `HTCAPTION`，自绘按钮的点击会被系统当成"开始拖动窗口"，按钮看起来完全没反应。`FramelessWindow` 内部会自动测量并回填，手写时得自己管。

### 按平台调整 UI

```kotlin
when (UndecoratedWindow.backend) {
    ChromeBackend.WINDOWS,
    ChromeBackend.LINUX_EWMH,
    ChromeBackend.LINUX_FALLBACK -> DrawCustomControls()   // 需要自绘三键
    ChromeBackend.MACOS           -> Unit                  // 系统自带红黄绿
    ChromeBackend.UNSUPPORTED     -> Unit
}
```

`backend.needsCustomControls` 就是上面这个判断的封装。

---

## API

### `FramelessWindow`

| 参数 | 默认 | 说明 |
| --- | --- | --- |
| `onCloseRequest` | — | 关闭回调 |
| `title` | `""` | 窗口标题（macOS 上隐藏，仍用于任务栏） |
| `state` | 900×600 | `WindowState` |
| `captionHeight` | 44.dp | 顶部可拖动区高度，`Dp.Unspecified` = 整窗不可拖 |
| `showControls` | `true` | 是否绘制三键（macOS 上无效） |
| `controlsBackground` | 透明 | 三键底色。默认透明才能浮在渐变上 |
| `controlsIconColor` | 主题色 | 三键图标颜色，深色渐变上需显式给浅色 |
| `alwaysOnTop` | `false` | 窗口置顶 |
| `resizeBorder` | 8.dp | 边缘缩放热区最小宽度，见「关于 `resizeBorder`」 |

### `WindowTitleBar(title, height = 44.dp, showControls = true)`

开箱即用标题栏。左侧标题，右侧三键，整条可拖。macOS 上不画三键但保留标题。

### `UndecoratedWindow`

| 成员 | 说明 |
| --- | --- |
| `backend: ChromeBackend` | 当前机制 |
| `requiresUndecorated: Boolean` | 该平台是否必须 `undecorated = true` |
| `isSupported: Boolean` | 是否原生支持 |
| `install(window, captionHeightPx, exclusionRectsPx, minResizeBandPx): Handle` | 安装，重复调用安全 |
| `updateHitTest(window, captionHeightPx, exclusionRectsPx, minResizeBandPx)` | 只刷参数，不重装 |
| `uninstall(window)` | 卸载并恢复原生外观 |
| `startMoveResize(window, direction, button)` | Linux 委托移动/缩放 |
| `clientAreaGap(window): Int` | 诊断：外框高 - 客户区高，0 = 标题栏已抹除 |

### `ChromeBackend`

```kotlin
enum class ChromeBackend {
    WINDOWS, MACOS, LINUX_EWMH, LINUX_FALLBACK, UNSUPPORTED;

    val isNative: Boolean             // 有真正的原生实现
    val needsCustomControls: Boolean  // 需要应用自绘三键
}
```

---

## 实测数据

Windows 11 / JDK 17 / Compose 1.7.3，三组对照：

| 方案 | 客户区 gap | `WS_THICKFRAME` | 能缩放 |
| --- | --- | --- | --- |
| 原生窗口 | 39 px | ✅ | ✅ |
| `setUndecorated(true)` | 0 px | ❌ | **❌** |
| 本库（`WM_NCCALCSIZE`） | 0 px | ✅ | ✅ |

`:demo:verify` 的输出：

```
backend             = WINDOWS
requiresUndecorated = false
isSupported         = true
needsCustomControls = true
-----------------------------------------------------
client gap before   = 39 px
client gap after    = 0 px
isResizable         = true
isUndecorated       = false

RESULT: PASS
after uninstall gap = 39 px
```

`after uninstall gap` 回到 39 是这个检查的重点：卸载时只恢复 `WndProc` 而不重算非客户区，gap 会停在 0，也就是"看起来卸载了、其实没恢复"。

`:demo:verifyNative` 直接问系统要样式位和命中结果：

```
========== native style verification ==========
WS_CAPTION     before=set    after=set
WS_THICKFRAME  before=set    after=set
WS_MAXIMIZEBOX before=set    after=set
WS_MINIMIZEBOX before=set    after=set
WS_SYSMENU     before=set    after=set
------------------------------------------------
hit test @title (y=20)  = HTCAPTION(2)   期望 HTCAPTION(2)
hit test @body  (y=300) = HTCLIENT(1)   期望 HTCLIENT(1)

thickframe kept    = true
caption draggable  = true
body interactive   = true
RESULT: PASS
```

三个断言对应的正是三种"看着对、其实坏"的情况：

1. **所有样式位仍是 `set`** —— 对比 `setUndecorated(true)` 会把 `WS_THICKFRAME`/`WS_MAXIMIZEBOX`/`WS_MINIMIZEBOX`/`WS_SYSMENU` 全部清掉
2. **标题区命中 `HTCAPTION`** —— 拖得动。返回 `HTCLIENT` 就是拖不动
3. **内容区命中 `HTCLIENT`** —— 点得到。全返回 `HTCAPTION` 就是整个窗口变成一块拖动条，按钮全废

### 但上面这些仍然测不出真实的缩放

`:demo:verifyNative` 是**主动询问**窗口的命中结果，而真实鼠标事件走的是系统那条路。两者会不一致——这正是本轮修掉的 bug：问出来是 `HTTOP`，真拖却无效。

所以另有两组验证，用 `java.awt.Robot` 发**真实鼠标按下/移动/抬起**，再从 `getBounds()` 读尺寸：

```
:demo:verifyResize        纯 JFrame，四边各拖一次
:demo:verifyResizeCompose Compose 窗口，上/左各拖一次，并断言 child hwnds = 1
```

```
上边缘下拖  520 -> 460   期望变矮  PASS
下边缘上拖  460 -> 510   期望变高  PASS
左边缘右拖  620 -> 670   期望变宽  PASS
右边缘左拖  670 -> 720   期望变宽  PASS
标题区拖动  尺寸不变、位置位移        PASS
内容区点击  尺寸不变、位置不变        PASS
RESULT: PASS
```

`child hwnds = 1` 这个断言是刻意加的：它是"SkiaLayer 子窗口确实存在"的证据，也是这组测试区别于纯 `JFrame` 版本的意义所在。少了它，问题会在 CI 里静默复现不了。

---

## 已知限制

- **Linux 纯 Wayland**：`_NET_WM_MOVERESIZE` 是 X11 协议。Wayland 会话下 AWT 实际走 XWayland，通常可用；若不可用则退回手写热区，缩放跟手性下降，且没有边缘吸附。`backend` 会如实报 `LINUX_FALLBACK`。
- **Linux 手写热区只做了四边**，四个角未覆盖。
- **Windows 未实现 Snap Layouts 悬停预览**（Win11 把鼠标悬停在最大化按钮上弹出布局选择）。需要处理 `WM_NCHITTEST` 返回 `HTMAXBUTTON`，当前未接。
- **macOS 属性必须在 peer 创建前设置**。窗口已显示后再 `install` 需要重建 peer 才生效，库不代劳。
- **DPI 变化**：监听了 `WM_SETTINGCHANGE` 并触发重算，但 `captionHeightPx` 是安装时的快照，跨显示器拖到不同缩放比的屏幕后需要重新 `install`。
- 只支持桌面端（`jvm("desktop")`）。Android/iOS 不适用。

---

## 工程结构

```
kmp-undecorated-window/
├── buildSrc/src/main/kotlin/
│   └── framework-publishing.gradle.kts   POM 元数据 + 签名 + local-repo（各模块共用）
├── .github/workflows/release.yml         tag 触发：签名 → 打包 → 上传 Central
├── gradle.properties                     单一版本源 libVersion + GROUP_ID
├── local-repo/                           publish 产物（gitignore）
├── undecorated-window/                   库本体
│   ├── src/desktopMain/kotlin/top/jayvin/undecoratedwindow/
│   │   ├── FramelessWindow.kt      主入口 Composable
│   │   ├── WindowTitleBar.kt       开箱即用标题栏
│   │   ├── WindowControls.kt       三键（Canvas 现画，不引图标包）
│   │   ├── LinuxGrips.kt           DragArea + Linux 兜底热区
│   │   ├── ChromeBackend.kt        平台能力枚举
│   │   ├── UndecoratedWindow.kt    公共门面（只用 JDK 类型）
│   │   └── internal/
│   │       ├── WindowChrome.kt     平台实现契约
│   │       └── ChromeParams.java   命中测试参数容器（跨线程共享）
│   └── src/desktopMain/java/top/jayvin/undecoratedwindow/internal/
│       ├── WindowsChrome.java      WM_NCCALCSIZE / WM_NCHITTEST
│       ├── MacChrome.java          apple.awt.* 客户端属性
│       ├── LinuxChrome.java        EWMH 能力探测与委托
│       ├── X11Native.java          libX11 最小封装
│       └── RectPxProxy.java        跨语言矩形
└── demo/                                示例 + 四组验证
```

原生部分用 Java 写：Kotlin 对接 JNA 的 `Structure`/`LONG` 字段摩擦太大（`WinDef.RECT` 的字段是 `LONG` 类，Kotlin 侧的 `longValue()` 解析不到），用 Java 写这些边界更省事。Kotlin 侧只调 Java 门面，公共 API 不出现 JNA 类型。

---

## 发布

发布配置集中在 `buildSrc` 的 `framework-publishing` 插件里，各模块只 `apply` 一次。

### 本地

```bash
./gradlew :undecorated-window:publish
```

产物落在 `local-repo/top/jayvin/kmp/`。**本地构建只写这个目录，不碰任何生产仓库** —— 构建脚本里干脆不配 Central 地址，防止手滑误发。

签名凭据按优先级取：

| 来源 | 用途 |
| --- | --- |
| 环境变量 `SIGNING_KEY` / `SIGNING_PASSWORD` | CI，ASCII-armored 私钥 |
| Gradle 属性 `signing.keyId` / `signing.password` / `signing.secretKeyRingFile` | 本地，放在 `~/.gradle/gradle.properties` |

两者都没有时签名任务整体跳过，本地照样能编译 —— 但 `release.yml` 会先检查密钥，缺失直接 fail，不会悄悄产出未签名的包。

> **`signing.keyId` 必须是 8 位短 ID**（如 `00B5050F` 这样的 8 位十六进制）。`gpg --list-secret-keys --keyid-format LONG` 输出的是 16 位，顺手抄进去会得到 `The key ID must be in a valid form`。插件检测到 16 位时会打警告并提示应截取的后 8 位。

### 正式发布

```bash
# 1. 改 gradle.properties 的 libVersion
# 2. 打 tag（必须与 libVersion 一致，workflow 会校验）
git tag v0.1.0 && git push origin v0.1.0
```

workflow 做的事：

1. 校验 tag 与 `libVersion` 一致
2. 检查 `SIGNING_KEY` 存在
3. `publish` 出签名产物（KMP 的 `kotlinMultiplatform` 和 `desktop` 两个 publication 都签）
4. **断言每个 `.jar`/`.module`/`.pom` 都有对应 `.asc`** —— 静默跳过签名是最贵的失败模式：上传成功，几天后 Central 才拒
5. 从 `GROUP_ID` 推导路径打包 zip
6. 上传 Central Portal（`publishingType=AUTOMATIC`）
7. 在 Step Summary 里写下 deployment id 与门户链接

需要配置的仓库 secrets：`SIGNING_KEY`、`SIGNING_PASSWORD`、`SONATYPE_USERNAME`、`SONATYPE_PASSWORD`。

### workflow 不等 Central 的校验结果

上传成功后再去轮询"Central 到底认不认"，看起来更严谨，实际是个陷阱：**校验耗时没有上界**，把异步结果当作 CI 的成功判据，就必然周期性地误报失败。

v0.1.2 就是这么翻车的——CI 在 40×15s（10 分钟）处判定超时、工作流变红，而 Central 在 **19 秒后**才翻成 `PUBLISHED`。产物全程都已上线，红叉纯属误导。

所以 `release.yml` 把边界划在"上传完成并进入处理队列"，不等校验。代价要说清楚：**若 Central 事后拒收，这次 workflow 不会变红**。历史上真出现过一次（`Javadocs must be provided but not found in entries`），当时是靠轮询抓到的，现在得自己看门户。

发布后想确认结果，看 Step Summary 里的链接，或者直接查 metadata：

```bash
curl -s https://repo1.maven.org/maven2/top/jayvin/kmp/undecorated-window/maven-metadata.xml
```

出现目标版本号就是真上线了——这比 workflow 的颜色可靠。

---

## License

Apache-2.0
