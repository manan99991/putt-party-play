"""Made-up receipts, papers, PDFs and clips for the audit runs (public-domain sample photos from scikit-image)."""
import os, sys, random, subprocess, textwrap
import numpy as np, cv2
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import skimage
random.seed(7); np.random.seed(7)
O = sys.argv[1]; os.makedirs(O, exist_ok=True)
SK = os.path.join(os.path.dirname(skimage.__file__), 'data')
def font(name, size):
    p = subprocess.run(['fc-match', '-f', '%{file}', name], capture_output=True, text=True).stdout
    return ImageFont.truetype(p, size)
MONO, SANS, BOLD, HAND = 'Liberation Mono', 'Liberation Sans', 'Liberation Sans:bold', 'Comic Relief'
def save(im, n, q=88): im.convert('RGB').save(f'{O}/{n}', quality=q)

def desk(w, h):
    base = np.full((h, w, 3), (96, 70, 48), np.float32)
    grain = cv2.resize(np.random.randn(h // 6, 12).astype(np.float32), (w, h), interpolation=cv2.INTER_CUBIC)
    base += grain[..., None] * 9 + np.random.randn(h, w, 1) * 4
    return np.clip(base, 0, 255).astype(np.uint8)
def shoot(paper, W=1500, H=2000, tilt=2.0, dark=0.88):
    """The paper photographed on a desk: a little turned, lit from one side, with grain."""
    p = np.array(paper.convert('RGB')); s = min(W * .82 / p.shape[1], H * .9 / p.shape[0]); p = cv2.resize(p, None, fx=s, fy=s, interpolation=cv2.INTER_AREA)
    h, w = p.shape[:2]; x, y = (W - w) / 2, (H - h) / 2; k = w * .02
    dst = np.float32([[x + k, y], [x + w - k, y + k], [x + w, y + h], [x, y + h - k]])
    c = cv2.getRotationMatrix2D((W / 2, H / 2), tilt, 1); dst = cv2.transform(dst[None], c)[0].astype(np.float32)
    M = cv2.getPerspectiveTransform(np.float32([[0, 0], [w, 0], [w, h], [0, h]]), dst)
    bg = desk(W, H); mask = cv2.warpPerspective(np.full((h, w), 255, np.uint8), M, (W, H)); pp = cv2.warpPerspective(p, M, (W, H))
    m = (mask / 255.)[..., None]; out = bg * (1 - m) + pp * m
    light = np.linspace(1.05, dark, W)[None, :, None]; out = out * light + np.random.randn(H, W, 1) * 3
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8))

def receipt(shop, addr, when, items, tax, pay='VISA **** 4417', extra=()):
    f, b = font(MONO, 34), font(MONO + ':bold', 44); W = 820; rows = []
    sub = round(sum(p for _, p in items), 2); total = round(sub + tax, 2)
    lines = [(shop, None, b)] + [(a, None, f) for a in addr] + [('', None, f), (when, None, f), ('-' * 36, None, f)]
    lines += [(n, f'{p:.2f}', f) for n, p in items] + [('-' * 36, None, f), ('SUBTOTAL', f'{sub:.2f}', f), ('TAX', f'{tax:.2f}', f), ('TOTAL', f'${total:.2f}', b), ('', None, f), (pay, f'{total:.2f}', f)]
    lines += [(e, None, f) for e in extra] + [('THANK YOU!', None, f)]
    im = Image.new('RGB', (W, 80 + 52 * len(lines)), (250, 249, 245)); d = ImageDraw.Draw(im); y = 36
    for i, (l, r, ft) in enumerate(lines):
        if r is None: d.text(((W - d.textlength(l, ft)) / 2, y), l, (30, 30, 32), ft)
        else: d.text((40, y), l, (30, 30, 32), ft); d.text((W - 40 - d.textlength(r, ft), y), r, (30, 30, 32), ft)
        y += 52
    return im
R = [receipt('GREEN LEAF MARKET', ['482 Oak Street', 'Naperville, IL'], '12/14/2026  5:42 PM', [('ORG BANANAS', 2.49), ('WHOLE MILK 1G', 4.19), ('SOURDOUGH', 5.99), ('EGGS LARGE 12', 3.89), ('CHICKEN THIGH', 11.24)], .56),
     receipt('BLUE DOOR CAFE', ['19 Main Street'], 'Dec 16, 2026 08:15', [('Latte Large', 5.25), ('Almond Croissant', 4.50), ('Avocado Toast', 11.00)], 1.71, 'MASTERCARD 8821'),
     receipt('HARBOR HARDWARE', ['2200 Dock Road', 'Aurora, IL'], '2026-12-18 14:03', [('CORDLESS DRILL', 89.99), ('DRILL BIT SET', 24.50), ('WOOD SCREWS 100', 8.75)], 10.17, extra=['RETURNS WITHIN 30 DAYS']),
     receipt('SPEEDY FUEL #114', ['Hwy 59 & 95th St'], '12/20/2026 07:22 AM', [('UNLEADED 11.204G', 38.76)], 0.0)]
