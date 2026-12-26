#!/usr/bin/env python3
"""One sample of every file kind in docs/FORMATS.md that the bug-hunt corpus (make-corpus.py) doesn't already make.

Usage: make-formats.py OUT_DIR
Writes the files and appends to OUT_DIR/manifest.tsv in the corpus format:
    name <TAB> family <TAB> expect <TAB> real <TAB> note
so the Android and iPhone file sweeps (CrashMatrix, BugHunt files) pick them up with no change.
Everything is made here from scratch (FFmpeg test patterns, Pillow drawings, fontTools, hand-written bytes):
no downloaded or copyrighted file is used. A tool missing on this machine skips its files (skipped-formats.txt).
"""
import io, os, sqlite3, struct, subprocess, sys, tarfile, zipfile, bz2, lzma, gzip

out = sys.argv[1]
os.makedirs(out, exist_ok=True)
rows, skipped = [], []


def p(name):
    return os.path.join(out, name)


def add(name, family, expect="open", real="", note=""):
    rows.append((name, family, expect, real or os.path.splitext(name)[1][1:].lower(), note))


def write(name, data, family, expect="open", real="", note=""):
    with open(p(name), "wb") as f:
        f.write(data if isinstance(data, bytes) else data.encode("utf-8"))
    add(name, family, expect, real, note)


def ff(name, args, family, note="", real=""):
    try:
        subprocess.run(["ffmpeg", "-v", "error", "-y"] + args + [p(name)], check=True, timeout=300, capture_output=True)
        add(name, family, "open", real, note)
    except Exception as e:
        skipped.append(f"{name}\t{(getattr(e, 'stderr', b'') or b'').decode(errors='ignore')[-160:].strip() or e}")


V = lambda s=2, size="320x240", r=25: ["-f", "lavfi", "-i", f"testsrc2=size={size}:rate={r}:duration={s}"]
A = lambda s=2: ["-f", "lavfi", "-i", f"sine=frequency=440:duration={s}"]

