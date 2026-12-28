# 九号 Mz3 中控/VCU（ECU）协议提取（官方 App 反编译）

日期：2026-12-28。只读拆包分析，**未实车写入 ECU**。

## 结论（可确认的）

- 中控对应官方字段 `ecu` / `ECU`。`rEcuV` 读出中控版本 `ecu_v`，`rECUPN` 读 PN。
- Mz3（`server_id=14372`、`hardware_id=4372`、`host_key=ebike`）的
  `backup_config.json` `/searchConfig/0/detail/supports_devices/125` modules 表：

  ```json
  {"s_id":"9","name":"ecu","r_id":"9"}
  ```

  同一 Mz3 modules 表还有 `dis s_id=1`、`mcu s_id=2`、`tft s_id=35`、`fl-apl s_id=34`。
  因此中控命令目标的 sendId/receiveId 都是 **9（0x09）**。
  该设备的 `comm_module=ble`，`ble_protocol=2`，`encrypt=2`，`model=motor`。
- 官方 `BoardTypes.ECU = "ecu"`；`BoardConfig` 的 JSON 字段就是 `s_id`/`r_id`；
  `DynamicDevice.onInitSupportBoards()` 用 `new Board(name, sendId, receiveId)`
  把这些数字建为板级目标。
- 官方 Mz3 动态配置
  `Mz3 动态配置 device_firmware_update_v2.json`
  的 `strategy.modules` 中：

  ```json
  {"name":"ecu","reset":false,"update_priority":9,"reset_priority":1}
  ```

  即 **ECU 没有显式 trans_mode、没有显式 iap_len、reset=false**。
- 同一配置 `view`/`queue` 明确在更新前读 `rEcuV`、`rECUPN`；
  `/iot_ota/ota/get-last-firmware` 的 `parts` 中包含
  `{"part_type":"ECU","version":"$ecu_v","pn":"$ecu_pn"}`。
- `DeviceProviderImpl` 约 2189–2195 行：策略未给 `translateMode` 时，
  `DynamicDeviceModels.MOTOR.matchs(config) ? 2 : 1`。Mz3 配置 `model="motor"`，
  所以 ECU 的缺省 trans_mode 推定为 **2（INDEX_CHECK）**。
- `FwUpdateStrategyConfig.ModulesConfig.iapLen` 默认
  `FileTransferHelper.IAP_LENGTH` = **128**。
- `Firmware.needMakeUp()`：trans_mode 1/2 都会末端补零到 128 B。
  `checkIndex()`：trans_mode 2 会检查 ACK 的 successIndex。
  `FirmwareUpdater` trans_mode 2 路径写每包 `index=chunkIndex&0xFF`、等 ACK 成功索引；
  CRC 为 `~sum(unsigned plain bytes)`（4B little-endian）。
- `DynamicFirmwareUpdater` 把 `firmware.isNeedReset()` 传给 IAP；
  `FirmwareUpdater` 结束只有该值为真才发 `IAP RESET`。
  Mz3 ECU 的 `reset=false`，所以 **ECU 写完 CRC 后不发送 0x0A reset**。
- 没有发现 trans_mode=2 之外的 MD5 BEGIN；没有 MD5（MD5 只用于 trans_mode=5 的 TFT）。
  因此按配置推导出 ECU 的 IAP 为：board=0x09 / trans_mode=2 / iap_len=128 补零 /
  索引 ACK / CRC / 不 reset。

## 实现

- 新文件 `EcuFirmwareIap.java`：board=9 的请求帧/ACK 解析（response frame 字节顺序为
  `5A A5 len board 3E cmd result successIndexLE`）。
- `VehicleSession.startEcuFirmware()`：独立于 MCU/DIS/TFT 的 Step.ECU；
  trans_mode 2 流程；成功后不发送 reset。
- `EcuFirmwareActivity`：自定义 `.bin` 导入、SHA-256 展示、两次勾选确认、进度。
- JVM 测试 `SessionSimulationTest.testEcuFirmwareFlow`：
  300B -> 3×128B 补零包、CRC、确认发送包索引；**验证未发送 reset**。

## 未能验证/仍缺的

- 没有官方 Mz3 ECU 固件样本 / PNG / verify_code / 云端 get-last-firmware 响应；
- 不能验证 ECU 固件是不是裸 `Firmware` 明文，还是另有容器；
- 不能验证板 9 在实际车上是否接受上述写包、IAP 中是否需要其它前置；
- 未做实车写入。
- 本结论来自官方 App 的 `backup_config.json`、动态更新配置和反编译的通用 IAP 代码；
  仅可作为开发者测试依据，不是九号官方承诺。
