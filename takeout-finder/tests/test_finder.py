"""End-to-end test: builds a fake Takeout export and checks the duplicates the finder reports."""
import csv
import io
import json
import random
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent.parent


def pic(seed, size=(1600, 1200)):
    r = random.Random(seed)
    im = Image.new("RGB", size, (r.randint(0, 255),) * 3)
    d = ImageDraw.Draw(im)
    for _ in range(40):
        x, y = r.randint(0, size[0]), r.randint(0, size[1])
        d.ellipse([x, y, x + r.randint(50, 400), y + r.randint(50, 400)],
                  fill=tuple(r.randint(0, 255) for _ in range(3)))
    return im


def jpg(im, q=92):
    b = io.BytesIO()
    im.save(b, "JPEG", quality=q)
    return b.getvalue()


def meta(title, url, folder=None):
    m = {"title": title, "url": url, "photoTakenTime": {"timestamp": "1700000000"}}
    if folder:
        m["googlePhotosOrigin"] = {"mobileUpload": {"deviceFolder": {"localFolderName": folder}}}
    return json.dumps(m).encode()


def main():
    tmp = Path(tempfile.mkdtemp())
    a, b, c = pic(1), pic(2), pic(3)
    y = "Takeout/Google Photos/Photos from 2024/"
    with zipfile.ZipFile(tmp / "takeout-001.zip", "w") as z:
        z.writestr(y + "PXL_20240101_100000.jpg", jpg(a))
        z.writestr(y + "PXL_20240101_100000.jpg.supplemental-metadata.json",
                   meta("PXL_20240101_100000.jpg", "https://photos.google.com/photo/AAA", "Camera"))
        z.writestr(y + "IMG-20240102-WA0001.jpg", jpg(a.resize((800, 600)), 60))
        z.writestr(y + "IMG-20240102-WA0001.jpg.json",
                   meta("IMG-20240102-WA0001.jpg", "https://photos.google.com/photo/BBB", "WhatsApp Images"))
        z.writestr(y + "IMG_5000.jpg", jpg(b))
        z.writestr(y + "IMG_5000.jpg.json", meta("IMG_5000.jpg", "https://photos.google.com/photo/CCC", "Download"))
        z.writestr(y + "IMG_5000(1).jpg", jpg(b))
        z.writestr(y + "IMG_5000.jpg(1).json", meta("IMG_5000.jpg", "https://photos.google.com/photo/DDD", "Download"))
        png = io.BytesIO()
        c.save(png, "PNG")
        z.writestr(y + "unique.png", png.getvalue())
        z.writestr(y + "unique.png.json", meta("unique.png", "https://photos.google.com/photo/EEE", "Screenshots"))
    with zipfile.ZipFile(tmp / "takeout-002.zip", "w") as z:   # album folder repeats AAA
        al = "Takeout/Google Photos/Holiday/"
        z.writestr(al + "PXL_20240101_100000.jpg", jpg(a))
        z.writestr(al + "PXL_20240101_100000.jpg.json",
                   meta("PXL_20240101_100000.jpg", "https://photos.google.com/photo/AAA", "Camera"))

    out = tmp / "report"
    subprocess.run([sys.executable, str(HERE / "takeout_dupes.py"), str(tmp / "takeout-001.zip"),
                    str(tmp / "takeout-002.zip"), "--out", str(out)], check=True)
    rows = list(csv.DictReader(open(out / "extras.csv", encoding="utf-8")))
    got = {(r["kind"], r["keep"], r["google_photos_link"].rsplit("/", 1)[-1]) for r in rows}
    want = {("exact", "yes", "CCC"), ("exact", "no", "DDD"),
            ("look-alike", "yes", "AAA"), ("look-alike", "no", "BBB")}
    assert got == want, f"unexpected result: {got}"
    assert (out / "report.html").exists()
    print("OK: found the expected duplicates", sorted(got))


if __name__ == "__main__":
    main()
