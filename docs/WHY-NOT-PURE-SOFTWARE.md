# 为什么「纯软件移植 CarPlay」做不到

这份文档把边界讲清楚，省得后面反复试错。

## 结论

iPhone 认的是**认证**，不是功能。接收端必须同时具备：

1. **MFi 认证协处理器**（Apple 授权芯片/密钥）—— 用于 iAP2 认证握手；
2. **FairPlay 解密模块** —— 用于音视频内容密钥；
3. **CarPlay 协议栈** —— AirPlay 会话、H.264/HEVC 传输、HID 触摸回传、音频上下行。

1 和 2 是硬件 + 授权，Apple 不对外提供，也不允许软件模拟。所以：

- **零售 iPhone + 纯软件 App = 连不上**，不管协议写得多完整。
- 能跑通的只有三条路：Apple 授权的车机（芯片在车里）、车规棒子（芯片在棒子里）、
  以及拿**开发用 MFi 身份**的实验室实现（零售 iPhone 会拒绝）。

## 开源界的现状

| 项目 | 做了什么 | 到什么程度 |
|---|---|---|
| [steelbrain/carplay](https://github.com/steelbrain/carplay) | Rust 写的无线 CarPlay 接收端，Linux/Android 都能跑 | 全流程实现（iAP2、AirPlay、H.264、音频、触摸），但**内置的是开发 MFi 身份**，其文档明说零售 iPhone 在 iAP2 认证阶段拒绝；且 Android 端要 NDK + `cargo-ndk` 交叉编译 |
| [catplay-labs/catplay](https://github.com/catplay-labs/catplay) | 收发双向的完整 CarPlay/AirPlay/HomeKit/MFi/iAP2 实现 | 面向嵌入式 Linux，需要 MFi 材料 |
| [ztecjo/nexuscp](https://github.com/ztecjo/nexuscp) | 车机上的 CarPlay 接收端（GPL） | 依赖车机自带的离线 MFi |
| [shilapi/xcertplay](https://github.com/shilapi/xcertplay) | 用**车机板载 MFi 芯片**或 CH341 做 CarPlay | 结论一致：没芯片就没认证 |
| [ludwig-v/wireless-carplay-dongle-reverse-engineering](https://github.com/ludwig-v/wireless-carplay-dongle-reverse-engineering) | 棒子固件与协议逆向 | 证明棒子内部完成 MFi，主机侧只需解私有协议 |
| [rhysmorgan134/node-CarPlay](https://github.com/rhysmorgan134/node-CarPlay) | 主机侧棒子协议（Node/TS） | FFCar 的线协议对照实现 |

## 所以 FFCar 选的是第四条路

把「认证」这件事留在 Apple 授权的硬件里，App 只做主机侧：

```
iPhone ──Apple 私有协议──► [MFi 芯片 + 认证] ──H.264/音频/触摸──► FFCar
                           棒子内部完成                      纯软件，可开源
```

这条路的所有代码都可以合法开源，因为它**不包含任何 Apple 的二进制、密钥或破解**，
也不需要越狱 iPhone。代价是用户得买一个棒子（¥100–300）。

## 如果将来想上纯软件

唯一的技术路径是走 MFi 授权（企业向 Apple 申请），拿到身份后把
[steelbrain/carplay](https://github.com/steelbrain/carplay) 的 Rust 核心用 NDK 编成
`libcarplay_android.so`，替换 FFCar 的 `DongleDriver` 这一层：

- `Session` 之上不用改（视频解码、音频、触摸、UI 全是现成的）；
- 需要新增：`CarPlayTransport` 接口 + JNI 桥；
- 工作量主要在 Rust 交叉编译与 JNI 生命周期，协议本身不必重写。

这也是为什么 FFCar 把传输层收在 `core/DongleDriver` 一个类里 —— 换后端时只动这一处。
