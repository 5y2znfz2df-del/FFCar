# receiver/ —— 免棒子引擎的落点

这个目录**不存第三方代码**。构建时把引擎 clone 进来：

```bash
git clone --depth 1 https://github.com/shihabal3amri/DiPlay.git receiver/DiPlay
```

引擎是 [DiPlay](https://github.com/shihabal3amri/DiPlay)（内核 `shilapi/xcertplay`），
GPLv3，14k+ stars，实现了完整 iAP2 / MFi / AirPlay 会话 —— 也就是"不插棒子"的那条腿。

FFCar 自己不碰它的代码：只做两件事

1. 检测 `com.shilapi.xcertplay` 是否已安装，装了就把直连会话交给它（`MainActivity.launchEngine`）；
2. 提供 `.github/workflows/build-receiver.yml`，在 CI 里用 JDK 25 + SDK 37 把它编出来。

## 为什么不在本仓库内构建

引擎需要 Gradle 9.5 + JDK 25 + SDK platform 37 + Maven 依赖，本机没有这些缓存也没有到
Maven 的网络；CI 有。所以：本地出 FFCar 的 APK，引擎的 APK 交给 Actions。
