n=300
for q in ('Team lunch three days after 10 January at noon','Dentist a week from Friday 9:30','Pay rent 19:45 on 3 February'):
    open('/tmp/d.txt','w').write(q); adb('push','/tmp/d.txt','/sdcard/Download/e.txt'); sh('content call --uri content://media --method scan_volume --arg external_primary'); time.sleep(3)
    app(); tap('What do you need'); typ('turn this text into a calendar event',True); time.sleep(2); tap('Build it for me'); time.sleep(8); tap('Build it',s=5); time.sleep(4); kill(); share(['e.txt']); time.sleep(6); tap('Make a calendar event',s=8); time.sleep(3); tap('Run',s=4); time.sleep(8); x=[y.strip() for y in sh(f'run-as {PKG} sh -c "find ./cache -name *.ics -mmin -1"').split('\n') if y.strip()]; print('##',q, sh(f'run-as {PKG} cat "{x[-1]}"').replace('\n',' ')[-260:] if x else ui(False)[-300:])
for q in ('keep the last minute of my video','découpe la dernière minute de cette vidéo','guarda solo l\'ultimo minuto del video'):
    app(); tap('What do you need'); typ(q,True); time.sleep(2); tap('Build it for me',s=6); time.sleep(8); r=ui(False); print('\n## PLAN',q,'=>',re.sub(r'\{[^}]*\} \| ','',r[max(r.find('This will'),r.find('You asked'),0):])[:380])
print(crashed())
