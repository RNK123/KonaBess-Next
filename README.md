<p align="center">
  <img src="assets/logo.svg" alt="KonaBess Next logo" width="112" height="112">
</p>

<h1 align="center">KonaBess Next</h1>

<p align="center">
  <strong>English</strong> | <a href="README_ID.md">Indonesia</a> | <a href="README_zh-CN.md">中文</a> | <a href="README_JP.md">日本語</a> | <a href="README_RU.md">Русский</a>
</p>

GPU frequency and voltage tuner for rooted Snapdragon Android devices. Unpacks Boot/Vendor Boot images, edits DTB tables with fine-grained voltage control, and repacks them without kernel recompilation.

## Requirements

- Android 9.0+
- Root access (Magisk, KernelSU, or APatch)
- Unlocked bootloader

## Supported Chipsets

| Series | Models |
| :--- | :--- |
| **Snapdragon 8** | 8 Elite Gen 5, 8 Elite, 8s Gen 4, 8s Gen 3, 8 Gen 3, 8 Gen 2, 8+ Gen 1, 8 Gen 1, 888, 865, 855 |
| **Snapdragon 7** | 7+ Gen 3, 7+ Gen 2, 7 Gen 1, 780G, 778G, 765, 750 |
| **Snapdragon 6** | 690 |

## Usage

1. **Backup** your current Boot / Vendor Boot image.
2. **Import** the image in KonaBess Next.
3. **Edit** GPU frequency and voltage tables.
4. **Repack & Flash** the modified image.

## Screenshots

<p align="center">
  <img src="doc/screenshots/ss1.jpg" width="30%" alt="Screenshot 1">
  <img src="doc/screenshots/ss2.jpg" width="30%" alt="Screenshot 2">
  <img src="doc/screenshots/ss3.jpg" width="30%" alt="Screenshot 3">
</p>

## Credits

Built on [libxzr](https://github.com/libxzr)'s original KonaBess & [dtc-aosp](https://github.com/libxzr/dtc-aosp), and [topjohnwu](https://github.com/topjohnwu)'s [Magisk](https://github.com/topjohnwu/Magisk) (`magiskboot`).

## Disclaimer

Modifying boot images and overclocking/undervolting carry inherent risks. Proceed at your own risk.
