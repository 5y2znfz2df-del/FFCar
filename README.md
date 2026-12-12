# FFCar

**Android 上的 CarPlay 接收端** —— 真协议，不是界面模仿。

iPhone 里跑的仍是 Apple 的 CarPlay：导航、音乐、电话、Siri、信息全是真的；FFCar 负责把
手机推下来的 H.264 画面解出来、把触摸送回手机、把车机麦克风送上去。

```
iPhone ──(AirPlay/CarPlay, Apple MFi 认证)──► CarPlay 棒子 ──(USB 批量端点)──► FFCar
                                              ▲ 认证芯片在这里            ▲ 画面/声音/触摸在这里
```

---

## 一、为什么必须接一个「棒子」

CarPlay 接收端不是软件难题，是 **Apple 的认证门禁**：

- iPhone 要连上一个车机，必须过 **MFi 认证**（Apple 授权芯片 + 密钥）和 **FairPlay** 握手；
- 这两样 Apple 只发给授权厂商，不随系统开放；
- 所以「纯软件 App 让零售 iPhone 连上来」在物理上做不到。开源界最强的
  [steelbrain/carplay](https://github.com/steelbrain/carplay)（Rust，MIT）能用开发用 MFi
  身份跑通全流程，但它自己的文档写明：**零售 iPhone 会在 iAP2 认证阶段拒绝该身份**。

**能让 iPhone 真的连上、CarPlay 真的跑起来的软件路线只有一条**：让 App 驱动一个车规
CarPlay 棒子（CarlinKit / AutoKit / U2W 系列，¥100–300）。MFi 芯片在棒子里，棒子负责和
iPhone 握手，FFCar 负责它前面的那一段 —— 这正是所有后装车机的架构。

FFCar 不包含、不调用、不破解 Apple 的任何二进制或密钥。棒子自己完成认证。

---

## 二、支持的硬件

| 项目 | 值 |
|---|---|
| USB VID | `0x1314`（带 `0xff` vendor class 的设备也会被识别） |
| 常见 PID | `0x1520` / `0x1521` / `0x1522` / `0x1500` / `0x1501` |
| 典型型号 | CarlinKit CPC200-CCPA / CPC200-U2W / U2AC / A15W |
| 连接方式 | USB **Host**（手机/车机当主机，棒子插上） |

> 有线 CarPlay 棒子（只做 USB 直连的）没有 MFi 芯片，跑不了；需要**无线 CarPlay** 那类
> 带 Wi-Fi 的棒子，它内部才有认证芯片。

---

## 三、用它

1. 装 `FFCar-x.y.z.apk`（Android 7.0 / API 24 以上，需要 USB Host，手机 OTG 或车机 USB 口）。
2. 棒子插上 → 系统弹 USB 授权 → 允许。
3. App 自动开会话：`已连接棒子，正在启动 CarPlay…` → iPhone 在「设置 → 通用 → CarPlay」
   里选中 `FFCar`。
4. 画面出来即成功；底部浮条是车机侧控制键（主页 / Siri / 返回 / 播放 / 上一首 / 下一首 /
   夜间 / 设置）。

无棒子时界面会显示 USB 设备扫描结果和实时日志，方便排查（权限、占用、VID 不对）。

---

## 四、已实现

- **USB 传输层**：16 字节头帧协议（magic `0x55AA55AA` + 长度 + 类型 + 类型取反），
  读写都按 16 KB 分块（Android `bulkTransfer` 单次上限）。
- **会话初始化**：DPI / 分辨率 / 帧率 / 单包上限 / iBox 版本 / 手机工作模式 / 夜间模式 /
  左右舵 / 充电模式 / 盒子名 / 会话 JSON / Wi-Fi 频段 / 麦克风来源 / 音频传输模式，
  1 秒后 `wifiConnect`，之后 2 秒一次心跳。
- **视频**：`0x06` → 剥 20 字节头 → 归一化成 Annex-B → 抽 SPS/PPS 当 csd → MediaCodec
  硬解 → SurfaceView，按画面比例缩放不拉伸。
- **音频**：`0x07` → decodeType 映射 7 种采样率/声道组合 → AudioTrack 流式播放；
  单字节负载是开始/停止指令。
- **触摸**：`0x05`，归一化 0..10000，动作码 14/15/16，坐标按视频显示区域换算。
- **麦克风**：16 kHz 单声道 20 ms 一包上行（decodeType 5 / audioType 3），Siri 与通话可用。
- **控制**：Siri(5) / 主页(200) / 返回(106) / 播放暂停(203) / 上一首(205) / 下一首(204) /
  夜间(16/17)。
- **车机适配**：强制横屏、全屏沉浸、常亮、通电自启、USB 插入自启、分辨率/DPI 可调并持久化。

协议细节见 [docs/PROTOCOL.md](docs/PROTOCOL.md)，数据流与线程模型见
[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)，为什么不能纯软件见
[docs/WHY-NOT-PURE-SOFTWARE.md](docs/WHY-NOT-PURE-SOFTWARE.md)。

---

## 五、构建

不依赖 Gradle（本机没有可用的 Gradle/AGP 缓存），直接用 SDK 工具链：

```powershell
# 需要 JDK 17+、Android SDK（platform 34 + build-tools 34.0.0）
powershell -ExecutionPolicy Bypass -File build.ps1
# 产物：out/FFCar-1.0.0.apk（已用 signing/ffcar.jks 签名，密码 ffcar2024）
```

流程：`aapt2 compile` → `aapt2 link` → `javac` → `d8` → 塞 `classes.dex` → `zipalign`
→ `apksigner`。

**踩过的坑（写在这里省得再踩）**：

- `build-tools 34.0.0` 的 `d8` 解析**带 `access$` 合成方法的非静态内部类**会抛
  `NullPointerException: Cannot invoke "String.length()"` 并中止。所以
  `UsbReceiver` / `SurfaceCallback` 写成了顶层类；
- `javac` 不能用 `-bootclasspath android.jar`，否则 `LambdaMetafactory` 缺失导致 lambda
  编译不过；用 `-classpath android.jar`，让 `d8` 负责 desugar；
- `powershell` 5.1 读写含中文的 `.ps1` 会按 ANSI 解析，`build.ps1` 里只用 ASCII。

---

## 六、已知限制（重要）

- **没有在真机上跑过**：本仓库是在没有 CarPlay 硬件、也没有模拟器的环境里写出来的，
  协议对照 [node-CarPlay](https://github.com/rhysmorgan134/node-CarPlay) 的实现逐字段实现，
  但**未经真实棒子验证**。第一次接硬件时请把日志发出来，我按日志修。
- 个别固件把一帧切成多个 `0x06` 消息下发；当前实现按「一条消息一个完整 access unit」
  喂解码器，若出现花屏/卡顿，需要补一个按 `flags` 的分片重组缓冲。
- 回声消除没做：通话时建议用棒子的麦克风（设置里 `micFromBox`）而不是车机麦克风。
- 没有前台服务：App 退到后台会话继续，但系统可能在低内存时回收；车机场景建议
  保持前台。

---

## 七、许可

MIT。协议常量来自公开的社区逆向工程成果，代码为新写。
