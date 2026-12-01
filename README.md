# QianLive Android

QianLive is a local Android timer-assistant prototype. It does not use a paid cloud API or send screenshots to a server. Timer text is read on-device with Google ML Kit Text Recognition.

## Included

- Six configurable floating guide areas: Chest Plot 1, Chest Plot 2, Chest Plot 3, Scan Timer, Tap After Timer, and Close UI.
- Floating controls: STOP, PLAY, EDIT.
- Drag an area to move it. In EDIT mode, drag its lower-right handle to resize it.
- Local OCR reads the Scan Timer area using Android Accessibility screenshot support.
- The guidance sequence checks Plot 3, Plot 2, then Plot 1 for five seconds each. If a timer is found, the plot sequence stops.
- When the OCR reads 00:03 or less, QianLive waits ten seconds and then asks the user to perform the next action manually.
- Share Preset and Import Preset save/load the positions and sizes of all six areas.
- Status and permissions screens are provided in the main dashboard.

## Safety and interaction boundary

QianLive does **not** automatically tap chest/reward targets, claim rewards, close another app's UI, or swipe between LIVE streams. The floating areas are visual guides, and the user performs those actions manually. The Close UI area is currently a configurable guide region only.

## Build with GitHub Actions

1. Create a new GitHub repository named `QianLive-Android`.
2. Upload the contents of this ZIP to the repository root. Keep the `.github/workflows/android.yml` file and its folders.
3. Open the repository's **Actions** tab.
4. Select **Build QianLive APK** and press **Run workflow**, or push a commit to `main`/`master`.
5. When the workflow finishes, open its run and download the `QianLive-APK` artifact.

The workflow uses JDK 17, Gradle 8.13, Android Gradle Plugin 8.13.2, compile SDK 36, and ML Kit Text Recognition 16.0.1.

## First run on Android

1. Install the debug APK.
2. Open QianLive and grant **Display over other apps**.
3. Open Android **Accessibility** settings and enable QianLive's accessibility service. This permission is used only for screenshot-based, on-device timer reading.
4. Return to QianLive and press PLAY.
5. Press EDIT to move/resize the six guide areas. Press EDIT again to lock their positions.
6. Put the Scan Timer frame over the timer text. The OCR uses only that selected region.
7. Use Share Preset to save the layout as JSON; Import Preset restores it on another install/device.

## Requirements and notes

- Android 14 (API 34) or newer. The screenshot-of-window API used for OCR requires API 34 here.
- Grant overlay permission and enable the QianLive accessibility service before expecting live OCR status.
- Keep the Scan Timer area tightly around the timer text. OCR accuracy depends on the stream's size, contrast, and placement.
- A LIVE app may block screenshots or use protected content. In that case, QianLive reports that it cannot read the screen.
- The project is supplied as source plus a GitHub Actions workflow. A successful GitHub build has not been verified from this environment.
