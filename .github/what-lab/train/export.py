"""Writes the two files the app reads: whatisit.bin (the word model, a byte a weight) and whatisit.json (the joining weights)."""
import json, struct, sys, os
import numpy as np
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from feats import HASH, DENSE
from gen import KINDS
import fit as F
def load(npz='/tmp/u/model.npz'):
    M = np.load(npz); W, b = M['W'], M['b']; H = W[:, :HASH]; s = np.abs(H).max(1) / 127; Q = np.clip(np.round(H / s[:, None]), -127, 127).astype(np.int8); return W, b, s.astype(np.float32), Q
if __name__ == '__main__':
    out = sys.argv[1]; W, b, s, Q = load(); names = ' '.join(KINDS).encode(); k = len(KINDS)
    open(out + '/whatisit.bin', 'wb').write(b'TWI1' + struct.pack('<4I', len(names), k, len(DENSE), HASH) + names + W[:, HASH:].astype('<f4').tobytes() + b.astype('<f4').tobytes() + s.astype('<f4').tobytes() + Q.T.tobytes())
    J = np.load('/tmp/u/fuse.npz'); json.dump(dict(kinds=F.ALL, groups=[[g] + v.split() for g, v in F.GROUPS.items()], w=[[round(float(x), 3) for x in r] for r in J['W']], a=round(float(J['a']), 4)), open(out + '/whatisit.json', 'w'), separators=(',', ':'))
    print({f: os.path.getsize(out + '/' + f) for f in ('whatisit.bin', 'whatisit.json')})
