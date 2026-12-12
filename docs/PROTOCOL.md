# 线协议

对象：无线 CarPlay 棒子（CarlinKit / AutoKit / U2W 系列）的 USB 透传协议。
FFCar 侧实现见 `app/src/main/java/com/ffcar/core/`。

数据全部**小端序**。

## 1. 帧格式

```
偏移  长度  含义
 0     4   magic = 0x55AA55AA
 4     4   payload 长度（字节）
 8     4   消息类型
12     4   类型取反（~type），用于校验
16     n   payload
```

校验规则：`readU32(12) == (~readU32(8)) & 0xFFFFFFFF`。

## 2. 消息类型

| 值 | 名称 | 方向 | 说明 |
|---|---|---|---|
| `0x01` | Open | ↑ 下发 | 开启会话：w/h/fps/format/packetMax/iBox/phoneMode，各 4 字节 |
| `0x01` | Opened | ↓ 回报 | 棒子确认：width/height/fps/format/packetMax/iBox/phoneMode |
| `0x02` | Plugged | ↓ | 手机插入：`u32 phoneType`（+ 可选 `u32 wifi`） |
| `0x03` | Phase | ↓ | 会话阶段 `u32` |
| `0x04` | Unplugged | ↓ | 手机断开，无 payload |
| `0x05` | Touch | ↑ | `u32 action` + `u32 x` + `u32 y` + `u32 flags`，x/y 为 0..10000 |
| `0x06` | VideoData | ↓ | `u32 w, h, flags, length, unknown` + H.264 数据（自偏移 20 起） |
| `0x07` | AudioData | ↓/↑ | `u32 decodeType` + `f32 volume` + `u32 audioType` + 数据 |
| `0x08` | Command | ↓/↑ | 4 字节指令值 |
| `0x09` | LogoType | ↑ | `u32`（1 = Home 键，2 = Siri） |
| `0x0a` | BluetoothAddress | ↓ | ASCII |
| `0x0c` | BluetoothPIN | ↓ | ASCII |
| `0x0d` | BluetoothDeviceName | ↓ | ASCII |
| `0x0e` | WifiDeviceName | ↓ | ASCII |
| `0x0f` | DisconnectPhone | ↑ | 断开手机会话（棒子保持打开） |
| `0x12` | BluetoothPairedList | ↓ | ASCII |
| `0x14` | ManufacturerInfo | ↓ | `u32 a` + `u32 b` |
| `0x15` | CloseDongle | ↑ | 关闭棒子 |
| `0x17` | MultiTouch | ↑ | 每指 `4×u32`：x/y 为 float，action/id 为 u32 |
| `0x18` | HiCarLink | ↓ | ASCII |
| `0x19` | BoxSettings | ↑/↓ | JSON：`mediaDelay / syncTime / androidAutoSizeW / androidAutoSizeH` |
| `0x2a` | MediaData | ↓ | `u32 mediaType`（1 元信息 JSON，3 专辑封面）+ 数据 |
| `0x99` | SendFile | ↑ | 写棒子内部文件，见下 |
| `0xaa` | HeartBeat | ↑ | 无 payload，2 秒一次 |
| `0xcc` | SoftwareVersion | ↓ | ASCII |

## 3. 指令值（`0x08` 的 payload）

| 值 | 名称 | 值 | 名称 |
|---|---|---|---|
| 1 | startRecordAudio | 16 | enableNightMode |
| 2 | stopRecordAudio | 17 | disableNightMode |
| 3 | requestHostUI | 22 | audioTransferOn |
| 5 | siri | 23 | audioTransferOff |
| 7 | mic（车机麦克风） | 24 | wifi24g |
| 12 | frame（请求关键帧） | 25 | wifi5g |
| 15 | boxMic（棒子麦克风） | 100/101 | left / right |
| 104/105 | selectDown / selectUp | 106 | back |
| 113/114 | up / down | 200 | home |
| 201/202/203 | play / pause / playOrPause | 204/205 | next / prev |
| 300/301 | acceptPhone / rejectPhone | 500/501 | requestVideoFocus / releaseVideoFocus |
| 1000 | wifiEnable | 1002 | wifiConnect |

## 4. `0x99` 写文件

```
u32 文件名长度（含结尾 NUL）
    文件名 + NUL（ASCII）
u32 内容长度
    内容
```

棒子内部常用路径：

| 路径 | 内容 |
|---|---|
| `/tmp/screen_dpi` | u32 DPI |
| `/tmp/night_mode` | u32 0/1 |
| `/tmp/hand_drive_mode` | u32 0=左舵 1=右舵 |
| `/tmp/charge_mode` | u32 0/1 |
| `/etc/box_name` | 字符串，CarPlay 里显示的名字 |
| `/etc/airplay.conf` | 文本，含 `name/model/oemIconLabel` 等 |
| `/etc/oem_icon.png` | 图标 256×256 |

## 5. 开启会话的顺序（照抄 node-CarPlay，实测有效）

```
SendNumber(dpi,        /tmp/screen_dpi)
SendOpen(w, h, fps, format=5, packetMax=49152, iBox=2, phoneMode=2)
SendBoolean(nightMode, /tmp/night_mode)
SendNumber(hand,       /tmp/hand_drive_mode)
SendBoolean(true,      /tmp/charge_mode)
SendString(boxName,    /etc/box_name)
SendBoxSettings(json)
Command(wifiEnable=1000)
Command(wifi5g=25 或 wifi24g=24)
Command(mic=7 或 boxMic=15)
Command(audioTransferOff=23)
── 1000 ms 后 ──
Command(wifiConnect=1002)
─────────────────
HeartBeat 每 2000 ms
```

## 6. 音频 decodeType

| decodeType | 采样率 | 声道 |
|---|---|---|
| 1 / 2 | 44100 | 2 |
| 3 | 8000 | 1 |
| 4 | 48000 | 2 |
| 5 | 16000 | 1 |
| 6 | 24000 | 1 |
| 7 | 16000 | 2 |

负载长度为 12 时是「纯指令」（12 + 1 字节），13 字节时最后一字节是音频指令：
1 开始输出、2 停止输出、4/5 通话、6/7 导航、8/9 Siri、10/11 媒体、12/13 提示音。

## 7. 麦克风上行

`0x07`，payload = `u32 decodeType(5)` + `f32 volume(0)` + `u32 audioType(3)` + PCM。
16 kHz / 单声道 / 16 bit LE / 20 ms 一包（640 字节）。

## 8. 触摸

`0x05`：`u32 action`（14 按下 / 15 移动 / 16 抬起）+ `u32 x` + `u32 y` + `u32 0`。
x、y = 归一化坐标 × 10000，相对**手机画面**，不是屏幕。
FFCar 把视频层摆成正确宽高比后直接除控件尺寸，所以不会偏。
