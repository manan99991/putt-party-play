"""Contact sheets of the fetched Commons pictures, 30 to a sheet, each with its id, so a person can check what each one shows."""
import json, os, sys
from PIL import Image, ImageDraw, ImageFont
src, out = sys.argv[1], sys.argv[2]; os.makedirs(out, exist_ok=True)
seen = set(open(sys.argv[3]).read().split()) if len(sys.argv) > 3 else set()
L = sorted([d for d in json.load(open(os.path.join(src, 'list.json'))) if d['id'] not in seen], key=lambda d: (d['ok'][0], d['id']))
T, C = 230, 6; f = ImageFont.load_default()
for s in range(0, len(L), 30):
    part = L[s:s + 30]; im = Image.new('RGB', (C * T, ((len(part) + C - 1) // C) * (T + 18)), 'white'); d = ImageDraw.Draw(im)
    for i, e in enumerate(part):
        try: p = Image.open(os.path.join(src, e['file'])).convert('RGB'); p.thumbnail((T - 6, T - 6))
        except Exception: continue
        x, y = (i % C) * T, (i // C) * (T + 18); im.paste(p, (x + 3, y + 3)); d.text((x + 3, y + T), str(s + i) + ' ' + e['id'][-14:], fill='black', font=f)
    im.save(os.path.join(out, f'sheet{s // 30:03d}.jpg'), quality=70)
json.dump([{'n': i, 'id': e['id'], 'ok': e['ok']} for i, e in enumerate(L)], open(os.path.join(out, 'index.json'), 'w'))
