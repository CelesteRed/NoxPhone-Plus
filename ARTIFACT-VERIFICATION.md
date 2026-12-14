# Candidate artifact verification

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

The listed runtime resources matched the originally supplied candidate JAR before privacy cleanup. The following DLLs in this checkout have had only fixed-length build-path prefixes in their read-only `.rdata` sections and the PE checksum changed. No executable section bytes were changed. See `native/redact_build_paths.py` for input/output hashes and the reproducible transformation. These unsigned DLLs have not yet been tested after redaction. A fresh build, audio tests, and a new official artifact hash are required. Independent native source builds with compiler path remapping are preferred. The original local Git history and antivirus results remain unverified.

| Clean DLL | SHA-256 |
|---|---|
| `noxphone_df.dll` | `3388a41174e2ad6ae9aa609ed16dda1f4969e04e76607dc48c8ad0475932579d` |
| `noxphone_nn.dll` | `ecd0514e44ca488181f8f0d3f60177d05f694a6005cbf7682f0742109dca495d` |
