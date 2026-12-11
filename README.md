# Quiet SIM

Quiet SIM silences incoming cellular calls on one selected SIM during daily quiet hours. It requires Android 11 or later.

## Set up your phone

1. Install the APK, open Quiet SIM, and choose **Set as default Phone app**.
2. Allow SIM access and incoming-call notifications. Allow lock-screen calls if Android offers that setting.
3. Open **Quiet hours**, choose the client SIM, set **From** and **Until**, and turn on the schedule. The suggested schedule is 22:00–07:00 on SIM 2. Intervals can cross midnight and follow the phone’s local time. Identical times keep the schedule inactive.
4. With the phone locked and the schedule active, call each number from another phone. Verify that SIM 1 rings and that SIM 2 stays quiet and appears in **Recents**. Repeat the SIM 2 call outside the interval to check that it rings again.

A silenced call can still be answered from the notification or in-call screen. If you leave it unanswered, Android records it as a missed call. Quiet SIM posts missed-call notifications silently. **Recents** shows the last 50 system call-log entries and labels the SIM when Android can still resolve the account. Quiet SIM requests no network access.

**Why the default Phone role?** Android omits the receiving account from ordinary call screening. The default Phone role exposes the account and lets the app manage ringing. Quiet SIM keeps the other SIM eligible to ring according to your phone’s sound and Do Not Disturb settings. If Android cannot map a call to a SIM, it remains eligible to ring. SIM choices follow Android’s slot numbers, so check the selection after moving or changing SIMs or eSIMs. On Android 11–12, Do Not Disturb suppresses Quiet SIM’s ringtone while active. Carrier-specific ringing, video calls, and in-car calls are outside the app’s voice-call feature set. You can switch back to your previous dialer in **Settings → Apps → Default apps → Phone app**.

## Build and release

Use JDK 21, Android SDK Platform 36.1, and Android Build Tools 36.0.0. Set `ANDROID_HOME` to your SDK or let Android Studio write `local.properties`.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

On Windows, run `.\gradlew.bat` with the same tasks. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions runs the build, tests, and lint on pull requests, pushes to `main`, and version tags. The first release is tagged `v1.0.0`. Push the branch and tag to create a GitHub Release with a signature-verified APK attached. The tag supplies the app version name and code.

```sh
git push origin main v1.0.0
```

For updateable release builds, create and back up a PKCS#12 key with alias `quiet-sim` and set the repository secrets before pushing the tag.

```sh
keytool -genkeypair -storetype PKCS12 -keystore quiet-sim.p12 -alias quiet-sim -keyalg RSA -keysize 3072 -validity 10000
base64 -w 0 quiet-sim.p12 | gh secret set APK_KEYSTORE_BASE64
gh secret set APK_KEYSTORE_PASSWORD
```

Keep the same key and password across versions. With neither secret configured, the workflow creates a GitHub prerelease with an installable, debug-signed test APK. A test build signed by a different key requires a clean install.
