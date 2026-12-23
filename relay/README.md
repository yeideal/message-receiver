<!-- SPDX-FileCopyrightText: 2026 yeideal
     SPDX-License-Identifier: Apache-2.0 -->

# Gmail 普通通知中继

适配 Android 的白名单通知。只发送固定模板的“收到普通通知，请查看手机”；不会传输短信原文、验证码、发送者、号码、邮箱凭据或联系人。启用前须在 Android 端明确开启并配置精确的发件人/内容规则。请勿把中继作为登录或验证渠道。

## 合成测试

需要 Python 3 和支持 `req -addext` 的 OpenSSL。测试只连接本机临时 HTTPS 端口，使用模拟 SMTP，不会向外部发邮件。

```sh
cd relay
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest -v
```

## 服务端配置

实例默认关闭；生产启用须在服务端进程环境注入以下配置。实际邮箱、Google 应用专用密码与 HTTPS 私钥都只留在服务端；不要写入 URL、命令行参数、应用或仓库。优先使用专用 Gmail 发件账号；本实例只允许发给该账号自身。Google 应用专用密码需要账号启用两步验证，部分账号不可用（[Google 帮助](https://support.google.com/mail/answer/185833)）。不要使用 Google 主密码。

| 变量 | 含义 |
| --- | --- |
| `MAIL_RELAY_ENABLED` | 必须设为 `1` 才启动 |
| `MAIL_RELAY_GMAIL` | 专用 Gmail 地址，同时是唯一收件人 |
| `MAIL_RELAY_GMAIL_APP_PASSWORD` | Gmail 应用专用密码，仅服务端 |
| `MAIL_RELAY_TOKEN` | 单设备独立随机令牌，32–128 个 base64url 字符，可用 `secrets.token_urlsafe(32)` 生成；只录入对应安卓机的中继设置 |
| `MAIL_RELAY_CERT` / `MAIL_RELAY_KEY` | 手机可校验、与中继主机名一致的 TLS 证书及私钥路径 |
| `MAIL_RELAY_DB` | 私有持久化目录里的 SQLite 路径 |
| `MAIL_RELAY_BIND` / `MAIL_RELAY_PORT` | 默认为 `127.0.0.1:8443`，只在受控网络或可信 HTTPS 入口接入，不裸露到公网 |

由服务管理器注入环境变量后启动 `python3 relay/mail_relay.py`。若使用反向代理，不记录 Authorization/请求正文/查询参数，不将 HTTP 请求引导至持有凭据的端点；客户端须直接使用正确的 HTTPS URL。收件方式基于 Gmail 的 SMTP over TLS；此实现未经生产部署或真实邮箱验证。

## HTTP 接口

`POST /v1/mail-notice`，HTTPS，`Authorization: Bearer <device-token>`，`Content-Type: application/json`，指定 `Content-Length`（最多 512 字节），不使用 query 或 chunked。请求体仅可使用下面字段：

```json
{
  "type": "notice",
  "template": "ordinary-notice",
  "eventId": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
  "slotIndex": 1
}
```

`eventId` 是 64 位小写十六进制的、不由短信内容推导的随机事件标识；重试沿用原标识。slotIndex 是系统提供的零基 SIM 槽位（可缺省或 null）。响应正文为空：204 已成功提交 SMTP 或已成功的重复请求；409 同一标识的交付未知，不自动重试；429 每小时最多 12 个新尝试；502 SMTP 结果未确认；503 本地记录暂不可用。持久化七天去重只保存事件标识、到达时间及交付标志，不保存收到的 JSON。204 不表示最终进入 Gmail 收件箱。

## Redmi 真机隔离验收

先安装同一次构建生成的主 APK 和 androidTest APK（不附加授权参数），仅在已授权的自有测试机上执行：

```sh
python3 relay/phone_fixture.py --serial <Redmi 的 ADB 序列号>
```

脚本使用临时本机 HTTPS、仅测试进程信任的短期证书和临时 ADB 反向端口。固定短信在测试进程中合成，进入真实解析及筛选函数，不发运营商短信、不读收件箱、不修改用户设置、不授权短信权限、不投递真实邮件。验收：只允许卡 2，合成卡 1 与未知卡须过滤、卡 2 的重复事件只生成一份无号码/正文的模拟邮件。测试后自动关闭端口和 HTTPS，真运营商是否下发卡槽需另测。
