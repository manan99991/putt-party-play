n=10
sh('settings put system font_scale 1.0'); app(); d.click(360,250) if False else None
for nm in ('Photo','Video','PDF','Audio','File'):
    app(); tap(nm,s=8); time.sleep(3); shot('home-'+nm); print('\n##',nm,ui(False)[:900]); back(); time.sleep(1); print('BACK',ui(False)[:120])
app(); tap('Save spot',s=6); time.sleep(4); shot('spot'); print('\n## SPOT',ui(False)[:700]); print(deny()); time.sleep(3); shot('spot2'); print(ui(False)[:500])
for nm in ('Find your subscriptions','Free up space','My stuff','Settings'):
    app(); tap(nm,s=8) or tap('Try it',s=4); time.sleep(4); shot(nm[:9]); print('\n##',nm,ui(False)[:1100])
app(); tap('All helpers',s=8); time.sleep(3); shot('all'); print('\n## ALL',ui(False)[:900]); print(crashed())
