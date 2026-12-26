"""Makes the odd files of the type test: wrong endings, no ending, locked, cut off, empty, a zip inside, moving pictures, old videos.
Each line of files.json: the file, the real type, and its state. Everything in them is invented."""
import io, json, os, subprocess, sys, zipfile, gzip, sqlite3, random
from PIL import Image, ImageDraw
import docx, openpyxl, pptx, pillow_heif
pillow_heif.register_heif_opener()
O = sys.argv[1]; FX = sys.argv[2]; os.makedirs(O, exist_ok=True); L = []
def put(name, data, type, state='fine', apart=False):
    if isinstance(data, str): data = data.encode()
    open(f'{O}/{name}', 'wb').write(data); L.append(dict(file=name, type=type, state=state, apart=apart))
def fx(n): return open(f'{FX}/{n}', 'rb').read()
def ff(ext, *a):
    p = f'/tmp/u/ff.{ext}'; subprocess.run(['ffmpeg', '-v', 'error', '-y', *a, p], check=True); return open(p, 'rb').read()
def pic(fmt, **k):
    im = Image.new('RGB', (640, 480), (90, 140, 200)); d = ImageDraw.Draw(im); d.ellipse([200, 120, 440, 360], fill=(240, 200, 60)); b = io.BytesIO(); im.save(b, fmt, **k); return b.getvalue()
def pdf(lines):
    from fpdf import FPDF
    p = FPDF(); p.add_page(); p.set_font('Helvetica', size=14)
    for l in lines: p.cell(0, 9, l, new_x='LMARGIN', new_y='NEXT')
    return bytes(p.output())
def office(kind):
    b = io.BytesIO()
    if kind == 'docx': d = docx.Document(); d.add_heading('Garden plan'); d.add_paragraph('Plant the beans in April.'); d.save(b)
    if kind == 'xlsx': w = openpyxl.Workbook(); w.active.append(['Item', 'Cost']); w.active.append(['Rope', 12]); w.save(b)
    if kind == 'pptx': p = pptx.Presentation(); s = p.slides.add_slide(p.slide_layouts[0]); s.shapes.title.text = 'Spring fair'; p.save(b)
    return b.getvalue()
def z(items):
    b = io.BytesIO()
    with zipfile.ZipFile(b, 'w', zipfile.ZIP_DEFLATED) as f:
        for n, d in items: f.writestr(n, d)
    return b.getvalue()
