# HaloTV 架构索引

完整版的代码路径以下均相对 [app/src/main/java/app/orchard/tv](../app/src/main/java/app/orchard/tv/)。Lite 的原生实现见 [Lite 兼容要点](LITE.md)。构建版本、依赖和源码同步规则分别查 [app](../app/build.gradle.kts) 与 [lite](../lite/build.gradle.kts) 的构建脚本。

## 从界面定位实现

| 改动范围 | 入口与注意点 |
|---|---|
| 桌面与状态 | `MainActivity.kt` 负责窗口与画布，`HomeViewModel.kt` 管理状态，`ui/home/HomeScreen.kt` 处理布局和焦点，`HomeChrome.kt` 绘制桌面装饰。 |
| 底栏与磁贴 | `settings/DockSize.kt` 共享尺寸与动效参数，`GridMetrics` 计算布局。首尾边缘、状态栏及标题要对齐，聚焦时周围图标保持原位。检查 `DockGeometryTest` 及两模块的 `DockSizeSettingsTest`。 |
| 应用与排列 | `apps/Apps.kt` 读取启动入口。用户顺序、隐藏、重命名和自选图标分别查 `LayoutStore.kt`、`AppNames.kt` 和 `CustomIcons.kt`。应用暂时不可见时保留原布局。 |
| 控制中心 | `ui/control/ControlCenter.kt`、`settings/ControlLayout.kt`、`ControlEditor.kt` 与 `ControlSymbols.kt`。保留稳定 ID、固定入口、确认保存和返回取消。 |
| 设置与焦点 | `ui/wallpaper/WallpaperSheet.kt`、`settings/AerialSettings.kt`。复查 `ui/components/` 的 `Pressable.kt`、`RemoteDialog.kt` 和 `RemotePickerHost.kt`，覆盖长按松键、弹层方向键和返回原焦点。 |
| 视觉与文字 | `ui/theme/Theme.kt` 的 Palette、Motion、字形与减少动效设置，`Glyph.kt` 和 `Glyphs.kt` 的图标映射，`ui/home/DesktopHeaderInk.kt` 的前景色。聚焦与禁用颜色独立。 |
| 播放与壁纸 | `wallpaper/` 处理媒体、缓存、联网和轮换。桌面播放、首帧与屏保切换查 `ui/home/` 的 `VideoWallpaper.kt`、`VideoPlaybackRecovery.kt`、`WallpaperTransitions.kt`、`Screensaver.kt`。神奇 App 渲染查 `system/MagicAppView.kt`。 |
| 音乐、儿童和长辈 | `island/` 管理媒体、位置和展开交互。模式与 PIN 查 `settings/Restricted.kt`、`ParentPin.kt`。儿童计时、题库和外部应用限制还要检查 `ui/home/` 与 `guard/`。 |
| 显示与视频 | 6.0 使用系统画布。PanelInfo 仅读取面板信息用于诊断，视频由独立的分辨率选项控制。 |

## 跨模块检查

- 电视文案在 `app/src/main/res/values*/`，品牌资源在各模块的 `src/independent/res/`。留意变体覆盖和 Lite 复制清单。扫码页由两版的 `PhoneServer.kt` 提供，检查 [网页源码](../app/src/main/assets/web/) 的 `index.html`、`halo.js` 和相关脚本。翻译变更保留协议键与选项值。
- 本机权限流程查 `system/LocalAdbEndpoints.kt`、`LocalPermissionLink.kt`、`LocalPermissionActivity.kt`。设备兼容查 `system/DeviceProfile.kt` 及 [机型配置](../app/src/main/assets/devices.json)。守护授权、服务实际运行和系统默认 HOME 分别核对。恢复逻辑见 `guard/`，音量长按补偿见 `system/ConsumedVolumeRepeats.kt`。
- 更新身份由 `update/ReleaseIdentity.kt` 校验。检查电视更新、手机上传和 Lite 入口。独立版的应用 ID 与类命名空间不同，具体变体见 [开发约定](../AGENTS.md)。
- 缓存查看 `system/DiskCacheBudget.kt`、`ResourceBudget.kt` 和 `apps/TileDiskCache.kt`。可回收缓存按预算清理，保留用户媒体和待安装包。手动切换优先于自动轮播，返回桌面复用封面，避免为过渡画面新增解码器。
- 性能敏感改动检查冷启动、连续方向键、面板开关、应用返回及低内存恢复。优先准备可见磁贴，预合成高开销图层，避免在不透明面板下重复绘制。预热与降级策略按实测决定。

早期实现、设备特例和测量背景可在 [架构历史](history/ARCHITECTURE.md) 中按关键词检索。使用当前依赖、包名、操作流程和测试结果。
