n=1200
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=60); time.sleep(t); shot(label); ui()
def last(ext,name,m=2):
    f=[x for x in sh(f'run-as {PKG} sh -c "find . -name \\"*.{ext}\\" -mmin -{m} | grep -v arrived"').split('\n') if x.strip()]; print(f[:6]); f and pull(f[-1].strip(),name)
T(['holiday 05.jpg'],'fit','Fit under a size limit',4); tap('200 KB'); tap('Fit under 200 KB'); time.sleep(8); shot('fit2'); ui(); last('jpg','fit.jpg',1)
T(['VID_beach.mp4'],'trim','Trim or shrink',14); tap('Trim'); time.sleep(3); shot('trim1'); ui(); down(); ui(); shot('trim2')
T(['Lease agreement.pdf'],'reorder','Reorder PDF pages',12); down(); shot('re2'); ui()
T(['Lease agreement.pdf'],'sum','Read it aloud',10)
T(['Scanned bill.pdf'],'search','Make a PDF searchable',15)
