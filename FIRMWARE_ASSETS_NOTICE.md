# Firmware assets notice

The binaries in `assets/` are firmware images used for developer testing and
stock recovery of the supported vehicles. They were obtained from the public
NinebotDebug repository (https://github.com/EVWD1337/NinebotDebug, v2.9.2).

- `assets/rescue/`: 18 stock / compatibility-recovery images for 15 model
  profiles. SHA-256 values are recorded in `RescueCatalog.java` and were checked
  against the NinebotDebug source constants.
- `assets/dis/`: the two MZ3 30 DIS baseline assets.
- `assets/mcu/MZ3_30_Flash_MCU_1811_Z0JKB1926GFA0799.bin`: official OTA
  export for MZ3 30 Flash Ride (4LDB), MCU Version 1811, PN
  Z0JKB1926GFA0799, 121,920 bytes, SHA-256
  FE5A5083B8CB8BCE5095073B1DBD0D09E0988A7EF2CD4D034FC8A6BAE1404144.
  Not from NinebotDebug; it is unmodified official firmware from the user-provided
  official-app export. For 4LDB only, not for the 4LDA standard version.

The source code in this repository is MIT licensed. The firmware binaries are
not authored by this project and are not claimed to be covered by that license.
Copyright and other rights in the firmware remain with their respective owners.
They are included solely for interoperability, repair and developer testing of
vehicles you own or are explicitly authorized to service. If you are a rights
holder and want an asset removed, open an issue in this repository.

These images may brick your device if written to the wrong board, model or
version. No warranty is provided.