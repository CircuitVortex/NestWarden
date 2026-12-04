# NestWarden

Android debloater and APK threat scanner. Shizuku-powered, reversible, offline-first.

Built and signed by GitHub Actions — every push produces an installable APK artifact.

## What it does

**Debloat**
- Recognizes the device: brand, manufacturer, model, codename, Android/SDK, patch level
- Inventories every installed package with version, type and enabled state
- Matches packages against the Universal Android Debloater database (5,399 entries)
- Disables packages through Shizuku with `pm disable-user --user 0`
- Journalled: every action is recorded before execution, one tap restores everything

**APK threat scanner** *(in progress)*
- Static analysis of installed apps and any APK file
- Manifest, certificate, DEX and native-library inspection
- Opt-in VirusTotal hash reputation
- Explainable weighted score with per-finding evidence

## Safety model

- Hard-protected list that can never be disabled (SystemUI, Settings, Phone, GMS, launcher, telephony, providers)
- Disable only — no uninstall by default
- Expert-tier packages require explicit confirmation
- Full journal with one-tap restore
- No IMEI, serial, accounts, contacts, location or app data is ever read

## Requirements

- Android 8.0+ (API 26)
- [Shizuku](https://shizuku.rikka.app/) for any action that changes state
- No root required

## Install

1. Open the latest **Actions** run
2. Download the `NestWarden-debug` artifact
3. Install the APK (allow install from unknown sources)
4. Install Shizuku and start it once via Wireless debugging
5. Open NestWarden → Connect Shizuku

## Build

GitHub Actions handles it: `.github/workflows/build.yml`.

Locally, with JDK 17 and Android SDK:

```bash
gradle :app:assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/`.

## Limits

- Static analysis only — no runtime sandbox, packed or obfuscated malware can evade it
- Not an antivirus — no real-time protection
- Some OEM packages refuse `disable-user`; recovery falls back to `install-existing`

## License

GPL-3.0. The bundled debloat database comes from the
[Universal Android Debloater](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation)
project, which is GPL-3.0.
