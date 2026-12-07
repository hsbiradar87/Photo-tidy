# Photo Tidy: your manual steps

Last updated: 2026-12-07. The same guide, editable, is in Claude Docs: "Photo Tidy: your manual steps".

## Overview

There are 8 manual tasks, about 2 hours in total, spread over a few weeks because of Google's waiting periods.
Steps 1 to 4 make the app fully work on your phone. Steps 5 to 8 put it on the Play Store. Everything happens in a
web browser on github.com, console.cloud.google.com and play.google.com. No coding is needed.

| Step | Task | Time | When |
| --- | --- | --- | --- |
| 1 | Set up Google sign-in and Google Photos access in Google Cloud | 20 min | Now |
| 2 | Add one secret to GitHub | 3 min | Right after step 1 |
| 3 | Install the app and test it | 30 min | After step 2's build |
| 4 | Check the website is live | 2 min | Any time |
| 5 | Create a Play Console account, make the upload key, do the first upload | 45 min, plus Google's identity check (a few days) | When testing looks good |
| 6 | Let GitHub send updates to Play automatically | 15 min | After step 5 |
| 7 | Store listing, screenshots, forms, and the 14-day closed test | 1 hour, plus 14 days of testing | After step 5 |
| 8 | Add the Play Store fingerprint to Google Cloud | 5 min | After step 5 |

Later releases (other clouds, subscriptions, family cleanup) add a few more sign-ups, listed at the end.

Two things to keep private: the upload key files from step 5 and the JSON key file from step 6. Never post them
in chat or commit them to the repository.

## Step 1. Google sign-in and Google Photos access (Google Cloud)

This tells Google that Photo Tidy exists, so "Sign in with Google" and "Pick from Google Photos" work. Until it's
done, test builds show "Continue without signing in" and the Google Photos picker fails.

Google has been renaming these menus. If a name below doesn't match, the older name is in brackets.

**1a. Create the project**

1. On a computer, open https://console.cloud.google.com and sign in with your Gmail.
2. Accept the terms if asked. No credit card is needed for this.
3. At the top left, click the project picker, then **New project**. Name it `Photo Tidy` and click **Create**.
4. Wait a few seconds, then make sure the project picker shows **Photo Tidy**.

**1b. Turn on the Photos Picker API**

1. Open the menu (☰), then **APIs & Services**, then **Library**.
2. Search for `Photos Picker API`, open it and click **Enable**.

**1c. Describe the app (consent screen)**

1. Open the menu, then **APIs & Services**, then **OAuth consent screen**. In the new console this opens
   **Google Auth Platform**. Click **Get started** if you see it.
2. **Branding** (App information): app name `Photo Tidy`, user support email = your Gmail.
3. **Audience**: choose **External**.
4. Contact email: your Gmail. Agree to the user data policy and click **Create**.
5. Still under **Branding**, fill in the links:
   - Application home page: `https://hsbiradar87.github.io/Photo-tidy/`
   - Privacy policy: `https://hsbiradar87.github.io/Photo-tidy/privacy.html`
   - Terms of service: `https://hsbiradar87.github.io/Photo-tidy/terms.html`
   - Authorized domain: `hsbiradar87.github.io`
6. **Data Access** (Scopes): click **Add or remove scopes**. In the filter type `photospicker`, tick
   `.../auth/photospicker.mediaitems.readonly`, click **Update**, then **Save**.
7. **Audience** (Test users): click **Add users**, enter your own Gmail, and save. Leave the publishing status on
   **Testing** for now. Only test users can sign in until Google verifies the app (step 7).

**1d. Create the three sign-in keys (OAuth clients)**

1. Go to **Clients** (Credentials), then **Create client** (Create credentials, then OAuth client ID).
2. First client, for the test app you install from GitHub:
   - Application type: **Android**
   - Name: `Photo Tidy test`
   - Package name: `com.phototidy.app`
   - SHA-1 certificate fingerprint: `7A:ED:9F:D0:D9:51:96:E5:75:25:76:3F:5A:41:67:02:66:6E:E0:89`
   - Click **Create**.
3. Second client, the web client the app uses to ask for your account:
   - Application type: **Web application**
   - Name: `Photo Tidy web`
   - Leave the URLs empty and click **Create**.
   - Copy the **Client ID** it shows. It ends in `.apps.googleusercontent.com`. You need it in step 2. You can
     always find it again in the Clients list.
