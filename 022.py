n=130
app(); tap('My stuff'); tap('Build a helper'); time.sleep(3); shot('bh'); ui(); tap('Photo'); time.sleep(3); shot('bh2'); ui(); down(); ui()
sh('cmd locale set-app-locales com.tenzy.toolkit --locales de'); app(); time.sleep(2); shot('de'); ui()
kill(); share(['IMG_2041.jpg','IMG_2044.jpg']); time.sleep(25); shot('de2'); ui()
kill(); share(['VID_beach.mp4']); time.sleep(6); shot('de3'); ui()
sh('cmd locale set-app-locales com.tenzy.toolkit --locales es'); app(); time.sleep(2); shot('es'); ui()
sh('cmd locale set-app-locales com.tenzy.toolkit --locales ""')
