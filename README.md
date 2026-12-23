<!-- SPDX-FileCopyrightText: 2026 yeideal
     SPDX-License-Identifier: Apache-2.0 -->

# 短信转发器 · Message Receiver

适用于自有 Android 手机的短信转发与通知工具，支持双卡筛选、通用 Webhook、钉钉机器人和可选的固定模板 Gmail 通知。

## 功能

- 接收新到达的短信，按 SIM 卡槽、发件人黑白名单和关键词筛选。
- 支持多个 Webhook、钉钉机器人加签、二维码输入和测试消息。
- 保存本机处理历史，提供转发开关、后台运行及开机启动设置。
- Gmail 普通提醒默认关闭，仅在精确匹配本机配置的普通短信时发送固定模板。

## 构建与安装

需要 Android SDK 36、JDK 17 或兼容的 Android Studio JBR。项目使用 Gradle Wrapper 9.1.0、Kotlin 和 Jetpack Compose，最低支持 Android 7.0（API 24）。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

在应用的设置页配置目标地址、卡槽和过滤条件，按系统提示授予接收短信及通知权限。通过测试消息检查 Webhook 是否可用。不同 ROM 的后台运行限制和 SIM 槽位信息可能不同。

## 数据与隐私

通用 Webhook 会将匹配短信的发件人、正文及时间发送给配置的目标，本机历史也可能包含这些信息。请仅配置可信目标并使用 HTTPS。Gmail 模式通过独立中继发送固定文本，手机只发送随机事件标识及卡槽信息。仅启用 Gmail 时本机历史保留处理结果。

请勿在 Issue、日志、截图、源码或配置示例中提交真实短信、号码、验证码、Webhook 地址或认证凭据。

## 模块与验证

- `app/`：Android 应用及 JVM、设备测试。
- `relay/`：Python 标准库实现的 Gmail HTTPS 中继和合成测试。配置及协议见 [中继说明](relay/README.md)。该中继尚未经过真实邮箱生产投递验证。
- [API.md](API.md)：通用 Webhook 与钉钉协议。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
(cd relay && PYTHONDONTWRITEBYTECODE=1 python3 -m unittest -v)
```

## 反馈

请在 GitHub Issues 提交可复现的缺陷或建议，附应用版本、Android 版本、设备型号、操作步骤、预期结果和实际结果。使用脱敏或合成数据复现。

## 开源许可

Copyright 2026 yeideal. 项目自有代码和图标采用 [Apache License 2.0](LICENSE)，第三方组件仍遵循各自许可，详见 [NOTICE](NOTICE)、[第三方声明](THIRD_PARTY_NOTICES.txt) 和 [运行依赖清单](runtime-components.txt)。APK 可在设置页打开「开源许可」离线查看。新增源码使用 SPDX 简洁文件头；不得覆盖上游版权声明。

本仓库现有的本地转发、通用 Webhook 和可自建的 Gmail 中继均属于开源范围。未来独立商业云服务及专有集成（如有）将另行开发、单独许可，不影响开源版本的独立使用。

## 应用更新

设置页提供「检查更新」，启动时每天最多自动检查一次 GitHub Releases 正式版。不会上传短信、账号或设置，不自动下载或安装；确认下载后由浏览器和 Android 系统安装器处理，系统要求签名一致。若签名不同，不要卸载旧版，应先保留数据。更新依赖 GitHub 网络可用性；API 检查不可用时可使用「查看发布」打开官方 Releases 页面手动下载。

正式安装包自 1.0.3 起使用 `message-receiver-<版本号>.apk`，Android 内部构建号仍独立递增，不需出现在文件名中。
