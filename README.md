<!-- Player guide and contributor notes for the Android X01 scorer. -->
# Darts Scorer

**[v1.0.1 beta](https://github.com/Evang2/darts-scorer/tree/v1.0.1) · Android 8.0+ · 1–8 players**

Play X01 offline, enter one score per visit and track each player's progress across matches.
The scoreboard suggests checkout routes and saves unfinished games on the device.
No account is required to play, view statistics or restore a local backup.

[Releases](https://github.com/Evang2/darts-scorer/releases) · [Build from source](#build-and-test) · [Roadmap](#roadmap)

## Play a match

1. On **Players**, add profiles and select players in throwing order. Choose **New match**.
2. Pick 301, 501, 701 or a custom score. Choose straight or double entry and finish,
   best-of or first-to, legs or sets, and who starts. Use **Save as defaults** to reuse the setup.
3. Enter the visit total and tap **Submit**. Use **Undo** or **Redo** to correct an entry.
   **No Score / Bust** credits zero immediately without asking which happened.
4. When you finish, tap **Checkout** or submit the remaining score. For double-out,
   select the winning dart and the number of attempts at double, including the hit.
   The finishing double is optional.

**Example — 60 left.** You hit single 20, miss D20, then hit D20. Enter 60 and choose
**dart 3**, **2 attempts** and **D20**. That gives one hit from two attempts, or **50%**.
The suggested route never counts as a recorded hit.

Use **Resume latest match** to reopen the most recently updated unfinished game.
In **Settings**, adjust the theme, keep the display awake, or enable sounds, haptics
and announcements. The announcer needs an English offline voice installed on the device.

## Read your statistics

Open **Statistics** and choose a player. Compare matches, days or players, filter by
opponent or starting score, and explore the charts, match history and leaderboard.
Date ranges include week, month, year, custom dates and lifetime.

| Metric | How it works |
| --- | --- |
| Three-dart average | Total credited points × 3 divided by total darts thrown. |
| First 9 and first 12 | Each leg starts a new window. Short finishes count only the darts thrown. |
| Average until 170 or 100 | Includes each visit that starts above the threshold, including the visit that crosses it. |
| Checkout percentage | Successful double finishes divided by all attempts at finishing doubles, expressed as a percentage. |

When a double was possible but you didn't finish, enter how many darts you aimed at
a finishing double. Choose **0** if you never tried, or **Skip · unknown** if unsure.
A visit total alone cannot tell the app what you aimed at.

If any attempt counts are missing, the app shows a recorded-only breakdown and leaves
the exact rate blank. Go to **Statistics → History → Review missing visit** to fill in
a count you remember. A zero denominator also leaves the rate blank.

Reports use completed games grouped by local start date. Solo practice contributes
to scoring averages and is excluded from competitive records.

## Back up or export

Open **Storage & export** and choose the format for your goal.

| Goal | Option | Contents |
| --- | --- | --- |
| Move to another phone or recover data | **Save JSON** | All profiles and games, including unfinished matches and recorded visits. Limit of 16 MiB. |
| Analyse results in a spreadsheet | **Save CSV** | Completed-game statistics for selected players and dates. |
| Share a readable report | **Save PDF** | Selected players' results for the chosen period. |

**Keep the JSON private.** It includes other players and unrelated matches. Statistics
are recalculated from the saved history. Device preferences and Google credentials
are outside the backup.

To restore locally, choose **Restore file**, check the profile and game counts, then
tap **Merge**. Existing match IDs keep the local copy. For matching profile IDs, the
newer edit wins. Profiles with the same name and different IDs stay separate.
Importing the same file twice should add no games the second time.

### Optional Google Drive backup

Sign in and use **Back up now** once to enable **Automatic backup after matches**.
You can restrict automatic uploads to Wi-Fi. During OAuth testing, Drive access may
be limited to approved test accounts.

> **On a new phone, use Restore from Drive before uploading.** Each upload replaces
> `Darts App/DartsScorer.json` with that device's full snapshot. Two devices can
> overwrite each other's backups. Save a separate local JSON copy before switching devices.

## Roadmap

- [x] **1.0.1 beta** — X01 scoring, saved matches, statistics, settings, exports and Drive backup.
- [ ] **1.0.2 stability** — verify missed doubles, weighted averages, undo/redo and restart recovery against real matches.
- [ ] **Storage and sharing** — test cross-device restores and background retries, then add selective sharing by match, date or opponent.
- [ ] **Scoreboard and accessibility** — refine layouts, contrast, font scaling, screen reader support and score callouts.
- [ ] **Release readiness** — automate device smoke tests, verify signed upgrades and prepare privacy and Google Play testing materials.

## Build and test

The [domain module](domain/) contains the pure Kotlin X01 engine, checkout recommendations
and statistics. The [Android app](app/) uses Jetpack Compose, Material 3, Room, coroutines
and WorkManager. Keep scoring rules in the domain module so they can be tested on the JVM.

Open the repository root in Android Studio. Install Android SDK 37 and the build tools
listed in [Android CI](.github/workflows/android.yml). Use JDK 21 to run Gradle and
make JDK 11 available for the domain toolchain. The offline build needs no Google credentials.

```bash
./gradlew :domain:test :app:testDebugUnitTest :app:assembleDebug

# Run device tests separately with a disposable emulator running.
./gradlew :app:connectedDebugAndroidTest
```

On pushes and pull requests, CI runs the unit tests, compiles the instrumentation
tests and builds debug and unsigned release APKs. The CI debug APK has a temporary
signing identity and Drive disabled. Use a separate emulator to avoid disturbing a signed installation.

### Configure Drive for a local build

Enable the Drive API and configure the OAuth consent screen in one Google Cloud project.
Add test users when required. The app requests only
`https://www.googleapis.com/auth/drive.file` for Drive access.

| OAuth client type | Configuration |
| --- | --- |
| Android | Register `com.evang2.dartsscorer` with the SHA-1 of each signing certificate used for installation. Use a separate client for each certificate. |
| Web application | Copy this client's ID into the user-level `~/.gradle/gradle.properties` file and rebuild the APK. |

```properties
DARTS_WEB_CLIENT_ID=replace-with-your-id.apps.googleusercontent.com
```

Use `./gradlew :app:signingReport` for the debug fingerprint. For error **28444**,
check that both client types belong to the same project and that the APK includes
the **Web application** ID. With the phone connected over USB and debugging authorized,
run [the login diagnostic](tools/check-darts-login.sh) from the project root.

```bash
bash tools/check-darts-login.sh
```

The script compares the installed APK with local settings. It cannot verify the OAuth
client type or Cloud registration. No API key or client secret is needed. Keep keystores,
passwords, tokens, OAuth downloads and personal backups out of Git.

### Release checklist

1. Check CI, run device tests and save a separate local JSON backup. Increase the version code for each update.
2. In Android Studio choose **Build → Generate Signed Bundle / APK**. Use an APK for direct installation or an Android App Bundle for Play. Keep an encrypted backup of the release key and credentials outside the repository.
3. Verify the signed APK with Android SDK Build Tools using `apksigner verify --verbose --print-certs /path/to/your-signed.apk`. Register the installed signing SHA-1 for Google access. For Play distribution, check the Play app signing certificate.
4. Test an update over the previous signed beta using the same signing identity. Check offline scoring, a double-out, undo/redo, restart and resume, statistics, two imports of the same JSON and an authorized Drive round trip on a test device.

## Author

[Andreas Evangeliou](https://github.com/Evang2)
