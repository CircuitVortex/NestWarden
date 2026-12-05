# NestWarden

**Android debloater, optimizer and APK threat scanner.** Shizuku-powered, reversible, offline-first.

> **Built on [Prune](https://github.com/cyb3rl00m/prune-debloater)** by
> [cyb3rl00m](https://github.com/cyb3rl00m) — GPL-3.0. The debloat engine, package
> classifier, OEM rule sets, plan/restore history and Compose design language all come
> from Prune. NestWarden is a rebranded fork with a new visual identity and an added
> APK threat scanner. See [NOTICE](NOTICE).

## Features

**Debloat (from Prune)**
- Detects manufacturer and firmware, loads per-OEM rules for Samsung, Pixel, Xiaomi,
  Huawei, Honor, OPPO/OnePlus/realme, Motorola and a generic Android set
- Classifies every package: what it is, removal risk, dependencies and "needed by"
- Four debloat levels with a review screen before anything runs
- Every change recorded with its prior state, verified after, and undoable
- Emergency restore script export

**Optimize (from Prune)**
- Background app-ops, idle maintenance, cache trimming and animation scales
- Recommendations based on real usage data

**System health (new in NestWarden)**
- Measured RAM pressure, per-core CPU load and readable frequencies, thermal status and
  sensors, battery level/current/temperature/health, and storage totals
- Explainable advice derived only from measurements; no task killers, fake FPS or invented
  battery-health numbers
- Optional 30-minute battery sampling (WorkManager, off by default) with local history,
  charge/discharge sessions and overnight-drain evidence; clearable at any time

**Package DNA (new in NestWarden)**
- Install source, signer, SDK levels, storage, permissions, exported components and
  privileged capabilities read through public Android APIs
- Explainable removal confidence with per-factor evidence and an explicit reminder that
  declared inspection cannot prove removal is safe
- One-hop dependency graph from the rule database, shared UIDs and duplicate groups, with
  installed/unknown nodes and navigation back to installed packages

**Threat scanner (new in NestWarden)**
- Static analysis of any APK file or installed app
- Manifest/permissions, signing certificate, DEX API surface, native libraries
- Detects accessibility-service, device-admin and notification-listener capabilities
- Explainable weighted 0–100 score with per-finding evidence and MITRE-style rationale
- Opt-in design: never auto-acts, never uploads by default

## Requirements

- Android 9+ (API 28)
- [Shizuku](https://shizuku.rikka.app/) for privileged actions (no root required)
- Root is optional and detected automatically

## Build

GitHub Actions builds every push — see the **Actions** tab for the APK artifact.
Locally:

```bash
./gradlew :app:assembleDebug
```

## Credits

NestWarden would not exist without **Prune**:

- Upstream: https://github.com/cyb3rl00m/prune-debloater
- Author: cyb3rl00m
- License: GPL-3.0

The Universal Android Debloater package database is also GPL-3.0:
https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation

NestWarden's additions (threat scanner, system health, Package DNA, dependency graph,
rebrand and retheme) are released under the same GPL-3.0 license. Original copyright
notices are preserved. Third-party libraries are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## License

GPL-3.0. See [LICENSE](LICENSE).
