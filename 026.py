n=900
kill(); share(['holiday %02d.jpg'%i for i in range(1,31)]); time.sleep(4); tap('Make one PDF',s=30); wait(['20 pages'],60)
for w in ['Do the next','Next 10','Carry on','more']:
    if has(w): print(w,[x['t'] or x['d'] for x in find(w)][:4])
down(); down(); shot('p1'); ui(); print(sh(f'dumpsys package {PKG} | grep -E "POST_NOTIF|READ_MEDIA|CAMERA|RECORD" '))
