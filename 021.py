n=500
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=60); time.sleep(t); shot(label); ui()
T(['Screenshot_20261201-094100.png'],'tbl','Copy a table',14); tap('Save as Excel'); time.sleep(5); shot('tblx'); ui(); made(1); print(sh(f'run-as {PKG} sh -c "ls -t cache/out | head -3"'))
f=sh(f'run-as {PKG} sh -c "ls -t cache/out/*.xlsx | head -1"').strip(); print(f); pull(f,'table.xlsx')
T(['Screenshot_chat_1.png','Screenshot_chat_2.png','Screenshot_chat_3.png'],'chat','Join screenshots',5); tap('Stitch into one'); time.sleep(20); shot('stitched'); ui(); made(1)
f=sh(f'run-as {PKG} sh -c "find . -name \\"*.png\\" -mmin -1 -size +20k -o -name \\"*.jpg\\" -mmin -1 -size +20k | grep -v arrived | head -3"').split('\n')[0].strip(); print(f); f and pull(f,'chat.'+f[-3:])
