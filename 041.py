n=60
T(['Lease agreement.pdf'],'lockA','Lock a PDF',5); 
for i in range(5):
    down(.5); shot(f'lockA{i}'); ui()
f=d(className='android.widget.EditText'); print(f.count)
T(['Lease agreement.pdf'],'sign','Sign a PDF',8); d(className='android.widget.EditText').click(); typ('Sam Rivera'); d(text='Add').click(); time.sleep(2); d.press('back') if d.info.get('x') else None; down(.4)
for x in find('Sign & preview')[:1]: b=x['b']; print(b); d.click((b[0]+b[2])/2,(b[1]+b[3])/2)
time.sleep(20); shot('signd'); ui(); last('pdf','signed.pdf',1)
