# FFCar

一个跑在 Android 上的 **CarPlay 界面复刻**，整个界面是 iOS 26 那种**液态玻璃**质感。
不是截图贴图，玻璃是实时算出来的：背景模糊 + 边缘折射 + 高光，全部用 Canvas 现画。

**Android 7.0+（minSdk 24）** · 强制横屏 · 分辨率自适应 · MIT 协议 · 安装包 65 KB

![主屏](docs/shots/home.png)

---

## ⚠️ 先说清楚一件事：它不能真的连 iPhone

CarPlay 是苹果的封闭协议，真正连接需要 **MFi 认证芯片**（就是那些几百块的车机转接盒里那颗）。
任何 App 都做不到纯软件连接 iPhone，这不是能力问题，是硬件授权问题。

所以这个项目的定位是：**把 CarPlay 的界面和交互在 Android 上 1:1 复现出来**，
用来当车机桌面 / 学习界面实现 / 美化自己的导航屏。

想真连 iPhone 的话，只能走硬件路线（买 MFi 转接盒，然后调用它的 SDK）。

---

## 它有什么

| 功能 | 状态 |
| --- | --- |
| 液态玻璃（模糊 + 折射 + 高光） | ✅ 自己实现的，API 24 可用 |
| 主屏：5×2 应用网格 + 侧边栏 | ✅ 照参考图复刻 |
| 10 个 App 图标的矢量绘制 | ✅ Canvas 现画，不塞 PNG，任意分辨率都清晰 |
| 高德地图 + 真实路网 | ✅ 免 key，含 WGS-84 → GCJ-02 坐标转换 |
| 离线降级（程序化路网） | ✅ 没网也不会是一块灰板 |
| 设置页 | ✅ 白色玻璃卡片 + 深色文字 |
| 分辨率自适应 | ✅ 以 480 高度为基准等比缩放 |
| 强制横屏 + 全屏沉浸 + 常亮 | ✅ |
| 连 iPhone | ❌ 需要 MFi 硬件，见上 |

![地图](docs/shots/maps.png)

![设置](docs/shots/settings.png)

---

## 液态玻璃是怎么做的

iOS 26 的液态玻璃在 Android 上做不了"系统级"的，因为：

- `RenderEffect` 的实时模糊要 **API 31**（Android 12），而我们要支持 Android 7
- 没有公开 API 能直接折射"背后已经画好的内容"

所以我用了三步 Canvas 方案（`Glass.java`）：

### 1. 模糊

把整屏底图缩到 1/4，做两次盒式模糊，再放大回去。
等价于大半径高斯，但成本只有 1/16 —— 800×480 上一帧几毫秒。

```java
Bitmap small = Bitmap.createScaledBitmap(src, w/4, h/4, true);
boxBlur(px, dw, dh, 3);   // 横向前缀和
boxBlur(px, dw, dh, 3);   // 纵向 + 再来一遍 ≈ 高斯
```

### 2. 折射（关键一步）

`RenderEffect` 拿不到背后的像素，但 `Canvas.drawBitmapMesh()` 可以：
它把一个 Bitmap 按网格顶点画出来，你可以自由挪动每个顶点。

于是按圆角矩形的 **SDF** 算每个顶点该往内收多少：

```java
float t = 1f - inward / bezel;        // 离边缘越近 t 越大
float shift = maxShift * t * t;       // 抛物衰减，有界
dx = -normal.x * shift;               // 目标点向内收
```

视觉上等于"从更外面取样"，直线靠近边缘时就会被掰弯 —— 这就是玻璃的斜面。

> ⚠️ 坑：一开始我用了桌面版着色器里那条 `1/sqrt(1-u^4)` 曲线，
> 它在边缘会爆到上千像素，整条边被 clamp 成一片白雾。
> 换成抛物线衰减、给位移加上限才对。

### 3. 质感

- 染色（白色，alpha 0.20~0.58）
- 竖向提亮渐变（上亮下暗）
- 左上方向的高光（按边缘法线和光源方向算）
- 右下内阴影（做厚度）
- 外圈亮边（左上亮、右下几乎不可见）

三层绘制顺序很关键：

```
底图（壁纸 + 玻璃背后所有内容）
  → 模糊一次
  → 画底图
  → 每块玻璃从模糊图取样
  → 画前景（图标、文字）
```