jpg, png, webp = pic('JPEG'), pic('PNG'), pic('WEBP'); heic = pic('HEIF'); P = pdf(['Notes from the walk', 'We saw two herons by the river.'])
frames = [Image.new('RGB', (200, 200), (i * 40, 90, 200 - i * 30)) for i in range(5)]; g = io.BytesIO(); frames[0].save(g, 'GIF', save_all=True, append_images=frames[1:], duration=120, loop=0)
v = ['-f', 'lavfi', '-i', 'testsrc=size=320x240:rate=15:duration=2']; s = ['-f', 'lavfi', '-i', 'sine=frequency=440:duration=2']
mp4 = ff('mp4', *v, *s, '-c:v', 'libx264', '-pix_fmt', 'yuv420p', '-c:a', 'aac', '-shortest'); mp3 = ff('mp3', *s); m4a = ff('m4a', *s, '-c:a', 'aac'); wav = ff('wav', *s)
open('/tmp/u/p.pdf', 'wb').write(P); subprocess.run(['qpdf', '--encrypt', 'open', 'own', '256', '--', '/tmp/u/p.pdf', '/tmp/u/pl.pdf'], check=True); locked = open('/tmp/u/pl.pdf', 'rb').read()
# plain, right endings
put('holiday.jpg', jpg, 'photo'); put('shot.png', png, 'photo'); put('beach.heic', heic, 'photo'); put('sticker.webp', webp, 'photo', apart=True); put('party.gif', g.getvalue(), 'gif'); put('scan.tiff', pic('TIFF'), 'photo', apart=True); put('old.bmp', pic('BMP'), 'photo')
put('walk.pdf', P, 'pdf'); put('plan.docx', office('docx'), 'word'); put('costs.xlsx', office('xlsx'), 'sheet'); put('fair.pptx', office('pptx'), 'slides'); put('clip.mp4', mp4, 'video'); put('song.mp3', mp3, 'audio'); put('memo.m4a', m4a, 'audio'); put('tone.wav', wav, 'audio', apart=True)
put('things.zip', z([('a.txt', 'hello'), ('b.jpg', jpg)]), 'zip'); put('data.csv', 'Item,Qty\nRope,3\nTape,5\n', 'sheet'); put('note.txt', 'Buy stamps on the way home.', 'text'); put('anna.vcf', 'BEGIN:VCARD\nVERSION:3.0\nFN:Anna Sample\nTEL:5550100\nEND:VCARD\n', 'contact'); put('fair.ics', fx('event.ics'), 'event')
put('page.html', '<html><head><title>x</title></head><body><h1>Opening hours</h1><p>Nine to five.</p></body></html>', 'web'); put('conf.json', '{"name":"garden","size":3}', 'text', apart=True); put('table.tsv', 'Name\tAge\nA\t3\nB\t4\n', 'sheet', apart=True)
put('letter.rtf', r'{\rtf1\ansi Dear neighbour,\par The gate is fixed.\par}', 'word'); put('site.webloc', '<?xml version="1.0"?><plist version="1.0"><dict><key>URL</key><string>https://example.org/a</string></dict></plist>', 'link')
# wrong or missing endings
put('photo-really-png.jpg', png, 'photo'); put('photo-really-webp.jpg', webp, 'photo'); put('photo-really-heic.jpg', heic, 'photo', apart=True); put('IMG_0042', jpg, 'photo'); put('scan-of-paper.jpg', P, 'pdf'); put('document', P, 'pdf'); put('invoice.txt', P, 'pdf', apart=True)
put('picture.pdf', jpg, 'photo'); put('report.zip', office('docx'), 'word'); put('report.doc', office('docx'), 'word', apart=True); put('sheet.xls', office('xlsx'), 'sheet'); put('talk', office('pptx'), 'slides', apart=True); put('archive.pdf', z([('a.txt', 'hi')]), 'zip'); put('backup.dat', z([('a.txt', 'hi'), ('c/d.txt', 'x')]), 'zip', apart=True)
put('movie.jpg', mp4, 'video'); put('movie.bin', mp4, 'video'); put('voice.mp4', m4a, 'audio'); put('ringtone', mp3, 'audio'); put('voice.txt', wav, 'audio', apart=True); put('clip.mov', mp4, 'video', apart=True); put('table.txt', 'Date,Shop,Cost\n2026-12-01,Bakery,4.50\n2026-12-02,Post,8.00\n2026-12-03,Market,21.10\n', 'sheet', apart=True)
put('moving.jpg', g.getvalue(), 'gif', apart=True); put('words.pdf', 'Just some words someone renamed.\n', 'text'); put('note.jpg', 'Not a picture at all, only words.\n', 'text', apart=True); put('README', 'Turn the pump on first.\nThen open the valve.\n', 'text'); put('utf16.txt', 'Milch und Brot kaufen'.encode('utf-16'), 'text', apart=True)
# old and unusual
put('camcorder.vob', fx('dvd-sample.vob'), 'video'); put('old.wmv', fx('clip.wmv'), 'video'); put('old.avi', fx('clip.avi'), 'video', apart=True); put('film.mkv', ff('mkv', *v, '-c:v', 'libx264', '-pix_fmt', 'yuv420p'), 'video'); put('web.webm', ff('webm', *v, '-c:v', 'libvpx'), 'video', apart=True); put('tv.ts', ff('ts', *v, '-c:v', 'mpeg2video'), 'video'); put('flash.flv', ff('flv', *v, '-c:v', 'flv1'), 'video', apart=True); put('nokia.3gp', ff('3gp', *v, '-c:v', 'libx264', '-pix_fmt', 'yuv420p'), 'video', apart=True)
put('track.flac', ff('flac', *s), 'audio'); put('track.ogg', ff('ogg', *s), 'audio', apart=True); put('track.opus', ff('opus', *s), 'audio'); put('phone.amr', b'#!AMR\n' + b'\x3c' + bytes(31) * 20, 'audio', apart=True); put('sound.mp4', ff('mp4', *s, '-c:a', 'aac'), 'audio')
subprocess.run(['soffice', '--headless', '--convert-to', 'odt', '--outdir', '/tmp/u', f'{O}/plan.docx'], capture_output=True); put('plan.odt', open('/tmp/u/plan.odt', 'rb').read(), 'word')
subprocess.run(['soffice', '--headless', '--convert-to', 'doc', '--outdir', '/tmp/u', f'{O}/plan.docx'], capture_output=True); put('oldplan.doc', open('/tmp/u/plan.doc', 'rb').read(), 'word'); put('oldplan-noend', open('/tmp/u/plan.doc', 'rb').read(), 'word', apart=True)
put('book.epub', z([('mimetype', 'application/epub+zip'), ('META-INF/container.xml', '<container/>'), ('c1.xhtml', '<p>One</p>')]), 'book'); put('book.bin', z([('mimetype', 'application/epub+zip'), ('META-INF/container.xml', '<container/>')]), 'book', apart=True)
put('draw.svg', '<svg xmlns="http://www.w3.org/2000/svg" width="20" height="20"><circle cx="9" cy="9" r="8"/></svg>', 'photo'); put('logs.gz', gzip.compress(b'line one\n' * 30), 'zip', apart=True); put('mail.eml', 'From: a@example.org\nTo: b@example.org\nSubject: Gate\nMIME-Version: 1.0\nContent-Type: text/plain\n\nThe gate is fixed.\n', 'email')
put('odd.xyz', bytes(random.Random(5).randrange(256) for _ in range(900)), 'other')
# locked, cut off, empty
put('locked.pdf', locked, 'pdf', 'locked'); put('secret', locked, 'pdf', 'locked', True)
zl = bytearray(z([('a.txt', 'hello')])); i = zl.find(b'PK\x03\x04'); zl[i + 6] |= 1; j = zl.find(b'PK\x01\x02'); zl[j + 8] |= 1; put('locked.zip', bytes(zl), 'zip', 'locked')
put('half.jpg', jpg[:60], 'photo', 'damaged'); put('half.pdf', P[:len(P) // 3], 'pdf', 'damaged'); put('half.zip', z([('a.jpg', jpg), ('b.jpg', png)])[:400], 'zip', 'damaged'); put('half.mp4', mp4[:3000], 'video', 'damaged', True); put('half.docx', office('docx')[:5000], 'word', 'damaged', True)
put('nothing.pdf', b'', 'pdf', 'empty'); put('nothing.jpg', b'', 'photo', 'empty', True); put('nothing', b'', 'other', 'empty')
json.dump(L, open(O + '/files.json', 'w'), indent=0); print(len(L), sum(x['apart'] for x in L))
