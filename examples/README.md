# QVLx Trace Live Example

This directory is an example Gradle module, not production plugin code. It is
compiled when validating the repository, but it is not included in the QVLx
Trace plugin JAR.

Open `src/main/java/com/qvlx/requirements/Example.java` in IntelliJ to see live
`@Requirements` annotations linked to the development requirements in
`qvlx.atlassian.net`. The example intentionally includes fully traced,
partially traced, and uncovered Java elements so the gutter icons, matrix,
review queue, filters, and navigation can all be exercised.

Build the example from the repository root:

```powershell
.\gradlew.bat :examples:compileJava
```
