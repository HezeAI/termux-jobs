# Validation of initial CLI versions in 2.1.10-test1

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

On 2026-11-22, the developer requested a fixed snapshot of current compatible
agent CLI versions for first setup. The installer downloads a versioned archive
and checks its pinned digest. Managed and previously installed private versions
still resolve; the separate Update CLI action continues to query upstream.

| Agent | First-install version | ARM64 input |
| --- | --- | --- |
| Codex | 0.171.0 | [npm platform package](https://registry.npmjs.org/@openai%2Fcodex/0.171.0-linux-arm64), SHA-256 `26ae27788c7d962ae64321aba4673f918b99b40c4655246930bf962fa5b81b01` |
| Claude Code | 2.1.330 | [npm latest and platform package](https://registry.npmjs.org/@anthropic-ai%2Fclaude-code-linux-arm64/2.1.330), SHA-256 `5460d42c696670f4fd2a7ec619719edda14a576b28ee3c289b348ade96efbf6d` |
| Antigravity | 1.5.14 | [Google ARM64 manifest](https://antigravity-cli-auto-updater-974169037036.us-central1.run.app/manifests/linux_arm64.json), SHA-512 `c9b29bba475f63a1a80161ae93ba72b221c7a586d9851e4d0061546704bab66d6b2760b25d716d191724fc7564f3246456ee151e28aa37af48dbcd72bdc6c463` |

Claude 2.1.330 was the current non-prerelease npm `latest` version used by the
app updater. Anthropic's slower `stable` channel reported 2.1.323. The
[native manifest](https://downloads.claude.ai/claude-code-releases/2.1.330/manifest.json)
matched the extracted Claude executable.

**Checked anew:** In isolated ARM64 Ubuntu AI test setups, the production
bootstrap installed all three official archives, reported the expected versions
and exposed the required launch flags. The tests supplied cached archive bytes
in place of network downloads. Reruns reused each installed CLI, and bad archive
bytes were rejected. The Codex voice subtree was absent from the installed
runtime. The isolated preparation, updater, instruction and localization checks
passed. Local evidence is under `.verification/cli-baseline/` and
`.verification/agy-metadata-check/`.

**Reused:** Existing project-local test fixtures and the installed Node runtime
were used as inputs. Earlier APK or device checks do not establish this change.

OpenCode 2.0.28 and legacy Gemini 0.64.0 retain their protocol-specific
integrations. The newer packages require native adapter and permission checks
before changing those pins.

## Private build and final APK

Artifact: `build/apk/Termux-Jobs-v2.1.10-test1-arm64.apk` (40,706,196 bytes).
SHA-256: `58c0cc2fab4f1ae70992efa4aa684f09db92086fdc463fbaf948b508da2094b5`.
It is `com.termux`, versionName `2.1.10-test1`, versionCode `1550`,
ARM64, min SDK 26, target SDK 28 and non-debuggable. The verified signer
certificate matches 2.1.9 (1549). The change does not introduce a profile or
chat-data migration. Phone installation and data behavior are unverified.

**Checked anew:** ARM64 release compilation, resources, packaging and the
required signer gate passed. Final-file checks passed for the APK v2 signature,
ZIP integrity, 408 stored-entry offsets, absence of unregistered ZIP bytes,
the three Android JNI libraries' 16 KiB ELF alignment, and required DEX/runtime
definitions. The final archive has the same 1,145 entry names and all the same
native bytes as 2.1.9. Only the Android manifest, six audited CLI assets and
`classes2.dex` differ. None of the entries are signing or local credential files.

Standalone checks rerun by the verification worker passed for RU/EN localization
(587 workspace strings), isolated preparation and CLI updater, 61 instruction
tests, and affected shell/Python syntax. These are secondhand source and fixture
checks, not a phone test. The legacy AGP lint task emitted the known incompatible
AndroidX lint vendor and Kotlin metadata diagnostics; it is not validation by
the modern lint engine. Modern Lint 7.4.2 passed with zero errors, 299 warnings
and no infrastructure diagnostics across all five modules. The compile SDK
compatibility warning remains. The seven changed production Java and asset
inputs matched the packaging and analysis stages byte for byte.

**Reused:** The unchanged Fedora Glycin shim was extracted from the SHA-256
verified 2.1.9 APK and confirmed against the recorded GCC output. The stock
Clang build would have changed its bytes. The remaining generated X11 inputs
matched the prior release record. Gradle retested the staged input checks and
release signer while packaging the final APK.

**Not checked:** Phone installation, device UI, live provider sessions, and
Android JVM tests. Standalone tests do not replace these checks.
Build logs and final artifact evidence are in
`.verification/release-2.1.10-test1/`.
