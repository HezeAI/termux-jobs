# Termux Job’s 2.1.10

Termux Job’s 2.1.10 refreshes the workspace and updates saved-chat opening and
session isolation. HezeAI maintains this independent Termux fork.

**[Download APK](https://github.com/HezeAI/termux-jobs/releases/download/v2.1.10/Termux-Jobs-v2.1.10-arm64.apk)**

## Changes since 2.1.9

- Liquid and fluted glass surfaces update chat, terminal and menus. General
  settings and workspace icons have been refreshed.
- Previously launched saved chats retain their assigned native conversation ID or
  provider bookmark. Opening a chat selects its existing terminal or resumes that
  recorded conversation. New and chooser profiles keep their original modes; the
  provider must still retain the conversation.
- Close and restart target the selected chat and its local helper. A stale handle
  belonging to another chat does not by itself block the selected stop; conflicting
  ownership or an unconfirmed process identity still causes refusal. Closing a
  background terminal preserves the visible peer.
- First installation uses pinned Codex CLI 0.171.0, Claude Code 2.1.330 and
  Antigravity CLI 1.5.14. Previously installed CLIs remain usable and manual
  CLI updates remain available.

## Compatibility and limits

Android 8 or later, ARM64, version code 1560. Stable 2.1.10 has a numerically
lower version name than private 2.1.11-test3, but a higher Android version code
(1560 versus 1559). A compatible update requires the same package ID and prior
signing certificate. No profile or chat migration, data reset or environment
reinstall is added, and data is not reset automatically. Phone installation and
data preservation during installation have not been verified. Android may stop
running chats during installation. Complete app termination before asynchronous
profile persistence can lose the latest unsaved changes. Provider-side history
and authentication remain subject to the provider. The cause of the earlier
reported chat interruption has not been established.

<details>
<summary>Verification, reproducibility and source</summary>

The [release validation](https://github.com/HezeAI/termux-jobs/blob/v2.1.10/docs/fork/VALIDATION-v2.1.10.md)
records the locally signed ARM64 release, the five-module Lint run (0 errors,
282 warnings), and the limits of the targeted private regression checks.
The [clean unsigned reproduction](https://github.com/HezeAI/termux-jobs/blob/v2.1.10/docs/fork/REPRODUCIBILITY-v2.1.10.md)
matched all 1,180 entries and the signature-normalized container. CI runs
debug builds and JVM tests. Earlier private checks with skips and corrected
fixture failures are documented separately from these final release checks. Local
fixtures do not establish phone interface or live provider behavior. Phone close,
restart, installation and live provider behavior remain unverified.

[Source](https://github.com/HezeAI/termux-jobs/tree/v2.1.10) ·
[Checksums](https://github.com/HezeAI/termux-jobs/releases/download/v2.1.10/SHA256SUMS)

</details>

AI development assistance: OpenAI Codex
