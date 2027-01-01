<div align="center">

# HaloTV 6.0 · 标准版修改版

**为客厅大屏而生的电视桌面 · Liquid Glass 玻璃美学 · 轻量流畅**

[![Release](https://img.shields.io/github/v/release/woniuxs/halo-tv-mod?style=flat-square&label=Release&color=2f81f7)](https://github.com/woniuxs/halo-tv-mod/releases/latest)
[![Based on](https://img.shields.io/badge/Based%20on-Null9797%2Fhalo--tv%206.0-8b5cf6?style=flat-square)](https://github.com/Null9797/halo-tv)
[![Platform](https://img.shields.io/badge/Platform-Android%20TV-3ddc84?style=flat-square&logo=android&logoColor=white)](#-安装包信息)
[![License](https://img.shields.io/badge/License-See%20LICENSE-orange?style=flat-square)](#-致谢与许可)

</div>

---

## ✦ 写在前面

HaloTV 是一款面向 Android TV 的现代电视桌面，以 Liquid Glass 玻璃质感、灵动的壁纸与克制的交互著称。

本项目是 **HaloTV 6.0 标准版（Standard · build 498）的个人修改版**，基于原作者 [Null9797/halo-tv](https://github.com/Null9797/halo-tv) 的 6.0 源码定制，延续原版的视觉语言与交互骨架，并围绕日常使用补齐了几处细节体验。

> 修改版使用独立签名，与官方原版签名不同，非官方发行版本；所有原始版权与许可均归原作者及上游项目所有。

---

## ✦ 修改亮点

| 特性 | 说明 |
| :--- | :--- |
| **信号源按钮开关** | 设置 → 桌面设置 → 「信号源按钮」。关闭后，应用列表底部的信号源按钮与操作提示一并隐藏，画面更干净。 |
| **右上角联网状态** | 主屏右上角显示 Wi‑Fi、有线网络、VPN 状态标签，连接时出现，断开时隐藏；进入下拉应用列表时自动让位。 |
| **下拉列表去描边框** | 下拉应用列表后，顶部应用行外面的半透明玻璃描边框不再绘制，列表与壁纸自然融为一体。 |
| **壁纸全透明** | 设置 → 桌面设置 → 「壁纸全透明」。开启后，下拉应用列表时磨砂层完全透明，直接呈现原图壁纸。 |
| **动态壁纸继续播放** | 开启「壁纸全透明」后，下拉进入应用列表期间动态壁纸不再暂停，动态航拍与视频壁纸继续流畅播放。 |
| **精简显示选项** | 移除壁纸页的「模糊显示」开关，壁纸画面更纯粹。 |

---

## ✦ 下载

前往 [Releases](https://github.com/woniuxs/halo-tv-mod/releases/latest) 获取最新安装包：

**HaloTV电视桌面-6.0-标准版-信号源开关-通知栏显示联网状态-壁纸全透明-下拉动态壁纸继续播放.apk**

- 也可以直接下载仓库内保留完整中文文件名的版本：[点击下载](./release/HaloTV电视桌面-6.0-标准版-信号源开关-通知栏显示联网状态-壁纸全透明-下拉动态壁纸继续播放.apk)
- GitHub Release 附件会自动将中文文件名替换为点号，内容与仓库内文件完全一致。

---

## ✦ 安装包信息

| 项目 | 内容 |
| :--- | :--- |
| 应用名称 | HaloTV 电视桌面 |
| 包名 | `app.halotv.launcher` |
| 版本 | 6.0（versionCode 498） |
| 构建类型 | Standard 标准版 Release |
| 签名证书 SHA‑256 | `700dbc1b58293f389d503c02b553a84737f5d54e9e4a57fb77b82d0b153a14bb` |
| APK SHA‑256 | `B520D6E7F38A9E3573995552A0C9C893764F6372088B63D76AF1755EA6A57ABD` |

**安装提示**

- 如果电视上装的是官方原版，由于签名不同，请先卸载官方版再安装本包。
- 如果之前装过本修改版（V1～V7 / R1），签名相同，可直接覆盖安装。

---

## ✦ 从源码构建

环境要求：JDK 17、Android SDK 36（platform 36、build-tools 35.0.0）。

1. 在项目根目录创建 `local.properties`，写入 Android SDK 路径：
   ```properties
   sdk.dir=D\:\\Android\\SDK
   ```
2. 在 `local/` 下配置自己的签名文件 `independent-signing.properties`，包含 `storeFile`、`storePassword`、`keyAlias`、`keyPassword` 四项。该目录已被 `.gitignore` 忽略，不会提交到仓库。
3. 执行构建：
   ```bat
   gradlew.bat :app:assembleStandardRelease
   ```
4. 产物位于 `app/build/outputs/apk/standard/release/app-standard-release.apk`。

> 使用其他密钥签名的安装包无法覆盖当前版本，请妥善保管自己的 keystore。

---

## ✦ 版本沿革

- **R2**：修复开启「壁纸全透明」后下拉应用列表动态壁纸暂停的问题，动态壁纸持续播放；更新安装包名称与说明。
- **R1**：首个公开发布版，包含信号源按钮开关、右上角联网状态显示、下拉列表去描边框、壁纸全透明开关，并移除「模糊显示」。
- **V1 – V7**：功能逐步打磨与验证版本。

---

## ✦ 致谢与许可

- **HaloTV**：感谢原作者 [Null9797](https://github.com/Null9797/halo-tv) 带来的优秀作品与完整源码。
- **Aerial**：HaloTV 衍生自 [pengchujin/aerial-tv](https://github.com/pengchujin/aerial-tv)，原始版权与 MIT 许可继续保留。
- 上游官网：[halo-tv.pages.dev](https://halo-tv.pages.dev/)
- 上游发布页：[Null9797/halo-tv/releases](https://github.com/Null9797/halo-tv/releases)
- 许可说明请查阅仓库内的 [LICENSE](./LICENSE)、[LICENSE-SCOPE.md](./LICENSE-SCOPE.md)、[LICENSE-HaloTV.md](./LICENSE-HaloTV.md)、[LICENSE-MIT.txt](./LICENSE-MIT.txt) 与 [NOTICE.md](./NOTICE.md)。

<div align="center">

**致敬原版 · 为更好的客厅体验而修改**

</div>
