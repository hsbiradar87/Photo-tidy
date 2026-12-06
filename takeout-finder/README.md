# Google Photos duplicate finder (from a Takeout export)

Finds exact copies and look-alikes (e.g. a WhatsApp copy of a camera photo) across your whole
Google Photos library, and builds a review page. For every extra copy there is an
**Open in Google Photos** link, so you delete it there in two clicks. This script never deletes
or changes anything.

## 1. Export your library (Google Takeout)
1. Go to https://takeout.google.com and click **Deselect all**.
2. Tick only **Google Photos**, then **Next step**.
3. Choose **Send download link via email**, **Export once**, file type **.zip**, size **50 GB**.
4. Wait for the email (from minutes to a day or two for big libraries) and download all the zip files
   into one folder. You don't need to unzip them.

## 2. Install Python (once)
- Windows: install Python from https://www.python.org/downloads/ (tick "Add Python to PATH").
- Mac: install from the same page, or `brew install python`.
- Then open a terminal (Windows: "Command Prompt") and run:
  ```
  python -m pip install -r requirements.txt
  ```
  (`pillow-heif` lets it compare iPhone HEIC photos; if it fails to install, everything else still works.)

## 3. Run it
In the terminal, go to this folder and run (with your own path to the zips):
```
python takeout_dupes.py "C:\Users\me\Downloads\takeout-*.zip"
```
On Mac/Linux: `python3 takeout_dupes.py ~/Downloads/takeout-*.zip`
(On Windows, if the * doesn't work, list the zip files one by one or give the unzipped folder.)

Options:
- `--strictness strict|normal|loose`: how alike photos must look (default normal).
- `--include-videos`: also find identical videos.
- `--out folder`: where the report goes (default `duplicates_report`).

Roughly 50 to 150 photos per second, so 20,000 photos take a few minutes. Re-runs are faster:
fingerprints are saved in the report folder.

## 4. Review and delete
Open `duplicates_report/report.html` in your browser (while signed in to Google Photos in that browser).
- In each set the best-quality photo is marked **keep**; change it if you prefer another.
- Click **Open in Google Photos** on each extra, press the trash icon there, then tick **deleted**.
  Your ticks are remembered, so you can stop and come back.
- Deleted photos stay in Google Photos' trash for 60 days.
- `extras.csv` has the same list for a spreadsheet.

The page also shows where your photos came from (Camera, WhatsApp, Downloads…), based on the phone
folder each photo was backed up from.

## Notes
- The same photo appears once per album in a Takeout export; the script counts it only once.
- Edited versions (`-edited`) belong to the same Google Photos item as the original, so they are not
  listed as separate duplicates.
