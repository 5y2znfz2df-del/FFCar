# 架构

## 数据流

```
                       ┌──────────── main thread ────────────┐
 UsbDevice             │ MainActivity                        │
   │                   │  ├─ SurfaceView ──► VideoDecoder    │
   ▼                   │  ├─ TouchOverlay ──► Session.touch  │
 UsbDeviceConnection   │  ├─ 底部浮条 ──────► Session.command│
   │  bulk IN/OUT      │  └─ 日志/状态                        │
   ▼                   └───────────────▲─────────────────────┘
 DongleDriver ──(packet)──► Session ────┘ 回调都 post 到主线程
   │ 读线程 + 心跳线程        │
   │                        ├─► VideoDecoder  (单线程 Executor)
   │                        ├─► AudioPlayer   (AudioTrack)
   │                        └─► Microphone    (AudioRecord)
   ▼
 16 字节头 + 负载
```

## 线程

| 线程 | 干什么 | 注意 |
|---|---|---|
| `ffcar-usb-read` | 阻塞读头和负载，校验 magic / 类型取反 | 连续 6 次读失败判定掉线并回调 |
| `ffcar-heartbeat` | 每 2 秒发 `0xAA` | 与读线程分离，写失败只打日志 |
| `videoWorker` | 单线程跑 `VideoDecoder.feed` | 解码不能占主线程，否则 30fps 掉帧 |
| `ffcar-mic` | `AudioRecord.read` 20 ms 循环 | 只在指令 1 或按钮触发时启动 |
| 主线程 | UI、Surface 回调、所有状态回调 | 驱动层的回调都 `post` 到这里 |

## 关键类

| 文件 | 职责 |
|---|---|
| `core/Proto.java` | 帧头编解码、消息类型与指令常量、LE 工具 |
| `core/Messages.java` | 上行报文构造（Open / Command / Touch / Audio / SendFile / BoxSettings…） |
| `core/DongleDriver.java` | USB 打开、claim 接口、分块读写、初始化序列、心跳、错误计数 |
| `core/DongleConfig.java` | 分辨率/帧率/DPI/夜间/左右舵/麦克风来源，`sanitize()` 对齐到 16 倍数 |
| `Session.java` | 一次会话的总装：分发下行包、驱动解码/播放/录音、上报 UI |
| `media/VideoDecoder.java` | Annex-B 归一化、SPS/PPS 提取、MediaCodec 同步解码到 Surface |
| `media/AudioPlayer.java` | decodeType → 采样率/声道，AudioTrack 流式写 |
| `media/Microphone.java` | 16k 单声道 PCM 采集，20 ms 一包 |
| `TouchOverlay.java` | 触摸归一化 + 动作码换算 |
| `MainActivity.java` | UI、USB 授权、设备扫描、设置持久化、画面比例适配 |
| `UsbReceiver.java` / `SurfaceCallback.java` | 顶层类，绕开 d8 对内部类的解析缺陷 |

## 一次会话的生命周期

1. `USB_DEVICE_ATTACHED` → `UsbReceiver` → `isDongle()` → `requestPermission`
2. 授权回调 → `connect()` → `DongleDriver.open()`（claim interface 0，找 bulk IN/OUT）
3. `startSession(cfg)` 按固定顺序灌 11 条配置 + 1 秒后 `wifiConnect`，心跳启动
4. 棒子回 `0x01` → 拿到 w/h → `layoutVideo()` 摆正比例、隐藏引导面板
5. `0x06` 视频包持续到达 → 抽 SPS/PPS → MediaCodec → Surface
6. `0x02` 手机插入 → 状态栏显示 `iPhone / CarPlay`
7. 拔出 / 读失败 → `teardown()` → 停止解码、释放音频、显示日志

## 为什么解码器懒启动

棒子只在关键帧请求后补发 IDR，而且第一包一定是内嵌 SPS/PPS 的 IDR。所以在第一帧到达时
才 `createDecoderByType`，顺便把扫到的 SPS/PPS 塞进 `csd-0/csd-1`；解码器异常时整条链路
会 `release()` 后带同一帧重建，避免黑屏卡死。
