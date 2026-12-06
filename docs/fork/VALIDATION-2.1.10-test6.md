# Terminal header, submenu icons and chat refraction — test6

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

The developer's test5 screenshots show a colored square inside already
framed navigation buttons and a copy of a link from much higher in the
chat stretched under the stationary composer.

## Changes

- The terminal session header uses the ordinary glass button background
  and plain glyph. File pickers, project file controls, documentation and
  related framed icon buttons use their one outer button surface and a
  separate tinted glyph. The Commands, Aliases and Notes add buttons use a
  bare contrasting glyph on one background with the original hit size; a
  structural test passed, while phone appearance remains unverified.
  Standalone tiles in sidebar and chat rows retain their distinct role.
  Active light buttons use a dark foreground.
- Liquid lens pixels in the interior composite an 80% dark tint over the
  actual Android content behind the surface. Those pixels never sample a
  captured text image. Within the 2 dp inner rim the shader blends in
  refracted samples, including the RGB dispersion and Fresnel highlights.
  The native path returns premultiplied color. WebGL2 returns straight
  alpha for Android bitmap composition. Stale legacy frames with a
  different location or size are excluded from drawing.
- This change addresses the visible duplicate in the interior independently
  of how the old capture obtained that row. The original source of the
  wrong link on the developer's phone has not been established.

## Verification

**Checked anew.** An Android API 36 offscreen HardwareRenderer/ImageReader
fixture placed a white cross on a black destination, then supplied a
contradictory red source to the production liquid renderer. At four vertical
offsets both arms stayed in their original positions. The center measured
RGB (67,69,71), the surrounding interior background (16,18,20), and the
sampled red component appeared at the rim. A separate band-pattern test
used a source larger than the overlay, translated output, different screen
coordinates and a blank lower region. Both shader sources from the updated
WebGL asset linked with glslangValidator. The bounded WebGL payload, row and
channel order and context-loss checks passed in the existing JS fixture.
Hardware output (local evidence: `.verification/release-2.1.10-test6/transmission.log`; not included in the public source) ·
GLSL check (local evidence: `.verification/release-2.1.10-test6/glsl-validation.log`; not included in the public source) ·
JS fixture (local evidence: `.verification/release-2.1.10-test6/webgl-contract.log`; not included in the public source).

**Reused.** Project-local build tools, original signer and pinned native
inputs. The physical-device screenshots describe test5.

**Not checked.** Installation, exact on-screen motion and the original gesture
sequence in the full app on a phone. An attempted standalone Android
ScrollView fixture exited with status 137 before producing a result. The
successful hardware fixture uses synthetic source content.


## Session isolation and incident limitations

The developer reported that chat A turned red after B opened; the subsequent
manual stops were recovery attempts. The old stop marker does not prove the
cause of the initial loss or even identify the affected profile. The historical
marker records an attempted signal rather than verified process termination.
Incident evidence (local evidence: `.verification/release-2.1.10-test6/incident-neighbour.md`; not included in the public source) ·
Runtime analysis and fixture details (local evidence: `.verification/release-2.1.10-test6/runtime-isolation/REPORT.md`; not included in the public source).

The current changes capture the target session for context-menu and close
actions and keep active native conversations and saved user settings scoped to
their owners. New local helper protocols retain the old protocols for existing
sessions. Stop confirmation depends on owned process identity and observed
closure; transient helper refusal can be retried, while missing or unreliable
evidence leaves the outcome unknown. Complete app death before asynchronous
profile persistence can lose the latest unsaved changes. These measures do
not establish the original incident's cause.

The runtime report distinguishes each local fixture from a device check. A
network-guarded Codex 0.174.0 pair passed initialization and read-only calls
over separate stdio pipes, without an account or model turn. Its Unix-socket
variant failed before readiness under the guard, with no established syscall
cause. A guarded real-signal test used only verified task-owned fixture
processes. Legacy fake-process suites that invoke real signal APIs were not
run; the report identifies their replacement checks and limitations. Real
phone, authentication, and cloud-provider behavior remain unchecked.


At simulated Android boundaries, separate tests cover Codex, Claude, Gemini,
Antigravity and OpenCode session selection in the A → B → A sequence and
explicit close of B. These are local fixtures, not phone or cloud tests.
Provider runtime checks have different scope:

- Claude used two Unix listeners and fake backends: stopping A preserved B,
  including refusal/retry, listener receipt, lost reply and prestart cancel.
