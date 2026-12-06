#!/usr/bin/env python3
"""
Google Photos duplicate finder (works on a Google Takeout export).

Usage:
    python takeout_dupes.py  <takeout zip files or extracted folders...>  [--out report_folder] [--strictness normal]

It reads the export (zip files can be used directly, no need to unzip), finds exact copies and
look-alike photos, and writes a review page (report.html). Each extra photo in the report has an
"Open in Google Photos" link so you can delete it there. Nothing is deleted or changed by this script.
"""
from __future__ import annotations

import argparse
import hashlib
import html
import io
import json
import os
import re
import sys
import time
import zipfile
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path

try:
    from PIL import Image, ImageOps
except ImportError:
    sys.exit("Pillow is missing. Install it with:  python -m pip install pillow pillow-heif")

try:  # optional: lets us look inside iPhone HEIC photos
    import pillow_heif
    pillow_heif.register_heif_opener()
    HEIC_OK = True
except Exception:
    HEIC_OK = False

IMAGE_EXT = {".jpg", ".jpeg", ".png", ".heic", ".heif", ".webp", ".gif", ".bmp", ".tif", ".tiff", ".dng"}
VIDEO_EXT = {".mp4", ".mov", ".3gp", ".mkv", ".avi", ".m4v", ".webm", ".mts"}
STRICTNESS = {"strict": 3, "normal": 6, "loose": 10}
EDITED_SUFFIXES = ("-edited", "-bearbeitet", "-modifié", "-editado", "-modificato", "-bewerkt", "-редактированный")


# ----------------------------------------------------------------------------- reading the export

@dataclass
class Item:
    key: str                  # unique path inside the export
    open: callable            # returns a binary file object
    name: str
    folder: str
    size: int
    meta: dict = field(default_factory=dict)
    sha: str | None = None
    dhash: int | None = None
    width: int = 0
    height: int = 0
    is_video: bool = False

    @property
    def url(self) -> str | None:
        return self.meta.get("url")

    @property
    def taken(self) -> int:
        for k in ("photoTakenTime", "creationTime"):
            try:
                return int(self.meta[k]["timestamp"])
            except Exception:
                pass
        return 0

    @property
    def source(self) -> str:
        return detect_source(self)


def iter_export(paths):
    """Yields (key, opener, size) for every file in the given zips/folders."""
    for p in paths:
        p = Path(p)
        if p.is_dir():
            for root, _, files in os.walk(p):
                for f in files:
                    fp = Path(root) / f
                    yield str(fp), (lambda fp=fp: open(fp, "rb")), fp.stat().st_size
        elif p.suffix.lower() == ".zip":
            z = zipfile.ZipFile(p)
            for info in z.infolist():
                if not info.is_dir():
                    yield f"{p.name}!{info.filename}", (lambda z=z, n=info.filename: z.open(n)), info.file_size
        else:
            print(f"Skipping {p}: not a folder or .zip", file=sys.stderr)


def split_dir(key: str):
    key = key.replace("\\", "/")
    d, _, n = key.rpartition("/")
    return d, n


def load(paths):
    media, jsons = [], defaultdict(list)       # jsons: dir -> [(json filename, meta)]
    for key, opener, size in iter_export(paths):
        d, n = split_dir(key)
        ext = os.path.splitext(n)[1].lower()
        if ext == ".json":
            try:
                with opener() as f:
                    meta = json.load(f)
                if isinstance(meta, dict) and "title" in meta:
                    jsons[d].append((n, meta))
            except Exception:
                pass
        elif ext in IMAGE_EXT or ext in VIDEO_EXT:
            media.append(Item(key, opener, n, d.rsplit("/", 1)[-1], size, is_video=ext in VIDEO_EXT))
    for it in media:
        it.meta = match_sidecar(it, jsons.get(split_dir(it.key)[0], []))
    return media


DUP_N = re.compile(r"^(.*)\((\d+)\)(\.[^.]*)?$")


