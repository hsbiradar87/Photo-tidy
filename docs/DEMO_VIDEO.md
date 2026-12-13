# Google Photos verification video

Google Cloud's verification asks for a YouTube link to a short screen recording (1 to 3 minutes) of the real app
using the Google Photos picker. Record it on your phone; it can't be faked or drawn.

## Before you record
- Install the app from Play internal testing (or the latest GitHub build with the sign-in secret).
- Use a Google account listed as a test user in Google Cloud.
- Phone language English; hide notifications (Do not disturb).

## What to show, in order
1. Open Photo Tidy. Show the app name on the sign-in screen and tap **Sign in with Google**.
2. Pick the account. Sign-in finishes.
3. Choose the **Google Photos** library and tap the button that opens the Google Photos picker.
4. The Google consent screen appears. Pause 3 seconds on it so the **app name** and the permission
   ("view the photos you select") are readable. Tap **Allow** (or **Continue**).
5. In the Google Photos picker, select a few photos (include 2 near-identical ones) and tap **Done**.
6. Back in Photo Tidy, the scan runs. Show the **Duplicates** result and open one set side by side.
7. Show that Photo Tidy only reads the picked photos: open **Settings** and scroll to the privacy line, or
   tap **Privacy policy**.

## Record and upload
1. Android: swipe down twice, tap **Screen record** (add it via the pencil icon if missing). Record without sound.
2. On the phone, open YouTube, tap **+**, **Upload a video**, choose the recording.
3. Title `Photo Tidy - Google Photos Picker API demo`. Visibility **Unlisted** (not Private: Google must open it).
4. Copy the link and paste it into the Verification Center form.