for i, r in enumerate(R): save(shoot(r, tilt=[2, -3, 1.2, 4][i]), f'receipt{i+1}.jpg')
save(shoot(receipt('BRIGHT ELECTRONICS', ['88 Mall Avenue', 'Chicago, IL'], '11/28/2026 13:20', [('SAMSUNG 55" QLED TV', 699.99), ('HDMI CABLE 2M', 12.99)], 71.30, extra=['S/N QN55Q60D-88213', '2 YEAR MANUFACTURER WARRANTY', 'RETURN WITHIN 30 DAYS'])), 'warranty.jpg')
# On a two-receipts-in-one photo
two = desk(2000, 1700); a, b = [np.array(r.resize((int(r.width * .95), int(r.height * .95)))) for r in R[:2]]
two[100:100 + a.shape[0], 120:120 + a.shape[1]] = a; two[160:160 + b.shape[0], 1080:1080 + b.shape[1]] = b; save(Image.fromarray(two), 'two-receipts.jpg')

def page(lines, w=1240, h=1754, face=SANS, size=34, gap=1.45, bg='white', ink=(25, 25, 28)):
    im = Image.new('RGB', (w, h), bg); d = ImageDraw.Draw(im); y = 90
    for l in lines:
        if isinstance(l, tuple): t, s, fc = l
        else: t, s, fc = l, size, face
        ft = font(fc, s)
        for part in (textwrap.wrap(t, int((w - 180) / (s * .5))) or ['']):
            d.text((90, y), part, ink, ft); y += int(s * gap)
    return im
save(shoot(page([('NORTHERN POWER & LIGHT', 52, BOLD), 'PO Box 9921, Chicago IL 60601', '', ('ELECTRICITY BILL', 44, BOLD), 'Account number: 7731-20998', 'Billing period: Nov 15 - Dec 14, 2026', '', 'Previous balance           $118.20', 'Payment received          -$118.20', 'New charges                  $142.67', '', ('AMOUNT DUE   $142.67', 48, BOLD), ('DUE DATE   January 8, 2027', 48, BOLD), '', 'Pay online at www.northernpl.example or call 1-800-555-0142.', 'A late fee of $5.00 applies after the due date.'], h=1500)), 'bill.jpg')
save(shoot(page([('Riverside Dental Clinic', 50, BOLD), '310 River Road, Suite 4   (630) 555-0188', '', 'December 10, 2026', '', 'Dear Sam Taylor,', '', 'This is a reminder of your appointment on Tuesday, January 12, 2027 at 2:30 PM with Dr. Patel. Please arrive 15 minutes early and bring your insurance card.', '', 'To reschedule call (630) 555-0188 or write to desk@riverside.example.', '', 'Kind regards,', 'Riverside Dental Clinic'], h=1400)), 'letter.jpg')
# A sheet of numbers
def table():
    im = Image.new('RGB', (1300, 900), 'white'); d = ImageDraw.Draw(im); f, b = font(SANS, 36), font(BOLD, 38)
    rows = [('Item', 'Qty', 'Price', 'Total'), ('Desk lamp', '4', '24.50', '98.00'), ('Office chair', '2', '149.00', '298.00'), ('Notebook A5', '30', '3.20', '96.00'), ('Whiteboard', '1', '85.75', '85.75'), ('Printer paper', '12', '6.40', '76.80')]
    d.text((60, 40), 'Supplies order - December', (20, 20, 20), font(BOLD, 46)); xs = [60, 620, 830, 1060, 1240]
    for i, r in enumerate(rows):
        y = 140 + i * 100
        for j, c in enumerate(r): d.text((xs[j] + 16, y + 26), c, (20, 20, 20), b if i == 0 else f)
        d.line((60, y, 1240, y), (60, 60, 60), 3)
    d.line((60, 740, 1240, 740), (60, 60, 60), 3)
    for x in xs: d.line((x, 140, x, 740), (60, 60, 60), 3)
    return im
