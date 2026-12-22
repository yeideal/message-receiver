# 发布流程

本仓库采用标准 Gitflow：

- `trunk`：日常集成分支；功能分支与修复分支从这里建立并通过 PR/CI 验收。
- `master`：仅保留正式发布历史。
- `release/<version>`：从已验收的 `trunk` 创建，版本冻结后同时合入 `master` 与 `trunk`。
- 正式标签：只在 `master` 的 release-finish 提交上创建，格式为 `v<versionName>`。

PR、功能分支和 release 分支只运行无签名 CI。只有正式标签会读取 GitHub Actions Secrets，构建并验证正式签名 APK，生成 SHA-256，发布 GitHub Release，再从 Release 下载资产复核校验和。

## 正式签名 Secrets

仓库管理员需配置：

- `ANDROID_KEYSTORE_BASE64`：唯一正式 PKCS12 文件的 Base64。
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`
- `ANDROID_CERT_SHA256`：证书 SHA-256 指纹，可带或不带冒号。

签名文件、口令和恢复材料不得提交到 Git、Issue、PR、Actions 日志或普通聊天。至少保留一份 GitHub 之外的加密恢复备份，并在项目维护文档登记证书指纹、备份位置、恢复步骤和启用日期。

## Release finish

以当前 Android `versionName = "1.0"`、`versionCode = 1` 为例：

1. 确认 `trunk` 上目标改动已通过 CI 和验收。
2. 从 `trunk` 创建 `release/1.0`，只允许版本与发布文档修正。
3. release CI 成功后，将 release 分支以 merge commit 合入 `master`，再合回 `trunk`。
4. 在 `master` 的 release-finish 提交创建并推送 `v1.0`。
5. 必须等 `Release signed APK` 成功，并核对 Release 中 APK 与 `.sha256` 均可下载，才能宣告发布完成。

流水线会拒绝标签与 `versionName` 不一致、签名凭据缺失、证书指纹不符、APK 签名校验失败或下载后 SHA-256 不一致的发布。
