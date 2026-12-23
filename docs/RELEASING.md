<!-- SPDX-FileCopyrightText: 2026 yeideal
     SPDX-License-Identifier: Apache-2.0 -->

# 发布流程

本仓库采用标准 Gitflow：

- `trunk`：日常集成分支；功能分支与修复分支从这里建立并通过 PR/CI 验收。
- `master`：仅保留正式发布历史。
- `release/<version>`：从已验收的 `trunk` 创建，版本冻结后以 merge commit 合入 `master`。
- 正式标签：只在 `master` 上的 release-finish merge commit 创建，格式为 `v<versionName>`。
- 回合：正式标签创建后，将已打标签的 `master` 提交再以 merge commit 合回 `trunk`；不直接把 release 分支分别合入两个长期分支。

PR、功能分支和 release 分支只运行无签名 CI。正式标签的构建任务不读取签名 Secrets；独立签名任务仅在签名步骤读取既有签名凭据，核验证书、包名和版本。发布任务不读取签名秘密，先创建草稿、核验 APK 与校验和，再公开发布并匿名回读。相同标签的重试只能接受字节相同的已有资产，不覆盖已发布资产。

## 正式签名 Secrets

仓库管理员需配置：

- `ANDROID_KEYSTORE_BASE64`：唯一正式 PKCS12 文件的 Base64。
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`
- `ANDROID_CERT_SHA256`：证书 SHA-256 指纹，可带或不带冒号。

签名文件、口令和恢复材料不得提交到 Git、Issue、PR、Actions 日志或普通聊天。至少保留一份 GitHub 之外的加密恢复备份，并在项目维护文档登记证书指纹、备份位置、恢复步骤和启用日期。

## Release finish

trunk 和 master 均受保护，正式与回合合并必须使用 PR，等待 GitHub Actions verify 成功后使用 merge commit。

以 Android `versionName = "1.0.3"`、`versionCode = 4` 为例：

1. 确认 `trunk` 上目标改动已通过 CI 和验收。
2. 从该已验收快照创建 `release/1.0.3`，只允许版本与发布文档修正。
3. release CI 成功后，以 `--no-ff` merge commit 将 `release/1.0.3` 合入 `master`；该提交就是 release-finish 提交。
4. 在此 `master` merge commit 创建并推送 `v1.0.3`。流水线会验证标签解析出的提交等于触发 SHA，且该提交是远端 `master` 的祖先。
5. 将含有 `v1.0.3` 的 `master` 以 `--no-ff` merge commit 合回 `trunk` 并推送，保证后续开发包含正式发布历史。
6. 必须等 `Release signed APK` 成功，并核对 Release 中 APK 与 `.sha256` 均可下载，才能宣告发布完成。

这与 git-flow 的核心语义一致：release 分支结束到生产分支并打标签，再把正式发布结果回合开发分支。流水线会拒绝不属于 `master` 的标签、标签与 `versionName` 不一致、签名凭据缺失、证书指纹不符、APK 签名校验失败或下载后 SHA-256 不一致的发布。

## APK 命名

自 1.0.3 起，公开安装包文件名为 `message-receiver-<versionName>.apk`，校验文件名为 `<APK文件名>.sha256`，不含内部构建号。正式 Release 标题保持机器可解析的 `Message Receiver <versionName> (<versionCode>)` 格式，签名任务核对 APK 实际包名、versionName、versionCode 和证书后才可发布。客户端兼容已发布的带构建号文件名，不修改旧标签及资产。
