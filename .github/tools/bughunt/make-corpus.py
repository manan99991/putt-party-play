#!/usr/bin/env python3
"""Bug hunt file corpus: real files of every kind Tenzy takes, plus the awkward ones people actually send.

Usage: make-corpus.py OUT_DIR [--huge-mb 600]
Writes OUT_DIR/<files> and OUT_DIR/manifest.tsv with one line per file:
    name <TAB> family <TAB> expect <TAB> real <TAB> note
family  photo | video | audio | pdf | office | text | archive | other
expect  open      a readable file: must open with tools for its kind, never "damaged"
        renamed   a readable file with the wrong ending: must open as `real`
        honest    damaged / truncated / unknown: a plain message is fine, never a crash, hang, hex or developer text
        empty     zero bytes: must say it's empty
Everything is generated here (FFmpeg test patterns, tones, Pillow drawings, hand-written documents), so nothing
copyrighted is shipped. A tool missing on this machine skips its files and says so in skipped.txt.
"""
import io, os, shutil, struct, subprocess, sys, zipfile, tarfile, gzip, json, random

out = sys.argv[1]
huge_mb = int(sys.argv[sys.argv.index("--huge-mb") + 1]) if "--huge-mb" in sys.argv else 600
os.makedirs(out, exist_ok=True)
rows, skipped = [], []


def add(name, family, expect, real="", note=""):
    rows.append((name, family, expect, real or os.path.splitext(name)[1][1:].lower(), note))


def ff(name, args, family, expect="open", real="", note="", dur=3):
    """Make a file with FFmpeg from its own test pattern (testsrc2) and/or a sine tone."""
    p = os.path.join(out, name)
    cmd = ["ffmpeg", "-v", "error", "-y"] + args + [p]
    try:
        subprocess.run(cmd, check=True, timeout=600, capture_output=True)
        add(name, family, expect, real, note)
    except Exception as e:
        skipped.append(f"{name}\t{(getattr(e, 'stderr', b'') or b'').decode(errors='ignore')[-200:].strip() or e}")


V = lambda s=3, size="640x360", rate=30: ["-f", "lavfi", "-i", f"testsrc2=size={size}:rate={rate}:duration={s}"]
A = lambda s=3: ["-f", "lavfi", "-i", f"sine=frequency=440:duration={s}"]

