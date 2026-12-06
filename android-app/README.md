# Photo Tidy (Android, version 0.1)

Finds duplicate photos on your phone and sorts photos by where they came from.

## What it does
- **Duplicates**: finds *exact copies* (identical files) and *look-alikes* (the same photo resized or
  re-compressed, e.g. a WhatsApp copy of a camera photo, or near-identical burst shots).
  Each set is shown side by side with size, resolution, date and folder. The best-quality photo is
  suggested as the one to keep; you can change that.
- **Sources**: labels every photo as Camera, WhatsApp, Screenshots, Downloads, Telegram, Instagram,
  Facebook, Snapchat, Bluetooth/Nearby Share, Edited or Other.
- **Organise**:
  - "Sort into folder" moves a source's photos to `Pictures/Sorted/<Source>` (shows as an album in
    your gallery and in Google Photos under "Photos on device").
  - Duplicates: **Move to "To delete"** (parks them in `Pictures/To delete` to bulk-delete later from
    the "To delete (review)" entry) or **Delete** (goes to the phone's trash, restorable ~30 days).
  - Nothing is moved or deleted without two confirmations: one in the app, then Android's own dialog.

## Why on-device and not "connect to Google Photos"
Since 31 March 2025 Google's Photos Library API only lets apps read photos the app itself uploaded,
and the Picker API only returns photos you pick by hand, so no app can scan a whole Google Photos
library any more. Photo Tidy reads the photos stored on the phone instead, which also keeps the
folder information that tells us the source. Photos that exist only in the cloud (already removed
from the phone) are not scanned.

## How to install it (easiest)
GitHub builds the app automatically every time the code changes.
1. On your Android phone (Android 11 or newer), open this repository on github.com, signed in.
2. Go to **Releases** (right side, or the "Releases" link on the main page) and open the newest
   "Photo Tidy 0.1.x".
3. Tap the `.apk` file to download it, open it, and allow "install unknown apps" for your browser
   when Android asks. Newer builds install over the old one.
4. In the app: allow access to photos ("Allow all"), then tap **Scan my photos**.

## How to build it yourself (optional, needs a computer)
You need: a computer (Windows, Mac or Linux), **Android Studio** (free:
https://developer.android.com/studio), an Android phone running **Android 11 or newer**, and a USB cable.

1. Install Android Studio and open it once so it finishes its setup.
2. Unzip this folder, then in Android Studio choose **File > Open** and pick the `PhotoTidy` folder.
   Wait until the bottom bar says the Gradle sync finished (first time: a few minutes).
3. On the phone, turn on **Developer options** (Settings > About phone > tap "Build number" 7 times),
   then turn on **USB debugging** in Settings > System > Developer options.
4. Plug the phone in and accept the "Allow USB debugging?" prompt on the phone.
5. In Android Studio pick your phone at the top and press the green **Run ▶** button.
6. In the app: allow access to photos ("Allow all"), then tap **Scan my photos**.

Tip: to get an installable file instead, use **Build > Build App Bundle(s) / APK(s) > Build APK(s)**;
the APK lands in `app/build/outputs/apk/debug/`.

## Code map
- `data/SourceDetector` (PhotoSource.kt): rules for Camera/WhatsApp/... by folder, file name and saving app.
- `data/Hashing.kt`: exact fingerprint (SHA-256) and look-alike fingerprint (64-bit difference hash).
- `data/DuplicateFinder.kt`: groups matches; strictness Strict/Normal/Loose = 3/6/10 differing bits.
- `data/HashCache.kt`: remembers fingerprints so re-scans are fast.
- `data/MediaActions.kt`: Android trash / edit-permission requests and folder moves.
- `ui/`: screens (Jetpack Compose) and the view model.
