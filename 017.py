def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool); time.sleep(t); shot(label); ui()
print('--- rest of the pages'); kill(); share(['Lease agreement.pdf']); time.sleep(4); down(); shot('pdf-more'); ui(); down(); ui(); shot('pdf-more2')
kill(); share(['Screenshot_20261201-094100.png']); time.sleep(4); down(); shot('ph-more'); ui(); down(); ui(); shot('ph-more2'); down(); ui()
T(['empty.pdf'],'empty-open','Open'); T(['empty.pdf'],'empty-sign','Sign a PDF'); T(['broken.jpg'],'broken-open','Open'); T(['broken.jpg'],'broken-fit','Fit under a size')
T(['Bank letter (locked).pdf'],'locked-open','Open'); T(['Bank letter (locked).pdf'],'locked-off','Take the password off')
