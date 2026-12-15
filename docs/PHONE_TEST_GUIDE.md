# Photo Tidy phone test guide

Shareable, editable version: https://claude.ai/artifact/RfSDto13sr6vKhScg515Qq (as of 2026-12-15, build app-v0.1.16)

## Part A: for Muttu, before you hand over the phone

The build to test is **Photo Tidy 0.1.16** ([download page](https://github.com/hsbiradar87/Photo-tidy/releases/tag/app-v0.1.16)). It was built from the newest code on main, so no new build is needed today.

1. **Check the Google sign-in setting (2 minutes).** Open [Google Cloud > Google Auth Platform > Audience](https://console.cloud.google.com/auth/audience) for project photo-tidy-517605.
   - If it says **Testing**, click **Add users**, type her Gmail address and save. Without this, "Sign in with Google" and the Google Photos step will fail for her.
   - If it says **In production**, there is nothing to add. She will see a "Google hasn't verified this app" screen once; tell her it is expected (see Help).
2. **Make sure her Gmail is on the phone.** Phone Settings > Google (or Accounts) should show her Gmail. The app signs in with the Google account already on the phone.
3. **Remove any other Photo Tidy first.** If the phone has Photo Tidy from the Play Store (internal testing), uninstall it. The two versions are signed differently and Android will refuse to install over it.
4. **Create safe test photos (10 minutes).** Do this before any delete test, so no real memories are at risk:
   - Take 3 photos of the same object with the camera, one after another (look-alikes).
   - Send 2 of them to yourself on WhatsApp and save them (WhatsApp copies).
   - Take 2 screenshots of the same screen (exact copies).
   - Download 1 image from a website (Downloads source).
5. **Back up anything precious.** Make sure Google Photos backup is on and finished (Google Photos app > profile picture > Backup complete). Deleted phone photos also go to the phone trash for about 30 days.
6. **Share this guide** with her (Share button at the top of this page) and ask her to fill in Pass or Fail and notes as she goes.

## Part B: for the tester, read this first

You are checking that a new photo app works on a real phone. You cannot break anything as long as you follow the safety rules below. If something looks strange, that is useful: write it down.

**What you need**

- An Android phone with Android 11 or newer, charged above 50%, on Wi-Fi.
- Your **Gmail address** (any normal @gmail.com account). It must be the Google account already added to this phone. You don't need a new email.
- About 45 minutes.
- Optional: a notebook, or just type notes into this page.

**Safety rules**

- Only delete the **test photos** Muttu made for you. Never tick or delete family photos during testing.
- When the app or Android asks "Delete?", read the number of photos first. If it is more than you expect, tap **Cancel** and write it down.
- Photos you delete on the phone go to the phone's trash (Gallery or Google Photos app > Trash) and can be brought back for about 30 days.

**How to record a result**

Each test below ends with a result line. Change **☐ Pass** to **☑ Pass** (or **☑ Fail**) and type what happened after "Notes". To take a screenshot, press **Power + Volume down** together. Send screenshots of anything that failed to Muttu on WhatsApp and write the time in your notes.

## Test 1: Install the app

1. On the phone, open **Chrome** and go to this link (Muttu can send it on WhatsApp): [github.com/hsbiradar87/Photo-tidy/releases/tag/app-v0.1.16](https://github.com/hsbiradar87/Photo-tidy/releases/tag/app-v0.1.16)
2. Scroll down to **Assets** and tap **PhotoTidy-0.1.16.apk**. If Chrome asks "Download anyway?", tap **Download anyway**.
3. When the download finishes, tap **Open** at the bottom of the screen (or open the **Files** app > **Downloads** and tap the file).
4. Android may say *"For your security, your phone is not allowed to install unknown apps from this source."* Tap **Settings**, switch on **Allow from this source**, then tap the back arrow.
5. Tap **Install**.
6. If **Google Play Protect** warns about an unknown app, tap **More details** and then **Install anyway** (or **Install without scanning**). This is normal for apps not yet in the Play Store.
7. Tap **Open**.

**You should see:** a light green screen with **Photo Tidy** in big green letters and a **Sign in with Google** button.

Result: ☐ Pass ☐ Fail · Notes:

## Test 2: Sign in with Google

1. Tap **Sign in with Google**.
2. Choose **your Gmail** from the list.
3. If a screen says *"Google hasn't verified this app"*, tap **Advanced** (small text at the bottom), then **Go to Photo Tidy**. Then tap **Continue** or **Allow**.
4. If Android asks to allow **notifications**, tap **Allow**.

**You should see:** the home screen titled **Photo Tidy**, with a **Library** row of four buttons: Google Photos, Phone, Clouds, All.

Write down if you saw a red error message under the button, or a button that says **Continue without signing in (test build)** (that means sign-in is switched off in this build; tap it to carry on).

Result: ☐ Pass ☐ Fail · Notes:

## Help: words you will see

| Word in the app | What it means |
| --- | --- |
| Library | Which photos the app looks at. **Phone** = photos on this phone. **Google Photos** = photos you choose from your Google Photos. **Clouds** = Dropbox, OneDrive or folders. **All** = everything together. |
| Scan | The app looks through the photos to find copies. It can take a few minutes. |
| Duplicates / set | Photos that are the same or almost the same. One "set" is a group of copies of one photo. |
| Exact copies | Two files that are exactly the same photo. |
| Look-alikes | Photos that look almost the same, like 3 shots taken quickly one after another. |
| Extra photos | The copies you don't need. In each set the app keeps the best one (marked ✓). |
| Strict / Normal / Loose | How picky the app is about look-alikes. Strict = only near-identical. Loose = also similar shots. |
| To delete (review) | A waiting folder. Photos moved here are not deleted yet, so you can check them later and delete them all at once. |
| By source | Where a photo came from: Camera, WhatsApp, Screenshots, Downloads and so on. |
| Sort into folder | Moves photos of one source into their own folder, which shows up as an album in your Gallery. Nothing is deleted. |
| ⟳ (circle arrow, top right) | Scan again. |
| ⚙ (gear, top right) | Settings. |
| ← (arrow, top left) | Go back one screen. The phone's own Back gesture also works. |
| Trash | Where deleted phone photos wait for about 30 days before they are gone for good. |

## Test 3: Scan the photos on this phone

1. On the home screen, under **Library**, tap **Phone** (it turns green).
2. Tap **Allow access to photos**. When Android asks, choose **Allow all** (not "Select photos").
3. Leave **Look-alike matching** on **Normal**. Tap **Scan my photos**.
4. Watch the progress bar. You can press the Home button during the scan; a notification should say when it's done. Then come back to the app.

**You should see:** "*N* photos checked in This phone", an orange **Duplicates** card with a red **Review and delete** button, and a **By source** list (Camera, WhatsApp, Screenshots, Downloads…).

Time the scan roughly: \_\_\_\_\_\_ minutes for \_\_\_\_\_\_ photos.

Result: ☐ Pass ☐ Fail · Notes:

## Test 4: Look at the duplicates list

1. Tap **Review and delete**.
2. Scroll through the list. Each card is one set, with small pictures and "Exact copies" or "Look-alikes".
3. Find the sets with Muttu's test photos (the 3 photos of one object, the 2 screenshots).

**You should see:** your test photos grouped together. The title at the top says **Duplicates (N sets)**. At the bottom there is a white bar with **Move all extras to "To delete"** and a red **Delete all extras**. Don't tap those yet.

Write down any set where the photos are clearly **not** copies (a wrong match).

Result: ☐ Pass ☐ Fail · Notes:

## Test 5: Compare photos in one set

1. Tap the set with the **3 test photos** of one object. The title says **Compare**.
2. One photo has a ✓ (the one to keep). Tap the ✓ on a different photo to keep that one instead.
3. Tap a photo to open it full size. Pinch to zoom, swipe left and right, then go back.

**You should see:** the ✓ moves to the photo you chose, and the line at the bottom says "Keeping 1 · 2 to remove". After going back, the screen is where you left it.

Result: ☐ Pass ☐ Fail · Notes:

## Test 6: Move copies to the review folder (no delete)

1. Still in that set, tap **Move others to "To delete"**.
2. The app asks to confirm. Tap **Move**.
3. Android asks *"Allow Photo Tidy to modify these photos?"* (wording varies). Tap **Allow**.

**You should see:** "This set is sorted out. 🎉" and a **Back to the list** button. Go back to the home screen: the **By source** list now has a pink **To delete (review)** card.

Result: ☐ Pass ☐ Fail · Notes:

## Test 7: Delete everything in the review folder

1. On the home screen, tap **To delete (review)**. Check that only the test photos are there.
2. Tap **Delete all**. The app shows how many photos and how much space. Tap **Delete all** again.
3. Android asks to move them to the trash. Tap **Allow** (or **Move to trash**).
4. Open your **Gallery** (or Google Photos) > **Trash**. The test photos should be there.

**You should see:** the review folder disappears from the list, and the photos are in the phone's trash.

Result: ☐ Pass ☐ Fail · Notes:

## Test 8: Delete copies directly

1. Go to the duplicates list and tap the set with the **2 test screenshots**.
2. Tap the red **Delete others**. Read the number: it should be 1. Tap **Delete**.
3. Android asks to confirm. Tap **Allow**.
4. Now try saying no: open another test set, tap **Delete others**, then **Delete**, and when Android asks, tap **Deny** or **Cancel**.

**You should see:** after Allow, the set is sorted out and one screenshot is in the trash. After Deny, nothing is deleted, the photos stay, and the app does not crash.

Result: ☐ Pass ☐ Fail · Notes:

## Test 9: Photos by source, and sorting into a folder

1. On the home screen, under **By source**, tap **WhatsApp**. You should see only WhatsApp photos. Go back.
2. Tap **Downloads**. Check the downloaded test image is there.
3. Tap **Sort into "Downloads" folder** at the bottom, then **Move**, then **Allow** when Android asks.
4. Open your **Gallery** app > **Albums**.

**You should see:** a new album called **Downloads** (inside Pictures > Sorted) with that image. Nothing was deleted.

Only use the Downloads source for this test, so your real Camera photos stay where they are.

Result: ☐ Pass ☐ Fail · Notes:

## Test 10: Google Photos

1. Make sure the 3 test photos are backed up (Google Photos app, no cloud-with-line icon on them).
2. In Photo Tidy, under **Library**, tap **Google Photos**.
3. Tap **Choose photos in Google Photos**. A Google Photos page opens.
4. Tap the test photos (and a few more if you like). Tap **Done**.
5. You come back to Photo Tidy. Wait for the progress to finish.
6. Tap **Review duplicates**, then open one set.

**You should see:** "Picked so far: *N* photos", then your sets. At the bottom a bar explains *"No Delete button here: Google doesn't let any app delete from Google Photos"*, with **Open Google Photos** and **Switch to This phone**. Each extra photo has a **Deleted** tick box.

7. Tap the tick box **Deleted** on one extra. Go back: the home card should say "1 of *N* extras ticked as deleted".
8. Tap **Switch to This phone**: the Library should change to Phone.

Result: ☐ Pass ☐ Fail · Notes:

## Test 11: Settings switches

1. Tap the **⚙ gear** at the top right. Under **Account** you should see your name and Gmail.
2. Switch **Suggestions to clear** off. Go back and tap **⟳** (scan again). The "Suggestions to clear" section should disappear. Switch it back on.
3. Switch **Duplicate videos** on and scan again. If you have the same video twice, it should appear as a set. The scan takes longer.
4. Switch **Smart features (on-phone AI)** on and scan again. You should see **Smart albums** (like Documents or Food) and a **Search photos** box. Search for "food" or "receipt".
5. Switch **Storage overview** on. A **Storage overview** button should appear on the home screen; tap it and check the numbers look sensible.
6. Look at **Weekly check**, **Monthly reminder** and **Best shot from bursts**. Switch each one off and on. The app should not crash.

Result: ☐ Pass ☐ Fail · Notes:

## Test 12: Other screens (quick look)

1. On the home screen, scroll down and tap **Family cleanup**. Read the screen, then go back. You don't need to share anything.
2. At the very bottom tap **Help**, **Privacy policy** and **Terms**. Each should open a web page.
3. Under **Library**, tap **Clouds** and **All**. Read the screens; you don't need to connect anything.
4. Press the phone's Back on the home screen. A message should ask you to press Back again to leave.

Result: ☐ Pass ☐ Fail · Notes:

## Test 13: Unusual situations

These check that the app behaves kindly when things are not normal. For each one, write what you saw.

**13a. Saying no to photo access**

1. Long-press the Photo Tidy icon > **App info** > **Permissions** > **Photos and videos** > **Don't allow**.
2. Open Photo Tidy, tap **Phone**.

Should see: a card *"Photo Tidy needs to see the photos on this phone"* with **Allow access to photos**. Tap it and allow all again. No crash.

Result: ☐ Pass ☐ Fail · Notes:

**13b. Allowing only some photos**

1. In the same Permissions screen, choose **Allow limited access** (or "Select photos") and pick 5 photos.
2. Open the app and scan.

Should see: *"You allowed only some photos"* with a **Change access** button, and only those 5 photos checked. Then set it back to **Allow all**.

Result: ☐ Pass ☐ Fail · Notes:

**13c. No internet (airplane mode)**

1. Swipe down from the top and turn on **Airplane mode**.
2. In Photo Tidy, scan **Phone**. Then tap **Google Photos** > **Choose photos in Google Photos**.

Should see: the phone scan still works. Google Photos shows an error message (not a crash). Write the exact message. Turn Airplane mode off afterwards.

Result: ☐ Pass ☐ Fail · Notes:

**13d. Nothing to find**

1. On the home screen, under **Look-alike matching**, choose **Strict**, then tap **Scan again**.
2. Or, after you deleted all test copies, scan again.

Should see: fewer sets with Strict. If there are none, the Duplicates card says **No duplicates found.** and the app does not offer a delete button.

Result: ☐ Pass ☐ Fail · Notes:

**13e. Leaving and coming back**

1. Start a scan, then press Home and open another app for a minute.
2. Turn the phone sideways during a scan, if your phone rotates.
3. Close the app fully from the recent apps screen, then open it again.

Should see: the scan finishes (a notification tells you), the app reopens on the home screen, and your last results are still there.

Result: ☐ Pass ☐ Fail · Notes:

**13f. Pressing Cancel**

1. Tap any **Delete** or **Move** button, then tap **Cancel** in the app's box.

Should see: the box closes and nothing changes.

Result: ☐ Pass ☐ Fail · Notes:

## If something goes wrong

| What happens | What to do |
| --- | --- |
| "App not installed" or "conflicts with an existing package" | Another Photo Tidy is on the phone. Uninstall it (long-press icon > Uninstall), then install again. |
| Can't find the downloaded file | Open the **Files** app > **Downloads**. Or in Chrome tap ⋮ > **Downloads**. |
| "Unknown apps" blocked and no Settings button | Phone Settings > Apps > Chrome > **Install unknown apps** > Allow. |
| Sign-in shows an error, "access blocked" or "app is in testing" | Your Gmail isn't allowed yet. Screenshot it and send it to Muttu (Part A, step 1). You can still test the Phone parts if a **Continue without signing in** button shows. |
| "Google hasn't verified this app" | Expected for now. Tap **Advanced** > **Go to Photo Tidy**. |
| The app closes by itself (crash) | Write down exactly what you tapped just before, and the time. Open the app again and carry on. |
| A scan seems stuck | Wait 5 minutes with the screen on and Wi-Fi on. If the number doesn't move, write it down, close the app from recent apps and open it again. |
| Android didn't ask "Allow" and nothing was deleted | Write it down as Fail, with a screenshot. |
| A photo you wanted was deleted | Open Gallery or Google Photos > **Trash** > select it > **Restore**. Then tell Muttu. |
| Google Photos page doesn't open | Check Wi-Fi is on and the Google Photos app is installed and signed in with your Gmail. |
| You are lost | Tap the ← arrow at the top left until you see the home screen titled **Photo Tidy**. |

If you are unsure whether something is a problem, write it down anyway. Muttu would rather have too many notes than too few.

## Results summary

Fill this in at the end (tap a Result to change it), then send Muttu the link to this page.

| # | Test | Result | Main note |
| --- | --- | --- | --- |
| 1 | Install the app | Not tested |  |
| 2 | Sign in with Google | Not tested |  |
| 3 | Scan this phone | Not tested |  |
| 4 | Duplicates list | Not tested |  |
| 5 | Compare a set | Not tested |  |
| 6 | Move to review folder | Not tested |  |
| 7 | Delete review folder | Not tested |  |
| 8 | Delete copies directly | Not tested |  |
| 9 | By source and sort into folder | Not tested |  |
| 10 | Google Photos | Not tested |  |
| 11 | Settings switches | Not tested |  |
| 12 | Other screens | Not tested |  |
| 13 | Unusual situations | Not tested |  |

Phone model: \_\_\_\_\_\_ · Android version (Settings > About phone): \_\_\_\_\_\_ · Date tested: \_\_\_\_\_\_
