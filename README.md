# 九号固件写入器

Android BLE 固件写入工具（开发者测试版），面向九号电动车的仪表控制器、彩屏控制器、电机控制器和 ECU/中控。

> **仅供开发者测试，非九号官方软件。** 本应用不验证固件的签名、真伪或车型适配性。
> 写入未确认固件可能导致控制器变砖，甚至失去动力或安全功能。仅限本人车辆、封闭场地、可恢复的设备。
> 每次写入都需要两次独立勾选确认。

当前版本：**1.2.3 (105)**

- 仓库：https://github.com/nailongtangwang-67/NinebotFirmwareWriter
- 下载：https://github.com/nailongtangwang-67/NinebotFirmwareWriter/releases/latest

## 功能

- **固件写入**
  - 电机控制器 MCU：board `0x02`，`trans_mode=2`
  - 仪表控制器 DIS：board `0x01`，`trans_mode=1`
  - 彩屏控制器 TFT：board `0x23`，`trans_mode=5`，`IAP BEGIN` 携带长度 + 16B MD5
  - 中控 / VCU ECU：board `0x09`，`trans_mode=2`，`reset=false`（协议由官方 App 配置推导，未实车验证）
- **自定义固件**：从系统文件选择器导入 `.bin`，显示大小与 SHA-256，之后进入两次勾选确认。
- **内置原厂回退**：来自 [EVWD1337/NinebotDebug](https://github.com/EVWD1337/NinebotDebug) v2.9.2 的 15 个车型方案。
  - 14 个 DIS 原厂/兼容回退文件（含 MZ3 30 原厂）
  - 6 个车型方案的 TFT 原厂文件
  - 18 个内置文件均按仓库 SHA-256 校验
- **内置 MZ3 30 闪骑 MCU 原厂回滚**：`assets/mcu/MZ3_30_Flash_MCU_1811_Z0JKB1926GFA0799.bin`
  （Version 1811，PN `Z0JKB1926GFA0799`，121,920B，SHA-256 `FE5A5083…4144`，checkCode `63623641`）
  - `McuStockActivity` 专属页面；**仅允许 SN 前缀 4LDB（MZ3 30 闪骑）** 写入，4LDA 标准版会被门禁拒绝
  - 两次勾选确认；board 2 / trans_mode=2；未经实车写入验证，**不适用于标准版**
- **无灯效页面**：本 app 只做固件写入/原厂回退。

## 救砖边界

- 本 app 的“救砖”是 **BLE IAP 原厂回退**，不是 BootROM / 深砖救砖。
- 只有相关控制器仍会广播、可连接、可完成 Encryption2 认证时才能写回原厂文件。
- 如果仪表/彩屏/中控已不广播或无法认证，本 app 无法通过蓝牙恢复。
- `F2Z_DIS_v865_rescue.bin` 是 F2z 110 的兼容 DIS 包，不是通用救砖包。

## 项目结构

```
src/       Android Java 源码（BLE 会话、IAP 状态机、各写入页面）
res/       图标、主题、颜色
assets/    内置固件资产（dis / rescue / mcu）
tests/     JVM 协议模拟测试（包含 DIS、TFT、MCU、ECU)
docs/      ECU/VCU 协议取证等文档
AndroidManifest.xml
build_apk.py
proguard-rules.pro
```

## 构建

需要 JDK 17、Android build-tools（aapt2 / d8 / apksigner / zipalign）和 android.jar。
公开版 `build_apk.py` 不含任何签名密钥；工具链与签名材料通过环境变量传入：

```powershell
$env:XFW_TOOLS       = "C:\path\to\tools"          # 默认包含 jdk17 等子目录时可省略
$env:XFW_JDK         = "C:\path\to\jdk17"
$env:XFW_BUILD_TOOLS = "C:\path\to\build-tools34\android-14"
$env:XFW_ANDROID_JAR = "C:\path\to\platform33\android-13\android.jar"
$env:XFW_KEYSTORE    = "C:\path\to\your-release.jks"
$env:XFW_KEY_ALIAS   = "your-key-alias"
$env:XFW_KEY_PASSWORD= "your-keystore-password"

python build_apk.py
```

不要把 keystore、别名或密码提交到仓库。`signing/`、`dist/`、`build/` 已在 `.gitignore` 中。
也可以用 Android Studio 自行导入源码；本仓库只提供 framework-only 的 `build_apk.py` 构建脚本。

## 测试

`tests/` 是 JVM 协议模拟测试，不连接真实车辆。测试包括：

- DIS board 1：逐包 ACK、CRC、reset；错误状态停止
- TFT board 0x23：MD5 BEGIN、responsePacketCount 批量 ACK、128B、CRC/reset
- MCU board 2：trans_mode 2、补零、索引 ACK
- ECU board 9：trans_mode 2、128B 补零、索引 ACK、CRC、不发送 reset

## 许可

- 本项目源码：MIT，见 [LICENSE](LICENSE)。
- RideCurrent：Apache License 2.0，见 `LICENSE-RideCurrent-Apache-2.0.txt`。
- NinebotDebug：MIT，Copyright (c) 2026 ReaWork，见 `LICENSE-NinebotDebug-MIT.txt`。
- 详见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)。
- `assets/rescue` 与 `assets/dis` 的固件文件来源于 NinebotDebug；`assets/mcu` 为官方 OTA 导出包。其权利属于原权利人，不属于本项目 MIT 许可；见 [FIRMWARE_ASSETS_NOTICE.md](FIRMWARE_ASSETS_NOTICE.md)。

Ninebot 及相关商标属于其各自权利人；本项目与其无关联。
