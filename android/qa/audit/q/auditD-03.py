from aud import *
sh("input keyevent HOME"); seen_welcome()
# Describe it: 40 real jobs in plain words; what gets built is read off the page.
JOBS = ["put my receipts into one PDF","make a spreadsheet from these receipts","combine two PDFs into one","sign a pdf and email it","translate this PDF to Spanish","summarize a long PDF in 5 lines","shrink my recording so I can email it","trim the silence out of a recording","turn a song into a ringtone","write down what was said in a voice memo and give me the to-dos",
"trim my video to 10 seconds and add captions","turn a video into an mp3","make a video under 16 mb for whatsapp","make my photo black and white and shrink it","crop my photo square for instagram","remove the background and make it a png","put a watermark on my photos saying Sold","hide faces and location before I post a photo","resize a photo to 600x600 pixels under 50 kb","turn photos into a slideshow video with music",
"make a collage from my holiday photos","scan a business card and save the contact","read a menu and translate it to English","turn a poster into a calendar event","make a qr code for my wifi","check if this text is a scam","rewrite my email to sound more formal","read this article aloud","rename my photos by date","split a bill between 4 friends",
"zip my photos and email them","find the total on each receipt and add it to my expense sheet","rotate a pdf","add page numbers to a pdf","convert heic photos to jpg","make a funny sticker of my dog","compare prices of two cereals","remind me to take out the trash every Tuesday at 7pm","black out account numbers on a PDF","order me a pizza"]
def one(j):
    open_("builder", fresh=False); 
    if not find("Describe it"): open_("builder")
    if not field(): return
    type_(j); d.press("back"); time.sleep(.5); tap("Build it for me"); time.sleep(3); got = []
    for i in range(5):
        for w in words():
            if w not in got: got.append(w)
        a = d.dump_hierarchy(); up();
        if d.dump_hierarchy() == a: break
    log(f"\nJOB: {j}\n   -> " + " | ".join(got)[:1100])
    stop()
for n, j in enumerate(JOBS[-4:]):
    try: one(j)
    except Exception as x: log("XX", j, x)
    if n % 8 == 0: shot("described " + j, True)
def jobs(): 
    open_(None); field(); type_("remind me to take out the trash every Tuesday at 7pm", enter=True); time.sleep(3); shot("home box reminder"); 
def viewsheet():
    open_("mysheets"); shot("sheets"); open_("fileviewer"); tap("Open a file"); pick(["expenses.csv"]); time.sleep(3); shot("csv")
[step(f) for f in (jobs, viewsheet)]
