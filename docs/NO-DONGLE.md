# 免棒子打法

一句话：**免棒子 = 完整 iAP2/AirPlay 栈 + 一份认证材料。** 栈可以开源，材料不可能开源。
所以这个仓库把两件事分开：

- 栈 → [DiPlay](https://github.com/shihabal3amri/DiPlay)（GPLv3，14k★，内核 `shilapi/xcertplay`）；
- 材料 → 你自己放，FFCar 不附带、不下载、不生成。

FFCar 自己的 `airplay/` 包是同一套协议的教学实现（Bonjour / RTSP / `/info` / RTP 拆包），
用来读协议、看卡点；真正能出画面的是引擎。

## 三步

### 1. 出引擎的 APK（CI）

仓库里点 **Actions → build-receiver → Run workflow**（`engine_ref` 填 `main` 或某个 tag）。
CI 会：

1. clone DiPlay 到 `receiver/DiPlay`（不进 git）；
2. 装 JDK 25 + SDK platform 37 + build-tools 36；
3. `./gradlew :mobile:assembleDebug`；
4. 把 APK 作为 artifact 上传。

要带认证材料的独立版，把材料打成 tar.gz、base64 后塞进仓库 Secret
`DIPLAY_AUTH_ASSETS_TARBALL`，workflow 会解到 `$DIPLAY_AUTH_ASSETS_DIR` 再构建。
**不要**把材料提交进 git。

### 2. 装

```bash
adb install -r diplay-*.apk     # 引擎
adb install -r FFCar-1.1.1.apk  # FFCar
```

### 3. 用

FFCar 里点「直连模式」：

- 检测到 `com.shilapi.xcertplay` → 直接把会话交给引擎（日志：`已启动 DiPlay 引擎`）；
- 没装 → 用 FFCar 内置的 `airplay/` 骨架，能应答 `/info`、能收 RTP，但没有材料时
  iPhone 会在 FairPlay 那一步断，日志会写明。

车机侧还要开的：Wi-Fi 热点（或连同一个路由）、蓝牙配对 iPhone。引擎自带这两块的引导。

## 为什么 FFCar 不直接把引擎编进 APK

1. **工程量**：引擎是 1000+ 个 Kotlin 文件、7.8 MB 源码，需要 Gradle 9.5 / JDK 25 / SDK 37，
   本机的 Android SDK 只有 platform 34 + build-tools 34，也没有 Maven 网络；
2. **许可**：GPLv3。编进同一个 APK，FFCar 整体就得转 GPLv3 —— 目前是 MIT，交给你决定；
3. **材料**：编进去也还是缺认证材料，结局一样。

## 诚实边界

- 没有认证材料，这套东西和 DiPlay 官方 APK 一样：能配对到一半，出不了画面。
  材料只能来自 Apple 授权渠道或你自己的已授权设备，我不能也不会提供获取方式。
- FFCar 的 `airplay/` 骨架**没有**实现 `/pair-setup`、`/pair-verify` 的密码学，和
  `fp-setup` 的 FairPlay 协商；它只保证"能被发现、能应答、能收流、卡点可见"。
- 引擎的 APK 由 CI 产出，我没有在本机验证过它能编过 —— 第一次跑 Actions 若红，
  把日志发我，我改 workflow。
