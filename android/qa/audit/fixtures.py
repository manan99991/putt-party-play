"""Made-up files for the audit, drawn to look like what people really bring: photographed receipts, a parking sign, a menu,
a bank statement, PDFs, spoken recordings, clips. No private photos: the person is NASA's public-domain portrait in scikit-image."""
import sys, os, random, subprocess, math
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import numpy as np
out = sys.argv[1]; os.makedirs(out, exist_ok=True)
F = "/usr/share/fonts/truetype/dejavu/"
def font(n, s): return ImageFont.truetype(F + n + ".ttf", s)
random.seed(7); np.random.seed(7)

def photograph(paper, name, size=(3000, 4000), tilt=4, desk=(96, 70, 52)):
    """The paper on a desk, a little turned, uneven light, a touch of noise: a phone photo, not a scan."""
    W, H = size; bg = np.full((H, W, 3), desk, np.float32) + np.random.normal(0, 5, (H, W, 1)) + 10 * np.sin(np.arange(H)[:, None, None] / 37.0)
    im = Image.fromarray(np.clip(bg, 0, 255).astype("uint8"))
    s = min(W * .82 / paper.width, H * .86 / paper.height); p = paper.resize((int(paper.width * s), int(paper.height * s)), Image.LANCZOS).convert("RGBA").rotate(tilt, expand=True, resample=Image.BICUBIC)
    im.paste(p, ((W - p.width) // 2, (H - p.height) // 2), p)
    a = np.asarray(im).astype(np.float32); g = np.linspace(1.04, .82, W)[None, :, None] * np.linspace(1.02, .9, H)[:, None, None]
    a = np.clip(a * g + np.random.normal(0, 3, a.shape), 0, 255).astype("uint8")
    Image.fromarray(a).filter(ImageFilter.GaussianBlur(.8)).save(f"{out}/{name}", quality=90)

def receipt(name, shop, addr, date, items, tax, tilt, extra=()):
    f = font("DejaVuSansMono", 30); b = font("DejaVuSansMono-Bold", 40); sub = sum(p for _, p in items); tot = sub + tax
    rows = [(shop, None, b), (addr, None, f), ("", None, f), (date, None, f), ("-" * 34, None, f)] + [(n, f"{p:.2f}", f) for n, p in items] + \
        [("-" * 34, None, f), ("SUBTOTAL", f"{sub:.2f}", f), ("TAX", f"{tax:.2f}", f), ("TOTAL", f"${tot:.2f}", b), ("VISA **** 4821", f"{tot:.2f}", f), ("", None, f)] + [(e, None, f) for e in extra] + [("THANK YOU", None, f)]
    im = Image.new("RGB", (720, 60 + 52 * len(rows)), (250, 249, 244)); d = ImageDraw.Draw(im); y = 30
    for l, r, ff in rows:
        if r is None: d.text((40 if l.startswith("-") else (720 - d.textlength(l, ff)) / 2, y), l, fill=(30, 30, 34), font=ff)
        else: d.text((40, y), l, fill=(30, 30, 34), font=ff); d.text((680 - d.textlength(r, ff), y), r, fill=(30, 30, 34), font=ff)
        y += 52
    photograph(im, name, tilt=tilt)
receipt("receipt1.jpg", "JEWEL-OSCO", "2855 W 95th St Naperville IL", "12/18/2026  5:42 PM", [("MILK 2% GAL", 3.99), ("BANANAS", 1.47), ("CHKN BREAST", 11.26), ("SOURDOUGH", 4.49)], 0.48, 3)
receipt("receipt2.jpg", "HOME DEPOT", "Store 1905 Plainfield IL", "12/19/2026  10:08 AM", [("LED BULB 4PK", 12.97), ("PAINT ROLLER", 8.48), ("WOOD SCREWS", 6.25)], 2.08, -2, ("RETURN BY 03/19/2027",))
receipt("receipt3.jpg", "PORTILLO'S", "1992 W Jefferson Naperville", "12/20/2026  1:15 PM", [("ITALIAN BEEF", 8.59), ("HOT DOG", 4.19), ("LG FRIES", 3.89), ("CHOC SHAKE", 5.29)], 1.81, 1)
receipt("receipt4.jpg", "BEST BUY", "Store 303 Aurora IL", "12/21/2026  4:30 PM", [("USB-C CABLE", 19.99), ("HEADPHONES", 149.99)], 13.60, -4, ("1 YEAR WARRANTY",))

def page(lines, w=1240, h=1754, x=90, y=100, gap=1.45):
    im = Image.new("RGB", (w, h), "white"); d = ImageDraw.Draw(im)
    for t, s, b in lines:
        d.text((x, y), t, fill=(20, 20, 20), font=font("DejaVuSans-Bold" if b else "DejaVuSans", s)); y += int(s * gap)
    return im
# parking sign
im = Image.new("RGB", (600, 900), "white"); d = ImageDraw.Draw(im); d.rectangle((14, 14, 586, 886), outline=(200, 20, 30), width=10)
for i, (t, s) in enumerate([("NO", 110), ("PARKING", 100), ("8AM - 6PM", 84), ("MON THRU FRI", 66), ("STREET CLEANING", 54), ("TOW-AWAY ZONE", 58)]):
    ff = font("DejaVuSans-Bold", s); d.text(((600 - d.textlength(t, ff)) / 2, 60 + i * 135), t, fill=(200, 20, 30), font=ff)
photograph(im, "parkingsign.jpg", tilt=1, desk=(150, 175, 200))
photograph(page([("Trattoria Da Marco", 60, 1), ("", 30, 0), ("ANTIPASTI", 40, 1), ("Bruschetta al pomodoro   € 7,50", 34, 0), ("Prosciutto e melone   € 11,00", 34, 0), ("PRIMI", 40, 1), ("Spaghetti alle vongole   € 15,50", 34, 0), ("Lasagne alla bolognese   € 13,00", 34, 0), ("Risotto ai funghi   € 14,00", 34, 0), ("SECONDI", 40, 1), ("Bistecca alla griglia   € 24,00", 34, 0), ("Melanzane alla parmigiana   € 12,50", 34, 0), ("DOLCI", 40, 1), ("Tiramisù   € 6,50", 34, 0)], h=1400), "menu.jpg", tilt=-1)
page([("Statement  Nov 21 - Dec 20 2026", 40, 1), ("", 20, 0)] + [(t, 30, 0) for t in ["11/22  NETFLIX.COM            $15.49", "11/25  SPOTIFY USA            $11.99", "11/28  SHELL OIL 5734        $42.10", "12/01  PLANET FITNESS       $24.99", "12/05  ADOBE *CREATIVE     $59.99", "12/10  TRADER JOES 712       $63.87", "12/12  HULU                      $17.99", "10/22  NETFLIX.COM            $15.49", "10/25  SPOTIFY USA            $11.99"]], w=1080, h=1400, x=50).save(f"{out}/statement.png")
page([("+1 (872) 555-0148", 34, 1), ("", 20, 0), ("USPS: Your package is on hold because of", 34, 0), ("an unpaid fee of $1.99. Pay within 12 hours", 34, 0), ("or it will be returned:", 34, 0), ("http://usps-redelivery.top/pay", 34, 0)], w=1080, h=1400, x=50, y=300).save(f"{out}/scamtext.png")
page([("Priya Raman", 64, 1), ("Senior Product Designer", 34, 0), ("Northwind Labs", 38, 1), ("", 20, 0), ("priya@northwindlabs.example", 32, 0), ("(630) 555-0173", 32, 0), ("410 Ogden Ave, Naperville IL 60540", 30, 0)], w=1050, h=600, x=70, y=60).save("/tmp/card.png"); photograph(Image.open("/tmp/card.png"), "businesscard.jpg", size=(4000, 3000), tilt=2)
photograph(page([("Dear Resident,", 34, 0), ("", 20, 0), ("Your water bill of $84.20 is due on January 12, 2027.", 34, 0), ("Pay online or by mail before the due date to avoid", 34, 0), ("a $15 late fee.", 34, 0), ("", 20, 0), ("Village of Plainfield, (815) 555-0100", 34, 0)], h=1000), "letter.jpg", tilt=2)
photograph(page([("TODO this week", 54, 1), ("[ ] call dentist Tuesday 3pm", 44, 0), ("[ ] pay water bill", 44, 0), ("[ ] soccer practice Thu 5:30", 44, 0), ("[ ] return library books", 44, 0)], h=900), "todo.jpg", tilt=-2)

# people and scenes
from skimage import data
a = Image.fromarray(data.astronaut()).resize((1536, 1536), Image.LANCZOS); a.save(f"{out}/person1.jpg", quality=92)
a.transpose(Image.FLIP_LEFT_RIGHT).crop((0, 0, 1536, 1300)).save(f"{out}/person2.jpg", quality=92)
Image.fromarray(data.chelsea()).resize((1804, 1200), Image.LANCZOS).save(f"{out}/cat.jpg", quality=92)
Image.fromarray(data.coffee()).resize((1800, 1200), Image.LANCZOS).save(f"{out}/coffee.jpg", quality=92)

# PDFs
from reportlab.pdfgen import canvas
from reportlab.lib.pagesizes import letter
c = canvas.Canvas(f"{out}/lease.pdf", pagesize=letter)
for p, body in enumerate([["RESIDENTIAL LEASE", "Landlord: Oak Street Properties LLC", "Tenant: Jordan Avery", "Rent: $1,850 per month, due on the 1st.", "Late fee: $75 after 5 days.", "This lease renews automatically for 12 months", "unless either party gives 60 days written notice.", "Any dispute goes to binding arbitration.", "Account number 4417 2210 9987 1123", "Email jordan.avery@example.com"], ["PETS AND PARKING", "One cat allowed. Deposit $300.", "One parking space, number 14."], ["SIGNATURES", "Tenant: ______________________", "Date: ______________"]]):
    c.setFont("Helvetica-Bold", 20); c.drawString(72, 720, body[0]); c.setFont("Helvetica", 13)
    for i, l in enumerate(body[1:]): c.drawString(72, 680 - i * 24, l)
    c.showPage()
c.save()
c = canvas.Canvas(f"{out}/form.pdf", pagesize=letter); c.setFont("Helvetica-Bold", 18); c.drawString(72, 720, "School Trip Form"); fm = c.acroForm; c.setFont("Helvetica", 12)
for i, l in enumerate(["Name", "Phone", "Allergies"]): c.drawString(72, 670 - i * 50, l); fm.textfield(name=l, x=160, y=660 - i * 50, width=280, height=26)
c.drawString(72, 500, "I agree"); fm.checkbox(name="agree", x=160, y=495, size=20); c.save()
Image.open(f"{out}/letter.jpg").resize((1200, 1600)).save(f"{out}/scanned.pdf")
open(f"{out}/notes.txt", "w").write("Team meeting Monday. Priya will send the slides by Friday. We decided to move the launch to January 15.\n")
open(f"{out}/expenses.csv", "w").write("Date,Shop,Amount\n2026-12-01,Shell,42.10\n2026-12-03,Costco,188.44\n")
import openpyxl; w = openpyxl.Workbook(); s = w.active; [s.append(r) for r in [["Item", "Qty", "Price"], ["Desk", 1, 220], ["Chair", 4, 85.5], ["Total", None, "=SUM(C2:C3)"]]]; w.save(f"{out}/budget.xlsx")
subprocess.run(["zip", "-qj", f"{out}/pictures.zip", f"{out}/cat.jpg", f"{out}/coffee.jpg", f"{out}/notes.txt"])

# sound and video
def say(name, text, voice="en-us", sp=150): subprocess.run(["espeak-ng", "-v", voice, "-s", str(sp), "-w", f"/tmp/{name}.wav", text], check=True)
ff = lambda *a: subprocess.run(["ffmpeg", "-loglevel", "error", "-y", *a], check=True)
say("meeting", "Good morning everyone. Let us start the project meeting. First, the budget. We decided to spend five thousand dollars on testing. Priya will send the final slides by Friday. Second, the launch. We agreed to move the launch to January fifteenth. Sam needs to call the printer tomorrow. Any questions? No? Great, the next meeting is on Monday at ten.")
say("note", "Remember to buy milk, eggs and bread, and call the dentist on Tuesday at three.")
ff("-i", "/tmp/meeting.wav", "-ar", "44100", "-b:a", "128k", f"{out}/meeting.mp3"); ff("-i", "/tmp/note.wav", "-ar", "44100", "-c:a", "aac", f"{out}/voicenote.m4a")
ff("-i", "/tmp/note.wav", "-f", "lavfi", "-i", "anoisesrc=a=0.03:r=44100:d=6", "-filter_complex", "[0]aresample=44100[a];[a][1]amix=inputs=2:duration=first", f"{out}/noisy.wav")
ff("-f", "lavfi", "-i", "sine=f=440:d=20", "-f", "lavfi", "-i", "sine=f=660:d=20", "-filter_complex", "amix=2,tremolo=f=2:d=0.8", "-b:a", "192k", f"{out}/song.mp3")
ff("-loop", "1", "-i", f"{out}/person1.jpg", "-i", "/tmp/meeting.wav", "-vf", "zoompan=z='1+0.0008*on':d=1:s=1280x720:fps=30", "-t", "12", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", f"{out}/clip1.mp4")
ff("-f", "lavfi", "-i", "testsrc2=s=1920x1080:r=30:d=8", "-f", "lavfi", "-i", "sine=f=330:d=8", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", f"{out}/clip2.mp4")
print(len(os.listdir(out)), "files made")
