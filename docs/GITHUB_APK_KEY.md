# Signing key for the GitHub test builds (once, about 15 minutes)

The APKs on the **Releases** page (test builds and stable releases) are signed with a private key kept only in
GitHub secrets. Until December 2026 they were signed with a debug key that sat in this public repository, so
anyone could have made a fake "update" that Android would accept. That key is no longer used anywhere.

Until the steps below are done, the **Build Android app** workflow still builds and checks the app, but publishes
no test build, and **Stable release** stops with an error.

## 1. Make the key
1. On GitHub: **Actions**, then **Create GitHub APK signing key (run once)**, then **Run workflow**.
2. When it shows a green tick, open the run. Under **Artifacts**, download **github-apk-key-KEEP-PRIVATE**.
   The download expires after 1 day.
3. Unzip it. `READ-ME.txt` inside lists everything below, with the new key's SHA-1 and signature hash filled in.

## 2. Add 5 secrets
**Settings > Secrets and variables > Actions > New repository secret**. The name is the file name without `.txt`,
the value is the file's whole content:
- `APK_KEYSTORE_BASE64`
- `APK_KEYSTORE_PASSWORD`
- `APK_KEY_ALIAS`
- `APK_KEY_PASSWORD`
- `ONEDRIVE_APK_SIGNATURE_HASH`

Then save the unzipped folder somewhere private (such as a private Google Drive folder) and delete it from
Downloads. Run the workflow only once: running it again makes a different key.

## 3. Tell Google sign-in about the new key
1. https://console.cloud.google.com, Photo Tidy project, **Clients**.
2. Open the Android client **Photo Tidy test**, replace the SHA-1 with the one in `READ-ME.txt`, and **Save**.
   (The old SHA-1 `7A:ED:9F:...:E0:89` belongs to the retired public debug key. Don't keep it.)

## 4. Tell OneDrive about the new key (only if you set up OneDrive)
1. https://portal.azure.com, **App registrations**, **Photo Tidy**, **Authentication**.
2. Under **Android**, add the signature hash from `READ-ME.txt`, then delete the old one,
   `eu2f0NlRluV1JXY/WkFnAmZu4Ik=` (the retired debug key).

## 5. Publish a new build and clean up
1. **Actions > Build Android app > Run workflow**. A new test build appears under Releases.
2. For a stable release, push a tag such as `v1.0.1` or run **Stable release**.
3. Delete the older releases' APK files (or the old releases) on the **Releases** page, since they are signed
   with the retired key.
4. Anyone who installed Photo Tidy from GitHub must **uninstall it once** and install the new APK. Android won't
   update an app across different keys. The Play Store version is not affected.
