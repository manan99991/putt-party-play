"""Fetches openly licensed real pictures from Wikimedia Commons by category, slowly (one request a second, one at a time,
honouring Retry-After), keeps only CC0 / public domain / CC BY / CC BY-SA, skips files whose categories or name say a person,
and writes list.json with source, author and licence for each. Usage: commons.py OUT"""
import json, os, re, sys, time, urllib.parse, urllib.request
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True)
UA = 'lab-fetch/1.0 (small test set of openly licensed pictures; one request at a time)'
API = 'https://commons.wikimedia.org/w/api.php'
KINDS = {  # roots: the walk goes two levels into subcategories
 'parking-sign': ['No parking signs', 'Parking signs', 'Road signs in Indonesia', 'Road signs in South Korea', 'Road signs in Japan', 'Road signs in Germany', 'Road signs in Spain', 'Road signs in France', 'Road works signs', 'Tow-away zone signs', 'Parking signs in the United States'],
 'price-tag': ['Price tags', 'Price signs', 'Price lists', 'Prices in shops', 'Sale signs', 'Price tags in supermarkets', 'Price tags in markets', 'Price labels', 'Shelf labels', 'Electronic shelf labels', 'Fruit and vegetable prices', 'Fuel prices signs', 'Price boards', 'Market stalls with price tags'],
 'medicine-label': ['Medicine packaging', 'Pill boxes', 'Blister packs', 'Drug packaging', 'Medicine boxes', 'Package inserts', 'Pharmaceutical packaging', 'Medicine bottles', 'Pills in packaging', 'Tablets (medicine)', 'Over-the-counter drugs', 'Drug labels', 'Pharmaceutical products by brand', 'Medicine labels', 'Prescription drug labels', 'Blister packaging', 'Medicines by country', 'Drug packages', 'Analgesics', 'Antibiotics packaging', 'Vitamin supplements'],
 'ticket': ['Bus tickets', 'Railway tickets', 'Lottery tickets', 'Cinema tickets', 'Concert tickets', 'Boarding passes', 'Tram tickets', 'Metro tickets', 'Admission tickets', 'Museum tickets', 'Train tickets', 'Ferry tickets', 'Football tickets', 'Theatre tickets', 'Entrance tickets', 'Parking tickets', 'Scratchcards', 'Tickets by country'],
 'menu': ['Restaurant menus', 'Menus', 'Menu boards', 'Cafe menus', 'Menus in Japan', 'Menus in France', 'Menus in Germany', 'Menus in the United States', 'Menus in Italy', 'Menus in Spain', 'Menus in China', 'Menus in Taiwan', 'Menus in Hong Kong', 'Menus in the United Kingdom', 'Menus in Thailand', 'Food menus', 'Price lists of restaurants', 'Chalkboard menus'],
 'business-card': ['Business cards', 'Visiting cards'],
 'screen': ['Screenshots of Android software', 'Screenshots of iOS software', 'Screenshots of mobile phones', 'Android screenshots'],
}
_OLD = {
 'parking-sign': ['No parking signs', 'Parking signs', 'Road signs in Indonesia', 'Road signs in South Korea', 'Road works signs', 'Tow-away zone signs'],
 'price-tag': ['Price tags', 'Price signs'],
 'medicine-label': ['Medicine packaging', 'Pill boxes', 'Blister packs'],
 'ticket': ['Bus tickets', 'Railway tickets', 'Lottery tickets', 'Cinema tickets', 'Concert tickets', 'Boarding passes'],
 'menu': ['Restaurant menus', 'Menus'],
 'business-card': ['Business cards'],
 'screen': ['Screenshots of Android', 'Screenshots of iOS'],
}
OPEN = re.compile(r'^(cc0|cc[- ]?by(-sa)?[- ]?[0-9.]*|public domain|pd.*)$', re.I)
PEOPLE = re.compile(r'\b(people|person|portrait|men|women|man|woman|child|children|girl|boy|selfie|face)s?\b', re.I)
last = [0.0]
def get(params):
    for t in range(6):
        wait = 1.1 - (time.time() - last[0])
        if wait > 0: time.sleep(wait)
        last[0] = time.time()
        try:
            req = urllib.request.Request(API + '?' + urllib.parse.urlencode({**params, 'format': 'json', 'maxlag': 5}), headers={'User-Agent': UA})
            return json.load(urllib.request.urlopen(req, timeout=30))
        except urllib.error.HTTPError as e:
            time.sleep(int(e.headers.get('Retry-After') or 10) + 5 * t)
        except Exception: time.sleep(5)
    return {}
out = []; per = int(os.environ.get('PER', '14')); seen = set()
only = [k for k in os.environ.get('ONLY', '').split(',') if k]
if only: KINDS = {k: v for k, v in KINDS.items() if k in only}
def walk(roots, depth=2):
    q = [(c, 0) for c in roots]; done = set()
    while q:
        c, d = q.pop(0)
        if c in done: continue
        done.add(c); yield c
        if d < depth:
            r = get({'action': 'query', 'list': 'categorymembers', 'cmtitle': 'Category:' + c, 'cmtype': 'subcat', 'cmlimit': 50})
            q += [(m['title'].split(':', 1)[1], d + 1) for m in r.get('query', {}).get('categorymembers', []) if not PEOPLE.search(m['title'])]
for kind, cats in KINDS.items():
    got = 0
    for cat in walk(cats):
        if got >= per: break
        r = get({'action': 'query', 'generator': 'categorymembers', 'gcmtitle': 'Category:' + cat, 'gcmtype': 'file', 'gcmlimit': 50,
                 'prop': 'imageinfo|categories', 'iiprop': 'url|extmetadata|mime', 'iiurlwidth': 1024, 'cllimit': 50})
        for p in (r.get('query', {}).get('pages') or {}).values():
            ii = (p.get('imageinfo') or [{}])[0]; m = ii.get('extmetadata', {})
            lic = (m.get('LicenseShortName') or {}).get('value', '').strip()
            cs = ' '.join(c['title'] for c in p.get('categories', []))
            if p['pageid'] in seen: continue
            if ii.get('mime') not in ('image/jpeg', 'image/png') or not OPEN.match(lic) or PEOPLE.search(cs + ' ' + p['title']): continue
            name = re.sub(r'[^a-z0-9]+', '-', kind) + '-' + str(p['pageid']) + ('.png' if ii['mime'] == 'image/png' else '.jpg')
            try:
                time.sleep(1.1); req = urllib.request.Request(ii.get('thumburl') or ii['url'], headers={'User-Agent': UA})
                open(os.path.join(OUT, name), 'wb').write(urllib.request.urlopen(req, timeout=60).read())
            except Exception: continue
            out.append({'id': name.rsplit('.', 1)[0], 'file': name, 'ok': [kind], 'lic': lic, 'source': ii.get('descriptionurl'), 'author': re.sub('<[^>]+>', '', (m.get('Artist') or {}).get('value', ''))[:120], 'category': cat})
            got += 1; seen.add(p['pageid'])
            if got >= per: break
    print(kind, got, flush=True)
for i, d in enumerate(sorted(out, key=lambda d: d['id'])): d['apart'] = i % 3 == 2
json.dump(out, open(os.path.join(OUT, 'list.json'), 'w'), indent=1); print('total', len(out))
