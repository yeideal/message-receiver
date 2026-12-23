<!-- SPDX-FileCopyrightText: 2026 yeideal
     SPDX-License-Identifier: Apache-2.0 -->

# 转发接口

## 通用 Webhook

应用向设置中的目标 URL 发送 HTTP POST，`Content-Type: application/json; charset=utf-8`。以下是合成短信示例。

```json
{
  "type": "sms",
  "sender": "test-sender",
  "body": "Synthetic notification",
  "receivedAt": 1797897600000,
  "slotIndex": 0,
  "subscriptionId": null
}
```

`receivedAt` 为设备接收处理时的 Unix 毫秒时间戳。`slotIndex` 为零基卡槽索引，`subscriptionId` 为 Android 订阅标识，未知值为 `null`。设置页发送测试消息时 `type` 为 `test`，不附加 SIM 字段。

任意 HTTP 2xx 表示该目标请求成功，其他状态视为失败。连接和读取超时均为 10 秒。配置多个目标时逐一发送，至少一个成功时返回成功目标数。通用 Webhook 当前不提供持久重试保证。

## 钉钉机器人

针对 `https://oapi.dingtalk.com/robot/send` 使用钉钉文本消息格式。

```json
{"msgtype":"text","text":{"content":"Synthetic notification"}}
```

配置加签密钥时，应用以 HMAC-SHA256 计算签名并向 URL 添加 `timestamp` 和 `sign`。HTTP 2xx 且响应 JSON 的 `errcode` 为 `0` 才视为成功。

## Gmail 固定通知

独立 HTTPS 端点 `POST /v1/mail-notice`，使用 Bearer 令牌，完整请求和响应约定见 [中继说明](relay/README.md#http-接口)。
