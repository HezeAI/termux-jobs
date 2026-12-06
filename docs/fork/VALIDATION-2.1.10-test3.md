# Termux Job’s 2.1.10-test3 validation — 2026-12-05

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

The developer observed the old panel style appearing before the glass in
2.1.10-test2, including when a new line enlarged the composer. Text seen through
static glass controls also trailed the chat during scrolling. The previous
source cleared the rendered frame when bounds changed, rejected moved bounds
and sent each visible surface through separate PNG and polling steps.

## Candidate behavior

- Paint the glass base immediately. Keep the last frame for the same source and
  session when the composer or other controls resize. Clear frames on history
  or session changes and respect secure windows.
- Capture the selected chat or terminal once per batch. Send up to eight
  surfaces through one bounded local WebGL2 call, with neither PNG encoding
  nor polling. Arrival of new content and chat or terminal scrolling request a
  new frame. Suppress the old refracted text when the sampled viewport is far
  behind. The native glass base remains visible while replacement pixels arrive.
- Use liquid glass for the composer’s Notes and its preview, and for Commands,
  Aliases and Notes and their previews from the terminal input row.
- Apply fluted glass to Agent skills opened from the sidebar, its child
  dialogs, and Desktop programs including the catalog, details, confirmations
  and maintenance progress. The X11 surface has no live capture in this path.
  When it is showing, the flutes render on a neutral backdrop.
- Use fluted glass for the app's device, project and environment file pickers
  from `+`, including their nested dialogs. Keep the parent menu liquid. The
  Android system gallery and permission UI use the platform appearance. The
  app's shared storage-denied confirmation retains its usual liquid style.
- Use liquid glass for Codex speed, opened from the model menu.

The native base and cached frames keep the panel shape and edging while the
renderer responds. A visible change from the base to the fully refracted pixels
is possible. The local checks do not measure display latency or guarantee
frame-synchronous refraction during fast flings on a phone.

The readable Android crash buffer contained no entries. Android denied
ActivityManager exit history to the shell UID. The cause of the possible
crash remains unknown.

## Verification

**Checked anew.**

- The signed ARM64 APK built successfully. All 669 compared production inputs
  match the APK and Modern Lint stages. Modern Lint 7.4.2 analyzed all five
  modules with zero errors and 300 warnings. Legacy packaging Lint emitted
  AndroidX and Kotlin toolchain diagnostics. The Modern Lint result is the
  compatible analysis.
- Raw pixel contract (local evidence: `.verification/release-2.1.10-test3/webgl-contract.log`; not included in the public source)
  covers input limits, channel order, alpha, row order, both modes, batches and
  mock context restoration. The exact GLSL sources (local evidence: `.verification/release-2.1.10-test3/shader.log`; not included in the public source)
  compiled and linked with the project-local validator.
- Localization check (local evidence: `.verification/release-2.1.10-test3/localization.log`; not included in the public source)
  validates the catalogs and format arguments.
- The release JVM run passed 117 tests in 14 selected suites with no skipped
  tests, failures or errors. It covers composer layout, frame retention, stale
  viewport detection, library styling preservation, picker permissions and
  selection, sidebar/skill routes, and desktop program dialogs.
  Suite results (local evidence: `.verification/release-2.1.10-test3/java-summary.json`; not included in the public source)
  · Gradle log (local evidence: `.verification/release-2.1.10-test3/java.log`; not included in the public source).
- Independent GPT‑6.2 Astra Max reviewed the rendering, invalidation and menu
  paths. The implementation addresses findings about scroll state, idle work,
  opaque library panels and the maintenance child dialog.

**Reused.** Project-local Android SDK, release signer and pinned bootstrap
and X11 inputs. All packaged native libraries match test2 byte for byte.

**Not checked.** Phone installation, IME behavior and measured frame latency,
WebGL2 rendering on the target phone, and the actual cause of a possible crash.

## Final package

- `build/apk/Termux-Jobs-v2.1.10-test3-arm64.apk`, 40,729,957 bytes.
- `com.termux`, 2.1.10-test3 (1552), ARM64, min API 26, target API 28,
  non-debuggable. The v2 signature and certificate match test2 (1551).
- SHA-256 `d33de7f01e3e1bfc2bc0f21ab0d6bfa13faee04bc538bf9407fdee66ee0d8bc1`.
- Archive inventory, ZIP offsets, ELF alignment, runtime DEX types, the WebGL
  asset and private-file exclusion passed. No profile or chat migration was
  added. Actual installation and no-data-loss behavior were not checked.

APK evidence (local evidence: `.verification/release-2.1.10-test3/final.json`; not included in the public source)
· Modern Lint (local evidence: `.verification/release-2.1.10-test3/lint-summary.json`; not included in the public source)

## Phone acceptance

Compare test2 and test3 by adding or removing several composer lines without
sending, dragging and flinging the chat and terminal under the overlays, and
opening model speed, the attachment file pickers and sorting, composer
libraries, skills and program windows. Confirm the right glass treatment while
preserving readable labels.
Check the menus with the keyboard open and after switching agent chats. This
candidate was built without installing or running it on the phone.
