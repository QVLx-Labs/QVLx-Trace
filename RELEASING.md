# Releasing

1. Update `pluginVersion` in `gradle.properties`, `docs/USER_GUIDE.md`, and the
   changelog.
2. Run the complete clean build:
   `.\gradlew.bat clean :annotations:test :trace-evidence-verifier:test test
   verifyPlugin buildPlugin packageVerificationEvidence`.
3. Confirm the plugin ZIP contains the descriptor, icons, libraries,
   `LICENSE`, and `NOTICE`, and does not contain `examples`.
4. Confirm the user guide matches the tested behavior and supported IDE line.
5. Create and push an annotated Git tag matching the version.
6. Run the Release workflow, enter that tag, and set `prerelease` according to
   the approved release classification. Its public release asset is only
   `qvlx-trace-<version>.zip`; verification evidence remains an internal
   Actions artifact.
7. Review the generated draft and publish it as the approved stable or
   prerelease. A stable release requires a successful clean workflow, matching
   version/tag, three-host plugin verification, and recorded smoke-test
   evidence.

Keep annotation, verifier, example, and verification-evidence archives
internal to engineering/release review unless a specific consumer needs them.

Releases must not claim certification, copy protected standard text, or include customer project data.
