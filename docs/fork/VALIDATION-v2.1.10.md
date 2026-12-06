# Termux Job’s 2.1.10 release validation

This report separates final release checks from historical candidate checks.
Stable 2.1.10 / 1560 is the signed ARM64 release, based on the private
[2.1.11-test3 / 1559](VALIDATION-2.1.11-test3.md) functional source. The earlier
2.1.10 / 1556 candidate and its check results are historical; they do not prove
readiness of the current release.

## Checked anew

The ARM64 release was built locally on Android from the source tree of commit
`deee1a40f3e63e36a2a197765b937516acb98bbf`. All 707 recorded main source
files match the private test3 baseline. The package is `com.termux`, minimum
API 26, target API 28, non-debuggable, Android version code 1560. The v2
signer certificate SHA-256 is `dd37d983cd2496ebe49c7e88ddbc0088f311d38b8a8503e4392c81b48a11a644`.
It matches the previous public stable and private test3 signer.

The final APK is 40,777,109 bytes, SHA-256
`9105915215f531696d4732fef29eb69b4089ad44c9138949ef4eb73841ecd5f1`.
The ZIP structure, stored-entry and ELF alignment, runtime/DEX, required
assets and private-path screening passed. Compared with private test3, 1,178
of 1,180 entries are byte-identical. The manifest and classes2.dex differ;
classes2.dex defines the same 46,269 methods. Six obsolete synthetic method
reference entries are absent. All packaged native binaries match test3.

Full modern Lint completed for five modules with zero errors and 282 warnings.
The compile SDK is newer than the Android Gradle Plugin's tested range.
The public updater manifest and checksums were generated from the signed APK.

## Reused

The 1559 report records 67 focused app fixture tests, 154 terminal emulator tests,
PTY identity probes, localization, five-module modern Lint and independent review
under the conditions described there. Reuse for the final release remains subject
to comparison of sources, settings, dependencies, toolchain and build inputs.
Fixtures intercept signals and do not verify phone or live provider behavior.

## Not checked

Phone installation, data preservation during installation, real close/restart,
full application rendering and motion, provider and account behavior, and the
original incident sequence remain unverified. The original interruption cause
is unknown. The private test3 report does not record phone acceptance.

## Release reproduction and CI

A local clean reproduction from `deee1a40f3e63e36a2a197765b937516acb98bbf`
executed all 112 Gradle tasks. All 1,180 ordered payloads matched the signed
APK. Removing only its 8,192-byte signing block and adjusting the ZIP central
directory offset reproduced the entire unsigned file, SHA-256
`345695bce238aaf2dc57de6d9d811a066449f212ca7d1c39ddaf68b7e10f28c2`.
See [the procedure and evidence](REPRODUCIBILITY-v2.1.10.md).

The release and reproduction checks above ran locally. GitHub Actions
runs debug builds and JVM tests for the [release branch](https://github.com/HezeAI/termux-jobs/actions/workflows/fork-ci.yml?query=branch%3Afork%2Frelease-v2.1.10)
and [main branch](https://github.com/HezeAI/termux-jobs/actions/workflows/fork-ci.yml?query=branch%3Afork%2Fbase).
The GitHub release links the checks associated with publication.
