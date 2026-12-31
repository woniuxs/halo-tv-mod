# HaloTV 开发交接

当前功能和构建入口见 [README](../README.md)。确认基线时看两个模块的 `defaultConfig`、构建变体及实际交付清单。历史记录中的版本号、测试结果、许可操作与机器路径只在当次交付有效。

## 本地检查

在项目根目录使用 JDK 17、Android SDK 36 和仓库的 Gradle Wrapper。SDK 通过本机环境或未跟踪的 `local.properties` 定位。依赖仓库与插件版本见 [工程设置](../settings.gradle.kts) 和 [根构建脚本](../build.gradle.kts)。

按影响范围选取任务。共享源码、资源或跨版升级改动覆盖三个变体。以下是完整本地检查用到的命令。

```sh
./gradlew :app:assembleStandardRelease :app:assembleGuardRelease :lite:assembleRelease -PunsignedCheck=true
./gradlew :app:testStandardReleaseUnitTest :app:testGuardReleaseUnitTest :lite:testReleaseUnitTest
./gradlew :app:lintStandardRelease :app:lintGuardRelease :lite:lintRelease
node --test tools/tests/phone-recovery.test.mjs
```

- `-PunsignedCheck=true` 允许缺少签名文件时做验证。已有签名配置时它不会强制取消签名。需要纯无签名对比时，在没有 `local/` 的隔离副本运行。
- 手机服务测试共用真实端口，根构建脚本在单次构建中串行调度测试。避免在多个副本同时运行这些测试。手机端改动还要检查打包后的网页。
- [CI](../.github/workflows/android-check.yml) 构建三版 Release，运行 Debug 单元测试与 Lint。发布前按实际交付的 Release 变体验证。反馈服务变更另见 [反馈说明](../feedback-service/README.md)。

## 设备验证

1. 确认目标设备、固件、当前安装 ID、版别、签名、版本和用户授权范围。仅在需要时查本机设备信息，测试证据脱敏。在 zsh 中拼接地址或服务列表用 `${VAR}:...`，多项用数组。
2. 修改系统设置前私下记录原值和恢复路径。卸载、清空、改默认桌面或授权前先确认当前焦点和目标。保留原桌面及其他应用的无障碍与通知服务。只按测试时记录的 ID 清理临时数据。
3. [独立版守护工具](HALO_GUARD_TOOL.md) 仅用于 Standard / Guard。默认诊断只读，明确要求修复才用 `--repair`。Lite 查自身服务和系统版本。不要将独立安装 ID 与旧类名拼成错误组件。
4. 上游的 `tools/install.sh`、`get.sh`、`restore.sh`、`deploy-site.sh` 及 `report.sh`、`selftest.sh` 都面向 Aerial，不能用于独立版操作。保留脚本中的上游隔离保护。

### 性能对比

用同一机型与固件、相同版别、壁纸、预热条件和按键序列比较 Release。可先查 `tools/perf.py --help`，实测记录帧耗时分布、卡顿、内存和返回桌面首帧。区分冷启动和热返回，注明未测项和机型范围。

完整版在支持的安装流程中用同一 APK 内的匹配元数据。API 28–30 对应 `assets/aerial-dm/28.dm`，API 31 以上对应 `31.dm`。按实际安装 ID 检查 dexopt 结果。旧系统、Lite 和不同厂商的编译策略有差异，不强制 `speed-profile`，不把一次强制编译当成验证成功。

## 正式交付

- 标准版与守护版使用相同版本号，Lite 独立递增。升级包的版本号须高于目标安装版本。核对 `app.halotv.update.variant`，防止同包名不同版别混装。排除测试用 `-Pdiag` 和 `-Pnohome`。
- 正式升级使用原证书和本机 `local/independent-signing.properties`。缺少原签名不能用调试密钥替代。移除验证参数重建，用 `python3 tools/verify-halo-signature.py` 后接实际 APK 路径检查证书，并核对最终 Manifest、HOME、权限、版本和资源。
- 按本次约定交付安装包、完整应用源码与 SHA-256 校验值。源码排除本机私有目录、签名、构建输出和缓存，保留 Wrapper、依赖来源与许可。不要用发布仓库自动生成的快照替代应用源码。
- 仅在当次任务明确要求时发布。清单按上次公开版本以来的实际改动简写，验证详情单独留存。发布后核对所选渠道的实际下载内容、版本和更新源。不要附带发布公告、改动反馈后台或改变 Issue 状态。

## 历史资料
