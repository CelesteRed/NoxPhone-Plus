# Security and privacy

## What this mod can access

A Java mod runs with the permissions of Minecraft. This project is not sandboxed. The source is provided so users can inspect its behavior; source availability alone does not prove an artifact is safe.

- The relay handles social messages, calls and media when online features are enabled. Fresh installs connect to the NoxPhone+ relay over verified TLS; Local only turns phone networking off, and the original community relay can be chosen in Settings > Relay Server. A legacy relay connection is not encrypted; a verified TLS relay protects traffic in transit to that relay, not from the relay operator.
- Voice and recording require microphone permission in the mod. Advanced audio processing uses native Windows x64 binaries `noxphone_df.dll` (DeepFilterNet) and `noxphone_nn.dll` (nnnoiseless). These run in the game process. Java call sites and bundled notices are in `src/main`; the nnnoiseless build recipe is in `native/nnnoiseless`. Independent native binary provenance and complete redistribution obligations remain to be verified.
- Desktop Now Playing integration contains `assets/phone/nowplaying.ps1`; Java starts a PowerShell subprocess for Windows media-session metadata. Review `media/NowPlaying.java` and that script, including its process-local ExecutionPolicy Bypass argument. This is not an administrator elevation. On supported platforms other media metadata subprocesses may be used.
- Group calling is negotiated only on an authenticated TLS relay with the Plus group capability. The adapter requires independent upstream relay compilation and live staging tests. It does not provide end-to-end encryption or full desktop sharing.

## Reporting

Report suspected security problems privately to the maintainers via an existing trusted contact channel; do not post access tokens, private media or unredacted logs. Include version, reproduction steps and relevant redacted log excerpts. If you suspect compromise, stop using the affected build and preserve evidence for investigation.

## Release verification

Use the exact version and SHA-256 supplied with the official release. A hash identifies bytes, not safety. Compare independently built artifacts where possible; inspect the native dependencies separately. Do not treat VirusTotal results as a guarantee or dismiss detections without investigation. No independent malware audit or reproducible build claim is made for this candidate.

## Build-path privacy

The original local .29 candidate contained build-account names in native diagnostic paths. The prepared public source includes path-redacted copies of both unsigned DLLs; `native/redact_build_paths.py` documents and verifies the exact transformation, restricted to read-only data plus the PE checksum. The executable sections are unchanged. Both native audio engines passed local Windows tests after redaction. The GitHub Windows runner subsequently failed an audio regression check; the independent build is not yet verified. This is a privacy cleanup, not an antivirus remediation or native provenance verification.

## Historical candidate artifact verification

The locally compiled candidate was supplied for inspection. Its two native audio DLLs contained local build-account paths, so that JAR is **not the public release artifact**. This source repository does not host the compiled mod. Hashes identify bytes; they do not establish safety or reproducibility.

| File | SHA-256 |
|---|---|
| `noxphone-fork-1.18.2-plus.10.29.jar` | `beae31c8ff54e892111d3f76ba4c115bfe47fd8e23dba909d70584a2562f3be3` |
| `META-INF/jars/concentus-1.0.2.jar` | `45da39b3f03054b903e2577b4436724c4051ccf58563533258a7ff290f8f7119` |
| `META-INF/jars/jaad-0.8.7.jar` | `de395eb037cad9cfddcfb01ebf483a31a2f3785ff7648991fda1fc78e979266c` |
| `META-INF/jars/jlayer-1.0.1.4.jar` | `8e2cccbf341fa05449cf16c4330211a3cb0c367be5350e5b5909f9563e135445` |
| `assets/phone/nowplaying.ps1` | `da4c1f760746f5611408dfa9023643a6c795bc3c338af6486ba320944e0df560` |
| `win32-x86-64/DeepFilterNet3_onnx.tar.gz` | `c94d91f70911001c946e0fabb4aa9adc37045f45a03b56008cb0c8244cb63616` |
| `win32-x86-64/noxphone_df.dll` | `9830d138fd5d609965fc397b582f22142001831d53bb0c1bad35226236ac8375` |
| `win32-x86-64/noxphone_nn.dll` | `74e9f63afb0ae031eddab1300552a8325ed817ca8df9728e19019008c2cfee0b` |

The listed runtime resources matched the originally supplied candidate JAR before privacy cleanup. The following DLLs in this checkout have had only fixed-length build-path prefixes in their read-only `.rdata` sections and the PE checksum changed. No executable section bytes were changed. See `native/redact_build_paths.py` for input/output hashes and the reproducible transformation. These unsigned DLLs passed the local Windows audio checks after redaction. The subsequent GitHub Actions audio regression check failed, and the final safeguarded release artifact still requires matching verification. Independent native source builds with compiler path remapping are preferred. The original local Git history and antivirus results remain unverified.

| Clean DLL | SHA-256 |
|---|---|
| `noxphone_df.dll` | `3388a41174e2ad6ae9aa609ed16dda1f4969e04e76607dc48c8ad0475932579d` |
| `noxphone_nn.dll` | `ecd0514e44ca488181f8f0d3f60177d05f694a6005cbf7682f0742109dca495d` |