# ---- video: everyday + odd codecs, rotated, HDR, 4K, 60 fps, portrait
ff("h264.mp4", V() + A() + ["-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest"], "video")
ff("h264.mov", V() + A() + ["-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest"], "video")
ff("hevc.mp4", V() + A() + ["-c:v", "libx265", "-tag:v", "hvc1", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest"], "video", note="HEVC")
ff("hevc-hdr-hlg.mov", V() + A() + ["-c:v", "libx265", "-tag:v", "hvc1", "-pix_fmt", "yuv420p10le", "-color_primaries", "bt2020",
                                     "-color_trc", "arib-std-b67", "-colorspace", "bt2020nc", "-c:a", "aac", "-shortest"], "video", note="iPhone-style HDR (HLG, 10-bit)")
ff("hevc-hdr-pq.mp4", V() + ["-c:v", "libx265", "-tag:v", "hvc1", "-pix_fmt", "yuv420p10le", "-color_primaries", "bt2020",
                             "-color_trc", "smpte2084", "-colorspace", "bt2020nc"], "video", note="HDR10 (PQ), no sound")
ff("vp9-opus.webm", V() + A() + ["-c:v", "libvpx-vp9", "-b:v", "300k", "-deadline", "realtime", "-c:a", "libopus", "-shortest"], "video", note="VP9+Opus")
ff("av1.mp4", V(2) + ["-c:v", "libaom-av1", "-cpu-used", "8", "-b:v", "200k"], "video", note="AV1 in MP4")
ff("av1-opus.webm", V(2) + A(2) + ["-c:v", "libaom-av1", "-cpu-used", "8", "-b:v", "200k", "-c:a", "libopus", "-shortest"], "video", note="AV1 WebM")
ff("h264-aac.mkv", V() + A() + ["-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest"], "video")
ff("rotated-90.mp4", V() + ["-c:v", "libx264", "-pix_fmt", "yuv420p", "-metadata:s:v", "rotate=90"], "video", note="phone held upright (rotate=90)")
ff("portrait-1080x1920.mp4", V(3, "1080x1920") + ["-c:v", "libx264", "-pix_fmt", "yuv420p"], "video")
ff("uhd-4k60.mp4", V(2, "3840x2160", 60) + ["-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p"], "video", note="4K 60 fps")
ff("no-audio.mp4", V() + ["-c:v", "libx264", "-pix_fmt", "yuv420p"], "video")
ff("audio-only.mp4", A() + ["-c:a", "aac"], "audio", real="mp4", note="an MP4 holding only sound")
ff("mpeg2.vob", V() + A() + ["-c:v", "mpeg2video", "-c:a", "mp2", "-f", "vob", "-shortest"], "video", note="DVD")
ff("old.avi", V() + A() + ["-c:v", "mpeg4", "-c:a", "libmp3lame", "-shortest"], "video")
ff("phone.3gp", V(3, "176x144", 15) + A() + ["-c:v", "h263", "-ar", "8000", "-ac", "1", "-c:a", "aac", "-shortest"], "video", note="old phone 3GP")
ff("flash.flv", V() + A() + ["-c:v", "flv1", "-c:a", "libmp3lame", "-ar", "44100", "-shortest"], "video")
ff("cam.mts", V() + A() + ["-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "ac3", "-f", "mpegts", "-shortest"], "video", note="camcorder")
ff("long-10min.mp4", V(600, "320x180", 10) + ["-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p"], "video", note="10 minutes")
# ---- audio
ff("tone.mp3", A() + ["-c:a", "libmp3lame"], "audio")
ff("tone.m4a", A() + ["-c:a", "aac"], "audio")
ff("tone.wav", A(), "audio")
ff("tone.aiff", A(), "audio")
ff("tone.flac", A() + ["-c:a", "flac"], "audio")
ff("voice.opus", A() + ["-c:a", "libopus"], "audio", note="WhatsApp-style Opus")
ff("voice.ogg", A() + ["-c:a", "libopus"], "audio", note="Opus in .ogg")
ff("vorbis.ogg", A() + ["-c:a", "libvorbis"], "audio")
ff("old-phone.amr", A() + ["-ar", "8000", "-ac", "1", "-c:a", "libopencore_amrnb", "-b:a", "12.2k"], "audio", note="AMR voice note")
ff("tone.caf", A() + ["-c:a", "pcm_s16le"], "audio")
ff("tone.aac", A() + ["-c:a", "aac", "-f", "adts"], "audio")
ff("tone.wma", A() + ["-c:a", "wmav2"], "audio")

# ---- photos (Pillow; HEIC/AVIF through pillow-heif / Pillow's AVIF)
try:
    from PIL import Image, ImageDraw
    def pic(w=1200, h=800):
        im = Image.new("RGB", (w, h), (240, 200, 120)); d = ImageDraw.Draw(im)
        for i in range(0, w, 60): d.rectangle([i, 0, i + 30, h], fill=(30 + i % 200, 90, 160))
        d.ellipse([w // 3, h // 4, w // 3 + h // 2, h // 4 + h // 2], fill=(250, 250, 250)); d.text((20, 20), "UP", fill=(0, 0, 0))
        return im
    im = pic()
    for name, kw in [("photo.jpg", {}), ("photo.png", {}), ("photo.webp", {}), ("photo.gif", {}), ("photo.bmp", {}), ("photo.tiff", {})]:
        im.save(os.path.join(out, name), **kw); add(name, "photo", "open")
    ex = Image.Exif(); ex[0x0112] = 6
    im.save(os.path.join(out, "exif-rotated.jpg"), exif=ex); add("exif-rotated.jpg", "photo", "open", note="EXIF orientation 6 (taken upright)")
    pic(8000, 6000).save(os.path.join(out, "huge-48mp.jpg"), quality=92); add("huge-48mp.jpg", "photo", "open", note="48 MP")
    Image.new("RGBA", (512, 512), (0, 0, 0, 0)).save(os.path.join(out, "transparent.png")); add("transparent.png", "photo", "open", note="all transparent")
    try:
        import pillow_heif; pillow_heif.register_heif_opener()
        im.save(os.path.join(out, "photo.heic"), format="HEIF"); add("photo.heic", "photo", "open")
        try: pillow_heif.register_avif_opener()
        except Exception: pass
    except Exception as e: skipped.append(f"photo.heic\t{e}")
    try:
        im.save(os.path.join(out, "photo.avif"), format="AVIF"); add("photo.avif", "photo", "open")
    except Exception as e: skipped.append(f"photo.avif\t{e}")
    # a renamed WebP receipt (the 23 Dec case) and a PNG called .jpg
    im.save(os.path.join(out, "receipt-really-webp.jpg"), format="WEBP"); add("receipt-really-webp.jpg", "photo", "open", real="webp", note="WebP named .jpg")
except Exception as e:
    skipped.append(f"photos\t{e}")
# camera RAW: a DNG made from the picture (tifffile writes a minimal DNG) when available
try:
    import numpy as np, tifffile
    arr = np.asarray(im)
    tifffile.imwrite(os.path.join(out, "camera.dng"), arr, photometric="rgb",
                     extratags=[(50706, "B", 4, (1, 4, 0, 0), True), (50708, "s", 0, "Tenzy Test", True)])
    add("camera.dng", "photo", "open", note="DNG (RAW)")
except Exception as e: skipped.append(f"camera.dng\t{e}")

# ---- PDF + office (LibreOffice converts the hand-written ones)
def write(name, data, family, expect="open", real="", note=""):
    with open(os.path.join(out, name), "wb") as f: f.write(data if isinstance(data, bytes) else data.encode())
    add(name, family, expect, real, note)

pdf = (b"%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj 2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj "
       b"3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 612 792]/Contents 4 0 R/Resources<</Font<</F1 5 0 R>>>>>>endobj "
       b"4 0 obj<</Length 44>>stream\nBT /F1 24 Tf 72 700 Td (Hello Tenzy) Tj ET\nendstream endobj "
       b"5 0 obj<</Type/Font/Subtype/Type1/BaseFont/Helvetica>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n")
write("letter.pdf", pdf, "pdf")
write("note.txt", "Pick up milk\nCall Ana at 5\n", "text")
write("unicode.txt", "Prix: 12,50 €\nदूध लाना\n牛乳を買う\n😀 done\n", "text")
write("utf16.txt", "Hello in UTF-16\n".encode("utf-16"), "text", note="UTF-16 with BOM")
write("table.csv", "date,store,total\n2026-12-01,Corner Market,12.50\n2026-12-02,Pine Hardware,40.00\n", "text")
write("table.tsv", "date\tstore\ttotal\n2026-12-01\tCorner\t12.50\n", "text")
write("data.json", json.dumps({"name": "Ana", "items": [1, 2, 3]}), "text")
write("page.html", "<html><body><h1>Hi</h1><p>A page</p></body></html>", "text")
write("readme.md", "# Title\n\n- one\n- two\n", "text")
write("card.vcf", "BEGIN:VCARD\nVERSION:3.0\nFN:Ana Lopez\nTEL:+15551234567\nEND:VCARD\n", "text")
write("event.ics", "BEGIN:VCALENDAR\nVERSION:2.0\nBEGIN:VEVENT\nSUMMARY:Dentist\nDTSTART:20270105T150000Z\nEND:VEVENT\nEND:VCALENDAR\n", "text")
write("letter.rtf", r"{\rtf1\ansi{\fonttbl\f0 Helvetica;}\f0 Quote: paint the fence \$120\par}", "office")
write("mail.eml", "From: a@example.com\nTo: b@example.com\nSubject: Hello\n\nBody text\n", "text")
src = os.path.join(out, "_src"); os.makedirs(src, exist_ok=True)
with open(os.path.join(src, "doc.html"), "w") as f: f.write("<h1>Quote</h1><p>Paint the fence: $120</p><table><tr><td>a</td><td>1</td></tr></table>")
with open(os.path.join(src, "sheet.csv"), "w") as f: f.write("item,cost\nPaint,40\nBrush,8\n")
lo = shutil.which("libreoffice") or shutil.which("soffice")
conv = [("doc.html", "docx:MS Word 2007 XML", "letter.docx"), ("doc.html", "doc:MS Word 97", "letter.doc"), ("doc.html", "odt", "letter.odt"),
("sheet.csv", "xlsx", "costs.xlsx"), ("sheet.csv", "xls", "costs.xls"), ("sheet.csv", "ods", "costs.ods")]
for srcname, fmt, name in conv:
    if not lo: skipped.append(f"{name}\tno LibreOffice"); continue
    try:
        subprocess.run([lo, "--headless", "--convert-to", fmt, "--outdir", src, os.path.join(src, srcname)], check=True, timeout=180, capture_output=True)
        made = [x for x in os.listdir(src) if x.startswith(os.path.splitext(srcname)[0] + ".") and x.endswith("." + fmt.split(":")[0])]
        shutil.move(os.path.join(src, made[0]), os.path.join(out, name)); add(name, "office", "open")
    except Exception as e: skipped.append(f"{name}\t{e}")
try:
    from pptx import Presentation
    pr = Presentation(); sl = pr.slides.add_slide(pr.slide_layouts[1]); sl.shapes.title.text = "Plan"; pr.save(os.path.join(out, "slides.pptx")); add("slides.pptx", "office", "open")
except Exception as e: skipped.append(f"slides.pptx\t{e}")
shutil.rmtree(src, ignore_errors=True)

# ---- archives
with zipfile.ZipFile(os.path.join(out, "bundle.zip"), "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("note.txt", "inside a zip"); z.write(os.path.join(out, "letter.pdf"), "letter.pdf")
    if os.path.exists(os.path.join(out, "photo.jpg")): z.write(os.path.join(out, "photo.jpg"), "photos/photo.jpg")
add("bundle.zip", "archive", "open")
with tarfile.open(os.path.join(out, "bundle.tar.gz"), "w:gz") as t: t.add(os.path.join(out, "note.txt"), "note.txt")
add("bundle.tar.gz", "archive", "open", real="gz")
with gzip.open(os.path.join(out, "log.txt.gz"), "wb") as g: g.write(b"line 1\nline 2\n")
add("log.txt.gz", "archive", "open", real="gz")
if shutil.which("7z"):
    subprocess.run(["7z", "a", "-bd", os.path.join(out, "bundle.7z"), os.path.join(out, "note.txt")], capture_output=True); add("bundle.7z", "archive", "open")
else: skipped.append("bundle.7z\tno 7z")
with zipfile.ZipFile(os.path.join(out, "comic.cbz"), "w") as z:
    for i in range(3):
        if os.path.exists(os.path.join(out, "photo.jpg")): z.write(os.path.join(out, "photo.jpg"), f"{i:02d}.jpg")
add("comic.cbz", "archive", "open")

# ---- renamed: the bytes say one thing, the name another (the 25 Dec MP4-called-.webm case and its whole class)
def copy(a, b, family, expect, real, note):
    if os.path.exists(os.path.join(out, a)): shutil.copy(os.path.join(out, a), os.path.join(out, b)); add(b, family, expect, real, note)
copy("h264.mp4", "really-mp4.webm", "video", "renamed", "mp4", "MP4 named .webm")
copy("h264.mp4", "really-mp4.mkv", "video", "renamed", "mp4", "MP4 named .mkv")
copy("h264.mp4", "really-mp4.avi", "video", "renamed", "mp4", "MP4 named .avi")
copy("vp9-opus.webm", "really-webm.mp4", "video", "renamed", "webm", "WebM named .mp4")
copy("h264.mov", "really-mov.mp3", "video", "renamed", "mov", "a video named .mp3")
copy("tone.m4a", "really-m4a.mp3", "audio", "renamed", "m4a", "M4A named .mp3")
copy("tone.mp3", "really-mp3.m4a", "audio", "renamed", "mp3", "MP3 named .m4a")
copy("voice.opus", "really-opus.m4a", "audio", "renamed", "ogg", "Opus named .m4a")
copy("tone.wav", "really-wav.mp4", "audio", "renamed", "wav", "WAV named .mp4")
copy("photo.png", "really-png.pdf", "photo", "renamed", "png", "picture named .pdf")
copy("letter.pdf", "really-pdf.jpg", "pdf", "renamed", "pdf", "PDF named .jpg")
copy("photo.heic", "really-heic.jpg", "photo", "open", "heic", "HEIC named .jpg (same family)")
copy("h264.mp4", "download.bin", "video", "renamed", "mp4", "vague name")
copy("photo.jpg", "IMG_0001", "photo", "renamed", "jpg", "no ending")
copy("letter.docx", "letter-really-docx.zip", "office", "open", "zip", "a Word file named .zip")
copy("bundle.zip", "really-zip.pdf", "archive", "renamed", "zip", "ZIP named .pdf")

# ---- damaged, truncated, empty, huge, junk
def trunc(a, b, frac, family, note):
    p = os.path.join(out, a)
    if not os.path.exists(p): return
    d = open(p, "rb").read(); write(b, d[: max(16, int(len(d) * frac))], family, "honest", note=note)
for a, fam in [("h264.mp4", "video"), ("hevc.mp4", "video"), ("vp9-opus.webm", "video"), ("tone.mp3", "audio"), ("tone.m4a", "audio"),
               ("photo.jpg", "photo"), ("photo.heic", "photo"), ("letter.pdf", "pdf"), ("bundle.zip", "archive"), ("letter.docx", "office")]:
    trunc(a, "cut-half-" + a, 0.5, fam, "only half downloaded")
p = os.path.join(out, "h264.mp4")
if os.path.exists(p):
    d = bytearray(open(p, "rb").read()); random.seed(7)
    for _ in range(200): d[random.randrange(64, len(d))] = random.randrange(256)
    write("scrambled.mp4", bytes(d), "video", "honest", note="200 bytes flipped")
for name, fam in [("empty.mp4", "video"), ("empty.jpg", "photo"), ("empty.pdf", "pdf"), ("empty.txt", "text"), ("empty.zip", "archive"), ("empty.m4a", "audio")]:
    write(name, b"", fam, "empty")
random.seed(1)
write("random.bin", bytes(random.randrange(256) for _ in range(4096)), "other", "honest", note="random bytes, vague name")
write("random.mp4", bytes(random.randrange(256) for _ in range(4096)), "video", "honest", note="random bytes named .mp4")
write("random.webm", bytes(random.randrange(256) for _ in range(4096)), "video", "honest", note="random bytes named .webm (the hex-dump case)")
write("random.pdf", b"%PDF-1.7\n" + bytes(random.randrange(256) for _ in range(2048)), "pdf", "honest", note="PDF header, junk body")
write("html-called.pdf", "<html><body>Access denied</body></html>", "pdf", "honest", note="a web error page saved as .pdf")
write("unknown.xyz", b"XYZ1" + bytes(range(256)), "other", "honest", note="a kind nobody knows")
# huge: a real MP4 header followed by a sparse tail (fast to make, big to open)
if os.path.exists(p):
    hp = os.path.join(out, f"huge-{huge_mb}mb.mp4")
    shutil.copy(p, hp)
    with open(hp, "r+b") as f: f.truncate(huge_mb * 1024 * 1024)
    add(os.path.basename(hp), "video", "honest", "mp4", note=f"{huge_mb} MB (valid start, zero tail)")

with open(os.path.join(out, "manifest.tsv"), "w") as f:
    for r in rows:
        if os.path.exists(os.path.join(out, r[0])): f.write("\t".join(r) + "\n")
with open(os.path.join(out, "skipped.txt"), "w") as f: f.write("\n".join(skipped) + "\n")
print(f"CORPUS| {sum(1 for r in rows if os.path.exists(os.path.join(out, r[0])))} files, {len(skipped)} skipped")
for s in skipped: print("CORPUS| skipped " + s.replace("\n", " ")[:160])
