n=400
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=60); time.sleep(t); shot(label); ui()
T(['Screenshot_20261201-094100.png'],'table','Copy a table',14); down(); ui(); shot('table2'); made(2)
T(['scan bill.jpg'],'bill','Track a bill',14); down(); shot('bill2'); ui()
pull('cache/out/Bank letter (locked) (unlocked).pdf','unlocked.pdf')
T(['Screenshot_chat_1.png','Screenshot_chat_2.png','Screenshot_chat_3.png'],'chat','Join',10)
T(['qr on the wall.jpg'],'qr','What is this',2)
