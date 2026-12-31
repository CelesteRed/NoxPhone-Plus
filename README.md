# NoxPhone+

An enhanced, client-side NoxPhone mod for **Minecraft Java 26.4.1, Fabric and Java 25**. Original NoxPhone by **noxcoded (Nox)**; upstream: [phone-mod](https://github.com/sillyuh0-bit/phone-mod). Plus is a separate community development project, not an official upstream release.

## Getting started

Install Fabric and Fabric API for Minecraft 26.4.1, then install one compatible phone mod JAR. NoxPhone and NoxPhone+ share the mod ID `phone`, so do not install both. Press K to pull out the phone and J to use it (configurable keybinds).

Fresh installs connect to the NoxPhone+ relay (`tls://nox.ender.best:25590`). Settings > Relay Server can switch to the original community relay or a self-hosted relay, and Local only turns phone networking off; local apps work either way. Installs that already chose a relay keep it; installs that never set one get the NoxPhone+ address and keep their Local only setting. Microphone access, nearby screen sharing, server presence and UDP are off by default on fresh installs. Existing user settings are preserved. See [release notes and troubleshooting](RELEASE-NOTES.md) for details.

## Downloads

Compiled JARs for each supported Minecraft version are on the [Releases page](https://github.com/CelesteRed/NoxPhone-Plus/releases), with SHA-256 checksums. Each Minecraft version has its own branch (this one is for 26.4.1), and you can build it yourself as described below.

## TikTok

The TikTok app shows tiktok.com laid out like the phone app: swipe through full-screen videos, double-tap to like, open comments, profiles and search. It's unofficial and not affiliated with TikTok.

- **Needs Google Chrome or Microsoft Edge** (or Brave/Chromium) on the computer; Windows comes with Edge. Rinku isn't needed for it. `-Dphone.browser=/path/to/browser` picks a specific one.
- **How it runs:** the app starts that browser hidden in the background, after asking you once, and closes it five minutes after you leave the app, when you leave the world or when the game closes. The browser is controlled over a port that only your own computer can reach.
- **Your account:** you sign in on TikTok's own page; the QR code is the easiest way. The mod doesn't store or read your password. The sign-in is kept in a separate browser profile (`NoxPhonePlus/tiktok` in your local app data), not in your normal browser and not in the game folder. Profile > menu > Log out on this phone deletes it.
- **Keys:** Up/Down swipe (also while walking with the phone in hand), Space pauses, L likes.
- TikTok changes its website often, so parts of the layout can break until the mod is updated.

## Build from source

Install JDK 25. From this checkout, run `./gradlew check assemble` (Linux/macOS) or `gradlew.bat check assemble` (Windows PowerShell: ` .\gradlew.bat check assemble`). Gradle downloads build dependencies on the first run. Use Windows x64 for the native audio regression checks. Build outputs are in `build/libs/`. The source is already recovered; do not run the old source recovery setup to build this version.

## Network and security

Group calls and limited phone-screen sharing require the experimental, authenticated TLS [relay adapter](relay-addon/README.md); they are unavailable on an unmodified relay. This feature has not passed a live multi-client test. Legacy relays are not encrypted and TLS does not provide end-to-end encryption. Optional media features may contact external services when enabled.

See [SECURITY.md](SECURITY.md) for trust boundaries, executable components and how to report issues. Never install a mod solely because it is open source or has a clean antivirus scan.

## Attribution and licensing

Original NoxPhone metadata declares MIT. Preserve the original author's copyright and license notice and the bundled third-party notices. The complete upstream copyright notice and redistribution terms for the included native/audio components must be confirmed before public distribution. Do not assume a project license supersedes third-party terms. This checkout is a release candidate, not a certified security-audited release.
