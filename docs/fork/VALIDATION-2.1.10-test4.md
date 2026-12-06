# Termux Job’s 2.1.10-test4 validation — 2026-12-05

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

The developer supplied two test3 phone recordings. The first opens and
scrolls the sidebar and opens settings and Notes. The second shows the
composer and header switching between the refracted and neutral appearances
during chat motion. The previous renderer produced its WebGL2 result after
the window had drawn and gated it on the sampled scroll position.

## Rendering and cost

On Android 13 or later a hardware-accelerated glass surface records its
current overlay area through a RenderNode and AGSL RuntimeShader. It draws
the result on its first hardware canvas without starting a WebView, polling
for a backdrop, copying pixels to the CPU, or sending images through
JavaScript. The fluted and liquid materials implement the same refraction,
channel dispersion, opposing edge highlights and displaced shadow as the
WebGL design. A shared viewport display list is reused across surfaces;
source, size, scroll position and dirty state determine when to re-record it.
Native text and controls remain separate. Existing secure-window guards
and the static backdrop for full-page sidebar destinations still apply.

Android 8–12L retain asynchronous WebGL2. The compatibility renderer drains
changed layers and then stops scheduling idle frames. It still uses a
deadline while waiting on work. CPU, GPU time and battery consumption for a
complete app session have not been measured. Hardware drawing or shader
failure can use the styled base.

## Verification

**Checked anew.** An isolated Android API 36 HardwareRenderer/ImageReader
fixture executed the production native shader backend with a synthetic
view. Two visible lenses recorded their common backdrop once. Rendering the
unchanged scene again left the counter at one. Scrolling changed the pixel
sample and advanced the counter to two. Explicit invalidation advanced it to
three. Separate vertical-scroll probes returned success for both materials.
The liquid sample changed from RGB (51, 2, 2) to (24, 25, 27). The fluted
sample changed from (56, 10, 10) to (29, 31, 33). Both reported capture
counts of 1, 1, 2, 3. The probe did not install the application.
Liquid (local evidence: `.verification/release-2.1.10-test4/native-glass-probe/liquid.txt`; not included in the public source)
· Fluted (local evidence: `.verification/release-2.1.10-test4/native-glass-probe/fluted.txt`; not included in the public source).

Independent review identified redundant per-lens traversal of the terminal,
stale-frame invalidation ordering on older Android, and a scale animation
that moved the library window after its backdrop had been sampled. Test4
shares the viewport, checks scroll movement before scheduling compatibility
updates, and uses an alpha-only library entrance.

The targeted JVM run passed 111 tests, including the compatibility queue
on emulated API 26 and 28. Three additional UI tests passed on the final
resources. Modern Lint checked five modules with zero errors and 300
warnings. Localization validation passed.
JVM results (local evidence: `.verification/release-2.1.10-test4/java-summary.json`; not included in the public source)
· Additional window checks (local evidence: `.verification/release-2.1.10-test4/ui1503-summary.json`; not included in the public source)
· Lint (local evidence: `.verification/release-2.1.10-test4/lint-summary.json`; not included in the public source).

**Reused.** Project-local build tools, existing signer, and pinned bootstrap
and X11 inputs.

**Not checked.** Opening the final APK's dialogs on the phone, end-to-end
scroll timing, multi-device motion, and energy consumption. The developer's
videos verify the reported test3 behavior. The offscreen probe exercises
the rendering backend independently of actual phone UI gestures.

## Signed file

`build/apk/Termux-Jobs-v2.1.10-test4-arm64.apk` contains `com.termux`
2.1.10-test4 (1553), ARM64, non-debuggable, min API 26 and target API 28.
It is 40,732,373 bytes. Its SHA-256 is
`8e9fddc7750174a62e7e11a336ed6931f13af188fdb708b20ebd6823a5740e32`.
The v2 signer and native libraries match test3 (1552). No data migration was
added. ZIP integrity and alignment, ELF load alignment, packaged assets,
private-file exclusion and DEX class inventory passed. The native glass
backend and shared scene are present in the signed DEX. All 671 compared
production source/resource inputs matched across build and analysis stages.
File evidence (local evidence: `.verification/release-2.1.10-test4/final.json`; not included in the public source)
· Stage comparison (local evidence: `.verification/release-2.1.10-test4/stages.json`; not included in the public source).
