from aud import *
sh("input keyevent HOME"); seen_welcome()
def home_pick():
    open_(None); shot("home pro"); tap("Photo", True); shot("photo picker"); pick(["receipt1.jpg","receipt2.jpg","receipt3.jpg","receipt4.jpg"]); time.sleep(3); shot("four photos page"); up(); shot("four photos page end")
def one_receipt():
    share("receipt1.jpg", "image/jpeg"); shot("one receipt shared"); up(3); shot("one receipt middle"); up(12); shot("one receipt end")
def others():
    for n, m in (("clip1.mp4","video/mp4"),("lease.pdf","application/pdf"),("meeting.mp3","audio/mpeg"),("budget.xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),("pictures.zip","application/zip"),("expenses.csv","text/csv"),("notes.txt","text/plain")):
        share(n, m); shot("shared " + n); up(2); shot("shared " + n + " lower")
def openw():
    u = media("lease.pdf"); open_(None); sh(f"am start -W -a android.intent.action.VIEW -d {u} -t application/pdf --grant-read-uri-permission -n {ACT}"); time.sleep(4); shot("open with pdf"); tap("Open", True); time.sleep(3); shot("pdf open"); back(); shot("back from open")
def words_():
    open_(None); sh(f"am start -W -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT 'https://www.example.com/deal' -n {ACT}"); time.sleep(3); shot("shared link"); up(8); shot("shared link end")
def builder():
    open_("builder"); shot("builder"); up(); shot("builder end"); tap("Start from a template"); shot("templates"); up(4); shot("templates more")
[step(f) for f in (home_pick, one_receipt, others, openw, words_, builder)]
