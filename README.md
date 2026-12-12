# FFCar

**Android 上的 CarPlay 接收端** —— 走真协议，不是界面模仿。

iPhone 里跑的仍是 Apple 的 CarPlay：导航、音乐、电话、Siri 都是真的；FFCar 负责把手机推下来的
H.264 解出来、把触摸送回去、把车机麦克风送上去。

| 模式 | 硬件要求 | 现状 |
|---|---|---|
| **棒子模式** | 一个 CarPlay 棒子（CarlinKit / AutoKit，¥100–300） | 协议全实现，插上即用 |
| **直连模式（免棒子）** | 无外接硬件 + 装 DiPlay 官方 APK | FFCar 做入口/车机适配，CarPlay 画面由 DiPlay 出；内置协议骨架作兜底。打法见 [docs/NO-DONGLE.md](docs/NO-DONGLE.md) |

```
棒子模式：iPhone ──(CarPlay/MFi)──► 棒子 ──(USB 批量端点)──► FFCar
直连模式：iPhone ──(Wi-Fi: AirPlay + iAP2)──────────────► FFCar
                    ▲ 两种模式，同样的解码/音频/触摸
```

---

## 一、先说清楚：为什么"不插棒子"也有门槛

CarPlay 接收端要同时具备三样：

1. **设备身份**：MFi 认证（证书链 + 私钥，或 Apple 授权芯片）；
2. **内容密钥**：FairPlay 握手；
3. **协议栈**：iAP2 over Bluetooth、AirPlay 会话、H.264/HEVC、音频上下行、HID 触摸。

1 和 2 是密码学问题，不是工程量问题 —— 材料在手就能跑，没有就过不去。

