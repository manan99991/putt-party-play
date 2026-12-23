tap('Documents and PDFs'); tap('Photos and space'); shot('picked'); tap('Start'); time.sleep(2); shot('after start'); ui()
if not has('What do you need'): wait('What do you need',10); shot('home'); ui()
down(.6); shot('home2'); ui(); down(.6); shot('home3'); ui(); up(.7); up(.7)
tap('All helpers'); shot('helpers'); ui()
for i in range(5): down(.6); shot('h'); 
ui(); crashed()
