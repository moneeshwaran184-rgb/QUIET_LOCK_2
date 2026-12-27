# QuietLock

Native Kotlin and Jetpack Compose app locker for Android 8.0 and newer. Uses the supplied Material Theme Builder palette from D:/material-theme in both light and dark modes. Branding is QuietLock.

## Build and install

Open this folder in Android Studio with JDK 17. Install Android SDK 35 if requested. Android Studio can generate local.properties for your SDK location.

Run .\gradlew.bat assembleRelease testReleaseUnitTest followed by .\sign-release.ps1 in PowerShell on the signing computer. Distribute only deliverables/QuietLock-release.apk. Keep .release-private confidential. Its password file is protected by the signing Windows account. Back up the keystore and password securely.

Verify the recovery email, then create a PIN. Choose Set up protection, grant Usage Access, return and repeat setup for Display over other apps. Select apps. Enter the PIN directly when the lock screen appears.

## Functionality

PIN setup and confirmation, per-app selection with real icons, search, alphabetical or locked-first sorting, lock all search results, immediate/30-second/one-minute relocking, screen-off reset and wake recheck, optional biometric authentication (off by default), current-PIN verification before changing PIN, appearance settings, permission guidance and connection status.

PIN verification uses salted PBKDF2-HMAC-SHA256 with 210,000 iterations, with the verifier encrypted using an Android Keystore AES-GCM key. Verification runs on a worker thread. Five failed attempts trigger a persisted cooldown that grows up to ten minutes. Device wall-clock changes can affect this local cooldown. PIN entry automatically submits at the configured PIN length, with no artificial waiting period. Existing installations record that length after the first successful manual unlock. Cryptographic verification still takes measurable time and runs off the interface thread. Biometrics use Android's strong-biometric prompt and remain available during PIN cooldown. Any strong biometric enrolled on the phone can unlock the app.

See [email setup](recovery/SETUP.md). The original verified email is encrypted locally using Android Keystore. Forgot PIN requires a one-time email code. Known-PIN changes and normal unlocks work offline. Older installations require the existing PIN before the first email can be linked.

Monitoring polls recent usage events locally while the screen is unlocked. Small app icons load on a background thread. Lazy lists limit screen rendering work. When an app uninstall is attempted, a PIN prompt covers the system uninstall dialog: the correct PIN reveals the uninstall dialog for that uninstall, while Back or leaving the prompt cancels it. Normal app installs are not prompted. Version 1.9.1 checks the release site only when you tap Settings → Check for updates. The app offers Download APK or Not now when a higher version code is available. APK downloads open in your browser. Email setup, recovery, and the in-app uninstall verification use the network.

## Boundaries

This is a supplemental privacy gate, not OS-enforced app isolation. Apps may appear briefly before authentication opens. Notifications, recent-app previews, widgets, split screen and picture-in-picture are not protected. Force stop, safe mode, clearing storage, uninstalling or revoking either special access disables protection. A connected service does not guarantee every launch is intercepted. Manufacturer restrictions may prevent unlock-screen launch. If monitoring is enabled, QuietLock uses Direct Boot to prepare the foreground service, then starts checking apps after the first Android unlock. Only the monitoring opt-in flag is copied to device-protected storage. The standard boot and app update broadcasts also start monitoring when allowed. At startup, QuietLock checks up to five minutes of app transitions from the current boot to find an already-open app. Android can delay or restrict startup. Open QuietLock if monitoring has not resumed. Some apps suppress overlays.

Launchers, this app and the default dialer are excluded from selection; the system Settings app can be selected and locked. Uninstall PIN protection relies on the system package installer's uninstall screen and may not cover every manufacturer's installer or uninstall entry point. The app does not interfere with normal app installs or permission settings. This project has not received store approval.

## Verification

Run `./gradlew.bat testDebugUnitTest` for the relock policy tests. Run `./gradlew.bat connectedDebugAndroidTest` on a dedicated emulator or test device for PIN persistence, throttling, automatic submission, optional fingerprint controls, screen-off/wake and Home/Back navigation tests. These tests clear QuietLock settings on that test device.

Before release, test rapid app switching, Home and Back navigation, notification launches, fingerprint cancellation, rotation, process death, reboot, permission revocation, battery restrictions and service interruption on each supported device. Measure scrolling and authentication latency on an actual low-end phone. Check split-screen and recent-app exposure and keep the limitations visible. Release distribution requires your own signing key. Never distribute the debug signing key as a production credential.

## Platform references

- https://developer.android.com/guide/components/activities/background-starts
- https://developer.android.com/reference/android/app/usage/UsageStatsManager
- https://support.google.com/googleplay/android-developer/answer/10964491

## Optimized test build

Run `./gradlew.bat assemblePerformance` for the optimized, non-debuggable test build. It is signed with the development key so it can update the existing test installation without clearing its settings. This is not a production signing configuration. The packaged copy is `deliverables/QuietLock-performance.apk`.

App sessions remain unlocked through internal activity changes, dialog windows and keyboard events. Real app switches and screen-off still relock according to settings. Lock activity entry and successful dismissal animations are disabled. Android can still briefly display target content before the next usage check.

Destructive instrumentation setup is guarded to run only on an emulator. Set `ANDROID_SERIAL=emulator-5554` when running connected tests. Never run these tests against a personal phone.
