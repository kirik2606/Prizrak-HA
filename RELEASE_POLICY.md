# Release policy

The existing v5.0.0 release is exempt. Starting with the next release, including patch releases, the following process is mandatory.

1. Pass all required CI checks without weakening tests or security.
2. Publish a GitHub pre-release via CI with the signed APK and a ZIP containing that APK, for manual download and installation. Preserve the official signing identity and upgrade compatibility.
3. Wait for explicit approval from the repository owner after manual testing. Silence or successful CI is not approval.
4. If changes are needed, repeat CI and publish a new pre-release. Approval must identify the exact tested commit and APK SHA-256; changes invalidate approval.
5. Publish the stable release only through the normal CI workflow, after approval and all required checks. Promote the exact approved APK, verifying its digest and signing identity.

CI implementation requirement: enforce a fail-closed owner approval gate before stable publication for versions after 5.0.0. Do not bypass it with manual releases. Keep release permissions restricted and verify that the approval applies to the exact candidate. Until this gate is implemented and validated, do not publish subsequent stable releases.
