# General settings header — 2.1.10-test5

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

The developer's test4 screenshot shows a small title in the top bar and a
second title and description below it. Test5 moves the bold title and its
description into the existing row beside the menu button. The column wraps
to the available width. The scrolling body starts with Appearance. The settings ScrollView has its
vertical scroll indicator disabled and continues to accept touch scrolling.

The common parent of the app header and page content carries the fluted
glass. Both child backgrounds are transparent on this screen. The header
and body share one continuous set of flutes with no internal glass edge.
Leaving settings releases the parent surface and restores the page
background. The system status bar retains its Android appearance.

The settings regression fixture checks Russian and English labels, their
placement in a single header column, the shared background, its removal
on Back and the existing grouped controls. End-to-end appearance at
different system font scales and actual phone installation remain unverified.

## Sidebar and chat iconography

The app adds 34 dedicated Phosphor 2.1.1 regular vectors and replaces the
paths of 47 existing workspace icon resources. Shared report and text-entry
menus also receive updated copy and share artwork. Android controls whether
overflow menu items display their icons. File, instruction,
skill, usage, permission, update and settings actions have individually
recognizable glyphs on dark tiles. The Application section, settings rows,
file browsers, server controls, desktop tools and diagnostics use the same
treatment. Floating chat header and composer controls retain transparent
surfaces, with original media previews and platform notification artwork. A white robot on blue identifies an agent
session. A mint terminal on dark green identifies a terminal session. Chat
commands, web queries and other web actions have green, blue and violet tiles.
Existing string labels, action routing and status semantics are preserved.
The shared chat label reuses its tile while the glyph and colors are unchanged.

The official package archive was checked against its registry SHA-512. The
vector paths were compared with the upstream SVGs. Both the project and the
in-app notice include the MIT license. The vectors require no new runtime
library. The stop-desktop row retains the assigned idle tile, swaps to
its spinner while waiting, and restores the same tile on acknowledgement.
The minimum calculated contrast in 14 checked foreground/plate pairs was
4.51:1. This is a color calculation rather than a device screenshot.
Verified glyphs (local evidence: `.verification/release-2.1.10-test5/icons.json`; not included in the public source) ·
Color checks (local evidence: `.verification/release-2.1.10-test5/icon-contrast.json`; not included in the public source) ·
[Official artwork](https://github.com/phosphor-icons/core) ·
[Pinned source](https://www.npmjs.com/package/@phosphor-icons/core/v/2.1.1).

## Final APK

`Termux-Jobs-v2.1.10-test5-arm64.apk` contains `com.termux` 2.1.10-test5 (1554), ARM64, min API
26, target API 28 and a non-debuggable release build. It is
40,760,637 bytes. SHA-256 `e1b8c15944b02f60994dedce9e5bbf8fd07be5bd9e207f6b7d7a113b1c246b9c`.
The package ID and signing certificate match test4 (1553). There are no
profile or chat migrations.

**Checked anew.** All 705 compared production inputs matched the APK, JVM
and Lint stages. The final archive passed ZIP integrity, signature, native
alignment, runtime DEX and asset checks. All 83 expected compiled icon
resources were present. Modern Lint checked five modules with zero errors
and 279 warnings. Localization checks passed.
APK evidence (local evidence: `.verification/release-2.1.10-test5/final.json`; not included in the public source) ·
Stage comparison (local evidence: `.verification/release-2.1.10-test5/stages.json`; not included in the public source).

The scoped JVM run exercised 116 tests. Two assertions initially expected the
old 24dp unplated folder and a three-character filename prefix. The updated
fixtures verify the scaled 32dp tile, a separate drawable, sorting and the
preserved selection. All 13 tests in the two affected classes passed on retry.
The other 103 tests passed in the initial run. No test was skipped in this
selection. An earlier broad run on superseded source was canceled.
Initial results (local evidence: `.verification/release-2.1.10-test5/java-initial-summary.json`; not included in the public source)
· Rerun (local evidence: `.verification/release-2.1.10-test5/java-retry-summary.json`; not included in the public source).

**Reused.** Project-local build tools, existing signer and pinned native
inputs. Packaged native libraries match test4 byte for byte.

**Not checked.** Physical phone installation, exact on-screen appearance,
TalkBack, and frame timing. The developer's screenshots describe the
starting UI and desired treatment.