# ---------------- video the corpus lacks
ff("clip.m4v", V() + ["-c:v", "libx264", "-pix_fmt", "yuv420p", "-f", "mp4"], "video")
ff("clip.wmv", V() + A() + ["-c:v", "wmv2", "-c:a", "wmav2", "-shortest"], "video", "Windows Media")
ff("clip.mpg", V() + A() + ["-c:v", "mpeg1video", "-c:a", "mp2", "-shortest"], "video", "MPEG-1")
ff("clip.ts", V() + A() + ["-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-f", "mpegts", "-shortest"], "video", "MPEG-TS")
ff("clip.m2ts", V() + A() + ["-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "ac3", "-f", "mpegts", "-mpegts_m2ts_mode", "1", "-shortest"], "video", "Blu-ray / AVCHD")
ff("clip.ogv", V() + ["-c:v", "libtheora"], "video", "Theora")
# ---------------- audio the corpus lacks
ff("voice.3gp", A() + ["-ar", "16000", "-ac", "1", "-c:a", "aac", "-f", "3gp"], "audio", "sound-only 3GP (voice recorder)")
ff("tone.aif", A(), "audio")
ff("tone.mka", A() + ["-c:a", "libopus"], "audio", "Matroska audio")
ff("tone.ac3", A() + ["-c:a", "ac3"], "audio")
ff("tone.m4b", A() + ["-c:a", "aac", "-f", "ipod"], "audio", "audiobook")


def midi():
    trk = bytes([0x00, 0x90, 60, 100, 0x60, 0x80, 60, 0, 0x00, 0x90, 64, 100, 0x60, 0x80, 64, 0, 0x00, 0xFF, 0x2F, 0x00])
    return b"MThd" + struct.pack(">IHHH", 6, 0, 1, 96) + b"MTrk" + struct.pack(">I", len(trk)) + trk


write("tune.mid", midi(), "audio", note="two notes")

# ---------------- pictures the corpus lacks
try:
    from PIL import Image, ImageDraw
    im = Image.new("RGB", (640, 400), (240, 200, 120))
    d = ImageDraw.Draw(im)
    d.rectangle([40, 40, 600, 360], outline=(30, 60, 120), width=8)
    d.ellipse([220, 120, 420, 320], fill=(200, 40, 60))
    d.text((60, 60), "Tenzy sample", fill=(0, 0, 0))
    im.save(p("icon.ico"), sizes=[(64, 64), (32, 32)]); add("icon.ico", "photo")
    im.save(p("photo.tif"), compression="tiff_lzw"); add("photo.tif", "photo")
    im.save(p("photo.jpeg"), quality=88); add("photo.jpeg", "photo")
    try:
        im.save(p("photo.jxl")); add("photo.jxl", "photo", note="JPEG XL")
    except Exception as e:
        skipped.append(f"photo.jxl\t{e}")
    try:
        import pillow_heif
        pillow_heif.register_heif_opener()
        im.save(p("photo.heif"), format="HEIF"); add("photo.heif", "photo")
    except Exception as e:
        skipped.append(f"photo.heif\t{e}")
    # PSD: flattened RGB, raw (uncompressed) image data, which is what any reader shows first.
    w, h = 64, 48
    small = im.resize((w, h))
    chans = b"".join(bytes(small.getchannel(c).tobytes()) for c in "RGB")
    psd = b"8BPS" + struct.pack(">H6xHIIHH", 1, 3, h, w, 8, 3) + struct.pack(">I", 0) + struct.pack(">I", 0) + struct.pack(">I", 0) + struct.pack(">H", 0) + chans
    write("art.psd", psd, "photo", note="Photoshop, flattened")
    # Camera RAW stand-ins: a TIFF-structured file with the maker's ending and its JPEG preview inside, as real RAWs carry.
    for e in ["cr2", "nef", "arw", "orf", "raf", "cr3"]:
        b = io.BytesIO(); im.save(b, "TIFF"); write(f"camera.{e}", b.getvalue(), "photo", "honest", e, "RAW stand-in (TIFF body): must show a picture or a plain sentence")
except Exception as e:
    skipped.append(f"pictures\t{e}")

write("drawing.svg", '<svg xmlns="http://www.w3.org/2000/svg" width="320" height="200"><rect width="320" height="200" fill="#fde68a"/>'
      '<circle cx="160" cy="100" r="70" fill="#dc2626"/><text x="20" y="190" font-size="18">Tenzy SVG</text></svg>', "photo")

# ---------------- documents the corpus lacks
def z(name, files, family="office", expect="open", real="", note="", stored_first=None):
    with zipfile.ZipFile(p(name), "w", zipfile.ZIP_DEFLATED) as zf:
        if stored_first:
            zf.writestr(zipfile.ZipInfo(stored_first[0]), stored_first[1], compress_type=zipfile.ZIP_STORED)
        for n, c in files.items():
            zf.writestr(n, c)
    add(name, family, expect, real, note)


z("book.epub", {
    "META-INF/container.xml": '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">'
                              '<rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles></container>',
    "OEBPS/content.opf": '<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">'
                         '<metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Tenzy Sample Book</dc:title><dc:identifier id="id">tenzy-1</dc:identifier><dc:language>en</dc:language></metadata>'
                         '<manifest><item id="c1" href="ch1.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="c1"/></spine></package>',
    "OEBPS/ch1.xhtml": '<?xml version="1.0"?><html xmlns="http://www.w3.org/1999/xhtml"><head><title>One</title></head><body><h1>Chapter one</h1>'
                       '<p>The quick brown fox reads a book on the phone.</p></body></html>'}, "office", stored_first=("mimetype", "application/epub+zip"))

for kind, inner in [("pages", "Index/Document.iwa"), ("numbers", "Index/Document.iwa"), ("key", "Index/Document.iwa")]:
    b = io.BytesIO()
    try:
        from PIL import Image
        Image.new("RGB", (400, 300), (250, 250, 250)).save(b, "JPEG")
    except Exception:
        pass
    z(f"apple.{kind}", {inner: b"\x00" * 32, "preview.jpg": b.getvalue(), "Metadata/Properties.plist": "<plist/>"}, "office",
      note="iWork: real body is Apple's private format; the preview picture inside must show")

z("paper.xps", {"[Content_Types].xml": '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"/>',
                "FixedDocumentSequence.fdseq": "<FixedDocumentSequence/>",
                "Documents/1/Pages/1.fpage": '<FixedPage Width="816" Height="1056" xmlns="http://schemas.microsoft.com/xps/2005/06">'
                                             '<Glyphs UnicodeString="Tenzy XPS page" OriginX="96" OriginY="96" FontRenderingEmSize="16"/></FixedPage>'}, "office")
z("slides.odp", {"content.xml": '<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">'
                                '<office:body><office:presentation><text:p>Tenzy slide one</text:p></office:presentation></office:body></office:document-content>'}, "office",
  stored_first=("mimetype", "application/vnd.oasis.opendocument.presentation"))


def mobi():
    text = b"<html><body><h1>Tenzy</h1><p>A small Mobipocket book.</p></body></html>"
    rec0 = struct.pack(">HHIHHHH", 1, 0, len(text), 1, 4096, 0, 0)
    mobih = b"MOBI" + struct.pack(">II", 232, 2) + struct.pack(">I", 65001) + b"\x00" * (232 - 16)
    rec0 += mobih
    n = 2
    hdr = b"Tenzy_Sample".ljust(32, b"\x00") + b"\x00" * 28 + b"BOOKMOBI" + b"\x00" * 8 + struct.pack(">H", n)
    off0 = len(hdr) + n * 8 + 2
    recs = hdr + struct.pack(">II", off0, 0) + struct.pack(">II", off0 + len(rec0), 2) + b"\x00\x00"
    return recs + rec0 + text


write("book.mobi", mobi(), "office", note="Mobipocket, no compression")
write("book.azw3", mobi(), "office", real="azw3", note="Kindle (same container as MOBI here)")

# ---------------- data / web the corpus lacks
write("data.xml", '<?xml version="1.0"?><order id="7"><item qty="2">Pens</item><item qty="1">Paper</item></order>', "text")
write("config.yaml", "name: Tenzy\nitems:\n  - pens\n  - paper\ncount: 3\n", "text")
write("app.log", "".join(f"2026-12-26 10:00:{i:02d} INFO step {i} done\n" for i in range(60)), "text")
write("subs.srt", "1\n00:00:01,000 --> 00:00:03,000\nHello from Tenzy.\n\n2\n00:00:04,000 --> 00:00:06,500\nSecond line.\n", "text")
write("subs.vtt", "WEBVTT\n\n00:00:01.000 --> 00:00:03.000\nHello from Tenzy.\n\n00:00:04.000 --> 00:00:06.500\nSecond line.\n", "text")
write("walk.gpx", '<?xml version="1.0"?><gpx version="1.1" creator="tenzy" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>Morning walk</name><trkseg>'
      '<trkpt lat="41.70" lon="-88.20"><time>2026-12-26T08:00:00Z</time></trkpt><trkpt lat="41.71" lon="-88.21"><time>2026-12-26T08:10:00Z</time></trkpt>'
      '</trkseg></trk><wpt lat="41.705" lon="-88.205"><name>Coffee</name></wpt></gpx>', "text")
write("places.kml", '<?xml version="1.0"?><kml xmlns="http://www.opengis.net/kml/2.2"><Document><Placemark><name>Park</name>'
      '<Point><coordinates>-88.20,41.70,0</coordinates></Point></Placemark><Placemark><name>Library</name><Point><coordinates>-88.21,41.71,0</coordinates></Point></Placemark></Document></kml>', "text")
write("contacts.vcf", "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Ana Sample\r\nTEL;TYPE=CELL:+1 555 0100\r\nEMAIL:ana@example.com\r\nEND:VCARD\r\n"
      "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Ben Sample\r\nTEL:+1 555 0101\r\nEND:VCARD\r\n", "text", note="two people")
write("meetings.ics", "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Tenzy//Sample//EN\r\nBEGIN:VEVENT\r\nUID:1@tenzy\r\nDTSTART:20261228T150000Z\r\nDTEND:20261228T160000Z\r\n"
      "SUMMARY:Team sync\r\nLOCATION:Room 2\r\nEND:VEVENT\r\nBEGIN:VEVENT\r\nUID:2@tenzy\r\nDTSTART;VALUE=DATE:20261231\r\nSUMMARY:New Year's Eve\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n", "text", note="two events")
write("note.eml", "From: Ana Sample <ana@example.com>\r\nTo: you@example.com\r\nSubject: =?UTF-8?B?SGVsbG8gZnJvbSBUZW56eQ==?=\r\nDate: Sat, 26 Dec 2026 10:00:00 +0000\r\n"
      "MIME-Version: 1.0\r\nContent-Type: multipart/alternative; boundary=\"b1\"\r\n\r\n--b1\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Transfer-Encoding: quoted-printable\r\n\r\n"
      "Hi,=0D=0Athis is a plain mail.\r\n--b1\r\nContent-Type: text/html; charset=utf-8\r\n\r\n<p>Hi,<br>this is a <b>plain</b> mail.</p>\r\n--b1--\r\n", "text", note="encoded subject, multipart")
db = sqlite3.connect(p("shop.sqlite"))
db.execute("create table items(name text, price real)"); db.executemany("insert into items values(?,?)", [("Pen", 1.5), ("Paper", 3.25)]); db.commit(); db.close()
add("shop.sqlite", "other")

# ---------------- fonts (built here with fontTools: a two-glyph font)
try:
    from fontTools.fontBuilder import FontBuilder
    from fontTools.pens.ttGlyphPen import TTGlyphPen
    from fontTools.pens.t2CharStringPen import T2CharStringPen

    def box(pen, cubic=False):
        pen.moveTo((100, 0)); pen.lineTo((100, 700)); pen.lineTo((500, 700)); pen.lineTo((500, 0)); pen.closePath()

    names = {"familyName": "Tenzy Sample", "styleName": "Regular"}
    glyphs = [".notdef", "A", "space"]
    cmap = {ord("A"): "A", ord(" "): "space"}
    fb = FontBuilder(1000, isTTF=True); fb.setupGlyphOrder(glyphs); fb.setupCharacterMap(cmap)
    pens = {}
    for g in glyphs:
        pen = TTGlyphPen(None)
        if g != "space": box(pen)
        pens[g] = pen.glyph()
    fb.setupGlyf(pens); fb.setupHorizontalMetrics({g: (600, 100) for g in glyphs}); fb.setupHorizontalHeader(ascent=800, descent=-200)
    fb.setupNameTable(names); fb.setupOS2(); fb.setupPost(); fb.save(p("sample.ttf")); add("sample.ttf", "other", note="TrueType")
    try:
        fb.font.flavor = "woff"; fb.save(p("sample.woff")); add("sample.woff", "other", note="web font")
    except Exception as e:
        skipped.append(f"sample.woff\t{e}")
    fo = FontBuilder(1000, isTTF=False); fo.setupGlyphOrder(glyphs); fo.setupCharacterMap(cmap)
    cs = {}
    for g in glyphs:
        pen = T2CharStringPen(600, None)
        if g != "space": box(pen)
        cs[g] = pen.getCharString()
    fo.setupCFF("TenzySample-Regular", {"FullName": "Tenzy Sample"}, cs, {}); fo.setupHorizontalMetrics({g: (600, 100) for g in glyphs})
    fo.setupHorizontalHeader(ascent=800, descent=-200); fo.setupNameTable(names); fo.setupOS2(); fo.setupPost(); fo.save(p("sample.otf")); add("sample.otf", "other", note="OpenType CFF")
except Exception as e:
    skipped.append(f"fonts\t{e}")

# ---------------- archives the corpus lacks
payload = b"Tenzy archive sample\n" * 20
write("note.txt.bz2", bz2.compress(payload), "archive", real="bz2")
write("note.txt.xz", lzma.compress(payload), "archive", real="xz")
buf = io.BytesIO()
with tarfile.open(fileobj=buf, mode="w") as t:
    ti = tarfile.TarInfo("inside/note.txt"); ti.size = len(payload); t.addfile(ti, io.BytesIO(payload))
write("bundle.tar", buf.getvalue(), "archive")
write("bundle.tgz", gzip.compress(buf.getvalue()), "archive", real="tgz")
write("bundle.tar.bz2", bz2.compress(buf.getvalue()), "archive", real="bz2")
write("bundle.tar.xz", lzma.compress(buf.getvalue()), "archive", real="xz")


def iso9660():
    """A tiny ISO 9660 disc with one file, written by hand (no tool needed)."""
    S = 2048
    data = b"Tenzy disc sample\n"

    def dirrec(lba, size, flags, ident):
        l = 33 + len(ident) + (1 - len(ident) % 2)
        return struct.pack("<BBII", l, 0, lba, 0)[:2] + struct.pack("<I", lba) + struct.pack(">I", lba) + struct.pack("<I", size) + struct.pack(">I", size) \
            + bytes(7) + bytes([flags, 0, 0]) + struct.pack("<H", 1) + struct.pack(">H", 1) + bytes([len(ident)]) + ident + (b"\x00" if len(ident) % 2 == 0 else b"")

    root = dirrec(18, S, 2, b"\x00") + dirrec(18, S, 2, b"\x01") + dirrec(19, len(data), 0, b"README.TXT;1")
    pvd = bytearray(S)
    pvd[0:6] = b"\x01CD001"; pvd[6] = 1
    pvd[40:72] = b"TENZY_SAMPLE".ljust(32)
    pvd[80:88] = struct.pack("<I", 20) + struct.pack(">I", 20)
    pvd[120:124] = struct.pack("<H", 1) + struct.pack(">H", 1)
    pvd[124:128] = struct.pack("<H", 1) + struct.pack(">H", 1)
    pvd[128:132] = struct.pack("<H", S) + struct.pack(">H", S)
    pvd[156:190] = dirrec(18, S, 2, b"\x00")
    pvd[881] = 1
    term = bytearray(S); term[0:7] = b"\xffCD001\x01"
    img = bytes(16 * S) + bytes(pvd) + bytes(term) + root.ljust(S, b"\x00") + data.ljust(S, b"\x00")
    return img


write("disc.iso", iso9660(), "archive", note="ISO 9660, one file")
# DMG: a real one needs Apple's tools; a UDIF stand-in (data + 'koly' trailer) must get a plain sentence, never raw data.
write("installer.dmg", b"\x00" * 1024 + b"koly" + b"\x00" * 508, "archive", "honest", note="macOS disk image: describe + Open with")
# RAR 4 and RAR 5 with stored (unpacked) files, written by hand from the published format notes (no RAR writer is free).
import zlib


def rar4(files):
    def blk(t, flags, body, extra=b""):
        size = 7 + len(body)
        h = struct.pack("<BHH", t, flags, size) + body
        return struct.pack("<H", zlib.crc32(h) & 0xFFFF) + h + extra
    out = b"Rar!\x1a\x07\x00" + blk(0x73, 0, struct.pack("<HI", 0, 0))
    for name, data in files:
        nb = name.encode()
        body = struct.pack("<IIBIIBBHI", len(data), len(data), 0, zlib.crc32(data), 0x5B9A0000, 20, 0x30, len(nb), 0x20) + nb
        out += blk(0x74, 0x8000, body, data)
    return out + blk(0x7B, 0x4000, b"")


def vint(n):
    o = b""
    while True:
        b = n & 0x7F; n >>= 7
        o += bytes([b | (0x80 if n else 0)])
        if not n: return o


def rar5(files):
    def hdr(body, data=b""):
        h = vint(len(body)) + body
        return struct.pack("<I", zlib.crc32(h)) + h + data
    out = b"Rar!\x1a\x07\x01\x00" + hdr(vint(1) + vint(0) + vint(0))
    for name, data in files:
        nb = name.encode()
        body = vint(2) + vint(0x0002) + vint(len(data)) + vint(0x0004) + vint(len(data)) + vint(0x20) + struct.pack("<I", zlib.crc32(data)) \
            + vint(0) + vint(0) + vint(len(nb)) + nb
        out += hdr(body, data)
    return out + hdr(vint(5) + vint(0) + vint(0))


rfiles = [("trip/note.txt", b"hello from rar\n"), ("trip/list.txt", b"pens\npaper\n")]
write("pack4.rar", rar4(rfiles), "archive", note="RAR 4, stored")
write("pack5.rar", rar5(rfiles), "archive", note="RAR 5, stored")

# ---------------- apps (described, never run)
z("app.apk", {"AndroidManifest.xml": b"\x03\x00\x08\x00" + b"\x00" * 60, "classes.dex": b"dex\n035\x00" + b"\x00" * 100}, "archive", note="describe only")
z("app.ipa", {"Payload/Sample.app/Info.plist": '<?xml version="1.0"?><plist version="1.0"><dict><key>CFBundleName</key><string>Sample</string>'
              '<key>CFBundleShortVersionString</key><string>1.0</string></dict></plist>'}, "archive", note="describe only")
write("old.ppt", b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1" + b"\x00" * 504, "office", "honest", note="PowerPoint 97 header only")



# ---------------- Outlook .msg: a compound file written here (every stream padded past 4 KB, so no mini stream is needed)
def cfb(streams):
    S, END, FREE, FATSECT = 512, 0xFFFFFFFE, 0xFFFFFFFF, 0xFFFFFFFD
    secs, fat, starts = [], [], []
    for _, data in streams:
        n = (len(data) + S - 1) // S
        starts.append(len(secs))
        for i in range(n):
            secs.append(data[i * S:(i + 1) * S].ljust(S, b"\0")); fat.append(len(secs) if i < n - 1 else END)
    def entry(name, typ, right, child, start, size):
        nb = (name + "\0").encode("utf-16-le")
        return nb.ljust(64, b"\0") + struct.pack("<HBBIII", len(nb), typ, 1, 0xFFFFFFFF, right, child) + bytes(16) + bytes(4) + bytes(16) \
            + struct.pack("<IQ", start, size)
    ents = [entry("Root Entry", 5, 0xFFFFFFFF, 1, END, 0)]
    for i, (name, data) in enumerate(streams):
        ents.append(entry(name, 2, i + 2 if i + 1 < len(streams) else 0xFFFFFFFF, 0xFFFFFFFF, starts[i], len(data)))
    dirb = b"".join(ents); dirb = dirb.ljust((len(dirb) + S - 1) // S * S, b"\0")
    dir_start = len(secs); nd = len(dirb) // S
    for i in range(nd):
        secs.append(dirb[i * S:(i + 1) * S]); fat.append(dir_start + i + 1 if i < nd - 1 else END)
    nf = 1
    while (len(fat) + nf) > nf * (S // 4): nf += 1
    fat_start = len(secs); fat += [FATSECT] * nf
    fatb = b"".join(struct.pack("<I", v) for v in fat).ljust(nf * S, b"\xff")
    secs += [fatb[i * S:(i + 1) * S] for i in range(nf)]
    difat = [fat_start + i for i in range(nf)] + [FREE] * (109 - nf)
    hdr = b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1" + bytes(16) + struct.pack("<HHHHH", 0x3E, 3, 0xFFFE, 9, 6) + bytes(6) \
        + struct.pack("<IIIIIIIII", 0, nf, dir_start, 0, 4096, END, 0, END, 0) + b"".join(struct.pack("<I", v) for v in difat)
    return hdr + b"".join(secs)


def u16(t): return t.encode("utf-16-le").ljust(4200, b"\0")
write("note.msg", cfb([("__substg1.0_0037001F", u16("Lunch on Friday")), ("__substg1.0_0C1A001F", u16("Ana Sample")),
                       ("__substg1.0_0E04001F", u16("Ben Sample")), ("__substg1.0_1000001F", u16("Hi Ben,\r\nLunch on Friday at noon?\r\nAna")),
                       ("__properties_version1.0", bytes(4200))]), "text", note="Outlook message")

# ---------------- iWork with real IWA text (Snappy literal + protobuf), so the body reader has words to find
def iwa_of(text):
    w = text.encode()
    inner = b"\x1a" + vint(len(w)) + w
    msg = b"\x0a" + vint(len(inner)) + inner
    lit = vint(len(msg)) + (bytes([(len(msg) - 1) << 2]) if len(msg) <= 60 else bytes([61 << 2]) + struct.pack("<H", len(msg) - 1)) + msg
    return b"\x00" + struct.pack("<I", len(lit))[:3] + lit


for kind, words in [("pages", "A Pages letter with real words in it."), ("numbers", "Groceries budget for the week"), ("key", "Keynote title slide words")]:
    z(f"real.{kind}", {"Index/Document.iwa": iwa_of(words), "Metadata/Properties.plist": "<plist/>"}, "office", note="iWork with IWA text")

with open(p("manifest.tsv"), "a", encoding="utf-8") as m:
    for r in rows:
        m.write("\t".join(r) + "\n")
with open(p("skipped-formats.txt"), "w", encoding="utf-8") as s:
    s.write("\n".join(skipped) + ("\n" if skipped else ""))
print(f"{len(rows)} format samples, {len(skipped)} skipped")
