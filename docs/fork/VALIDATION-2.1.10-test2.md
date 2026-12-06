# Termux Job’s 2.1.10-test2 validation — 2026-12-05

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

This private candidate starts implementing the [glass treatment](DESIGN.md#proposed-glass-treatment-for-chat-terminal-and-menus--2026-12-05)
and fixes two terminal lifecycle paths. The working 2.1.10-test1 APK and the
public v2.1.9 release remain separate artifacts.

## Scope

- Removal of an exited background terminal preserves the selected terminal
  across the service list callback. Removal of the selected terminal still
  selects a surviving neighbour.
- The terminal retries interrupted waits and distinguishes a confirmed
  child exit from a wait failure. An unconfirmed wait displays an unknown
  status, hides the stale PID and stops accepting terminal input without
  closing the PTY. Stop validates the original child's start time and
  relationship to the app. A pending confirmed exit remains eligible for the
  normal close or restart callback. A refusal or later wait failure clears
  only the affected handle's pending operation. Unstarted terminals can be
  cancelled without a process signal.
- The local WebGL2 renderer handles floating chat and terminal controls,
  confirmation and model dialogs and the `+` menu. The fluted treatment
  covers the sidebar, its popovers and the connected workspace menus. The
  selected chat or terminal supplies the backdrop. Android continues to draw
  the controls and text. The renderer runs without a network or storage
  bridge and drops previous frames when the selected process, history or
  surface geometry changes.
- A full-page destination from the sidebar uses a still capture once its
  navigation hides the workspace. On a device without a usable WebGL2
  renderer the existing panel surface is available. The Android WebView
  results on a phone, contrast across actual sessions, and frame pacing are
  unverified. Separate screens such as About and the Codex speed subdialog
  retain their existing surface.

The report of an active chat turning red in 2.1.10-test1 remains
unattributed. The screenshot confirms that another Codex chat still showed
running. The readable Android logs and the app profile file supplied no
incident exit status. The working directory still had modifications on disk.
See the session diagnosis (local evidence: `.verification/source/session-lifecycle-audit/REPORT.md`; not included in the public source).

## Verification

The native fixture injects wait and signal results and tests child identity,
queued exit, and failure handling without targeting real processes. The
workspace disposition fixture checks that a wait failure or refusal clears
only its own pending close or restart. The exact GLSL ES3 sources passed the
local [glslang validator](https://packages.debian.org/bookworm/arm64/glslang-tools/download).
The mock WebGL fixture checks the JavaScript protocol and context loss. The
standalone GLES3 pbuffer attempts could not initialize either system EGL or
Termux Mesa in this environment. No phone APK was installed.

The workspace uses no extra process reaper for these PTY children in the
inspected source. The synchronization and nonreaping observation cover the
project's own wait and stop race. Independent native reaping outside this path
and real Android process behavior remain separate checks.

## Final file

- Artifact `build/apk/Termux-Jobs-v2.1.10-test2-arm64.apk`
- Package `com.termux`, ARM64, version 2.1.10-test2 (1551), min API 26,
  target API 28, non-debuggable
- SHA-256 `6654d1dd97993fa8616d28fce87e0b5c3a7c886b086e007b6eda4cc55efe3beb`
- The v2 signature and certificate match 2.1.10-test1 (1550). The higher
  version code permits update compatibility. No profile or chat migration
  was added. Actual device installation and data behavior were not checked.
- The APK passed ZIP integrity, entry alignment, JNI ELF alignment, runtime
  DEX inventory, asset identity, and private-file exclusion. The rebuilt
  terminal JNI library differs from test1. The bootstrap and Android X11
  libraries and Fedora compatibility asset match test1 byte for byte.

## Check record

**Checked anew.** The signed build completed. Modern Lint 7.4.2 ran for all
five modules with zero errors and 300 warnings. It retained the known
compile SDK support warning. Legacy packaging Lint emitted AndroidX and Kotlin
toolchain diagnostics and is not included as a successful analysis. All
669 checked production file identities match the build and Lint stages.
RU/EN catalog validation, shader compilation, mock WebGL, the wait and close
fixtures, and the input queue check passed. The queue check confirms that
refusing input does not close its reader. The final targeted release JVM
run covered 44 tests across session selection, restart, lifecycle, sidebar
and composer controls. Gradle reported success and the five selected suites
recorded zero failures, errors or skips. The outer command session returned
143 after Gradle wrote its successful result. An earlier debug run found
five failures in the restart fixture because it intercepted the previous
stop API. The final run used the updated fixture.

**Reused.** The project-local Android build tools, existing release signer,
bootstrap and pinned X11 inputs. Final-file checks were run again.

**Not checked.** Phone installation, phone rendering and frame rate, the
reported incident's actual exit code, and concurrent platform or third-party
reaping outside the inspected project child lifecycle.

Build and package evidence (local evidence: `.verification/release-2.1.10-test2/final.json`; not included in the public source)
· Modern Lint summary (local evidence: `.verification/release-2.1.10-test2/final-lint-summary.json`; not included in the public source)
· Targeted JVM run (local evidence: `.verification/release-2.1.10-test2/java-final.log`; not included in the public source)
· Native wait fixture (local evidence: `.verification/source/wait-status/check.py`; not included in the public source)