save(shoot(table(), 2000, 1500, 1), 'table.jpg')
# People, animals, places
sk = {n: Image.open(f'{SK}/{f}').convert('RGB') for n, f in dict(person='astronaut.png', cat='chelsea.png', coffee='coffee.png', rocket='rocket.jpg', bike='motorcycle_left.png', space='hubble_deep_field.jpg').items()}
person = sk['person'].resize((1536, 1536), Image.LANCZOS); save(person, 'person.jpg', 92); save(sk['cat'].resize((1804, 1200), Image.LANCZOS), 'cat.jpg', 92); save(sk['coffee'].resize((1800, 1200), Image.LANCZOS), 'coffee.jpg', 92)
save(sk['rocket'].resize((1920, 1281), Image.LANCZOS), 'rocket.jpg', 92); save(sk['bike'].resize((2223, 1500), Image.LANCZOS), 'bike.jpg', 92)
# A big photo (12 MP) with real detail, for the shrink tools
big = np.array(sk['bike'].resize((4000, 3000), Image.LANCZOS)).astype(np.int16) + np.random.randint(-14, 14, (3000, 4000, 1)); save(Image.fromarray(np.clip(big, 0, 255).astype(np.uint8)), 'big.jpg', 95)
# Photo with private things on it
priv = person.copy(); d = ImageDraw.Draw(priv); d.rectangle((0, 1180, 1536, 1536), fill='white')
for i, t in enumerate(['Sam Taylor', 'Phone (630) 555-0188', 'sam.taylor@example.com', 'Card 4111 1111 1111 1111']): d.text((60, 1200 + i * 80), t, 'black', font(BOLD, 62))
ex = Image.Exif(); ex[0x010F] = 'TestPhone'; ex[0x0110] = 'Model X'; gps = ex.get_ifd(0x8825); gps[1] = 'N'; gps[2] = (41.0, 45.0, 3.0); gps[3] = 'W'; gps[4] = (88.0, 9.0, 1.0); priv.save(f'{O}/private.jpg', quality=92, exif=ex)
# Chat in three overlapping screenshots
f = font(SANS, 42); chat = Image.new('RGB', (1080, 4600), (18, 20, 26)); d = ImageDraw.Draw(chat); msgs = ['Hey! Are we still on for Saturday?', 'Yes, 11 am at the lake', 'Bring the blue tent?', 'I have it in the garage', 'Do we need firewood', 'Two bundles from the store', 'Kids want marshmallows', 'Already in the cart', 'What about the dog', 'He rides with us', 'Weather says sunny', 'Perfect, high of 71', 'Cooler and ice?', 'My job, got it', 'See you at 11', 'Can we stop for coffee first', 'Blue Door Cafe, 10:15', 'Deal', 'Text me when you leave', 'Will do', 'Night!', 'Good night', 'One more thing', 'Bring a flashlight', 'Packed it', 'Ok now really good night']
for i, m in enumerate(msgs):
    y = 40 + i * 172; w = d.textlength(m, f) + 70; me = i % 2; x = 1040 - w if me else 40
    d.rounded_rectangle((x, y, x + w, y + 110), 40, (48, 96, 220) if me else (58, 62, 74)); d.text((x + 35, y + 30), m, 'white', f)
def bars(im):
    d = ImageDraw.Draw(im); d.rectangle((0, 0, 1080, 90), (10, 12, 16)); d.text((40, 24), '10:42', 'white', font(SANS, 38)); d.rectangle((0, 2280, 1080, 2400), (10, 12, 16)); return im
for i, y in enumerate((0, 1300, 2410)):
    s = Image.new('RGB', (1080, 2400), (10, 12, 16)); s.paste(chat.crop((0, y, 1080, y + 2190)), (0, 90)); bars(s).save(f'{O}/chat{i+1}.png')
# QR for a Wi-Fi network and one for a link
for n, t in (('wifi-qr.png', 'WIFI:T:WPA;S:Lake House;P:sunny-days-42;;'), ('link-qr.png', 'https://example.com/menu')):
    q = cv2.QRCodeEncoder.create().encode(t); q = cv2.resize(q, None, fx=20, fy=20, interpolation=cv2.INTER_NEAREST); cv2.imwrite(f'{O}/{n}', cv2.copyMakeBorder(q, 80, 80, 80, 80, cv2.BORDER_CONSTANT, value=(255, 255, 255)))
