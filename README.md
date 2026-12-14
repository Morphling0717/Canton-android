# 歌匣遥控 · Canto Android

**纯原生 Kotlin + Jetpack Compose** 打造的歌匣（Canto / FireflyStage）无线局域网控制台与 **120Hz 无线舞台提词器**。

## 核心原生特性

- **双雷达零配置局域网发现 + 原生扫码配对**：UDP `:29581` 广播 + Android `NsdManager` (`_canto-remote._tcp.`) + `canto.local` 多重自动探测，配合 **CameraX + ML Kit** 暗房扫码配对与 **Android Keystore AES-256-GCM** 加密会话（支持电脑 DHCP 换 IP 后自动无缝寻回）。
- **AGSL GPU 实时流体背景（Android 13+）**：OKLab 专辑封面 3 色提取直连 `RuntimeShader`，随 Rust 主机 FFT 低频/人声能量在 GPU 上 120Hz 呼吸脉动，并支持 Nocturne 暗夜丝绒 ↔ Playbill 温润戏单指尖墨波切换。
- **3D 陀螺仪视差黑胶歌匣 & X 轴线性马达声学触觉**：倾斜手机呈现金属微光折射与黑胶浮雕，每次调谐、推子吸附、黑胶落袋都触发定制 `VibrationEffect.Composition` 物理反馈。
- **120Hz 原生 `Canvas` 卡拉 OK 舞台提词器**：本地反抖动 PLL 时钟 + NTP 3 连发测距，支持逐字流金扫光、日语 `<ruby>` 振假名同步高亮、超过 4 秒间奏 3-2-1 倒计时点、**强制横屏锁定**、**左缘专属亮度滑轨**、双指缩放、双击播停、OLED 纯黑与镜像翻转。
- **系统级深度融合**：`ForegroundService` + `MediaSessionCompat` 锁屏/通知栏/蓝牙耳机媒体控制，以及**手机实体音量键直接遥控电脑主机音量**。
- **全功能 01～04 完整对等**：
  - `01 台前`：主控（歌匣、120Hz VU 电平表、进度/音量推子、BV 倍速/清晰度/重同步、队列/自动连播模式）、队列（右滑顶置/左滑移除、专辑池、已唱历史）、电传弹幕与拉黑、跳线（WASAPI 声卡切换、OBS 16:9 闸门、外部捕获状态）。
  - `02 点播`：10 源短波调谐盘（含 B站影播音/影双模式）、外部歌单链接自动雷达导入、抛物线飞翔黑胶动效。
  - `03 曲目册`：3D 透视 2×2 黑胶书架、空闲轮播开关、网易云日推同步、完整增删改查与册内检索。
  - `04 放映室`：CH-01～CH-05 可折叠实时微缩 OBS 监看器、18 种 Folia 35mm 胶片全屏特效选盘、主机字体选择器与单飞串行配置同步。

## 本地构建

需要 **JDK 17** 与 Android SDK (`compileSdk = 36`, `minSdk = 26`)：

```powershell
./gradlew testDebugUnitTest lintDebug assembleDebug assembleRelease
```
