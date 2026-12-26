"""Trains the subject model on invented practice papers and writes it as one small file: 1 byte a weight."""
import json, multiprocessing as mp, struct, sys
import numpy as np, scipy.sparse as sp
from sklearn.linear_model import LogisticRegression
from feats import page, HASH, DENSE
from gen import sample, KINDS
def one(a):
    k, seed = a; L, m, g = sample(KINDS[k], seed); bag, d = page(L, **m); return k, list(bag), list(bag.values()), d
def build(n, base):
    jobs = [(k, base + k * 1000003 + i) for k in range(len(KINDS)) for i in range(n * (4 if KINDS[k] == 'writing' else 1))]
    with mp.Pool(2) as p: out = p.map(one, jobs, 400)
    y = np.array([o[0] for o in out]); ptr = np.cumsum([0] + [len(o[1]) for o in out])
    X = sp.csr_matrix((np.concatenate([o[2] for o in out]), np.concatenate([o[1] for o in out]), ptr), shape=(len(out), HASH), dtype=np.float32)
    return sp.hstack([X * 4, sp.csr_matrix(np.array([o[3] for o in out], np.float32))]).tocsr(), y
if __name__ == '__main__':
    n = int(sys.argv[1]); X, y = build(n, 10 ** 9); V, yv = build(120, 5 * 10 ** 9); sw = np.ones(len(y))
    # Real read-outs (25 Dec): what Apple's reader really saw on openly licensed pictures, open part only, weighted up.
    # REAL = "readouts.jsonl:labels.json,..." ; REALW = weight of one real page against one invented page.
    if len(sys.argv) > 3 or __import__('os').environ.get('REAL'):
        rows, ys = [], []
        for pair in __import__('os').environ['REAL'].split(','):
            f, lab = pair.split(':'); L = {d['id']: d for d in json.load(open(lab))}
            for l in open(f):
                j = json.loads(l); d = L.get(j.get('id', '').rsplit('.', 1)[0]) or L.get(j.get('id'))
                if not d or d.get('apart') or not j.get('lines'): continue
                k = next((KINDS.index(o) for o in d['ok'] if o in KINDS), None)
                if k is None: continue
                ls = [(t['t'], *t['b']) for t in j['lines']]; kinds = [c['kind'] for c in j.get('codes', [])]; r = max(j['w'], j['h']) / min(j['w'], j['h'])
                bag, dd = page(ls, aspect=j['w'] / j['h'], screenshot=bool(j.get('png')) and 1.6 <= r <= 2.4, qr=any('QR' in c for c in kinds), bar=any(x in c for c in kinds for x in ('EAN', 'Code', 'UPC', 'ITF')))
                v = sp.csr_matrix((list(bag.values()), list(bag), [0, len(bag)]), shape=(1, HASH), dtype=np.float32)
                rows.append(sp.hstack([v * 4, sp.csr_matrix(np.array([dd], np.float32))])); ys.append(k)
        if rows:
            X = sp.vstack([X] + rows).tocsr(); y = np.concatenate([y, ys]); sw = np.concatenate([sw, np.full(len(ys), float(__import__('os').environ.get('REALW', '20')))])
            print('real pages', len(ys))
    m = LogisticRegression(C=float(sys.argv[2]), max_iter=120, tol=1e-3).fit(X, y, sample_weight=sw); P = m.predict_proba(V); p = P.argmax(1)
    print('practice', X.shape, 'other practice papers right', round((p == yv).mean(), 3))
    for k in range(len(KINDS)):
        w = np.bincount(p[yv == k], minlength=len(KINDS)); w2 = w.copy(); w2[k] = 0
        if w[k] / w.sum() < .9: print(' ', KINDS[k], round(w[k] / w.sum(), 2), 'often', KINDS[w2.argmax()])
    np.savez('/tmp/u/model.npz', W=m.coef_.astype(np.float32), b=m.intercept_.astype(np.float32))
