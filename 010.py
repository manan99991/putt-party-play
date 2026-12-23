n=100
exec(open('/tmp/in/files/sh.py').read()) if os.path.exists('/tmp/in/files/sh.py') else None
def S(names,label,t=9):
    print('\n=====',label); kill(); share(names); time.sleep(t); shot(label); ui()
sh("rm -f /data/local/tmp/sh.dex"); print(adb("push","/tmp/sh/classes.dex","/data/local/tmp/sh.dex")); sh("sync; chmod 644 /data/local/tmp/sh.dex")
for nm in ['Budget 2026.xlsx','Kunden.csv','Cover letter.docx','From the school.zip','notes.txt','Morning.mp3','VID_upright.mov','scan bill.jpg']: S([nm],nm.split('.')[0])
S(['holiday %02d.jpg'%i for i in range(1,31)],'thirty',20)
print(crashed(), alive())