# Menu
save(shoot(page([('Chez Colette', 64, 'Liberation Serif:bold'), ('Entrées', 46, 'Liberation Serif:bold'), 'Soupe à l’oignon gratinée            9,50 €', 'Salade de chèvre chaud, noix        11,00 €', 'Escargots de Bourgogne               13,50 €', '', ('Plats', 46, 'Liberation Serif:bold'), 'Boeuf bourguignon                       21,00 €', 'Moules marinières, frites              18,50 €', 'Ratatouille provençale                  16,00 €', 'Magret de canard au miel              24,00 €', '', ('Desserts', 46, 'Liberation Serif:bold'), 'Crème brûlée                                  8,00 €', 'Tarte Tatin                                      9,00 €', 'Mousse au chocolat                       7,50 €'], w=1200, h=1500, face='Liberation Serif', size=40, bg=(252, 247, 236))), 'menu.jpg')
# Business cards
def card(name, title, co, ph, em, web, col):
    im = Image.new('RGB', (1050, 600), 'white'); d = ImageDraw.Draw(im); d.rectangle((0, 0, 40, 600), fill=col); d.text((90, 60), co, col, font(BOLD, 46)); d.text((90, 210), name, (20, 20, 20), font(BOLD, 60)); d.text((90, 290), title, (90, 90, 90), font(SANS, 36))
    for i, t in enumerate((ph, em, web)): d.text((90, 390 + i * 56), t, (40, 40, 40), font(SANS, 36))
    return im
C = [card('Maria Lopez', 'Head of Sales', 'Brightwave Solar', '+1 (312) 555-0147', 'maria.lopez@brightwave.example', 'www.brightwave.example', (232, 119, 34)), card('James Okafor', 'Architect', 'Okafor & Lind', '+1 (773) 555-0110', 'james@okaforlind.example', 'okaforlind.example', (20, 90, 140)), card('Priya Nair', 'Photographer', 'Studio Nair', '(630) 555-0172', 'hello@studionair.example', '@studionair', (150, 40, 90))]
for i, c in enumerate(C): save(shoot(c, 1600, 1200, [1, -2, 2][i]), f'card{i+1}.jpg')
sheet = desk(1500, 2000)
for i, c in enumerate(C): cc = np.array(c); sheet[60 + i * 640:660 + i * 640, 220:1270] = cc
save(Image.fromarray(sheet), 'cards-together.jpg')
save(shoot(page([('Saturday', 70, HAND), '[ ] Buy paint - 2 cans', '[ ] Call the plumber', '[x] Book dentist', '[ ] Pick up Leo at 4pm', '[ ] Groceries: milk, eggs, rice', '[ ] Return library books by Dec 30'], w=1300, h=950, face=HAND, size=56, ink=(20, 40, 120)), 1800, 1400, -1), 'board.jpg')
save(shoot(page([('Week plan', 60, BOLD), 'Mon Dec 28   Dentist 9:30', 'Tue Dec 29   Team lunch 12:00', 'Wed Dec 30   Library books due', 'Thu Dec 31   Party at Ann’s 8 pm', 'Fri Jan 1   Family brunch 11:00'], w=1300, h=800, size=52), 1800, 1300, 1), 'week.jpg')
Image.open(f'{O}/receipt1.jpg').resize((90, 120)).filter(ImageFilter.GaussianBlur(3)).resize((1500, 2000)).save(f'{O}/blurry.jpg', quality=80)
open(f'{O}/broken.jpg', 'wb').write(open(f'{O}/cat.jpg', 'rb').read()[:900])

# PDFs
from reportlab.pdfgen import canvas
from reportlab.lib.pagesizes import letter
def contract(path, n=3):
    c = canvas.Canvas(path, pagesize=letter)
    for p in range(1, n + 1):
        c.setFont('Helvetica-Bold', 18); c.drawString(72, 720, f'Rental Agreement - page {p} of {n}'); c.setFont('Helvetica', 12); y = 690
        body = [f'This agreement is made on December {p}, 2026 between Sam Taylor (tenant) and Lakeview Homes LLC (landlord).', f'Clause {p}. The monthly rent is ${1200 + p}.00, payable on the first day of each month. Tenant phone: (630) 555-0188.', 'Contact: sam.taylor@example.com. Social security number 123-45-6789 is held on file.', 'The deposit of $1,500.00 is returned within 30 days of moving out, less any damage.'] * 3
        for b in body:
            for l in textwrap.wrap(b, 84): c.drawString(72, y, l); y -= 17
            y -= 8
        c.drawString(72, 110, 'Signature: ______________________      Date: ______________'); c.showPage()
    c.save()
