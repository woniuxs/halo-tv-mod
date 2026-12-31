# HaloTV Lite 兼容要点

Lite 的最低版本是 Android 4.0（API 14），使用 Kotlin 和原生 View。安装 ID 为 `app.halotv.launcher.lite`，类命名空间为 `app.orchard.tv.lite`。入口为 `HomeActivity`，版本号和更新通道独立。

## 改动前看哪些地方

- [模块构建脚本](../lite/build.gradle.kts) 定义共享范围。先找 `copySources`、`copyLiteAssets`、`copyStrings` 和 `copySharedMedia`。共享源码会改包名、替换部分导入和旧系统调用，修改上游文件时检查替换是否仍能命中。不要手改 `build/generated/`。
- 电视布局和输入查 `HomeView.kt`、`Controls.kt`、`Panels.kt`、`Press.kt`。底栏尺寸共用 `DockSize.kt`，偏好在 `LiteSettings.kt`。手机网页由完整版同步，接口由 Lite 的 `PhoneServer.kt` 实现。同步标题时复查五种语言、短标题与繁体回退。
- 普通包声明 HOME。另行测试可用 `-Pnohome` 生成独立的 `.nohome` 包，移除 HOME 候选并保留普通启动入口。两次构建会使用相同输出目录，正式交付前要去掉该参数重新构建并核对清单。

## 能力边界

- [Lite 清单](../lite/src/main/AndroidManifest.xml) 中的 `LiteHomeGuard` 和 `LitePowerService` 由 `values/` 与 `values-v21/` 分别控制，API 21 起组件可用。系统允许、用户启用与服务实际连接要分别核实。不要为此创建新的 Guard 版别。
- 保留静态神奇 App 效果、本地视频屏保与桌面信息。不要引入完整版视频动态壁纸、音乐灵动岛或跨应用网速悬浮。手机页面也要遵守 Lite 能力边界。
- 不引入 AndroidX 运行库、Compose 或协程。保留 `NewApi` 检查、兼容的 ZXing、旧系统矢量路径读取及必要的 API 检测。测试清单的库覆盖例外仅限测试。
- Android 4.x 要核对实际可用的 Java API。例如 4.4 以前避免在 Socket 上直接使用依赖 Closeable 的 `use`，也要检查集合默认方法。使用已有兼容实现和 `Shims.kt`。
- 先显示可用磁贴，位图缩放、模糊和缓存写入放到后台。软件渲染时避免连续动画，面板关闭后检查背景重绘。异步结果提交前确认页面、请求和用户选择仍然有效。

构建和设备验证见 [交接说明](HANDOFF.md)。旧机型测试数据和早期实现见 [历史记录](history/LITE.md)，不据此判断当前功能是否存在。
