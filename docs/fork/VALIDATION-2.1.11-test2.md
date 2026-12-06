# Private 2.1.11-test2 (1558) saved-chat update

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

The base was the private 2.1.11-test1 / 1557 APK. The reference for the
requested behavior is [the public v2.1.9 controller](https://github.com/HezeAI/termux-jobs/blob/35caf17f034878f1a1328dd4bcbf2c0b3e656038/app/src/main/java/com/termux/app/workspace/WorkspaceController.java)
and the [private 2.1.10-test1 record](VALIDATION-2.1.10-test1-cli-pins.md).
The annotated GitHub tag resolves to the same commit as the local reference.
The 1550 APK's controller bytecode also selects a live terminal or calls the
normal launch path. Its entire DEX is not identical to v2.1.9.

## What changed

On the reported phone, an active chat became unavailable while the developer
worked in another chat. After an application restart three saved Codex cards
displayed an unknown state. The earlier intervention required an update and a
device restart. The specific cause of the original interruption is unknown.
The later inability to open a saved card has an identifiable code path:
the 1557 controller refused to open it when the old service terminal was
missing and its helpers had not written exit receipts in that device boot.

Opening now selects the existing service terminal or launches the original
saved profile using its recorded native conversation ID or provider bookmark.
Local connection IDs change on launch. Historical stop files and boot counts
do not block opening or reserve another profile's conversation. The helper is
contacted only when explicitly stopping a selected run. The terminal ownership
and PID/start checks still apply to signals. Removing a background terminal
preserves the selected peer. A terminal exit proves only that terminal exited.
An independent CLI or external job may outlive it.

Saved non-Codex profiles that really launched in new-conversation mode retain
their assigned provider identifier for subsequent opens. The chooser remains
available for profiles configured to choose a conversation. Codex requires a
recorded ID to resume that particular conversation. OpenCode can resolve a
saved bookmark and Antigravity can resolve its recorded conversation alias
through their existing adapters. Native provider errors, including Antigravity's
existing lease on an already running conversation, are still possible.

The build preserves prior managed profiles and their local history on cold
discovery. It adds no data migration or reset. There is no fork, copied
history, replacement profile, detached chat window or phone-reboot workflow.
Three of the 708 production paths captured from 1557 changed in this task:
WorkspaceController and CodexRpc were modified and CodexBootEvidence was
removed. The Gradle release metadata is separately set to 2.1.11-test2 / 1558.

## Verification scope

The Android fixtures use saved profiles, an inert service/PTY and simulated
helper endpoints. They exercise same-boot reopen of three profiles, sidebar
and card entry points, the same saved identity, new per-run transport, reuse
of a live selected terminal, unavailable service followed by binding, and
explicitly closing only the selected chat. Provider fixtures distinguish
Claude, Gemini sign-in modes, Antigravity and OpenCode. A synthetic
Antigravity helper test additionally verifies reuse of its conversation
UUID. Fixtures intercept signal APIs. No real user processes were stopped.

The first final 12-class run passed 130 of 132 tests. One fixture still
intercepted the old Codex stop entry point. Another expected a missing helper
reply to prevent finishing a verified PTY, a condition the requested rollback
removed. The corrected checks distinguish an unacknowledged helper from a
refused or unowned terminal. Earlier results for the discarded history-copy
design are excluded.

The original phone incident was not reproduced on a device with this APK.
No live provider authentication, APK installation, system reboot or GitHub
publication was performed as part of this verification.

## Delivered file

The final signed ARM64 APK is 40,776,241 bytes. Its SHA-256 is
`5dcf466c0ba0127646fea38652ad3c2d3fe2db7521961f7248a257382789d80e`.
The final file passed the package (com.termux), 1558 version, non-debuggable
release, Android API 26/28, signer continuity with 1557, ZIP structure, ELF
and ZIP alignment, native-byte, DEX/runtime, selected asset and private-path
checks. The discarded recovery classes and boot guard are absent.
Final artifact audit (local evidence: `.verification/recovery-1558/final.json`; not included in the public source).

The corrected saved-chat fixtures passed four of four checks. The corrected
peer and saved-session run passed all 52 tests on the preceding production
revision. The terminal-emulator suite passed all 154 tests; five-module
modern Lint reported zero errors and 282 warnings before the final narrow
saved-mode change. An independent reviewer checked that final change, which
preserves the provider chooser. The broad JVM/Lint runs are not claimed as
fresh results for that last source revision. Per developer instruction the
verified file is delivered before further investigation of interruptions.
