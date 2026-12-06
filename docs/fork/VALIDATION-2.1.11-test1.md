# Private saved Codex chat recovery build

Historical private-build record. Local evidence and private artifacts referenced
below are not part of the public source.

## User-visible behavior

2.1.11-test1 (1557) records the current Android boot count and local run ID
for each loaded v4 Codex profile and each newly registered v4 run. Open the
updated app, tap the affected saved chat, then reboot the phone if prompted.
On the next boot, opening that profile uses its existing conversation settings.
The same-boot checks still require the normal stop evidence. This change only
covers the local Codex server and local chat helper. Resuming the conversation
requires its previously saved native conversation ID.

## Checked anew

- Built the signed ARM64 release variant, package com.termux, minimum API 26,
  target API 28. Verified the certificate against the project pin and the
  previous 1556 APK. Verified ZIP integrity, entry inventory, native bytes,
  ELF and ZIP alignment, DEX classes, runtime dependencies and packaged assets.
  Final artifact audit (local evidence: `.verification/recovery-1557/final.json`; not included in the public source).
- Ran localization checks and modern Lint across all five modules. Modern Lint
  reported 282 warnings and zero errors. The APK build's legacy Lint printed
  tool incompatibility diagnostics. Modern Lint (local evidence: `.verification/recovery-1557/lint.log`; not included in the public source).
- The first targeted JVM run passed 47 of 48 tests. The new recovery test
  incorrectly reused an Activity whose controller had detached a navigation
  view. Recreate the Activity for each simulated restart and wait for the
  fixture profile write before reloading. First run (local evidence: `.verification/recovery-1557/test.log`; not included in the public source).

- All three tests in the affected test class passed on the corrected fixture,
  including two attempts in the same boot, then reopening the saved native
  thread on the next boot. It checked the new run ID, saved profile, service
  creation count and zero signal requests. Final test results (local evidence: `.verification/recovery-1557/final-two.xml`; not included in the public source).

## Limits

The recovery scenario uses an inert terminal service and simulated Android
boot counts. On-device installation, boot, reopening the user's conversation
and provider connection require phone verification. The independent reviewer
evaluated the supplied boot predicate and scenario. Its read-only shell calls
were rejected by automatic approval review.
