# NoxPhone+

An enhanced, client-side NoxPhone mod for **Minecraft Java 1.21.11, Fabric and Java 21**. Original NoxPhone by **noxcoded (Nox)**; upstream: [phone-mod](https://github.com/sillyuh0-bit/phone-mod). Plus is a separate community development project, not an official upstream release.

## Getting started

Install Fabric and Fabric API for Minecraft 1.21.11, then install one compatible phone mod JAR. NoxPhone and NoxPhone+ share the mod ID `phone`, so do not install both. Press K to pull out the phone and J to use it (configurable keybinds).

Fresh installs connect to the NoxPhone+ relay (`tls://nox.ender.best:25590`). Settings > Relay Server can switch to the original community relay or a self-hosted relay, and Local only turns phone networking off; local apps work either way. Installs that already chose a relay keep it; installs that never set one get the NoxPhone+ address and keep their Local only setting. Microphone access, nearby screen sharing, server presence and UDP are off by default on fresh installs. Existing user settings are preserved. See [release notes and troubleshooting](RELEASE-NOTES.md) for details.

## Downloads

Official compiled downloads are intended for Modrinth only. This repository provides source and build dependencies for inspection and local builds. No compiled NoxPhone+ JARs, release attachments, or downloadable CI artifacts are provided here. The public source can still be downloaded and built independently.

## Build from source

Install JDK 21. From this checkout, run `./gradlew check assemble` (Linux/macOS) or `gradlew.bat check assemble` (Windows PowerShell: ` .\gradlew.bat check assemble`). Gradle downloads build dependencies on the first run. Use Windows x64 for the native audio regression checks. Build outputs are in `build/libs/`. The source is already recovered; do not run the old source recovery setup to build this version.

## Network and security

Group calls and limited phone-screen sharing require the experimental, authenticated TLS [relay adapter](relay-addon/README.md); they are unavailable on an unmodified relay. This feature has not passed a live multi-client test. Legacy relays are not encrypted and TLS does not provide end-to-end encryption. Optional media features may contact external services when enabled.

See [SECURITY.md](SECURITY.md) for trust boundaries, executable components and how to report issues. Never install a mod solely because it is open source or has a clean antivirus scan.

## Attribution and licensing

Original NoxPhone metadata declares MIT. Preserve the original author's copyright and license notice and the bundled third-party notices. The complete upstream copyright notice and redistribution terms for the included native/audio components must be confirmed before public distribution. Do not assume a project license supersedes third-party terms. This checkout is a release candidate, not a certified security-audited release.
