# 直连模式（不需要棒子）

目标：iPhone 走 Wi-Fi 直连这台车机，不经过任何外接硬件。

## 已经写好的部分

| 环节 | 状态 | 代码 |
|---|---|---|
| Bonjour 广播 `_airplay._tcp`（deviceid / features / model / pk） | ✅ | `airplay/Bonjour.java` |
| RTSP/HTTP 同端口服务（7000） | ✅ | `airplay/AirPlayReceiver.java` |
| `GET /info` 能力表（plist） | ✅ | `airplay/InfoPlist.java` |
| `OPTIONS / ANNOUNCE / SETUP / RECORD / TEARDOWN / SET_PARAMETER` | ✅ | `airplay/RtspConnection.java` |
| 视频 RTP 拆包（单 NAL / STAP-A / FU-A → Annex-B） | ✅ | `airplay/RtpStream.java` |
| H.264 → MediaCodec → SurfaceView | ✅（复用棒子模式的解码器） | `media/VideoDecoder.java` |
| 音频 RTP → AudioTrack | ⚠️ 通路在，AAC/ALAC 解码没接 | `media/AudioPlayer.java` |

## 还差的四块（按卡住顺序）

1. **`POST /fp-setup`（FairPlay）**
   收到后要跑 Apple 的 FairPlay 握手算法，返回 16 字节头 + 数据块，之后 `SETUP` 的
   `rsaaeskey` / `aesiv` 才能解开。这是 Apple 闭源算法，公开实现（如
   `objevovat/fairplay-sap-core-*`）也需要预置密钥表。
   FFCar 现在返回占位应答并打日志 —— iPhone 会在这里中止。

2. **`/pair-setup`、`/pair-verify`（配对）**
   需要 Ed25519/curve25519 的长期身份密钥对。协议帧格式简单，但配对数据要和 MFi
   材料绑定，否则后续 iAP2 认证对不上。

3. **iAP2 over Bluetooth（CarPlay 的入口）**
   无线 CarPlay 不是从 AirPlay 开始的：iPhone 先连车机蓝牙，走 RFCOMM iAP2（服务记录
   `Wireless iAP`，UUID `00000000-deca-fade-deca-deafdecacaff`），车机把 Wi-Fi 名称/密码
   通过 `0x5703` 送过去，手机加入热点后才开始 AirPlay 会话。
   这块没写：`airplay/` 目录里没有 Bluetooth 相关代码。

4. **MFi 认证材料**
   iAP2 的 identification / auth-setup 阶段要有 `MFi` 身份（证书链 + 私钥或芯片）。
   没有材料，前面三块全对也过不去。见 `MfiIdentity`。

## 材料放哪

FFCar 不附带任何认证材料。两种放法：

```bash
# 1) 应用私有目录（推荐，随时可换）
adb push identity.bin /data/data/com.ffcar/files/mfi/identity.bin
#   需要 root 或 run-as；没有 root 时用 2)

# 2) 自建构建时打进 assets
cp identity.bin app/src/main/assets/mfi/identity.bin
powershell -File build.ps1
```

启动直连模式时日志会打印材料来源；没有材料会明确显示在状态栏。

## 为什么这块不能「凭代码绕过」

CarPlay 接收端的三件事里，两件是密码学问题，不是工程问题：

- 设备身份（MFi 证书链）—— Apple 签发，不可伪造；
- 内容密钥（FairPlay）—— Apple 的算法 + 密钥表。

所以任何「纯软件免 dongle」的实现，本质上都是**带着某份认证材料在跑**。
DiPlay / xcertplay 的 APK 里就打包了这类材料（上游 README 自己写明"APK 含有可提取的
实验性配件认证材料"，且"仓库中没有该认证材料"）。
