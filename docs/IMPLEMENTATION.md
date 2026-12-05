# Implementation status

Living checklist against the universal Android optimization specification. A feature is marked done only when the
implementation, error handling and tests (where the logic is testable off-device) are in place. Platform-dependent
behaviour is verified on the emulator by CI; no physical device results are claimed.

Last audit: 2026-12-05.

## Baseline

- Kotlin 2.1, Compose BOM 2024.12, Material 3, minSdk 28, targetSdk 35.
- Shizuku 13.1.5, dexlib2 3.0.10, kotlinx.serialization, DataStore, Coroutines.
- Unit tests for classifier, plan builder, commands, OEM integrations, AI plan parsing, removal confidence,
  dependency graphs, health parsers, battery analytics and health advice. GitHub Actions builds debug + release,
  runs unit tests and lint; emulator and TV jobs run on demand.
- Repository last known green build: `Default AI profile to Minimal` (2026-12-04).

## Existing, preserved

- [x] Prune debloat engine, plan review, history, restore, emergency ADB script, OEM rules and community database.
- [x] Shizuku/root access layer with user-service and remote-process fallbacks, connection diagnostics.
- [x] Package classification, dynamic protections (launcher/dialer/SMS/keyboard/accessibility/device admin), duplicates,
      installer origin, curated OEM rules and community tier.
- [x] Optimizer: animation scales, display/refresh, background app-ops, battery exemptions, sensitive permissions,
      notifications, storage summary/cache trim, app resources, dexopt, idle maintenance.
- [x] Guard static APK scanner: manifest, signing certificate, DEX capability surface, native libraries, weighted
      explainable score, opt-in VirusTotal hash lookup.
- [x] AI plan import/export, compatibility report, Android TV support, Quick Settings tiles.

## Phase 1 — Debloat intelligence

- [x] Package DNA core: version/SDK, installer chain, storage, signature, permissions, components, shared libraries,
      capabilities, standby bucket, battery-exemption state.
- [x] Explainable removal-confidence assessment with per-factor evidence and an explicit "static inspection cannot prove
      safety" caveat.
- [x] Dependency graph model from NestWarden/UAD dependencies, reverse dependencies, shared UIDs and duplicate groups.
- [x] Package DNA UI in the package detail page, searchable package list already exists.
- [x] Graph screen with installed/unknown nodes, risk colours and navigation to installed packages.
- [ ] Community import of package rules (planned).
- [ ] Signature-based shared-library edge discovery (planned; certificate reads exist but graph only uses known edges).
- [ ] Batch package export/import of custom profiles beyond debloat plans (planned).

## Phase 2 — Performance laboratory and battery

- [x] RAM: total/available/used, pressure, low-memory flag, cached/swap where `/proc/meminfo` exposes it, persisted
      battery history for trend analysis.
- [x] CPU: architecture, core count, per-core current/min/max frequency where readable, real load from `/proc/stat`
      deltas, model from `/proc/cpuinfo`.
- [x] Thermal: `PowerManager` thermal status (API 29+), readable thermal zones, battery temperature, history from
      sampled battery records.
- [x] Storage: volume totals, per-app app/data/cache usage, largest consumers, cache total, links to existing cleanup.
- [x] Battery: level, status, plug state, temperature, voltage, technology, health, current/charge counter where the
      device reports them; honest "not reported" states.
- [x] Battery history, charge/discharge sessions, overnight-drain detection and battery-drain evidence.
- [x] Adaptive recommendations with explicit reasons; no task-killer or fake FPS/battery promises.
- [x] Optional background sampling with WorkManager (off by default, 30-minute periodic work).
- [ ] Large-file scan: needs shared-storage permission; not requested yet, so not shown as available.
- [ ] Per-app memory attribution: requires privileged `dumpsys meminfo`; not implemented.
- [ ] Application battery correlation from `dumpsys batterystats` is available in the optimizer's resource section, not
      yet merged into the Battery Center.

## Phase 3 — Privacy and networking

- [ ] Permission Auditor screen (core data already collected by Package DNA).
- [ ] Tracker Detector with reviewed offline signatures (Exodus data licensing must be settled first).
- [x] APK Inspector (Guard) with manifest/signature/DEX/native inventory and exportable report.
- [ ] Network Center (Wi-Fi, DNS, per-app data, latency).
- [ ] Local VPN firewall (separate, explicit opt-in; single-VPN limitation must be surfaced).

## Phase 4 — Advanced management

- [x] Recovery: captured prior state, verified execution, history, undo, restore-original, emergency ADB script.
- [ ] Configuration snapshots and community profile import.
- [ ] Shizuku Toolbox UI (AppOps and permission operations exist behind optimizer flows).
- [ ] Gaming/performance profiles and optimization simulator.
- [ ] Automation engine beyond battery sampling.

## Phase 5 — Polish

- [ ] Accessibility audit with TalkBack and switch access.
- [ ] Regression matrix on physical Samsung/Xiaomi/HONOR/OPPO devices.
- [ ] Final license and trademark review.
