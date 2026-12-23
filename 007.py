app(); time.sleep(2); tap('All helpers'); time.sleep(2); shot('all'); ui()
for i in range(7): down(.6); shot(f'all{i}'); 
ui(); print(alive())
