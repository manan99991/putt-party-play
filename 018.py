n=300
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=25); time.sleep(t); shot(label); ui()
T(['Bank letter (locked).pdf'],'locked-off','Take the password off',3)
d(className='android.widget.EditText').click(); time.sleep(1); typ('wrong1'); time.sleep(1); tap('Remove password'); time.sleep(4); shot('wrongpw'); ui()
d(className='android.widget.EditText').click(); time.sleep(1); d(className='android.widget.EditText').clear_text(); typ('tenzy123'); time.sleep(1); tap('Remove password'); time.sleep(5); shot('rightpw'); ui(); made(2)
T(['Screenshot_20261201-094100.png'],'table','Copy a table',12); down(); ui(); shot('table2'); made(2)
T(['IMG_7001.HEIC'],'heic-fmt','Change its format',6)
T(['holiday 01.jpg'],'hide','Hide faces and location',12)
