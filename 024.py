n=720
def D(q):
    app(); tap('What do you need'); typ(q,True); time.sleep(1.5); tap('Build it for me',s=6); time.sleep(5); print('\n--',q); shot('top'); 
    for _ in range(3): down(.5)
    shot('end'); ui()
D('take the password off a pdf and shrink it'); D('remove the background and put me on a beach'); D('turn my voice note into text and email it to my boss')
