# Publishing this fork

Create a GitHub fork of `zhangyushao0/zpenflow` under the intended account, then push the reviewed fork changes. Preserve the upstream commit history and both license files. Publish installer/APK files as GitHub Release assets, not as source commits.

The clean source package excludes developer build tools, downloaded SDKs/drivers, local settings, logs, screenshots, signing keys, private firewall configuration and previous local release bundles. Do not upload the original development folder wholesale.

Local compiler diagnostics can embed absolute source paths in Windows binaries. Build public assets in CI or use Rust's `--remap-path-prefix` for the checkout and dependency directories, then scan the resulting executable as well as the source. The prepared public Windows installer was rebuilt with source paths remapped.

## Current test assets

- Windows: Penflow Lab 0.1.11 MSI, unsigned.
- Android: Penflow Lab 0.1.10 APK, debug-signed with the existing private local debug keystore.

These may be labeled experimental/pre-release builds. Retain the private signing keystore offline for updates; do not add it to the repository or a Release. APKs contain the public certificate and signature, not the private key or pairing password.

The checked-in CI release workflow creates draft releases. Its runner-generated debug APK is explicitly labeled debug. A freshly generated runner key will differ from previous runs and from the existing local test APK, so users cannot rely on it for in-place updates. Configure a persistent private release-signing key through GitHub Actions secrets before using automated Android builds as a public stable update channel. Do not publish a signing key or its passwords in workflow YAML.

Before publishing binaries, retain the notices for bundled third-party driver/tool resources and review their source/distribution terms. The Windows MSI stages the existing resources, but it has no shared-driver install/remove custom actions.

## Local-to-fork mapping

The prepared checkout has an `upstream` remote pointing to the original project. Its `codex/share-ready` branch contains the reviewed working files. Add the authenticated user's GitHub fork as `origin` only after confirming the public destination. Creating a local preparation checkout does not publish it.
