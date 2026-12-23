n=960
kill(); share(['holiday %02d.jpg'%i for i in range(1,31)]); time.sleep(4); tap('Make one PDF',s=30); wait(['20 pages'],60)
for i in range(9): down(.6)
shot('bottom'); ui()
# business card, foreign bill
kill(); share(['businesscard.jpg']); time.sleep(5); tap('Save a business card',s=60); time.sleep(12); shot('card'); ui()
kill(); share(['IMG_2042.jpg']); time.sleep(5); tap('Split a bill',s=60); time.sleep(12); shot('split'); ui()
kill(); share(['IMG_2042.jpg']); time.sleep(5); tap('Keep it as a receipt',s=60); time.sleep(12); shot('keep'); ui()
