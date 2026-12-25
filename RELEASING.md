# Releasing

1. Update `pluginVersion` in `gradle.properties` and add a changelog entry.
2. Run `.\gradlew.bat clean test verifyPlugin buildPlugin`.
3. Confirm the annotation artifact builds with `.\gradlew.bat :annotations:build`.
4. Confirm the distribution contains plugin code, icons, descriptor, and license notices.
5. Create an annotated Git tag matching the version.
6. Publish through GitHub Actions only after review and verifier compatibility pass.

Releases must not claim certification, copy protected standard text, or include customer project data.
