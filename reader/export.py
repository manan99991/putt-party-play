"""The from-zero reader as one plain file both phones read without any extra library: python export.py folder
reader.bin: "TZR1", n; then for each table: name length, name, dims, kind (0 float32, 1 int8 with one scale a row), scales, numbers. Little-endian.
labels.txt: the lists of names, one a line: kind<TAB>name. pieces.tsv goes with them."""
import sys,struct,numpy as np,torch,gen,score
D=sys.argv[1]; m=torch.load(D+'/state.pt',map_location='cpu')['m']; T={k:v.float().numpy() for k,v in m.items() if 'position_ids' not in k and 'token_type_ids' not in k}
e=T.pop('enc.embeddings.token_type_embeddings.weight'); T['enc.embeddings.position_embeddings.weight']=T['enc.embeddings.position_embeddings.weight']+e[0]      # only ever the first kind
def small(k,v): return v.ndim==2 and v.size>4000 and 'position' not in k
def pack(v):
    s=np.abs(v).max(1)/127; s[s==0]=1; return s.astype('<f4'),np.clip(np.round(v/s[:,None]),-127,127).astype(np.int8)
if __name__=='__main__':
    with open(D+'/reader.bin','wb') as f:
        f.write(b'TZR1'+struct.pack('<i',len(T)))
        for k,v in sorted(T.items()):
            n=k.replace('enc.encoder.layer.','L').replace('enc.embeddings.','E.').encode(); d=v.shape if v.ndim==2 else (1,v.shape[0]) if v.ndim==1 else (1,1); v=v.reshape(d); q=small(k,v)
            f.write(struct.pack('<i',len(n))+n+struct.pack('<iii',d[0],d[1],int(q)))
            if q: s,i=pack(v); f.write(s.tobytes()+i.tobytes())
            else: f.write(v.astype('<f4').tobytes())
    with open(D+'/labels.txt','w',encoding='utf8') as f:
        for k,l in(('want',gen.WANT),('start',gen.START),('item',gen.ITEMS),('route',gen.ROUTES),('tag',gen.TAGS),('kind',gen.KINDS),('mark',gen.MARKS)):
            for x in l: f.write(k+'\t'+x+'\n')
        for x in score.FAMILY: f.write('family\t'+' '.join(a+'='+b for a,b in x.items())+'\n')
        for x in gen.ITEMS: f.write('hands\t'+x+' '+gen.TAKES.get(x,'none')+' '+gen.GIVES.get(x,'none')+'\n')
        for l,n in((score.TWINS,3),(score.EITHER,6)):
            for a,b in l: f.write(f'twin\t{a} {b} {n}\n')
    import os; print('reader.bin',round(os.path.getsize(D+'/reader.bin')/1e6,1),'MB')
