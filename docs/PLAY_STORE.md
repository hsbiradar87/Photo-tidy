# Publishing to the Play Store (automatic updates)

After a one-time setup, every change to the app is built on GitHub and uploaded to the Play Store's
**Internal testing** track automatically. You promote a version to the public with one button.
No computer or coding needed; everything happens on github.com and play.google.com.

## Step 1. Play Console account and app (once)
1. Sign up at https://play.google.com/console (one-time fee of US$25, identity check).
2. **Create app**: name "Photo Tidy" (or your choice), App, Free.
3. The app's package name is `com.phototidy.app`. If Play says it's taken, tell Claude and it will be changed.

## Step 2. Create your upload key (once, about 3 minutes)
The upload key proves to Google that new versions come from you.
1. In the GitHub repo open **Actions** > **Create Play Store upload key (run once)** > **Run workflow**.
2. When it finishes (green tick), open the run and download **play-upload-key-KEEP-PRIVATE** under Artifacts.
3. Unzip it. In the repo go to **Settings > Secrets and variables > Actions > New repository secret** and
   add 4 secrets. The name is the file name without `.txt`, the value is the file's content:
   `UPLOAD_KEYSTORE_BASE64`, `UPLOAD_KEYSTORE_PASSWORD`, `UPLOAD_KEY_ALIAS`, `UPLOAD_KEY_PASSWORD`.
4. Keep the unzipped folder safe (e.g. in Google Drive). The download link expires after 1 day.

## Step 3. First upload (by hand, once)
1. **Actions** > **Publish to Play Store** > **Run workflow** (track: internal).
2. When it finishes, download **PhotoTidy-play-bundle** from the run's Artifacts and unzip it to get `app-release.aab`.
3. In Play Console open your app > **Test and release > Testing > Internal testing** > **Create new release**,
   accept **Play App Signing**, upload `app-release.aab`, and roll it out.
4. Fill in the required pages under **App content** (see "Forms Google will ask for" below).

## Step 4. Let GitHub upload for you (once)
1. Open https://console.cloud.google.com, create a project (any name), search for
   **Google Play Android Developer API** and press **Enable**.
2. Go to **IAM & Admin > Service accounts > Create service account** (any name), then open it >
   **Keys > Add key > Create new key > JSON**. A .json file downloads.
3. In Play Console: **Users and permissions > Invite new users**, paste the service account's email
   (ends in `iam.gserviceaccount.com`), and under **App permissions** add Photo Tidy with
   **Release apps to testing tracks** and **Release to production** (or "Admin" for this app).
4. In GitHub add one more secret: `PLAY_SERVICE_ACCOUNT_JSON` = the whole content of that .json file.

Done. From now on:
- Every change to the app is uploaded to **Internal testing** automatically.
- To release to the public: **Actions > Publish to Play Store > Run workflow**, track **production**
  (or promote the internal release in Play Console).

## Forms Google will ask for
- **Photo and video permissions declaration**: Photo Tidy reads all photos because finding duplicates
  and sorting by source needs to compare every photo, which the system photo picker cannot do.
  Google decides case by case; gallery-style apps that manage all photos are allowed.
  [Policy details](https://support.google.com/googleplay/android-developer/answer/14115180)
- **Data safety**: photos never leave the phone and the app has no servers. Google ML Kit (on-phone AI) sends Google
  technical data: device model, app version, performance and error codes, encrypted in transit, not shared with third parties.
  Declare it as "App info and performance → Diagnostics", collected, not shared, not optional while smart features are on.
  See [ML Kit data disclosure](https://developers.google.com/ml-kit/android-data-disclosure).
- **Privacy policy URL**: `https://hsbiradar87.github.io/Photo-tidy/privacy.html` (also linked inside the app).
- **Other links Play asks for**: website `https://hsbiradar87.github.io/Photo-tidy/`, terms `https://hsbiradar87.github.io/Photo-tidy/terms.html`,
  support `https://hsbiradar87.github.io/Photo-tidy/support.html`, data deletion `https://hsbiradar87.github.io/Photo-tidy/data-deletion.html`.
- **New personal developer accounts** must run a closed test with at least 12 testers for 14 days
  before they can publish to production.
  [Google's rule](https://support.google.com/googleplay/android-developer/answer/14151465)
