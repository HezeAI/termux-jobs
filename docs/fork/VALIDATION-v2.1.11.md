# Stable 2.1.11 / 1567 validation

Public baseline: v2.1.10 / 1560. The developer reported installed private
2.1.11 / 1565 worked and requested release; the precise scenarios checked were
not reported. Its SHA-256 was
`bb44f143a6872666936bc8f1dd493c043900868a7383dc716365a50ab65b2934`.
The separately requested compact Reasoning UI was added after that acceptance
and has not been tested on the phone. Production source is
`b50aab047120b8d9b33494accd96b1c1f2509fb4`; private
1566 is a fallback and is not the public baseline.

## Checked anew

- The source stage compared 397 Java files with production commit
  `b50aab047120b8d9b33494accd96b1c1f2509fb4` without differences.
  Localization passed for 587 workspace strings and app/shared settings keys
  and format arguments.
- Focused debug JVM tests passed: 70 tests across six classes, with no failures
  or skips. They include 56 AgentChatUi tests, eight timeline tests, Reasoning
  scrolling and live pagination, agent preparation, peer and saved-chat checks.
- The initial GitHub debug CI runs each recorded one failure out of 1,902 tests
  and nine skips. An older view fixture still cast Reasoning to the previous
  text chip. The follow-up updates that fixture to exercise the compact row and
  preserve the original event and streamed-message checks. APK inputs are
  unchanged. [Initial default-branch run](https://github.com/HezeAI/termux-jobs/actions/runs/47669448401) ·
  [Initial release-branch run](https://github.com/HezeAI/termux-jobs/actions/runs/47669448384).
- The release build and two final signed-file audits passed. The ARM64 APK is
  40,779,525 bytes with SHA-256
  `779f75f9ddcca25e30ce49b6fb3def50be251e3970385a2eb55a8ddac58b3650`.
  It is non-debuggable, package `com.termux`, version 2.1.11 / 1567,
  minSdk 26 and targetSdk 28. Its v2 signature certificate SHA-256 is
  `dd37d983cd2496ebe49c7e88ddbc0088f311d38b8a8503e4392c81b48a11a644`.
  The package and signer match stable 2.1.10 / 1560 and the private 1566
  fallback; the version code increases. Checks covered ZIP integrity, signature,
  runtime and DEX, selected assets, native ELF, alignment and known private
  filenames and paths.
- Modern Lint 7.4.2 analyzed all five modules: 0 errors and 282 warnings.
  The compile SDK exceeds AGP's tested range, limiting that analysis.
- The root updater metadata was regenerated from the final signed APK and
  passed local field-parity and manifest validation. A separate
  `WorkspaceUpdatesTest` run passed 12 tests with no skips using the actual
  update metadata and release tag. Public download and phone updater behavior
  remain separate checks.
- The Reasoning brain vector derives from the official Phosphor 2.1.1 regular
  icon archive, SHA-256
  `313332be6190b724da24107addd781799b48bf76b13963f24501112ffe1baadd`,
  under the existing Phosphor license and notice.

## Reused

- No earlier functional results are yet claimed as reused. Compare source,
  settings, dependencies, tools and conditions before recording any result.

## Not checked locally

- Codex, Claude, Gemini and OpenCode currently emit Reasoning rows. The
  common renderer also covers Antigravity, but its headless interface documents
  thinking token counts, not a thinking-text event; no Antigravity Reasoning
  row is established. [Headless CLI documentation](https://antigravity.google/docs/cli/headless/#streaming-json).
- Exact phone scenarios performed by the developer are unspecified. The new
  Reasoning UI, update installation and data preservation are unverified on
  the phone. Local fixtures do not prove live provider or device behavior.
- The local results cover the signed APK and its metadata. The publication
  page records CI and GitHub delivery evidence. [GitHub release](https://github.com/HezeAI/termux-jobs/releases/tag/v2.1.11).

The [independent unsigned reproduction](REPRODUCIBILITY-v2.1.11.md) matched
all 1,181 payloads and the signature-normalized container.
