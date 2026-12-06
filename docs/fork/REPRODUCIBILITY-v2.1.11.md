# Stable 2.1.11 / 1567 reproducibility

The independent unsigned ARM64 build uses production commit
`b50aab047120b8d9b33494accd96b1c1f2509fb4`. The clean source archive SHA-256 is
`b09cf8d0b967ed5c7c047f34eda65b7c5edcc0f93d66ab5136142789150e6f04`.
No release signing key was available to the reproduction job. An earlier
Clang-based Glycin build differed from the pinned input. The final build used
the matching GCC recipe described below.

Follow the [ARM64 reproduction procedure](REPRODUCIBILITY-v2.1.9.md#repeatable-procedure)
with the production commit above, version name `2.1.11` and APK tag
`v2.1.11-arm64`. The [2.1.10 build record](REPRODUCIBILITY-v2.1.10.md)
links the unchanged native toolchain, Glycin recipe and dependency inventory.
The tag for 2.1.11 also includes a documentation-only descendant of the
production commit.

The terminal and bootstrap native libraries are built from the production source
with Clang 21.1.8 targeting Android ARM64 API 24, the Android NDK r28b sysroot,
and 16 KiB maximum page alignment. The bootstrap archive is a pinned external
input with SHA-256 `c8d702b6f742935001c37cda81b8ac69504a95d5cf28f2899532dd8cd4b057eb`.
The independently rebuilt terminal and bootstrap libraries match production
hashes. The Fedora Glycin shim is rebuilt from source using GCC 15 and GNU ld;
its output matches the pinned input SHA-256
`1caad510d1f79e0d7823621191c294b64f3e105a228ccc23e7a1ab5631ddac61`.
The Android SDK, pinned X11 downloads, remaining external native binaries and
third-party dependency cache are reused; this does not independently rebuild
those external inputs.

Gradle 7.2 ran the unsigned reproduction offline with no build cache and
reran tasks. All 1,181 ZIP payloads match the signed release. The complete
container matches after removing the validated 8,192-byte signing block. The
unsigned reproduction SHA-256 is
`b981057654966fea175de6341123121e77c38ad739ded49f4388faf95e89f8fc`.
The scope is local reproduction on the ARM64 Android host with the recorded inputs.
See [validation](VALIDATION-v2.1.11.md).
