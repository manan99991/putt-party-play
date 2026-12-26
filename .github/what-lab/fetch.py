"""Fetches the openly licensed test photos named in set/photos.json into a folder that is deleted when the job ends."""
import collections, io, json, os, sys
import pyarrow.parquet as pq
from huggingface_hub import HfFileSystem
from PIL import Image
out = sys.argv[1]; os.makedirs(out, exist_ok=True); fs = HfFileSystem(); by = collections.defaultdict(list)
L = json.load(open(os.path.dirname(os.path.abspath(__file__)) + '/set/' + (sys.argv[2] if len(sys.argv) > 2 else 'photos') + '.json'))
def save(b, d):
    im = Image.open(io.BytesIO(b)).convert('RGB'); im.thumbnail((1600, 1600)); im.save(f"{out}/{d['id']}.jpg", quality=88)
def find(d): return [x for x in fs.find('datasets/' + d['set']) if x.endswith('/' + d['name'])][0]
import urllib.request
for d in L:
    if 'url' in d:
        try: save(urllib.request.urlopen(urllib.request.Request(d['url'], headers={'User-Agent': 'lab-fetch/1.0'}), timeout=60).read(), d)
        except Exception as e: print('missed', d['id'], e)
        continue
    if 'row' in d: by[(d['set'], d['file'], d['group'])].append(d)
    elif d['name'].endswith('.pdf'):
        import pypdfium2
        pypdfium2.PdfDocument(fs.cat(find(d)))[0].render(scale=110 / 72).to_pil().convert('RGB').save(f"{out}/{d['id']}.jpg", quality=88)
    else: save(fs.cat(find(d)), d)
for (s, f, g), v in sorted(by.items()):
    col = pq.ParquetFile(fs.open(f'datasets/{s}/{f}', block_size=2 ** 22)).read_row_group(g, columns=['image']).column('image')
    for d in v: save(col[d['row']].as_py()['bytes'], d)
print(len(os.listdir(out)), 'of', len(L))
