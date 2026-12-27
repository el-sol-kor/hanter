# Third-Party Licenses & Notices

This project (`HANTER`) is licensed under the **Apache License 2.0** (see [LICENSE](LICENSE)). It uses the following third-party libraries and plugins, each governed by its own license terms:

| Dependency | Version | License | Purpose |
|---|---|---|---|
| AndroidX (`core-ktx`, `activity-compose`, `lifecycle-*`, `test:core`) | `1.15.0` / `1.9.3` / `2.8.7` / `1.6.1` | Apache-2.0 | Android core, lifecycle, and Compose integration |
| Jetpack Compose (`compose-bom`, `ui`, `foundation`, `material3`, `material-icons-extended`) | `2024.12.01` | Apache-2.0 | Declarative Android UI toolkit |
| Kotlin & Compose Compiler Plugin | `2.2.10` | Apache-2.0 | Language runtime and Compose compiler |
| [`com.github.mwiede:jsch`](https://github.com/mwiede/jsch) | `0.2.21` | BSD-3-Clause | Pure-Java SSH/SFTP client |
| [`org.bouncycastle:bcprov-jdk18on`](https://www.bouncycastle.org/) | `1.78.1` | Bouncy Castle License (MIT-style) | EdDSA / Ed25519 cryptography provider on Android |
| [`net.i2p.crypto:eddsa`](https://github.com/str4d/ed25519-java) | `0.3.0` | CC0 1.0 Public Domain | Ed25519 support for JSch |
| [`io.noties.markwon`](https://github.com/noties/Markwon) (`core`, `ext-tables`, `ext-strikethrough`, `ext-tasklist`) | `4.6.2` | Apache-2.0 | Markdown preview inside the built-in editor |
| JUnit 4 *(test)* | `4.13.2` | EPL-1.0 | Unit testing framework |
| Robolectric *(test)* | `4.14.1` | MIT | Local Android unit/UI testing |

Review and retain the respective upstream notices when redistributing compiled binaries (APK/AAB).
