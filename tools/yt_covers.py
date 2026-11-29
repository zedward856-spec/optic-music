#!/usr/bin/env python3
"""Covers (and artists) for songs without embedded art, from YouTube:
 - file name has a video id "[XXXXXXXXXXX]": that video's thumbnail
 - otherwise: yt-dlp search "ytsearch1:<cleaned title + artist>" and take the top video
Thumbnail = maxres / sd / hq, centre-cropped to a square, 720 px.  Artist = YouTube's music "artist" if it
has one, else (phonk folder only) the channel name.  Writes covers/<file base>.jpg and .artist; report_yt.tsv."""
import concurrent.futures as cf, json, os, re, subprocess, sys, unicodedata, urllib.request, io
from PIL import Image

W = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(W, "covers"); os.makedirs(OUT, exist_ok=True)
YT = os.path.expanduser("~/.local/bin/yt-dlp")
UA = {"User-Agent": "Mozilla/5.0"}

rows = {}
for line in open(os.path.join(W, "songs.txt"), encoding="utf-8", errors="replace"):
    m = re.search(r"title=(.*?), artist=(.*?), album=(.*?), _data=(.*)$", line.rstrip("\n"))
    if m: rows[m.group(4)] = (m.group(1), m.group(2))
need = [l[2:].rstrip("\n") for l in open(os.path.join(W, (sys.argv[1] if len(sys.argv) > 1 else "hasart.txt")), encoding="utf-8", errors="replace") if l.startswith("N|")]
ID = re.compile(r"\[([A-Za-z0-9_-]{11})\]")

def clean(t):
    t = unicodedata.normalize("NFKC", t)
    t = ID.sub("", t)
    t = re.sub(r"\(SPOTISAVER\)", "", t)
    t = re.sub(r"\s+", " ", t)
    return t.strip(" -_")

def yt(args, timeout=60):
    r = subprocess.run([YT, "--no-warnings", "--skip-download", "--no-playlist"] + args,
                       capture_output=True, text=True, timeout=timeout)
    return r.stdout.strip()

def thumb(vid):
    for name in ("maxresdefault", "sddefault", "hqdefault"):
        try:
            with urllib.request.urlopen(urllib.request.Request(
                    "https://i.ytimg.com/vi/%s/%s.jpg" % (vid, name), headers=UA), timeout=20) as r:
                data = r.read()
            im = Image.open(io.BytesIO(data)).convert("RGB")
            if im.width < 200: continue
            # hq/sd thumbnails are 4:3 with black bars: trim them before the square crop
            px = im.load()
            top, bot = 0, im.height - 1
            while top < im.height // 3 and sum(px[im.width // 2, top]) < 30 and sum(px[im.width // 4, top]) < 30: top += 1
            while bot > im.height * 2 // 3 and sum(px[im.width // 2, bot]) < 30 and sum(px[im.width // 4, bot]) < 30: bot -= 1
            im = im.crop((0, top, im.width, bot + 1))
            s = min(im.width, im.height)
            l, t = (im.width - s) // 2, (im.height - s) // 2
            return im.crop((l, t, l + s, t + s)).resize((720, 720), Image.LANCZOS)
        except Exception:
            continue
    return None

def one(path):
    base = os.path.splitext(os.path.basename(path))[0]
    title, artist = rows.get(path, (base, "<unknown>"))
    folder = os.path.basename(os.path.dirname(path)).lower()
    m = ID.search(base) or ID.search(title)
    vid, how = (m.group(1), "id") if m else (None, "search")
    info = ""
    try:
        if vid:
            info = yt(["--print", "%(artist|)s\t%(channel|)s\t%(title|)s", "https://www.youtube.com/watch?v=" + vid])
        else:
            a = "" if artist in ("<unknown>", "") or re.fullmatch(r"\d+", artist) else artist.replace("/", " ")
            q = clean((a + " " if a and a.lower() not in title.lower() else "") + title)
            # the files are phonk / nightcore uploads: say so, or a bare title finds news clips and pop songs
            if folder in ("phonk", "nightcore") and folder not in q.lower(): q += " " + folder
            out = yt(["--flat-playlist", "--print", "%(id)s\t%(channel|)s\t%(title|)s", "ytsearch1:" + q])
            if out:
                vid, ch, tt = (out.splitlines()[0].split("\t") + ["", "", ""])[:3]
                info = "\t%s\t%s" % (ch, tt)
    except Exception as e:
        return ("ERR", path, str(e), "")
    if not vid: return ("MISS", path, "", "")
    im = thumb(vid)
    if im is None: return ("NOIMG", path, vid, "")
    im.save(os.path.join(OUT, base + ".jpg"), quality=90)
    f = (info.split("\t") + ["", "", ""])[:3]
    yt_artist, channel = f[0].strip(), f[1].strip()
    if channel.endswith(" - Topic"): yt_artist = yt_artist or channel[:-8]
    if not yt_artist and folder == "phonk" and channel: yt_artist = channel
    yt_artist = yt_artist.split(",")[0].strip() if yt_artist.count(",") > 2 else yt_artist
    ap = os.path.join(OUT, base + ".artist")
    if yt_artist: open(ap, "w", encoding="utf-8").write(yt_artist)
    elif os.path.exists(ap): os.remove(ap)
    return ("OK", path, vid + " " + how, yt_artist)

done = 0
with open(os.path.join(W, (sys.argv[2] if len(sys.argv) > 2 else "report_yt.tsv")), "w", encoding="utf-8") as rep, cf.ThreadPoolExecutor(4) as ex:
    for r in ex.map(one, need):
        rep.write("\t".join(r) + "\n"); rep.flush()
        done += 1
        if done % 50 == 0: print(done, "/", len(need), flush=True)
print("done", flush=True)