def match_sidecar(it: Item, candidates):
    """Find the .json that belongs to a photo. Takeout names them inconsistently, so match on the 'title' inside."""
    if not candidates:
        return {}
    stem, ext = os.path.splitext(it.name)
    n = None
    m = DUP_N.match(it.name)
    if m:                                     # "IMG_1(1).jpg" -> title "IMG_1.jpg", json "IMG_1.jpg(1).json"
        stem, n, ext = m.group(1), m.group(2), (m.group(3) or "")
    for suf in EDITED_SUFFIXES:               # "IMG_1-edited.jpg" shares the original's json
        if stem.lower().endswith(suf):
            stem = stem[: -len(suf)]
            break
    title = (stem + ext).lower()
    tagged = [(fn, meta) for fn, meta in candidates if str(meta.get("title", "")).lower() == title]
    if not tagged:                            # very long names are cut short in the json file name
        tagged = [(fn, meta) for fn, meta in candidates if fn.lower().startswith(title[:40])]
    if not tagged:
        return {}
    if n is not None:
        for fn, meta in tagged:
            if f"({n})" in fn:
                return meta
    plain = [meta for fn, meta in tagged if not re.search(r"\(\d+\)", fn)]
    return (plain or [tagged[0][1]])[0]


# ----------------------------------------------------------------------------- sources

SOURCE_RULES = [
    ("WhatsApp", r"whatsapp|^img-\d{8}-wa\d+"),
    ("Telegram", r"telegram"),
    ("Instagram", r"instagram"),
    ("Facebook / Messenger", r"facebook|messenger"),
    ("Snapchat", r"snapchat"),
    ("Screenshots", r"screenshot|screen recording|screen_recording"),
    ("Downloads", r"download"),
    ("Bluetooth / Nearby Share", r"bluetooth|nearby|quick share"),
    ("Camera", r"^camera$|dcim|^(img|pxl|dsc|dscn|photo|mvimg|vid)[_-]?\d{8}"),
]


def detect_source(it: Item) -> str:
    origin = it.meta.get("googlePhotosOrigin") or {}
    mobile = origin.get("mobileUpload") or {}
    folder = ((mobile.get("deviceFolder") or {}).get("localFolderName") or "")
    for label, rx in SOURCE_RULES:
        if re.search(rx, folder.lower()) or re.search(rx, it.name.lower()):
            return label
    if folder:
        return f"Other ({folder})"
    if "webUpload" in origin or "driveDesktopUploader" in origin or "computerUpload" in origin:
        return "Uploaded from a computer"
    if "fromSharedAlbum" in origin or "fromPartnerSharing" in origin:
        return "Shared with you"
    return "Unknown"


# ----------------------------------------------------------------------------- fingerprints

def fingerprint(it: Item):
    """Exact fingerprint (sha256) for everything; look-alike fingerprint (dHash) for images."""
    h = hashlib.sha256()
    data = io.BytesIO() if not it.is_video else None
    with it.open() as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
            if data is not None:
                data.write(chunk)
    it.sha = h.hexdigest()
    if data is None:
        return
    try:
        data.seek(0)
        with Image.open(data) as im:
            w, hgt = im.size                     # real size, read before draft() shrinks the decode
            try:
                orient = im.getexif().get(0x0112, 1)
            except Exception:
                orient = 1
            it.width, it.height = (hgt, w) if orient in (5, 6, 7, 8) else (w, hgt)
            im.draft("L", (160, 160))            # fast JPEG decode at reduced size
            g = ImageOps.exif_transpose(im).convert("L").resize((9, 8), Image.LANCZOS)
            px = g.tobytes()
            v = 0
            for y in range(8):
                for x in range(8):
                    if px[y * 9 + x] > px[y * 9 + x + 1]:
                        v |= 1 << (y * 8 + x)
            it.dhash = v
    except Exception:
        pass


def load_cache(path: Path):
    try:
        return json.loads(path.read_text())
    except Exception:
        return {}


# ----------------------------------------------------------------------------- grouping

class UF:
    def __init__(self, n):
        self.p = list(range(n))

    def find(self, x):
        while self.p[x] != x:
            self.p[x] = self.p[self.p[x]]
            x = self.p[x]
        return x

    def union(self, a, b):
        ra, rb = self.find(a), self.find(b)
        if ra != rb:
            self.p[rb] = ra


def similar_shape(a: Item, b: Item) -> bool:
    if not (a.width and a.height and b.width and b.height):
        return True
    ra, rb = a.width / a.height, b.width / b.height
    return abs(ra - rb) / max(ra, rb) < 0.08


