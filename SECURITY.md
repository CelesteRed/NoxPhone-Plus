# Security and privacy

## What this mod can access

A Java mod runs with the permissions of Minecraft. This project is not sandboxed. The source is provided so users can inspect its behavior; source availability alone does not prove an artifact is safe.

- The relay handles social messages, calls and media when online features are enabled. Fresh installs connect to the NoxPhone+ relay over verified TLS; Local only turns phone networking off, and the original community relay can be chosen in Settings > Relay Server. A legacy relay connection is not encrypted; a verified TLS relay protects traffic in transit to that relay, not from the relay operator.
- Voice and recording require microphone permission in the mod. Advanced audio processing uses native Windows x64 binaries `noxphone_df.dll` (DeepFilterNet) and `noxphone_nn.dll` (nnnoiseless). These run in the game process. Java call sites and bundled notices are in `src/main`; the nnnoiseless build recipe is in `native/nnnoiseless`. Independent native binary provenance and complete redistribution obligations remain to be verified.
- Desktop Now Playing integration contains `assets/phone/nowplaying.ps1`; Java starts a PowerShell subprocess for Windows media-session metadata. Review `media/NowPlaying.java` and that script, including its process-local ExecutionPolicy Bypass argument. This is not an administrator elevation. On supported platforms other media metadata subprocesses may be used.
- The TikTok app starts the player's installed Chrome, Edge, Brave or Chromium without a window, after asking once, and controls it through the DevTools protocol (`web/HiddenBrowser.java`). It uses a separate profile in the local app data folder (`NoxPhonePlus/tiktok`), which holds the TikTok sign-in; treat that folder like a password. The control port is on 127.0.0.1 with a random number and is open only while the app is in use (and up to five minutes after), but other programs running on the same computer could connect to it during that time. `assets/phone/web/tiktok.js` runs inside tiktok.com to change its layout; it sends nothing anywhere and doesn't read what is typed.
- Group calling is negotiated only on an authenticated TLS relay with the Plus group capability. The adapter requires independent upstream relay compilation and live staging tests. It does not provide end-to-end encryption or full desktop sharing.

## Reporting

Report suspected security problems privately to the maintainers via an existing trusted contact channel; do not post access tokens, private media or unredacted logs. Include version, reproduction steps and relevant redacted log excerpts. If you suspect compromise, stop using the affected build and preserve evidence for investigation.

## Release verification

Use the exact version and SHA-256 supplied with the official release. A hash identifies bytes, not safety. Compare independently built artifacts where possible; inspect the native dependencies separately. Do not treat VirusTotal results as a guarantee or dismiss detections without investigation. No independent malware audit or reproducible build claim is made for this candidate.

## Build-path privacy

The original local .29 candidate contained build-account names in native diagnostic paths. The prepared public source includes path-redacted copies of both unsigned DLLs; `native/redact_build_paths.py` documents and verifies the exact transformation, restricted to read-only data plus the PE checksum. The executable sections are unchanged. Retest both native audio engines before publishing a rebuilt JAR. This is a privacy cleanup, not an antivirus remediation or native provenance verification.
