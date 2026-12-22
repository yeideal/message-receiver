# Repository guide

- `app/` contains the Android client and tests. SMS parsing, filtering, delivery and history are implemented in the `com.mistong.tools.msgreceiver` package.
- `relay/` contains the Python HTTPS mail-notice server and its synthetic test fixture.
- Protocol contracts: [API.md](API.md) and [relay/README.md](relay/README.md).
- Maintainer project documentation and rules are maintained in the `message-receiver` project directory in the Obsidian vault (`AgentDoc/项目文档/message-receiver/`).

## Verification

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
(cd relay && PYTHONDONTWRITEBYTECODE=1 python3 -m unittest -v)
```

Use synthetic messages and authorized devices for verification. Keep real SMS content and credentials out of Git, tests, issue reports and logs. Preserve the separation between generic Webhook delivery and the fixed-template Gmail notification path. Missing or conflicting SIM metadata stays unknown.

Use individual issue branches based on `trunk` and test before merging. Device and production deployment require the maintainer's release process.