4. The third client, for the Play Store version, comes in step 8.

**Done when:** the Clients list shows `Photo Tidy test` (Android) and `Photo Tidy web` (Web application), and the
Photos Picker API shows as enabled.

## Step 2. Add the sign-in secret to GitHub

The app needs the web Client ID from step 1 built in. GitHub keeps it as a secret, so it never appears in the
public code.

1. Open https://github.com/hsbiradar87/Photo-tidy and click **Settings** (top bar of the repository).
2. In the left menu: **Secrets and variables**, then **Actions**.
3. Click **New repository secret**.
4. Name: `GOOGLE_WEB_CLIENT_ID` (exactly, all capitals).
5. Secret: paste the Client ID from step 1d, for example `1234567890-abc123.apps.googleusercontent.com`.
   No spaces or quotes.
6. Click **Add secret**.
7. Start a new build: click **Actions** at the top, choose **Build Android app** on the left, then
   **Run workflow**, then the green **Run workflow** button.
8. Wait about 5 minutes for a green tick. A new release appears under **Releases** on the repository's main page.

**Done when:** the newest release on the Releases page is dated after you added the secret.

## Step 3. Install the app and test it

**Install**

1. On your Android phone, open https://github.com/hsbiradar87/Photo-tidy/releases in Chrome.
2. Under the newest release, open **Assets** and tap the `.apk` file.
3. When Chrome warns about the file, tap **Download anyway**, then **Open**.
4. If Android blocks it, tap **Settings**, turn on **Allow from this source** for Chrome, go back and tap **Install**.
5. Later versions install over the old one the same way, and your data stays.

**Test checklist** (send a screenshot of anything that looks wrong)

- [ ] Sign in with Google works with your Gmail.
- [ ] **This phone**: allow photo access, tap **Scan my photos**. The scan keeps running if you leave the app, with a notification.
- [ ] Duplicates: open a set, compare, keep one, delete the rest. Android asks before anything goes to the trash.
- [ ] Text photos: different screenshots or chats are not grouped together.
- [ ] Smart albums appear under the results (People, Pets, Food, Nature, Documents). Moving one into its album folder works.
- [ ] Open a photo. "Looks like:" shows labels. On a supported phone (Pixel 9 or newer, recent Galaxy S),
      "Describe this photo" gives a sentence. Other phones show "Gemini Nano isn't available".
- [ ] **Google Photos**: tap **Pick from Google Photos**, pick 20 to 50 photos including some copies, tap **Done**,
      come back to Photo Tidy. Duplicates among them appear.
- [ ] Search: type "dog", "receipt" or a word from a screenshot in **Search photos**. Matching photos appear.
- [ ] After deleting duplicates, the green "You've freed …" card shows the total.
- [ ] Settings: every switch turns its feature off and on.
- [ ] Press back twice on the home screen to exit.

If the Google Photos picker fails with an error, step 1b or the test user in step 1c is usually missing.

## Step 4. Check the website

The Play Store needs public pages for privacy, terms, support and data deletion. They are already built.

1. Open https://hsbiradar87.github.io/Photo-tidy/ on any device.
2. Check that the Privacy, Terms, Support and Data deletion links open.
3. If the page shows 404: on GitHub open **Settings**, then **Pages**. Under **Build and deployment**, set
   **Source** to **GitHub Actions**. Then run **Actions**, then **Publish website**, then **Run workflow**.

**Done when:** the privacy page mentions "Smart features (on-phone AI)". That confirms the newest version is live.

## Step 5. Play Console account, upload key and first upload

Google requires the very first version of an app to be uploaded by hand. After that, GitHub does it (step 6).

**5a. Create the developer account** (one-time US$25 fee)

1. Open https://play.google.com/console and sign in with the Gmail you want to own the app.
2. Choose **Personal** account (unless you have a registered company), fill in your details and pay the fee.
3. Google checks your identity (photo ID) and asks you to confirm a phone number using an Android phone with the
   Play Console app. This can take a few days. Wait for the approval email.

**5b. Create the app in Play Console**

1. Click **Create app**.
2. App name `Photo Tidy`, default language English, type **App**, **Free**.
3. Tick the declarations and click **Create app**.

