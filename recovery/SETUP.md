# QuietLock email recovery

## Connect Google Apps Script

1. Open [Apps Script](https://script.google.com/home) using just the account that will send the codes. Create a standalone project or open **Extensions → Apps Script** from a private Google Sheet.
2. Replace the editor contents with [Code.gs](Code.gs), save, select **setupQuietLock**, and click **Run**. Review the Google permissions for email, spreadsheets, and cleanup triggers.
3. Open the **Private registration sheet** link in the execution log. Keep access restricted to the owner. The setup function reuses the same spreadsheet when run again. It creates the Registrations tab automatically.
4. Choose **Deploy → New deployment → Select type → Web app**. Run as **Me** and allow **Anyone**. Only the web app needs anonymous access. People with the link can request codes, but the endpoint has no operation to list addresses.
5. Copy the web app URL ending in `/exec` into `quietlockOtpUrl` in [gradle.properties](../gradle.properties). A new deployment URL requires a new APK. For script updates, edit the existing deployment and select a new version to preserve its URL.
6. From the project root on the signing computer, run the commands below. Confirm that the build and signature checks both pass.

```powershell
.\gradlew.bat :app:testReleaseUnitTest :app:assembleRelease
.\sign-release.ps1
```

## Registration and recovery

- New installations verify an email before creating a PIN. On an upgrade from 1.5, enter the current PIN before linking an email. If you leave QuietLock to check your inbox during this upgrade, re-enter your existing PIN on return. Use an inbox accessible independently of QuietLock.
- Ordinary unlocking, biometric authentication, monitoring and changing a known PIN work offline. Select **Settings → PIN length**, choose 4, 5 or 6 digits, and enter the current PIN. Version 1.7 adds a manual update check. Only tapping Check for updates contacts the release site.
- For a forgotten PIN, open QuietLock and tap **Forgot PIN? → Send code**. Only the original address on this installation can be used. Enter the latest code and choose and confirm a new PIN within two minutes. Switching away from the new PIN screen cancels that authorization. Existing protected apps stay selected.
- The app keeps the original email encrypted under Android Keystore. Clearing storage or uninstalling destroys the local binding and app selections. The spreadsheet cannot restore them. There is no email-based recovery for a previous version that never registered an address.

## Removing QuietLock

Settings → Uninstall QuietLock requires the current PIN and an email verification code sent to the bound address. It uses the existing email ownership challenge with recording disabled and does not authorize a PIN reset. Android shows the final system uninstall prompt. System Settings and launcher uninstall remain independent. Removing local app data does not erase a registration row.

## Registration records and privacy

The optional checkbox authorizes a spreadsheet entry. A verified registration adds the normalized address, first and latest verification timestamps in UTC, and a count. Repeat opt-in registrations update the row. Regular unlocks and resets do not write rows. The sheet is independent of PIN recovery and cannot authorize a reset. No PIN, OTP or protected app list belongs in the sheet.

For an Excel snapshot open the private sheet and choose **File → Download → Microsoft Excel (.xlsx)**. The local template starts empty. A download does not synchronize automatically. Delete a row directly in the private sheet to remove a registration record. Keep exports private too.

Google processes the address for mail delivery. Script Properties hold a server secret, sheet ID, and temporary challenge and rate-limit state keyed by a keyed digest of the address. Codes expire after 10 minutes or five failed attempts. A replacement code invalidates the previous code for the same address and purpose. The script limits sends to one per minute and five per hour per address, plus sixty per hour globally, subject to Google's own quotas. Expired records are cleared hourly. A public endpoint can still suffer quota exhaustion. Monitor usage before wider distribution.

## Checks

Run `node recovery/test-script.cjs` for simulated mail and sheet tests. The Android EndpointTest submits an unissued ticket to the configured service without sending email. A healthy deployment returns JSON with status `expired`. A Google sign-in redirect or HTTP 401 means the web app requires sign-in. If setup returns `unavailable`, run setupQuietLock as the deployment owner and check the execution log. Opening the URL directly in a browser uses GET, while QuietLock uses POST.

[Google web app deployment](https://developers.google.com/apps-script/guides/web) · [Apps Script quotas](https://developers.google.com/apps-script/guides/services/quotas)
