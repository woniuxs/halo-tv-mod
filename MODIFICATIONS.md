# HaloTV 6.0 标准版 修改说明

本仓库基于开源项目 Null9797/halo-tv 的 6.0（versionCode 498）源码，只保留标准版 flavor 的个人修改版源码。

## 相对原版的改动

1. 设置 → 桌面设置：新增「信号源按钮」开关（`show_dock_inputs`，默认开启）。关闭后应用列表底部的信号源按钮和操作提示隐藏，同时取消底部对应区域的裁剪。
2. 主屏右上角新增网络状态胶囊：Wi‑Fi、有线网络、VPN，连接时显示，未连接时隐藏；进入下拉应用列表时状态胶囊隐藏。
3. 下拉应用列表时，顶部应用行外面的玻璃描边底板不再绘制。
4. 设置 → 桌面设置：新增「壁纸全透明」开关（`grid_frost_clear`，默认关闭）。开启后下拉应用列表的磨砂壁纸层透明度为 0，直接显示原壁纸；壁纸页原来的「模糊显示」开关已移除。开启时下拉应用列表期间，动态壁纸（动态航拍、视频壁纸等）继续播放。
5. 构建环境改为国内镜像：Gradle wrapper 使用腾讯镜像，仓库使用阿里云镜像（见 `gradle/wrapper/gradle-wrapper.properties`、`settings.gradle.kts`）。

## 改动文件

- `app/src/main/java/app/orchard/tv/settings/AerialSettings.kt`
- `app/src/main/java/app/orchard/tv/ui/home/HomeScreen.kt`
- `app/src/main/java/app/orchard/tv/ui/home/HomeChrome.kt`
- `app/src/main/java/app/orchard/tv/ui/wallpaper/WallpaperSheet.kt`
- `app/src/main/res/values*/strings.xml`（新增 `halo_grid_frost_clear`）

## 签名与构建

- 修改版用独立的签名证书打包，证书没有提交到仓库（`local/` 目录已在 `.gitignore` 中忽略）。继续覆盖安装需要同一个 keystore，请自行在 `local/` 下配置 `independent-signing.properties`。
- 构建命令：`gradlew.bat :app:assembleStandardRelease`
- 需要 JDK 17+ 和 Android SDK（platform 36、build-tools 35.0.0）。
