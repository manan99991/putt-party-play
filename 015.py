n=900
# no internet
sh('svc wifi disable; svc data disable'); time.sleep(3)
kill(); share(['IMG_2041.jpg','IMG_2044.jpg']); wait(['to my expense'],50); shot('off-rec'); print(ui(False)[:900])
app(); tap('What do you need'); typ('translate'); time.sleep(2); tap('Translate anything'); time.sleep(3); shot('off-tr'); ui()
app(); tap('What do you need'); typ('test my internet'); time.sleep(2); tap('Test my internet'); time.sleep(8); shot('off-net'); ui()
app(); tap('What do you need'); typ('scan a document'); time.sleep(2); tap('Scan a document'); time.sleep(5); shot('off-scan'); ui()
sh('svc wifi enable; svc data enable')