- 开源里最强的 [steelbrain/carplay](https://github.com/steelbrain/carplay)（Rust）全流程都实现了，
  但带的是**开发用 MFi 身份**，零售 iPhone 会在 iAP2 认证阶段拒绝；
- [DiPlay](https://github.com/shihabal3amri/DiPlay) / `xcertplay` 能做到"不插棒子"，原因是
  **它的 APK 里打包了认证材料**（上游 README 原文：*APK 含有可提取的实验性配件认证材料*、
  *仓库中没有该认证材料*，构建要单独给 `DIPLAY_AUTH_ASSETS_DIR`）。

所以 FFCar 的选择是：把**协议层全部开源**，把**认证材料做成可插拔**（`airplay/MfiIdentity`），
不附带、不明示任何 Apple 材料。有材料的人插进去就能往前走，没有的人也能看清卡在哪。

---

## 二、棒子模式

| 项目 | 值 |
|---|---|
| USB VID | `0x1314`（带 `0xff` vendor class 的设备也识别） |
| 常见 PID | `0x1520` / `0x1521` / `0x1522` / `0x1500` / `0x1501` |
| 典型型号 | CarlinKit CPC200-CCPA / CPC200-U2W / U2AC / A15W |
| 连接方式 | USB Host（手机 OTG 或车机 USB 口） |

有线（纯 USB）棒子内部没有 MFi 芯片，跑不了；要**无线 CarPlay** 那类带 Wi-Fi 的。

### 用法

1. 装 APK（Android 7.0+，API 24）。
2. 插上棒子 → 允许 USB 授权。
3. 状态栏 `已连接棒子，正在启动 CarPlay…` → iPhone 在「设置 → 通用 → CarPlay」选中 `FFCar`。
4. 画面出来即成功。底部浮条：主页 / Siri / 返回 / 播放 / 上一首 / 下一首 / 夜间 / 设置。

### 实现要点

- 帧协议：16 字节头（magic `0x55AA55AA` + 长度 + 类型 + 类型取反），读写按 16 KB 分块；
- 会话初始化：DPI / 分辨率 / 帧率 / 单包 / iBox / 手机模式 / 夜间 / 左右舵 / 充电 / 盒子名 /
  会话 JSON / Wi-Fi 频段 / 麦克风来源 / 音频传输模式，1 秒后 `wifiConnect`，之后 2 秒心跳；
- 视频 `0x06`：剥 20 字节头 → 归一化 Annex-B → 抽 SPS/PPS 当 csd → MediaCodec 硬解；
- 音频 `0x07`：7 种 decodeType → AudioTrack；
- 触摸 `0x05`：归一化 0..10000 + 14/15/16 动作码；
- 麦克风：16 kHz 单声道 20 ms 一包上行。

协议表见 [docs/PROTOCOL.md](docs/PROTOCOL.md)，线程模型见 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)。

---

## 三、直连模式（免棒子）

**先装引擎**：[DiPlay-0.2.22.apk](https://github.com/shihabal3amri/DiPlay/releases/download/v0.2.22/DiPlay-0.2.22.apk)

然后 FFCar 首页点「开始 CarPlay」：装了引擎就直接拉起它（com.shilapi.xcertplay），没装才走内置骨架。

内置骨架做的事：

- 起 AirPlay 服务（RTSP/HTTP 同端口 7000），Bonjour 广播 `_airplay._tcp`；
- 响应 `/info`、`OPTIONS`、`ANNOUNCE`、`SETUP`、`RECORD`、`TEARDOWN`、`SET_PARAMETER`；
- 视频 RTP（单 NAL / STAP-A / FU-A）→ Annex-B → 复用同一套 MediaCodec 解码；
- 日志逐条打出 iPhone 的每一步，卡在哪一眼能看到。

还差的四块（`/fp-setup`、`/pair-*`、iAP2 over BT、MFi 材料）在
[docs/DIRECT-MODE.md](docs/DIRECT-MODE.md) 里逐条列了，含材料放置方式。

---

## 四、构建

不依赖 Gradle（本机没有可用的 AGP/Maven 缓存），直接用 SDK 工具链：

```powershell
# 需要 JDK 17+、Android SDK（platform 34 + build-tools 34.0.0）
powershell -ExecutionPolicy Bypass -File build.ps1
# 产物：out/FFCar-1.1.0.apk（signing/ffcar.jks，密码 ffcar2024，首次运行自动生成）
```

`aapt2 compile` → `aapt2 link` → `javac` → `d8` → 塞 `classes.dex` → `zipalign` → `apksigner`。

**踩过的坑（省得重踩）**：

- `build-tools 34.0.0` 的 `d8` 解析**带 `access$` 合成方法的非静态内部类**会抛
  `NullPointerException: Cannot invoke "String.length()"` 并中止。所以
  `UsbReceiver` / `SurfaceCallback` / `BonjourListener` 都写成顶层类；
- `javac` 不能用 `-bootclasspath android.jar`（`LambdaMetafactory` 缺失，lambda 编不过），
  用 `-classpath android.jar` 交给 `d8` desugar；
- PowerShell 5.1 读写含中文的 `.ps1` 会按 ANSI 解析，`build.ps1` 里只用 ASCII。

---

## 五、已知限制

- **没在真机上跑过**：本仓库在没有棒子、没有 iPhone、没有模拟器的环境里写成。协议逐字段对照
  [node-CarPlay](https://github.com/rhysmorgan134/node-CarPlay)（棒子）与 AirPlay 公开文档（直连），
  但未经验证。第一次接硬件时请把日志发出来，我按日志修。
- 直连模式缺 iAP2 over Bluetooth 这一段：iPhone 连上茶几的 AirPlay 服务后仍需要蓝牙那条腿
  来协商 Wi-Fi 与 CarPlay 会话。
- 棒子侧：个别固件把一帧切成多个 `0x06` 消息，当前按「一条消息一个完整 access unit」处理。
- 通话回声消除未做，建议改用棒子麦克风。

---

## 六、许可

MIT。协议常量来自公开的社区逆向工程成果，代码为新写。