def group(items, max_dist):
    uf = UF(len(items))
    by_sha = defaultdict(list)
    for i, it in enumerate(items):
        by_sha[it.sha].append(i)
    for idx in by_sha.values():
        for j in idx[1:]:
            uf.union(idx[0], j)

    # Look-alikes. Pigeonhole trick: split the 64 bits into (max_dist+1) blocks; two hashes that
    # differ in at most max_dist bits must agree exactly on at least one block.
    hashed = [i for i, it in enumerate(items) if it.dhash is not None]
    blocks = max_dist + 1
    bounds = [round(k * 64 / blocks) for k in range(blocks + 1)]
    buckets = defaultdict(list)
    for i in hashed:
        h = items[i].dhash
        for k in range(blocks):
            lo, hi = bounds[k], bounds[k + 1]
            buckets[(k, (h >> lo) & ((1 << (hi - lo)) - 1))].append(i)
    seen = set()
    for members in buckets.values():
        if len(members) < 2 or len(members) > 2000:   # huge buckets = plain/blank images; skip
            continue
        for x in range(len(members)):
            a = members[x]
            for b in members[x + 1:]:
                if (a, b) in seen:
                    continue
                seen.add((a, b))
                if bin(items[a].dhash ^ items[b].dhash).count("1") <= max_dist and similar_shape(items[a], items[b]):
                    uf.union(a, b)

    groups = defaultdict(list)
    for i in range(len(items)):
        groups[uf.find(i)].append(items[i])
    out = []
    for g in groups.values():
        if len(g) < 2:
            continue
        g.sort(key=lambda it: (-(it.width * it.height), -it.size,
                               0 if it.source == "Camera" else 1, it.taken or 1 << 62))
        exact = len({it.sha for it in g}) == 1
        out.append((exact, g))
    out.sort(key=lambda eg: -sum(it.size for it in eg[1][1:]))
    return out


# ----------------------------------------------------------------------------- report

def make_thumb(it: Item, dest: Path):
    if dest.exists():
        return True
    try:
        with it.open() as f, Image.open(io.BytesIO(f.read())) as im:
            im.draft("RGB", (600, 600))
            im = ImageOps.exif_transpose(im).convert("RGB")
            im.thumbnail((480, 480))
            im.save(dest, "JPEG", quality=80)
        return True
    except Exception:
        return False


def human(n):
    for unit in ("B", "KB", "MB", "GB"):
        if n < 1024 or unit == "GB":
            return f"{n:.0f} {unit}" if unit in ("B", "KB") else f"{n:.1f} {unit}"
        n /= 1024


def fmt_date(ts):
    return time.strftime("%d %b %Y %H:%M", time.localtime(ts)) if ts else "unknown date"


