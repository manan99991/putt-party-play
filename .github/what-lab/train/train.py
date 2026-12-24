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
    n = int(sys.argv[1]); X, y = build(n, 10 ** 9); V, yv = build(120, 5 * 10 ** 9)
    m = LogisticRegression(C=float(sys.argv[2]), max_iter=120, tol=1e-3).fit(X, y); P = m.predict_proba(V); p = P.argmax(1)
    print('practice', X.shape, 'other practice papers right', round((p == yv).mean(), 3))
    for k in range(len(KINDS)):
        w = np.bincount(p[yv == k], minlength=len(KINDS)); w2 = w.copy(); w2[k] = 0
        if w[k] / w.sum() < .9: print(' ', KINDS[k], round(w[k] / w.sum(), 2), 'often', KINDS[w2.argmax()])
    np.savez('/tmp/u/model.npz', W=m.coef_.astype(np.float32), b=m.intercept_.astype(np.float32))
