# 自动折叠通知

打开 ColorOS 通知中心时，自动收起一条已展开的通知，给下面的消息腾出空间。想看详情时，点一下通知右侧的箭头即可重新展开。本次打开期间，应用不会再把它收起。

**[下载最新版本](https://github.com/TakeruF/oppo-collapse-notifications/releases/latest)** · [反馈问题](https://github.com/TakeruF/oppo-collapse-notifications/issues) · [隐私说明](#权限与隐私)

<p>
  <img src="docs/zh-light.png" width="280" alt="浅色模式，提示开启无障碍服务">
  <img src="docs/zh-dark.png" width="280" alt="深色模式，服务正在运行，上次检查已折叠">
</p>

*简体中文界面预览，使用模拟状态。应用也支持繁體中文、日本語和 English。*

## 开始使用

1. 从 [Releases](https://github.com/TakeruF/oppo-collapse-notifications/releases) 下载以 `.apk` 结尾的安装包并安装。
2. 打开应用，点「无障碍服务」，在系统设置中找到「自动折叠通知」并开启。
3. 返回应用，确认状态为「运行中」。收到展开的通知后，下拉通知中心试试。也可以从控制中心横向切换到通知中心。
4. 想确认结果时，点「上次检查」查看检测到的通知数量和折叠结果。

日常使用无需 Root、ADB、Shizuku 或开发者选项。随时可以在系统的无障碍设置中停用服务。

## 兼容性与限制

本应用面向运行 ColorOS 的设备，最低安装要求为 Android 13（API 33）。

目前已在 OPPO Find X9 Pro（ColorOS 17）上实测。其他机型和系统版本的通知控件可能有所不同，能否自动折叠取决于系统是否通过无障碍服务提供相应的操作。

- 每次打开通知中心最多尝试折叠一条通知。通知到达时不在后台修改它，也不会清除、拦截或重新发布通知。
- 通知收起后，操作按钮是否隐藏由系统决定。部分通知可能短暂显示展开动画，部分通知不支持折叠。
- 在游戏等场景下，系统开启性能优化时，通知可能会延迟折叠或无法自动折叠。
- 如果清理最近任务后服务停止，请检查「耗电管理」中的后台运行和自启动设置。需要锁定任务时，先开启「在最近任务中显示」。系统强制停止整个应用后，可能需要重新开启服务。

## 权限与隐私

| 权限 | 用途 |
| --- | --- |
| 无障碍服务 | 系统授予的权限可以访问屏幕内容。服务只订阅系统界面（`com.android.systemui`）的事件，检查通知行的控件标识和展开状态，调用系统提供的折叠操作。 |
| 访问网络 | 仅在手动检查更新或下载更新包时连接 GitHub。检查更新无需登录，GitHub 会收到常规网络请求信息，例如 IP 地址。 |
| 请求安装应用 | 仅用于将通过校验的更新包交给系统安装程序。是否允许安装由你决定。 |

应用不读取通知正文、不保存屏幕内容、不上传通知信息。设置页和无障碍服务在不同进程中运行。统计信息仅包含本机的操作次数、状态和耗时。无需授予通知使用权，也没有悬浮窗或模拟触摸操作。

## 更新与校验

在应用内点「检查更新」。发现新版本后，可选择从 GitHub 下载。应用会核对文件大小、SHA-256 摘要、包名、版本和签名证书。首次更新时，系统可能要求允许此应用安装未知应用。授权后返回应用，再点「安装更新」，按系统提示确认。也可以直接从发布页下载安装。

发布包沿用早期版本的应用 ID `local.shadefold` 和签名，支持从相同签名的 ShadeFold 0.7.2 覆盖更新。签名证书的 SHA-256 指纹为

```text
4ad5a8eefd97287c21075b2431d5303e38e6ab2b3ef198cb7d1ec9c7c277492f
```

## 构建与测试

准备 JDK 17、Android SDK Platform 36、Build Tools 36.0.0 和 Python 3.9 或更高版本。在项目根目录运行

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
python3 test/locales_test.py
python3 test/service_test.py
python3 test/swipe_test.py
python3 test/latency_test.py
```

调试版位于 `app/build/outputs/apk/debug/app-debug.apk`。仓库不包含发布密钥。自行构建的版本与正式版签名不同，无法直接覆盖安装。Python 测试使用模拟事件，耗时结果不代表真机性能。

发布新版本时，递增 `versionCode`，将 `versionName` 设为三段数字版本号。例如，版本 `1.0.1` 对应 Git 标签 `v1.0.1` 和附件 `oppo-collapse-notifications-1.0.1.apk`。应用只查询最新正式版。

## 反馈与许可

提交问题时请注明机型、ColorOS 版本、应用版本和复现步骤。请勿公开包含私人通知、账号、设备序列号或配对码的截图和日志。

项目原创代码使用 [MIT 许可证](LICENSE)。第三方组件的许可见[第三方声明](THIRD_PARTY_NOTICES.md)。本项目由社区独立开发，与 OPPO 无隶属关系。