contract(f'{O}/contract.pdf'); contract(f'{O}/long.pdf', 60)
def tablepdf():
    from reportlab.platypus import SimpleDocTemplate, Table, TableStyle, Paragraph
    from reportlab.lib.styles import getSampleStyleSheet
    t = Table([['Date', 'Client', 'Hours', 'Amount'], ['2026-12-01', 'Acme Co', '4.5', '450.00'], ['2026-12-03', 'Birch Ltd', '2.0', '200.00'], ['2026-12-09', 'Cedar Inc', '7.25', '725.00']], colWidths=[100, 160, 80, 90]); t.setStyle(TableStyle([('GRID', (0, 0), (-1, -1), 1, (0, 0, 0))]))
    SimpleDocTemplate(f'{O}/hours.pdf', pagesize=letter).build([Paragraph('Hours - December', getSampleStyleSheet()['Title']), t])
tablepdf()
import pikepdf
pg = [page([(f'Lease scan {i}', 50, BOLD), f'Page {i}. The tenant shall keep the garden tidy and pay water charges of ${40 + i}.', 'Signed copy held by the office. Reference LH-2026-' + str(100 + i)], h=1754) for i in (1, 2, 3)]
sc = [shoot(p, 1240, 1754, .6, .95) for p in pg]; sc[0].save(f'{O}/scan.pdf', save_all=True, append_images=sc[1:], resolution=150)
# The same scan the way many scanners store it: pictures on their side with a turn mark on the page
side = [s.rotate(90, expand=True) for s in sc]; side[0].save(f'{O}/_side.pdf', save_all=True, append_images=side[1:], resolution=150)
with pikepdf.open(f'{O}/_side.pdf') as p:
    for q in p.pages: q.Rotate = 90
    p.save(f'{O}/turned.pdf')
os.remove(f'{O}/_side.pdf')
with pikepdf.open(f'{O}/contract.pdf') as p: p.save(f'{O}/locked.pdf', encryption=pikepdf.Encryption(owner='owner', user='1234', R=6))
c = canvas.Canvas(f'{O}/form.pdf', pagesize=letter); c.setFont('Helvetica-Bold', 18); c.drawString(72, 720, 'Club membership form'); c.setFont('Helvetica', 12); fm = c.acroForm
for i, n in enumerate(('Full name', 'Email', 'City')): c.drawString(72, 670 - i * 50, n); fm.textfield(name=n.replace(' ', ''), tooltip=n, x=180, y=658 - i * 50, width=280, height=26, borderStyle='inset', forceBorder=True)
c.drawString(72, 520, 'I agree to the rules'); fm.checkbox(name='Agree', tooltip='I agree to the rules', x=230, y=514, size=20); c.drawString(72, 470, 'Plan'); fm.choice(name='Plan', tooltip='Plan', value='Monthly', options=['Monthly', 'Yearly', 'Student'], x=180, y=460, width=160, height=24, forceBorder=True); c.showPage(); c.save()
open(f'{O}/damaged.pdf', 'wb').write(open(f'{O}/contract.pdf', 'rb').read()[:700])
open(f'{O}/notes.txt', 'w').write('Trip notes\nMeet at the lake at 11 on Saturday. Call Ann on (630) 555-0188 if you are late.\nBring: tent, cooler, 2 bundles of firewood.\n')

# Clips
def clip(out, src, secs, size='1920x1080', br='6M', tone=330, move='x'):
    w, h = map(int, size.split('x')); z = f"zoompan=z='1.05+0.25*abs(sin(on/40))':x='iw/2-(iw/zoom/2)+40*sin(on/25)':y='ih/2-(ih/zoom/2)':d={int(secs*30)}:s={size}:fps=30"
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-loop', '1', '-i', f'{O}/{src}', '-f', 'lavfi', '-i', f'sine=frequency={tone}:duration={secs}', '-f', 'lavfi', '-i', f'anoisesrc=d={secs}:a=0.03', '-filter_complex', f"[0:v]scale={w*2}:{h*2}:force_original_aspect_ratio=increase,crop={w*2}:{h*2},{z},format=yuv420p[v];[1:a]volume='if(lt(mod(t,2),0.5),1,0.1)':eval=frame[t];[t][2:a]amix=2[a]", '-map', '[v]', '-map', '[a]', '-t', str(secs), '-c:v', 'libx264', '-preset', 'fast', '-b:v', br, '-c:a', 'aac', '-ar', '44100', f'{O}/{out}'], check=True)
clip('party.mp4', 'person.jpg', 10); clip('cat.mp4', 'cat.jpg', 5, '1080x1920', '4M', 440); clip('coffee.mp4', 'coffee.jpg', 5, '1280x720', '2M', 550); clip('launch.mp4', 'rocket.jpg', 6, '1280x720', '2M', 220)
subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', f'{O}/cat.mp4', '-an', '-c', 'copy', f'{O}/silent.mp4'], check=True)
open(f'{O}/broken.mp4', 'wb').write(open(f'{O}/cat.mp4', 'rb').read()[:60000])