- Gemini used one helper and a fake IPC CLI to check owned stop, helper and
  listener exit, receipt, lost reply and prestart cancel. It did not use two
  live Gemini helpers. Its non-stop permission fixture asset was unavailable.
- Antigravity used two Unix listeners and fake workers: A stopped while B
  remained active, including worker-close acknowledgement and receipt.
- OpenCode used two helpers and fake HTTP servers: A stopped while B remained
  active, with child-close acknowledgement, listener receipt, and stale-child
  refusal and retry. Both latter checks included lost reply and prestart cancel.
- Each of those four also checked failure before listening, including partial
  synthetic OpenCode server cleanup. Fake process-identity tests intercepted
  signals. Codex used the separate guarded tests described above.

An independent source reviewer reported no material findings on the final
reviewed WorkspaceController source, with eight JavaScript syntax checks and
four signal-intercepted provider-owned, Claude-owned, native-stop and
OpenCode-stop fixtures. This review does not replace final build checks.

## Final candidate evidence

**Checked anew.** Localization key and format validation passed for 587
workspace strings and app/shared settings keys; this is not linguistic review
or a device UI check. Log (local evidence: `.verification/release-2.1.10-test6/localization-current.log`; not included in the public source). Full modern Lint
on the latest source passed for all five modules with 282 warnings and no
errors; the AGP 7.4.2 tested-SDK warning remains.
Summary (local evidence: `.verification/modern-lint-report/summary.json`; not included in the public source) ·
Log (local evidence: `.verification/release-2.1.10-test6/lint-latest.log`; not included in the public source).

A comprehensive diagnostic run on the revision before the last settings
change reported 1,877 app tests, six failures and nine skipped tests. Follow-up
checks and corrections are in progress, including a project-local JDK JPEG
library dependency. This run is not a full-suite pass for the final source.
Diagnostic log (local evidence: `.verification/release-2.1.10-test6/java-freeze.log`; not included in the public source).

The affected 15-class retry ran 126 tests with one failure in the
ActiveChatIsolationTest OpenCode saved-ID UI assertion; the other five earlier
failures passed, including the gallery check with project-local libjpeg. Nine
skips in the comprehensive diagnostic remain skips. The terminal-emulator
suite passed 154 tests with no skips. The terminal-view, termux-shared and X11
unit-test tasks reported NO-SOURCE and do not count as passes.
Module log (local evidence: `.verification/release-2.1.10-test6/modules-latest.log`; not included in the public source).
A subsequent settings and library retry passed 25 tests (13 ActiveChatIsolationTest
and 12 LibraryAddButtonTest), with no failures or skips. This resolves the
remaining fixture assertion, caused by the test looper not yet running the
picker OnShow handler; it does not turn the earlier full
run into a pass. Retry log (local evidence: `.verification/release-2.1.10-test6/settings-library-latest.log`; not included in the public source).

The current candidate's final-file audit passed: `com.termux`, version
2.1.10-test6 / 1555, ARM64, minimum SDK 26, target SDK 28, non-debuggable;
40,778,629 bytes, SHA-256
`f2bdcc8eef621b0d7de35a75ac006d4a09688a5b97c946dceb71a2fed1694c2b`.
The verified v2 signer certificate SHA-256 is
`dd37d983cd2496ebe49c7e88ddbc0088f311d38b8a8503e4392c81b48a11a644`,
matching test5, whose version code is 1554. ZIP integrity and signing structure,
408 stored-entry alignments, 16 KiB native ZIP and ELF alignment, equality of
native libraries to test5, selected assets and private-path screening passed.
The DEX inventory contained 14,703 classes and 31 reviewed optional
references. The 707 eligible production files matched the current source and
all three build stages. This screening does not prove absence of all secrets,
DEX method linkage or phone behavior. Artifact audit (local evidence: `.verification/release-2.1.10-test6/artifact-audit.log`; not included in the public source) ·
Final metadata (local evidence: `.verification/release-2.1.10-test6/final.json`; not included in the public source) ·
Runtime inventory (local evidence: `.verification/release-2.1.10-test6/runtime-final.json`; not included in the public source) ·
Stage hashes (local evidence: `.verification/release-2.1.10-test6/stages.json`; not included in the public source).

**Reused.** The broad app diagnostic predates the last settings change; its
nine skips remain skips. Relevant failures received current targeted repeats,
and the 707 production input hashes matched the audited stages and current
source. The audit applies only to the exact candidate bytes and matched
source; source or artifact changes require reassessment. No installation or publication is
authorized by this report.
