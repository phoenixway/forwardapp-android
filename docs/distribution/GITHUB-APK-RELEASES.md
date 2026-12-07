# ForwardApp APK releases for Obtainium

The [ForwardApp APK repository](https://github.com/phoenixway/forwardapp-apks) is
the public download channel for signed experimental Android builds. Add that
repository URL in Obtainium after the first release is published. Each release
contains a single standalone universal APK.

## Enable publishing

In the Android source repository's Actions settings:

1. Add the `ACTIONSSECRET` secret. Use a fine-grained GitHub token scoped to
   `phoenixway/forwardapp-apks` with the repository permission **Contents: Read
   and write**. Renew the secret when the token expires.
2. Set the `APK_RELEASE_REPOSITORY` Actions variable to
   `phoenixway/forwardapp-apks` to enable publishing.

Run **Build Android APK** on `dev` with flavor `exp` and build type `release`.
Each successful build of this variant is eligible for publication. Actions
also keeps its usual downloadable artifact.

## Versioning and updates

- Gradle computes the APK version code on both PCs and CI as the number of
  whole seconds since 2025-01-01 00:00:00 UTC. An experimental APK has version
  name `4.0.1.<code>-exp`. Its release tag matches this name. Gradle requires
  the new code to exceed 592, the last published workflow-based code.
- Local numbering uses the computer clock and works offline. With the SDK,
  Gradle distribution and dependencies cached, run
  `./gradlew --offline :app:assembleExpRelease` with the existing release signing
  configuration to build an update. Builds in the same second share a code.
  A clock set ahead of real time can delay later updates.
- For repeatable builds, pass `-PbuildEpochSeconds=<Unix timestamp in seconds>`.
  GitHub publication sets it to the workflow run creation time, so a retry keeps
  its original code. An explicit `-PdistributionVersionCode=<number>` takes
  precedence over both clocks.
- The package ID and release signing configuration match the existing signed
  `exp:release` build. A device already using that build can update in place
  when the signing certificate matches and the release has a higher version code.
- Publication verifies the APK signature and uploads the APK to a draft release
  before making it public. A retry can finish an interrupted draft. Older runs
  that finish late do not replace or supersede a newer published build.

[Obtainium GitHub source documentation](https://wiki.obtainium.imranr.dev/sources/#github)
