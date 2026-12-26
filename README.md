# Darts Scorer

**Android 8.0+ · X01 · 1–8 players**

Darts Scorer keeps score for solo practice and multiplayer matches. Enter one total per
visit, follow checkout suggestions and compare your results over time. Scoring, match
history, statistics and local backups work offline without an account.

[Download a release](https://github.com/Evang2/darts-scorer/releases) · [What's changed](CHANGELOG.md) · [Build and test](#build-and-test)

## Install or update

Download the signed APK from [GitHub Releases](https://github.com/Evang2/darts-scorer/releases).
This guide describes version 1.1.0. Check the release title to see which version you are installing.

1. If you already play on this device, save a new, dated **JSON** backup and keep a second
   copy off the device. Preserve existing local and Drive copies before updating. See
   [Backups and reports](#backups-and-reports).
2. If the release provides a SHA-256 file, verify the downloaded APK against it. On Linux,
   run `sha256sum -c DartsScorer-v1.1.0.apk.sha256` in the folder containing both files
   for version 1.1.0. Stop if the checksum differs.
3. Open the APK. If Android asks, allow installation from the trusted app opening the file
   and revoke that permission afterwards. For an existing installation, choose **Update**.
   If Android rejects the update or reports a signature mismatch, keep the current app and
   its data. Do not uninstall or clear storage.
4. Open Darts Scorer offline. After an update, check profiles, settings, completed results
   and unfinished scores before playing or uploading a new backup.

## Play a match

Add profiles on **Players** and choose **New match**. Tap players in throwing order,
select who throws first and choose 301, 501, 701 or a custom starting score. Choose
best-of or first-to, with legs or sets. **Save as defaults** reuses your preferred rules.

- **Straight-in** scores from the first dart. For **double-in**, count the opening double
  and subsequent darts in the visit. Omit any darts thrown before the opening double.
- **Straight-out** allows any legal finish. **Double-out** requires a final double or
  inner bull. The highest three-dart double checkout is 170.
- An overshoot, leaving one on double-out or reaching zero without a legal finish busts
  the visit. The score stays unchanged and the turn ends. Impossible totals are rejected.

### Enter a visit

Player cards stay in throwing order. The active player is highlighted. Type a total to
preview the remaining score. From 501, typing 1, 18 and 180 previews 500, 483 and 321.
**Clear** resets the entry. **Submit** at the bottom right records it.

| Control | What happens |
| --- | --- |
| **26 · 41 · 45 · 60 · 85 · 100** | Replaces typed digits and submits immediately. Normal bust and checkout rules apply. |
| **No Score / Bust** | Records zero and ends the turn in one tap. |
| **Checkout** | Opens confirmation when a legal finish exists. Suggestions and feedback have reserved space above the keys. |
| **Misses** | Before submitting an unsuccessful visit, select a legal number of missed finishing doubles, including zero, or leave it unknown. Select before tapping a quick score or No Score / Bust. |
| **Undo / Redo** | Correct a visit during the session. Undoing a match winner requires confirmation. A new visit replaces the redo history. |

For a finish, choose the winning dart. For double-out, also count every dart aimed at a
finishing double, including the hit. You can optionally record the actual double.
The app checks the reported attempts against the visit. A suggested route never records
an attempt on your behalf.

**Settings** includes theme, keep-awake, haptics, sound and score announcements.
Announcements require an offline English voice on the device.

## Match history and rematches

Open **Players → All Matches** for completed and unfinished matches, newest first.
**View match** shows the match ID, rules, players, results and leg details. Completed
matches open for inspection. Select **Resume match** on an unfinished game to continue it,
or use **Resume latest match** on Players for the most recently updated unfinished game.

After a match, **Done** exits the scoreboard. **Rematch** starts a separate game with
the same rules, players and seat order. The player after the previous match's original
starter throws first, regardless of the winner or final leg. With three players the
opener rotates A → B → C → A. Solo practice keeps the same opener. Earlier results
remain in history.

## Understand your statistics

**Statistics** uses completed matches grouped by their local start date. Select a
player, starting score, participant or date range to explore trends, comparisons and
leaderboards. Participant filters include multiplayer matches. Head-to-head results
cover two-player contests. Solo practice contributes to scoring averages.

The three-dart average is three times the credited points divided by the darts thrown.
First-nine and first-twelve averages restart each leg. Averages to 170 and 100 include
the visit that crosses the threshold when it starts above that threshold.

### Checkout % and Double %

**CO%** measures how often you finish a visit in which you try a finishing double.
**Double %** measures how often an individual dart aimed at a finishing double hits.

| Metric | Calculation |
| --- | --- |
| Checkout % (CO%) | 100 × successful double-outs ÷ visits with at least one finishing-double attempt |
| Double % (D%) | 100 × successful double-outs ÷ darts aimed at finishing doubles, including hits |

| Example | CO% | Double % |
| --- | ---: | ---: |
| 40 left, two misses and a hit at D20 in one visit | 100% (1/1) | 33.33% (1/3) |
| Three misses in one visit, then a miss and a hit in the next | 50% (1/2) | 20% (1/5) |
| 60 left, single 20, miss D20, hit D20 | 100% (1/1) | 50% (1/2) |
| 10 finishes across 16 attempted visits and 35 attempts | 62.50% (10/16) | 28.57% (10/35) |

Counts are pooled per player before calculating percentages. A finishing inner bull
counts. Opening-only doubles, straight-out finishes and visits with zero finishing
attempts do not count. A rate with no attempts is unavailable.

Choose **0** only when you know you made no attempt. Missing counts remain unknown.
With incomplete coverage, recorded-only figures use known attempts and the exact rates
are unavailable. Use **Statistics → History → Review missing visit** to fill in a count
you remember. In 1.0.1, the metric called Checkout % measured accuracy per dart. Use
Double % for that comparison in 1.1.0.

## Backups and reports

Open **Storage & export** and choose the format for your purpose.

| Action | Contents |
| --- | --- |
| **Save JSON** | Profiles and games, including unfinished matches, recorded visits and known darts. The file size limit is 16 MiB. |
| **Save CSV** | Completed-game statistics for selected players and dates, suitable for spreadsheets. |
| **Save PDF** | A readable summary for the selected players and period. |

Keep JSON files private and use a unique filename for each backup. Reports cannot
restore games. Statistics are recalculated from history. JSON excludes device settings,
Google credentials, unsubmitted digits and session redo history.

To check a local backup, choose **Restore file**, review the counts and conflicts, then
choose **Cancel**. To import, first preserve both copies and choose **Merge** only when
you understand the preview. New match IDs are added. Existing IDs keep the local game,
even when the backup contains more visits. The preview flags conflicting versions for
separate review. Newer profile edits win for matching profile IDs. Identical names with
different IDs stay separate.

### Optional Google Drive backup

Each upload replaces the managed file `Darts App/DartsScorer.json`. Keep independent
dated copies. On a new device, review **Restore from Drive** before uploading anything.
Two devices can overwrite each other's snapshots.

Sign in and make a manual backup before enabling **Automatic backup after matches**.
Automatic uploads can be restricted to Wi-Fi. Access may be limited to approved
accounts during Google OAuth testing.

## Build and test

The [domain module](domain/) implements X01 rules, checkout routes, match progression
and statistics in Kotlin. The [Android app](app/) uses Jetpack Compose, Material 3,
Room, coroutines and WorkManager. Room schema 2 retains the automatic upgrade from
schema 1. JSON backups use format version 1.

Open the repository root in Android Studio or use the Gradle wrapper from a terminal.

| Component | Configuration |
| --- | --- |
| Build | Gradle 9.6.0, Android Gradle Plugin 9.5.3, Kotlin 2.2.10 |
| Java | JDK 21 launcher used in CI, [Java 25 daemon](gradle/gradle-daemon-jvm.properties), JDK 11 domain toolchain |
| Android | SDK platform 37.0, target API 37, minimum API 26. See [CI](.github/workflows/android.yml) for Build Tools. |
| UI and data | Compose BOM 2026.02.01, Room 2.8.5, KSP 2.3.6 |

Make the requested JDKs available locally or allow Gradle to provision the configured
toolchains. The initial build needs access to dependencies unless already cached.
Google credentials are optional for development.

```bash
bash ./gradlew :domain:test :app:testDebugUnitTest
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
bash ./gradlew :app:lintRelease :app:assembleRelease
```

With only a disposable test emulator connected, run the Room and Compose tests separately.

```bash
bash ./gradlew :app:connectedDebugAndroidTest
```

CI runs JVM tests and builds the debug, instrumentation and unsigned release APKs.
Compiling the instrumentation APK does not execute its tests. The debug APK uses a
development signing identity. Use the signed release APK for updates to an existing
release installation.

### Configure Drive for a local build

Enable the Drive API and configure OAuth consent in one Google Cloud project. Register
an Android client for `com.evang2.dartsscorer` and the SHA-1 fingerprint of each signing
certificate used for testing. Set `DARTS_WEB_CLIENT_ID` to the Web application client ID
in user-level Gradle properties and rebuild. The app requests the `drive.file` scope.

For sign-in error 28444, check that both OAuth clients belong to the same project and
that the build uses the Web client ID. The [login diagnostic](tools/check-darts-login.sh)
compares an authorized test installation with local settings. It cannot verify the
Cloud configuration. Keep keys, passwords, tokens and personal backups out of Git.
