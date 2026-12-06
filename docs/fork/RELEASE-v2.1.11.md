# Termux Job’s 2.1.11

Termux Job’s 2.1.11 addresses agent session preparation and saved new-chat
presets, and makes Reasoning details more compact. HezeAI maintains this
independent Termux fork.

**[Download APK](https://github.com/HezeAI/termux-jobs/releases/download/v2.1.11/Termux-Jobs-v2.1.11-arm64.apk)**

## Changes since 2.1.10

- Agent preparation applies private directory and file permissions in one
  operation. Existing private directories can be prepared again. This addresses
  a reported failure to prepare a session.
- Presets still set to New keep that mode rather than changing to a recorded
  conversation merely because a previous launch assigned an ID. Presets already
  stored as Resume remain as stored.
- Reasoning uses a compact row with a brain icon. Its details wrap short text
  and allow scrolling through longer text.

## Compatibility and limits

Android 8 or later, ARM64, version code 1567. A compatible update requires the
same package ID and signing certificate as the installed app. No profile or chat
migration, automatic data reset or environment reinstall is added. Data
preservation during installation has not been verified. Android may stop running
chats during installation, and complete app termination before asynchronous
profile persistence can lose the latest unsaved changes. Provider history and
authentication remain subject to the provider.

Before updating, save any needed legacy local session as a preset. A legacy
unsaved local session with missing run flags and a lost terminal can be retired;
its local shell history can be removed when history retention is off. Explicitly
saved presets are not affected by that cleanup.

The developer reported that private 2.1.11 / 1565 worked and requested release;
the individual scenarios checked were not specified. Stable 1567 adds the
separately requested Reasoning UI changes, which have not been tested on the
phone. Acceptance does not establish every provider, restart,
recovery or update-installation scenario.

<details>
<summary>Verification, reproducibility and source</summary>

The signed ARM64 APK is 40,779,525 bytes, SHA-256
`779f75f9ddcca25e30ce49b6fb3def50be251e3970385a2eb55a8ddac58b3650`.
Two signed-file audits and 70 focused debug JVM tests passed. Modern Lint
analyzed all five modules with 0 errors and 282 warnings. The compile SDK
exceeds AGP’s tested range. Local updater metadata validation and 12 separate
updater compatibility tests passed. The independent unsigned reproduction
matched all 1,181 payloads and the signature-normalized container.
See the release page for CI results. The [validation report](https://github.com/HezeAI/termux-jobs/blob/v2.1.11/docs/fork/VALIDATION-v2.1.11.md)
and [reproduction report](https://github.com/HezeAI/termux-jobs/blob/v2.1.11/docs/fork/REPRODUCIBILITY-v2.1.11.md)
record the available results and limitations. Local fixtures do not establish
phone UI or live provider behavior.

[Source](https://github.com/HezeAI/termux-jobs/tree/v2.1.11) ·
[Checksums](https://github.com/HezeAI/termux-jobs/releases/download/v2.1.11/SHA256SUMS)

</details>

AI development assistance: OpenAI Codex