def write_report(groups, items, out: Path, missing_meta: int, skipped_heic: int):
    thumbs = out / "thumbs"
    thumbs.mkdir(parents=True, exist_ok=True)
    extras = [it for _, g in groups for it in g[1:]]
    sources = defaultdict(lambda: [0, 0])
    for it in items:
        sources[it.source][0] += 1
        sources[it.source][1] += it.size

    cards = []
    for gi, (exact, g) in enumerate(groups):
        tiles = []
        for pi, it in enumerate(g):
            tid = hashlib.md5(it.key.encode()).hexdigest()[:16]
            ok = (not it.is_video) and make_thumb(it, thumbs / f"{tid}.jpg")
            img = f'<img loading="lazy" src="thumbs/{tid}.jpg">' if ok else '<div class="noimg">no preview</div>'
            link = (f'<a class="open" target="_blank" rel="noopener" href="{html.escape(it.url)}">Open in Google Photos ↗</a>'
                    if it.url else '<span class="nolink">no Google Photos link in export</span>')
            uid = html.escape(it.url or it.key)
            tiles.append(f'''
<div class="tile" data-id="{uid}">
  <label class="keep"><input type="radio" name="g{gi}" value="{pi}" {"checked" if pi == 0 else ""}> keep</label>
  {img}
  <div class="meta"><b>{html.escape(it.name)}</b><br>{it.width}×{it.height} · {human(it.size)}<br>{fmt_date(it.taken)}<br>
  {html.escape(it.source)} · folder “{html.escape(it.folder)}”</div>
  <div class="act">{link}<label class="done"><input type="checkbox" class="donebox"> deleted</label></div>
</div>''')
        kind = '<span class="badge exact">Exact copies</span>' if exact else '<span class="badge sim">Look-alikes</span>'
        cards.append(f'<section class="group" id="g{gi}"><h3>{kind} {len(g)} photos · frees {human(sum(i.size for i in g[1:]))}</h3>'
                     f'<div class="tiles">{"".join(tiles)}</div></section>')

    src_rows = "".join(f"<tr><td>{html.escape(s)}</td><td>{c}</td><td>{human(b)}</td></tr>"
                       for s, (c, b) in sorted(sources.items(), key=lambda kv: -kv[1][0]))
    notes = []
    if missing_meta:
        notes.append(f"{missing_meta} photos had no matching .json file, so they have no Google Photos link.")
    if skipped_heic:
        notes.append(f"{skipped_heic} HEIC photos were only checked for exact copies. Install pillow-heif to compare them by look too.")

    page = f'''<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Google Photos duplicates</title>
<style>
body{{font-family:system-ui,sans-serif;margin:0;background:#f6f7f6;color:#1d1d1d}}
header{{background:#2e7d32;color:#fff;padding:16px 20px}} header h1{{margin:0 0 4px;font-size:22px}}
main{{max-width:1200px;margin:auto;padding:16px}}
.box{{background:#fff;border-radius:10px;padding:14px 18px;margin-bottom:14px;box-shadow:0 1px 3px #0002}}
.group{{background:#fff;border-radius:10px;padding:10px 14px;margin:12px 0;box-shadow:0 1px 3px #0002}}
.group h3{{margin:4px 0 10px;font-size:15px}}
.badge{{color:#fff;border-radius:4px;padding:2px 6px;font-size:12px;margin-right:6px}} .exact{{background:#c62828}} .sim{{background:#ef6c00}}
.tiles{{display:grid;grid-template-columns:repeat(auto-fill,minmax(230px,1fr));gap:10px}}
.tile{{border:3px solid #ddd;border-radius:8px;padding:6px;background:#fafafa}}
.tile.kept{{border-color:#2e7d32;background:#e8f5e9}} .tile.isdone{{opacity:.35}}
.tile img,.noimg{{width:100%;height:220px;object-fit:contain;background:#111;display:block;border-radius:4px}}
.noimg{{color:#aaa;display:flex;align-items:center;justify-content:center}}
.meta{{font-size:12px;margin:6px 0;line-height:1.4;word-break:break-all}}
.act{{display:flex;justify-content:space-between;align-items:center;font-size:13px}}
.tile.kept .act{{visibility:hidden}} .open{{color:#c62828;font-weight:600}} .nolink{{color:#888;font-size:11px}}
.keep{{font-size:13px;font-weight:600}} table{{border-collapse:collapse}} td{{padding:2px 14px 2px 0}}
button{{background:#2e7d32;color:#fff;border:0;border-radius:6px;padding:8px 12px;margin:4px 6px 4px 0;cursor:pointer}}
#progress{{font-weight:600}}
</style></head><body>
<header><h1>Google Photos duplicates</h1>{len(items)} photos and videos checked · {len(groups)} sets of duplicates · {len(extras)} extras · about {human(sum(i.size for i in extras))} to free</header>
<main>
<div class="box"><b>How to use:</b> in each set the best-quality photo is marked <b>keep</b> (green). Change it if you like.
For every other photo click <b>Open in Google Photos</b>, delete it there (trash icon; Google keeps it in the trash for 60 days),
then tick <b>deleted</b> here. Your ticks are remembered in this browser, so you can stop and continue later.
<br><span id="progress"></span>
<br><button id="hideDone">Hide finished sets</button><button id="copyLinks">Copy links of all extras</button>
{"<p>" + "<br>".join(notes) + "</p>" if notes else ""}</div>
<div class="box"><b>Where your photos came from</b><table>{src_rows}</table></div>
{"".join(cards) if cards else '<div class="box">No duplicates found 🎉</div>'}
</main>
<script>
const KEY = "gp-dupes-done";
const done = new Set(JSON.parse(localStorage.getItem(KEY) || "[]"));
function save() {{ localStorage.setItem(KEY, JSON.stringify([...done])); }}
function refresh() {{
  let total = 0, finished = 0;
  document.querySelectorAll(".group").forEach(g => {{
    const tiles = [...g.querySelectorAll(".tile")];
    const keepIdx = +g.querySelector("input[type=radio]:checked").value;
    let open = 0;
    tiles.forEach((t, i) => {{
      t.classList.toggle("kept", i === keepIdx);
      const isDone = done.has(t.dataset.id);
      t.classList.toggle("isdone", isDone && i !== keepIdx);
      t.querySelector(".donebox").checked = isDone;
      if (i !== keepIdx) {{ total++; if (isDone) finished++; else open++; }}
    }});
    g.dataset.open = open;
  }});
  document.getElementById("progress").textContent = `Progress: ${{finished}} of ${{total}} extras deleted`;
}}
document.addEventListener("change", e => {{
  if (e.target.classList.contains("donebox")) {{
    const id = e.target.closest(".tile").dataset.id;
    e.target.checked ? done.add(id) : done.delete(id); save();
  }}
  refresh();
}});
let hidden = false;
document.getElementById("hideDone").onclick = e => {{
  hidden = !hidden; e.target.textContent = hidden ? "Show all sets" : "Hide finished sets";
  document.querySelectorAll(".group").forEach(g => g.style.display = hidden && g.dataset.open === "0" ? "none" : "");
}};
document.getElementById("copyLinks").onclick = () => {{
  const links = [];
  document.querySelectorAll(".group").forEach(g => {{
    const keepIdx = +g.querySelector("input[type=radio]:checked").value;
    g.querySelectorAll(".tile").forEach((t, i) => {{ const a = t.querySelector("a.open"); if (i !== keepIdx && a && !done.has(t.dataset.id)) links.push(a.href); }});
  }});
  navigator.clipboard.writeText(links.join("\\n")).then(() => alert(links.length + " links copied"));
}};
refresh();
</script></body></html>'''
    (out / "report.html").write_text(page, encoding="utf-8")
    with open(out / "extras.csv", "w", encoding="utf-8") as f:
        f.write("set,kind,keep,file,folder,size_bytes,google_photos_link\n")
        for gi, (exact, g) in enumerate(groups):
            for pi, it in enumerate(g):
                f.write(f'{gi},{"exact" if exact else "look-alike"},{"yes" if pi == 0 else "no"},"{it.name}","{it.folder}",{it.size},{it.url or ""}\n')