**前景必须画在玻璃之后**，否则图标和文字会被一起模糊掉 —— 这个坑我踩过两次
（侧边栏的图标一度变成三团模糊色斑）。

---

## 分辨率自适应

所有布局按 **800×480** 为基准写，运行时按屏幕高度等比缩放：

```java
S = min(屏幕高 / 480, 1.6);   // 封顶 1.6，超宽屏时不至于大得离谱
u(某个数值) = 数值 × S;
```

横向不硬套比例，而是按实际宽度分配列数，避免 1920×720 这种超宽屏两边空一大片。

实测过：1600×900（横向）下图标 150px、侧边栏 142px、字号等比放大，没有拉伸变形。

---

## 地图

- 瓦片源：**高德**（`webrd0{1..4}.is.autonavi.com`，免 key、国内直连）
- 坐标系：高德用 **GCJ-02（火星坐标）**，所以传进去的 WGS-84 会先转换，
  否则整体偏移几百米
- 默认位置：北京天安门
- 拖拽平移、内存 LRU 缓存、3 线程下载、离线画程序化路网兜底

想换成 OSM 只要改 `TileMap.TILE_URL`（但 OSM 在国内经常连不上）。

![高德瓦片](docs/shots/amap-tile.png)

---

## 编译

不需要 Gradle —— 用 SDK 自带的工具直接手搓 APK：

```powershell
.\build.ps1            # 构建出 FFCar.apk
.\build.ps1 -Run       # 构建 + 装到已连接的设备并启动
```

依赖（都是 Android SDK 自带的）：

- `aapt2` — 编译资源和清单
- `javac`（**JDK 17**，见下）
- `d8` — 转 dex
- `zipalign` + `apksigner` — 对齐和签名

> ⚠️ 必须用 **JDK 17** 编译。JDK 21 编出来的 class 会让 `d8`（R8 8.2）内部崩溃
> （`NullPointerException: Cannot invoke "String.length()"`）。
> `build.ps1` 里已经自动切到 JDK 17。

默认路径写的是 `C:\Android\Sdk`，改 `build.ps1` 顶部的 `$Sdk` 即可。

---

## 目录

```
FFCar/
├─ app/src/main/
│  ├─ AndroidManifest.xml      横屏、全屏、权限
│  ├─ java/com/ffcar/
│  │  ├─ MainActivity.java     入口：沉浸式全屏 + 常亮
│  │  ├─ CarView.java          合成器：底图 → 模糊 → 玻璃 → 前景
│  │  ├─ Glass.java            液态玻璃渲染（模糊 + 网格折射 + 高光）
│  │  ├─ Screen.java           界面基类（底图/玻璃/前景/触摸）
│  │  ├─ HomeScreen.java       主屏：侧边栏 + 网格 + 页码点
│  │  ├─ MapScreen.java        地图屏：地图 + 三张深色玻璃卡
│  │  ├─ SettingsScreen.java   设置页
│  │  ├─ PlaceholderScreen.java 未接入的 App
│  │  ├─ Sidebar.java          共用侧边栏
│  │  ├─ Icons.java            10 个 App 图标（全 Canvas 手绘）
│  │  ├─ Wallpaper.java        程序化壁纸
│  │  ├─ TileMap.java          地图瓦片 + GCJ-02 转换
│  │  └─ Ui.java               尺寸系统
│  └─ res/                     图标、主题、字符串
├─ tools/
│  ├─ make_icon.py             生成各密度启动图标
│  └─ preview_glass.py         在 PC 上预演玻璃算法（调参用）
├─ docs/shots/                 截图
└─ build.ps1                   手搓 APK
```

---

## 已知限制

- **不能连 iPhone**（见开头），也不打算假装能
- 高德瓦片是公开接口，**商用或高频访问需要走官方 SDK 和授权**
- 路线是演示用的装饰曲线，不是真实导航（没接路径规划）
- 语音、蓝牙、Siri、电话这些系统级能力都没有（那需要真的接通手机）
- 只在 Android 15 的模拟器（1600×900）上实测过；Android 7 的兼容性靠代码约束
  （没用 API 24 以上的接口）保证，没有真机验证

## 许可证

MIT（见 `LICENSE`）。图标、壁纸、玻璃算法全部原创实现，
没有使用 Apple 的任何代码、图片或字体资源。

"CarPlay" 是 Apple Inc. 的商标，本项目与 Apple 无关。
