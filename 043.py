n=40
T(['Screenshot_20261201-094100.png'],'tbl','Copy a table',14); tap('Save as Excel'); time.sleep(5); shot('tblx'); ui(); last('xlsx','table.xlsx',1)
T(['Screenshot_chat_1.png','Screenshot_chat_2.png','Screenshot_chat_3.png'],'chat','Join screenshots',5); tap('Stitch into one'); time.sleep(20); shot('stitched'); ui()
T(['VID_upright.mov'],'vid','Trim or shrink',20); r=ui(False); m=re.search(r'Shrink under [^|}]*',r); print(m); 
if m: tap(m[0]); 
time.sleep(100); shot('vid2'); ui(); last('mp4','small.mp4',3)
