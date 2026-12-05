# Third-party notices

NestWarden is licensed under GPL-3.0 (see `LICENSE`). It builds on Prune and includes
open-source libraries. This file lists the main components; the authoritative license
text for each project is in that project's repository and, where required, its published
artifact metadata.

## Upstream application and data

| Component | Source | License |
| --- | --- | --- |
| Prune — Android debloater and optimizer | https://github.com/cyb3rl00m/prune-debloater | GPL-3.0 |
| Universal Android Debloater package data | https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation | GPL-3.0 |

NestWarden reuses Prune's debloat engine, classifier, OEM rule sets, history/restore
system and Compose design language. Original copyright notices are preserved in the
source. NestWarden's modifications remain GPL-3.0.

## Runtime libraries

| Component | Used for | License |
| --- | --- | --- |
| AndroidX Core, Activity, Lifecycle, Navigation, DataStore, WorkManager | Android app runtime, Compose integration, local settings, periodic battery sampling | Apache-2.0 |
| Jetpack Compose (UI, Material 3, extended icons) | User interface | Apache-2.0 |
| Kotlin standard library and kotlinx.coroutines | Language runtime and concurrency | Apache-2.0 |
| kotlinx.serialization | Local JSON persistence | Apache-2.0 |
| Shizuku API and provider | Privileged command execution without root | Apache-2.0 |
| dexlib2 (`com.android.tools.smali`) | Static DEX analysis in the Guard scanner | BSD-style; see https://github.com/JesusFreke/smali |

The Guard scanner can optionally send a file hash to VirusTotal only after the user
chooses it and supplies their own API key. No library or service receives app data by
default.

## Distribution

APK builds produced by this repository include the libraries above. If you redistribute
NestWarden, keep this notice, `NOTICE`, `LICENSE` and the license texts required by the
bundled components. The GPL-3.0 requires corresponding source for distributed binaries.
