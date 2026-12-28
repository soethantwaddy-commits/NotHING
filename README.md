# MeshLink — Android offline chat prototype

## Included in this version
- Light-theme Android app built with Kotlin and Jetpack Compose.
- Nearby Connections P2P cluster discovery and advertising.
- Nearby endpoint list, connection requests and acceptance.
- Basic text chat over connected Nearby Connections endpoints.

## Important limitations
- This is an early prototype. Test with at least two physical Android phones.
- Both devices need this same app installed, Nearby permissions allowed, and Nearby discovery started.
- Nearby Connections uses available Bluetooth/BLE/Wi-Fi transports; it does not guarantee a particular radio or range.
- P2P cluster is not a complete multi-hop mesh relay. Relay routing, message IDs, duplicate suppression, hop limits, delivery receipts and end-to-end encryption are not implemented.
- Voice calls, voice messages and file transfer are not implemented in this version.
- Android permission and radio behavior can vary by OS version and manufacturer.

## Build without installing Android Studio on your phone
A GitHub Actions workflow is included at `.github/workflows/android.yml`.
1. Create a GitHub account and a new **public or private** repository named `MeshLink`.
2. Upload the contents of this project folder to the repository (not the outer ZIP file).
3. Open the repository's **Actions** tab and select **Build MeshLink APK**.
4. Tap **Run workflow**. When it finishes, open the completed run and download the `MeshLink-debug-apk` artifact.
5. Extract the downloaded artifact ZIP on your phone and install `app-debug.apk`. Android may ask you to allow installation from that browser/file manager.

The workflow builds a debug APK for testing, not a Play Store release. Do not install APKs from unknown repositories.
