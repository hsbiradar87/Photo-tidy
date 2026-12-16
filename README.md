# Photo Tidy

Tools to find duplicate photos and sort photos by where they came from (Camera, WhatsApp, Downloads, Screenshots…).

| Folder | What it is | Works on |
|---|---|---|
| [`android-app/`](android-app/) | Android app: finds exact copies and look-alikes, sorts by source, smart albums and search with on-phone AI, family cleanup. Nothing is deleted without confirmation. | This phone, Google Photos (picker or Takeout), Google Drive, OneDrive, Dropbox, SD card, USB, or all together |
| [`takeout-finder/`](takeout-finder/) | Script for your computer: reads a Google Takeout export of Google Photos and makes a review page with "Open in Google Photos" links for each extra copy. | Your whole Google Photos cloud library |

**Install:** [latest stable release](https://github.com/hsbiradar87/Photo-tidy/releases/latest) · [what's new](docs/RELEASE_NOTES.md)

## Why two tools
Google's Photos API no longer lets apps read your whole library (since March 2025) and has never allowed
apps to delete photos. So the phone app works with photos on the device, and the cloud library is
checked from a Takeout export, with deleting done in Google Photos itself.

Nothing in either tool deletes anything without you confirming it.

## Start here
**Your to-do list:** [docs/MANUAL_STEPS.md](docs/MANUAL_STEPS.md). All links: [docs/LINKS.md](docs/LINKS.md). Every doc, logo and image: [docs/](docs/).

## Website
https://hsbiradar87.github.io/Photo-tidy/ (privacy policy, terms, support, data deletion). Source in [`site/`](site/), published automatically.

## Automatic builds
- Every change to `android-app/` builds an installable APK: see **Releases**. The APKs are signed with a private
  key held in GitHub secrets ([setup](docs/GITHUB_APK_KEY.md)).
- Play Store: after a one-time setup, new versions are uploaded automatically. See [docs/PLAY_STORE.md](docs/PLAY_STORE.md).
- Google sign-in setup: [docs/GOOGLE_SIGN_IN.md](docs/GOOGLE_SIGN_IN.md). Store listing text and graphics: [docs/STORE_LISTING.md](docs/STORE_LISTING.md).
