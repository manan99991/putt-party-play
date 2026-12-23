n=1100
def tx(t): print(sh(f"am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT '{t}' {PKG}")[-80:]); time.sleep(5); shot('txt'); ui()
kill(); tx('https://www.example.com/recipes/best-banana-bread?utm_source=x'); kill(); tx('Hi, dinner is on Friday 8 January at 7pm at 12 Oak Street, Naperville. Call me on (630) 555-0142')
app(); tap('My stuff'); time.sleep(2); shot('mystuff'); ui()
tap('Settings'); time.sleep(2); shot('settings'); ui(); down(); ui(); shot('settings2')
go('autorun','Smart autorun',4); 
app(); tap('What do you need'); typ('autoruns'); time.sleep(2); ui(); shot('auto')
