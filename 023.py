n=700
def D(q):
    app(); tap('What do you need'); typ(q,True); time.sleep(1.5)
    tap('Build it for me',s=6); time.sleep(5); r=ui(False); shot('d'); print('\n--',q,'\n   ',r[:900])
for q in ['turn my voice note into text and email it to my boss','every friday remind me to pay the cleaner','translate a pdf to spanish','make a gif from a video without sound','take the password off a pdf and shrink it','scan receipts and put them in excel','order me a pizza','call mum at 6','remove the background and put me on a beach','rename my photos by date','join 3 pdfs, number the pages and lock with a password','send this photo to whatsapp in black and white']: D(q)
