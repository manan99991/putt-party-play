import sys
fetch={'readText','pdfText','speechText','videoAudio','pageText','cleanText'}
def norm(x):
    t=[a for a in x.split('+') if a and a!='combine']
    if 'gif' in t: t=['@gifmaker']      # photos played as a GIF: the step setting and the tool are the same thing
    core=[a for a in t if a not in fetch]
    return frozenset(core or t[-1:])
gold={l.split('\t')[0]:l.rstrip('\n').split('\t')[1] for l in open('gold.tsv')}
sam={l.split('\t')[0]:l.rstrip('\n').split('\t')[1] for l in open('sample.tsv')}
def en(i): return int(i.split('-')[1])<38 and sam[i].isascii() and not sam[i].startswith(('Lies','Mach','mach','Fasse','diminua','mets','transforme','corta','tira','converte','Schneide'))
def score(f,col):
    r={l.split('\t')[col-1]:l.rstrip('\n').split('\t') for l in open(f)}; ok={}
    for i,g in gold.items():
        a=r[i][col+1] if i in r else ''
        ok[i]=norm(a) in {norm(x) for x in g.split('|')}
    e=[i for i in gold if en(i)]; o=[i for i in gold if not en(i)]
    return sum(ok.values()),sum(ok[i] for i in e),len(e),sum(ok[i] for i in o),len(o),ok
if __name__=='__main__':
    t,e,ne,o,no,ok=score('rules.tsv',2); print('rules',t,'of 72; English',e,'of',ne,'; other',o,'of',no)
    r={l.split('\t')[1]:l.rstrip('\n').split('\t') for l in open('rules.tsv')}
    for i in gold:
        if not ok[i]: print(i,sam[i],'| rules:',r[i][2:4],'| key:',gold[i])
