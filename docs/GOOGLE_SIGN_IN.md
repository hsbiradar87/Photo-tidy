# Setting up "Sign in with Google" (once, about 10 minutes)

The app signs people in with the Google account already on their phone. Google needs to know the app first.
Until this is done, test builds show "Continue without signing in (test build)".

1. Open https://console.cloud.google.com and pick (or create) a project. You can use the same one as the
   Play Store service account.
2. **APIs & Services > OAuth consent screen**: choose **External**, app name "Photo Tidy", your support email,
   and the website links:
   - Home page: https://hsbiradar87.github.io/Photo-tidy/
   - Privacy policy: https://hsbiradar87.github.io/Photo-tidy/privacy.html
   - Terms: https://hsbiradar87.github.io/Photo-tidy/terms.html
   Scopes: add `.../auth/photospicker.mediaitems.readonly` (Google Photos Picker: "see photos you select").
   While the app is in **Testing**, add your own Gmail address under **Test users** so you can use it right away.
   Publishing to everyone needs Google's verification of that scope.
3. **APIs & Services > Library**: search for **Photos Picker API** and press **Enable**.
4. **APIs & Services > Credentials > Create credentials > OAuth client ID**, type **Android**:
   - Package name: `com.phototidy.app`
   - SHA-1 (test builds from GitHub Releases): the one in `READ-ME.txt` from [GITHUB_APK_KEY.md](GITHUB_APK_KEY.md)
5. Create a second **Android** client the same way for the Play Store version. Its SHA-1 is in
   Play Console > your app > **Test and release > Setup > App signing** ("App signing key certificate").
6. Create one more OAuth client ID of type **Web application** (name "Photo Tidy web", no URLs needed).
   Copy its **Client ID** (ends in `.apps.googleusercontent.com`).
7. In GitHub: **Settings > Secrets and variables > Actions > New repository secret**:
   name `GOOGLE_WEB_CLIENT_ID`, value = that Client ID.

The next build (any change, or Actions > Build Android app > Run workflow) has sign-in switched on.
