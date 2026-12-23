n=20
T(['Bank letter (locked).pdf'],'lk','Open'); d(className='android.widget.EditText').click(); typ('nope'); tap('Open it'); time.sleep(3); shot('lk-bad'); ui(); d(className='android.widget.EditText').clear_text(); typ('tenzy123'); tap('Open it'); time.sleep(4); shot('lk-ok'); ui()
T(['Scanned bill.pdf'],'search','Make a PDF searchable',8); tap('Make it searchable'); time.sleep(25); shot('search2'); ui(); last('pdf','searchable.pdf',2)
T(['Scanned bill.pdf'],'redact','Black out text',12); ui()
T(['Lease agreement.pdf'],'sign','Sign a PDF',8); tap('Name, initials'); typ('Sam Rivera'); tap('Add',i=0); time.sleep(2); tap('Sign & preview'); time.sleep(15); shot('sign2'); ui(); last('pdf','signed.pdf',2)
T(['Lease agreement.pdf'],'lock2','Lock a PDF',5); shot('lock3'); print(crashed())
