n=300
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=25); time.sleep(t); shot(label); ui()
T(['Budget 2026.xlsx'],'xlsx-open','Open'); T(['Kunden.csv'],'csv-open','Open'); T(['Cover letter.docx'],'docx-open','Open'); T(['From the school.zip'],'zip-open','Open')
T(['VID_upright.mov'],'vid-trim','Trim or shrink',8)
T(['scan bill.jpg'],'bill','Track a bill',12)
T(['holiday 01.jpg'],'fit','Fit under a size limit',5)
