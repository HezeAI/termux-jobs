# Private 2.1.11-test3 (1559): close and restart

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

This private ARM64 build follows [test2](VALIDATION-2.1.11-test2.md). It
addresses a reported inability to close or restart a chat. The screenshot does
not establish which ownership check failed on the phone.

A stale terminal handle on a different immutable owner no longer vetoes the
selected chat's stop. Conflicting live owners still cause refusal. For the
terminal child, the app captures the child start time at fork and limits the
identity handshake to 100 ms. If later `/proc` reads are unavailable, the
verified original child and the PTY's controlling session ID provide a fallback.
An absent launch identity, conflicting identity or unconfirmed child refuses a
signal. An observed exited child follows the exit/restart path without a signal.
The app does not add a profile or chat migration or reset.

## Checked anew

- The signed release build completed against the local SDK and NDK sysroot.
  The first native build failed because `pipe2` was undeclared under the Android
  build flags; the final implementation uses a bounded socket handshake. Earlier
  concurrent provisional build, JVM and Lint attempts aborted with futex errors;
  the final runs were sequential and those attempts are not passes.
- Seven focused app fixture classes passed 67 tests with no skips. The terminal
  emulator suite passed 154 tests with no skips. The session fixtures include
  peer isolation, saved chat reopening, stale handles and restart. Signals in
  ownership fixtures are intercepted; they do not stop user sessions.
- Task-owned native probes exercised PTY and child identity on
  Android Bionic under PRoot, with two disposable PTYs. Extracted production
  Java ownership checks used intercepted signals. They cover missing/mismatched
  identity, unknown or exited children, loss of a controlling SID after exit,
  and the exit race. No real user session was stopped. Sources and fixtures are
  under pty-close (local evidence: `.verification/pty-close/`; not included in the public source).
- Localization passed for 587 workspace strings and app/shared settings keys.
  Modern Lint 7.4.2 analyzed all five modules: zero errors and 282 warnings.
  Its compile SDK exceeds AGP's tested range, so this is not exhaustive Android
  35 analysis. APK, JVM and Lint stages match all 707 inventoried production
  source paths, including native source. The build staging applies its documented
  Gradle/native transformations; generated and cached inputs are separate.
  Stage comparison (local evidence: `.verification/recovery-1559/final-stage-comparison.json`; not included in the public source).
- An independent reviewer examined the final controller and terminal ownership
  changes and reported no material findings. This did not verify phone behavior.

## Final file

`Termux-Jobs-v2.1.11-test3-arm64.apk` (private local artifact; not included in the public source)
is 40,777,553 bytes, SHA-256
`94ceb2a54903e49780702aa7cba6b9eab6d546aed82b6c97ac272203cc82a9a3`.
The final file passed ZIP integrity, entry and private-path checks, package
`com.termux`, version 2.1.11-test3 / 1559, non-debuggable release, API 26/28,
ARM64, v2 signature and certificate checks. Its package and signer match test2;
its version code increases. Packaged DEX/runtime definitions, selected assets,
ELF architecture and load alignment, stored ZIP alignment and 16 KiB native
library alignment were checked. The packaged terminal library matches this
build's compiled library; all other packaged native libraries match test2.
The prior APK's cached Fedora Glycin asset was preserved byte-for-byte; the
separate root X11 preparation generated different bytes and was not substituted.
Final audit (local evidence: `.verification/recovery-1559/final.json`; not included in the public source).

## Reused

No earlier functional result is claimed as a fresh pass for this revision.
Existing test2 data format and provider behavior are the baseline; no source
migration or data reset was introduced. This is not a guarantee of persistence
in the event of app termination or external provider errors.

## Not checked

The APK was not installed or exercised on a phone. Real close/restart, provider
connections, update installation and data preservation need device checks. The
original cause of the reported interruption remains unknown. No APK or public
release was published, and no user session was stopped.