**5c. Make your upload key** (about 3 minutes)

1. On GitHub: **Actions**, then **Create Play Store upload key (run once)**, then **Run workflow**.
2. When it shows a green tick, open the run. Under **Artifacts**, download **play-upload-key-KEEP-PRIVATE**.
   The download expires after 1 day.
3. Unzip it. It contains 4 text files.
4. On GitHub: **Settings**, then **Secrets and variables**, then **Actions**. Add 4 secrets with
   **New repository secret**. The name is the file name without `.txt`, and the value is the whole content of
   that file:
   - `UPLOAD_KEYSTORE_BASE64`
   - `UPLOAD_KEYSTORE_PASSWORD`
   - `UPLOAD_KEY_ALIAS`
   - `UPLOAD_KEY_PASSWORD`
5. Save the unzipped folder somewhere private, such as a private Google Drive folder. If it's lost, Google can
   reset the upload key, but that takes a support request.
6. Run this workflow only once. Running it again makes a new key that won't match.

**5d. First upload**

1. On GitHub: **Actions**, then **Publish to Play Store**, then **Run workflow**, track `internal`.
2. When it finishes, open the run and download **PhotoTidy-play-bundle** under Artifacts. Unzip it to get
   `app-release.aab`.
3. In Play Console open Photo Tidy, then **Test and release**, **Testing**, **Internal testing**, then
   **Create new release**.
4. When asked about **Play App Signing**, accept Google's default (Google keeps the final signing key).
5. Upload `app-release.aab`, enter release name `0.1 first upload`, click **Next**, then **Save and publish**.
6. Under **Testers**, create an email list with your own Gmail and copy the **opt-in link**. Open it on your phone
   to install from Play.

**Done when:** Internal testing shows the release as available, and the Play version installs on your phone.

## Step 6. Let GitHub send updates to Play automatically

After this, every app change reaches Internal testing on its own. You only press one button to release to the public.

**6a. Create a robot account (service account)**

1. Open https://console.cloud.google.com and pick the **Photo Tidy** project from step 1.
2. Menu, then **APIs & Services**, then **Library**. Search `Google Play Android Developer API` and click **Enable**.
3. Menu, then **IAM & Admin**, then **Service accounts**, then **Create service account**.
4. Name `github-play-upload`, click **Create and continue**, skip the role, click **Done**.
5. Click the new account, open the **Keys** tab, then **Add key**, **Create new key**, **JSON**, **Create**.
   A `.json` file downloads. Keep it private.
6. Copy the account's email. It ends in `iam.gserviceaccount.com`.

**6b. Give it access in Play Console**

1. In Play Console (the all-apps page), open **Users and permissions**, then **Invite new users**.
2. Paste the service account email.
3. Under **App permissions**, click **Add app**, choose Photo Tidy, and tick **Release apps to testing tracks** and
   **Release to production, exclude devices, and use Play App Signing**. Click **Apply**, then **Invite user**.

**6c. Give the key to GitHub**

