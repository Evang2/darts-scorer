<!-- Project guide for contributors and release maintainers. -->
# Darts Scorer

An offline X01 scoreboard for Android 8.0 and newer. Kotlin handles scoring and statistics in
`:domain`. The `:app` module provides the Compose screens, Room database and optional Google Drive backups.

## Play

Add up to eight players to a match in throwing order. Choose a starting score, straight or
double entry and finish, and a format in legs or sets. Enter one total per visit.

- Tap **No Score / Bust** to credit zero immediately. The shortcut does not distinguish the two outcomes.
- If a double was reachable, select the number of misses before submitting an unsuccessful visit.
  Choose zero for no attempts. An unanswered count stays unknown.
- For a double finish, enter the winning dart and attempts including the hit. The final target is optional.
- **Resume latest match** reopens the most recently updated unfinished session.

## Statistics and data

Reports use completed games grouped by local start date. Averages are weighted by darts thrown.
First-nine and first-twelve windows reset per leg. The 170 and 100 averages include the visit
that crosses the threshold. A missing attempt count suppresses the exact checkout percentage.
Solo practice contributes to scoring and is excluded from competitive records.

In **Storage & export**, save selected players and dates as CSV or PDF. Use JSON for recovery.
A JSON file contains all players and games, including unfinished matches. The limit is 16 MiB.
Keep it private. Restore previews the import, preserves local matches on ID collisions and
uses the newest profile timestamp. Export a copy before testing a restore or changing signing keys.

## Build and test

Install Android SDK 37 and the build tools used in the workflow. Use JDK 21 to run Gradle.
The domain toolchain uses JDK 11. Use the checked-in wrapper from the project root.

```bash
./gradlew :domain:test :app:testDebugUnitTest :app:assembleDebug
# With a disposable emulator running
./gradlew :app:connectedDebugAndroidTest
```

GitHub Actions runs the unit tests on pushes and pull requests, compiles the instrumentation
tests, and builds debug and unsigned release APKs. Run device tests separately.
The downloadable CI debug APK uses a temporary signing identity and has Drive disabled.

## Optional Drive setup

Enable the Drive API in one Google Cloud project. Configure the consent screen and add test
users when required. Request only `https://www.googleapis.com/auth/drive.file` for Drive.
Register an Android OAuth client for `com.evang2.dartsscorer` and the SHA-1 of each installed
signing certificate. Use `./gradlew :app:signingReport` for debug.

Create a Web application OAuth client in the same project. Put its **client ID** in the
user-level file `~/.gradle/gradle.properties` and rebuild.

```properties
DARTS_WEB_CLIENT_ID=replace-with-your-id.apps.googleusercontent.com
```

The account picker uses this public ID. Google issues a temporary access token after consent.
No API key or client secret is needed. Never commit passwords, tokens, OAuth downloads or keystores.

Make a manual backup before enabling automatic backups. Each upload replaces the app-managed
`Darts App/DartsScorer.json`. Restore first on a new device. Backups are full snapshots, so
multiple devices can overwrite each other's changes.

## Release checklist

1. Merge the reviewed gameplay and settings changes. Check CI and run the emulator tests above.
2. Keep a separate local JSON backup. Increase the version code for subsequent releases.
3. In Android Studio choose **Build → Generate Signed Bundle / APK**. Choose APK for direct
   installation or Android App Bundle for Play. Use a private release keystore outside this
   repository. Keep an encrypted backup of the key and its credentials.
4. Verify the signed APK with Android SDK Build Tools.

```bash
apksigner verify --verbose --print-certs /path/to/your-signed.apk
```

5. Register the installed app's signing SHA-1 in the Android OAuth client configuration.
   For Play distribution use the Play app signing certificate. Keep the debug client.
6. Test on a separate device or emulator. Check offline scoring, a double-out, undo/redo,
   restart and resume, statistics, JSON restore twice, and an authorized Drive round trip.
   A differently signed release cannot update the debug installation in place.

## Author

[Andreas Evangeliou](https://github.com/Evang2)