# ----------------------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser(description="Find duplicate photos in a Google Takeout export of Google Photos.")
    ap.add_argument("inputs", nargs="+", help="Takeout .zip files and/or unzipped Takeout folders")
    ap.add_argument("--out", default="duplicates_report", help="folder for the report (default: duplicates_report)")
    ap.add_argument("--strictness", choices=STRICTNESS, default="normal",
                    help="look-alike matching: strict, normal (default) or loose")
    ap.add_argument("--include-videos", action="store_true", help="also find exact copies of videos")
    args = ap.parse_args()

    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    print("Reading the export…")
    items = load(args.inputs)
    if not args.include_videos:
        items = [i for i in items if not i.is_video]

    # The same Google Photos item appears once per album in Takeout. Keep one copy per link.
    unique, seen_urls = [], set()
    for it in items:
        if it.url and it.url in seen_urls:
            continue
        if it.url:
            seen_urls.add(it.url)
        unique.append(it)
    items = unique
    print(f"{len(items)} photos to check")

    cache_path = out / "fingerprints.json"
    cache = load_cache(cache_path)
    t0 = time.time()
    skipped_heic = 0
    for n, it in enumerate(items, 1):
        c = cache.get(it.key)
        if c and c.get("size") == it.size:
            it.sha, it.dhash, it.width, it.height = c["sha"], c.get("dhash"), c.get("w", 0), c.get("h", 0)
        else:
            fingerprint(it)
            cache[it.key] = {"size": it.size, "sha": it.sha, "dhash": it.dhash, "w": it.width, "h": it.height}
        if it.dhash is None and not it.is_video and it.name.lower().endswith((".heic", ".heif")):
            skipped_heic += 1
        if n % 200 == 0 or n == len(items):
            rate = n / max(time.time() - t0, 0.001)
            print(f"  {n}/{len(items)}  ({rate:.0f} per second)", end="\r", flush=True)
            if n % 2000 == 0:
                cache_path.write_text(json.dumps(cache))
    cache_path.write_text(json.dumps(cache))
    print()

    print("Grouping…")
    groups = group(items, STRICTNESS[args.strictness])
    missing = sum(1 for it in items if not it.url)
    print("Writing the report (previews)…")
    write_report(groups, items, out, missing, skipped_heic)
    extras = sum(len(g) - 1 for _, g in groups)
    print(f"\nDone: {len(groups)} sets of duplicates, {extras} extra photos.")
    print(f"Open this file in your browser: {(out / 'report.html').resolve()}")


if __name__ == "__main__":
    main()