1. Open the `.json` file in a text editor (Notepad, or Google Drive's preview) and copy everything, from the first
   `{` to the last `}`.
2. On GitHub: **Settings**, **Secrets and variables**, **Actions**, **New repository secret**.
3. Name `PLAY_SERVICE_ACCOUNT_JSON`, paste the content, click **Add secret**.
4. Test it: **Actions**, **Publish to Play Store**, **Run workflow**, track `internal`. The
   **Upload to Play Store** step should now run with a green tick.

**Releasing to the public later:** **Actions**, **Publish to Play Store**, **Run workflow**, track `production`.
You can also promote a release in Play Console.

## Step 7. Store listing, forms and the closed test

Play won't publish to everyone until these are done. Most text is already written in this repository.

**7a. Store listing** (Play Console, **Grow users**, **Store presence**, **Main store listing**)

1. Short and full description: copy them from [STORE_LISTING.md](STORE_LISTING.md).
2. App icon (512 × 512): [play-assets/icon-512.png](play-assets/icon-512.png).
3. Feature graphic (1024 × 500): [play-assets/feature-graphic.png](play-assets/feature-graphic.png).
4. Phone screenshots: at least 2, ideally 4 to 6. On your phone, take screenshots of Home with results, a
   duplicate comparison, smart albums, and Settings. Use photos you're happy for the public to see.
5. Category: **Photography**. Contact email: your Gmail. Website: `https://hsbiradar87.github.io/Photo-tidy/`.

**7b. App content forms** (Play Console, **Policy and programs**, **App content**)

| Form | What to answer |
| --- | --- |
| Privacy policy | `https://hsbiradar87.github.io/Photo-tidy/privacy.html` |
| Ads | No ads |
| App access | All features available without special access. If asked, say sign-in uses any Google account. |
| Content rating | Fill in the questionnaire: utility app, no violence, no user-generated content shared. Result is usually "Everyone". |
| Target audience | 18 and over. This keeps the app out of the Families rules. |
| Data safety | Data collected: **App info and performance, Diagnostics**, from Google ML Kit. Encrypted in transit, not shared, not used for ads. Also declare **Personal info, Name and Email address**, used for sign-in and kept on the phone. Photos: not collected, because they never leave the phone. |
| Photo and video permissions | Choose "core functionality" and explain: "Photo Tidy finds duplicate and look-alike photos and sorts them by source. This needs to compare every photo on the device, which the system photo picker cannot do." |
| Data deletion | `https://hsbiradar87.github.io/Photo-tidy/data-deletion.html` |

**7c. Closed test** (needed for new personal accounts)

Google's rule: at least 12 testers stay opted in for 14 days in a row before you can apply for production.
[Google's rule](https://support.google.com/googleplay/android-developer/answer/14151465)

1. Play Console, **Test and release**, **Testing**, **Closed testing**, **Create track** (or use **Alpha**).
2. Create a release by promoting the internal one.
3. Under **Testers**, add an email list with 12 or more Gmail addresses (family and friends), then share the
   opt-in link with them.
4. Each tester taps the link, accepts, installs from Play, and keeps it installed for 14 days.
5. After 14 days, **Apply for production** appears on the Dashboard. Answer the questions about the test and
   submit. Google reviews it, usually within a few days.

**7d. Google Photos verification**

The Photos Picker permission is a sensitive scope. To let anyone (not just test users) use the Google Photos
picker, Google Cloud asks for app verification:

1. Google Cloud, **Google Auth Platform**, **Audience**, **Publish app**.
2. Go to **Verification Center** and submit: the website links, a short screen recording of the app using the
   Google Photos picker, and why the app needs it ("to find duplicates among photos the user picks").
3. Google may email follow-up questions. Answer from the same Gmail.

## Step 8. Add the Play Store fingerprint to Google Cloud

Google re-signs the Play Store version with its own key, so sign-in needs one more Android client. Without it,
sign-in works in the GitHub test app but fails in the Play version.

1. Play Console, open Photo Tidy, **Test and release**, **Setup** (App integrity), **App signing**.
2. Under **App signing key certificate**, copy the **SHA-1 certificate fingerprint**.
3. In Google Cloud (Photo Tidy project), **Clients**, **Create client**, type **Android**.
4. Name `Photo Tidy Play`, package `com.phototidy.app`, paste the SHA-1, click **Create**.
5. Nothing else changes. The web Client ID secret from step 2 stays the same.

**Done when:** sign-in works in the version installed from Play.

## Later releases: extra sign-ups

These only matter when that release is ready.

| Release | What you'll do | Cost |
| --- | --- | --- |
| 3: OneDrive | Register an app in Microsoft Entra (portal.azure.com, App registrations) with your Microsoft account and note the Application (client) ID | Free |
| 3: Dropbox | Create an app at dropbox.com/developers, scoped access, and note the App key | Free |
| 3: Google Drive (whole Drive) | Full Drive access is a restricted scope. It needs Google's verification and a yearly third-party security assessment. The lighter option (Drive file picker) comes first | Picker free; full access costs money each year |
| 4: Subscriptions | Play Console, **Monetize**, **Products**, **Subscriptions**: create "Photo Tidy Premium" with monthly and yearly prices. Also set up a payments profile (bank details) in Play Console | Google takes 15% of subscriptions |
| 4: Family cleanup | Needs a small server to match photos between family members. Firebase's free tier is likely enough at first: create a Firebase project linked to the Photo Tidy Cloud project | Free to start |

The user count and ratings, not the feature list, are what make Google notice. After launch, ask every tester for
an honest Play review and check the Play Console statistics weekly.
