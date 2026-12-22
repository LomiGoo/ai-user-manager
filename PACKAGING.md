# Windows packaging and releases

## Build the Windows installer

Use a Windows build machine with the project JDK (Java 25) and a `jpackage`-supported WiX Toolset (WiX 3, 4, or 5) installed and available on `PATH`. `jpackage` creates the self-contained runtime image and Windows installer; the installed user does not need Java.

Run:

```powershell
./gradlew clean packageWindows
```

Gradle stages the application and runtime dependencies under `build/windows-input`. The installer is written to `build/distribution/Codex User Manager-<version>.exe`. The installer registers the Start Menu entry and desktop shortcut and uses `src/main/resources/assets/codex-user-manager.ico`.

## Set the application version

`appVersion` in `gradle.properties` is the only version value to update. Use `MAJOR.MINOR.PATCH` (for example, `1.0.1`). Gradle uses that value for the JAR manifest, runtime resource, and installer metadata.

## Publish an update

Build and smoke-test the installer, then publish a GitHub Release in `LomiGoo/codex-user-manager` with a matching semantic version tag (with or without a leading `v`). The application checks GitHub's latest stable release endpoint at startup. Draft and prereleases are not offered. Users choose **[V] View Release** to open the release page; installation remains manual.

## Local checks

```powershell
./gradlew test
./gradlew packageWindows
```

The release check has short connection and request timeouts. The main menu shows whether the app is up to date, has an update available, or could not check GitHub. Update installation remains manual.

To build and launch-test the self-contained application directory without WiX, use `./gradlew packageWindowsImage`; the image is placed in `build/distribution`.
