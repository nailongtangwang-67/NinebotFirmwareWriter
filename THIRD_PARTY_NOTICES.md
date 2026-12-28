# Third-party notices

This project is an independent Android BLE firmware-writing utility. It is not
affiliated with or endorsed by Ninebot/Segway.

## RideCurrent

- Source: https://github.com/KanameRana0222/RideCurrent
- License: Apache License 2.0 (see `LICENSE-RideCurrent-Apache-2.0.txt`)
- Used for: Ninebot Encryption2 packet codec design reference, GATT UART UUIDs,
  telemetry field structure and the request/response session pattern.
  The Java implementation in this repository is an independent port/adaptation.

## NinebotDebug

- Source: https://github.com/EVWD1337/NinebotDebug (v2.9.2 snapshot)
- Copyright: (c) 2026 ReaWork
- License: MIT (see `LICENSE-NinebotDebug-MIT.txt`)
- Used for: the DIS/TFT/MCU IAP protocol details, the Ninebot TEA container
  implementation, the F2Z lighting firmware builder sources, and the stock/rescue
  firmware assets under `assets/`.
- The original repository's README and notices apply to the original work.

## Firmware images

Firmware binaries in `assets/dis/` and `assets/rescue/` originate from the
NinebotDebug repository. They are device firmware images for interoperability
and recovery testing, not part of this project's MIT-licensed source.
See `FIRMWARE_ASSETS_NOTICE.md` and the per-file SHA-256 catalog in
`RescueCatalog.java`.

## Trademarks

Ninebot, Segway and related marks belong to their respective owners. This
project is not affiliated with or endorsed by them.