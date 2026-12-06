# Stable 2.1.10 / 1560 reproducibility

The signed release and independent unsigned compilation used the same ARM64
Android host. The clean source archive was generated from production commit
`deee1a40f3e63e36a2a197765b937516acb98bbf`. The public release also includes
documentation. No private signing key was available to the reproduction job.

Use the [ARM64 procedure](REPRODUCIBILITY-v2.1.9.md#repeatable-procedure)
with this production commit and set the version environment to `2.1.10`
and `v2.1.10-arm64`. In a clean stage, rebuild the project's terminal,
bootstrap embedding and Fedora shim. The generic X11 recipe uses Clang;
this release retains the GCC 15.2 / GNU ld 2.46 variant. The independently
rebuilt GCC output matches the packaged shim. External SDK, pinned bootstrap,
other upstream binaries and cached third-party dependencies were reused.

The [native command lines](reproduction-v2.1.10/native-commands.json),
[Glycin evidence](reproduction-v2.1.10/glycin-reconstruction.json),
[dependency inventory](reproduction-v2.1.10/resolved-dependencies.json)
and [unsigned Gradle command](reproduction-v2.1.10/gradle-command.json)
record the inputs and options. `$PROJECT` denotes the checkout root.
Gradle executed 112 tasks with isolated output, no build cache and no signing.
All 1,180 payloads and the signature-normalized container matched.
[Payload comparison](reproduction-v2.1.10/payload-comparison.json) ·
[Container comparison](reproduction-v2.1.10/container-comparison.json).
This establishes local reproducibility for the recorded build inputs.
