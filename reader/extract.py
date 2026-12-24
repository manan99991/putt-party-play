"""Reads the app's own catalogue (tool names, search words, what people say, ready-made tools) into data/app.json."""
import re,json,sys
R=sys.argv[1]; J=R+'/android/app/src/main/java/com/handytools/app/'
import glob; home=open(J+'ui/HomeScreen.kt').read()+''.join(open(f).read() for f in glob.glob(J+'**/*.kt',recursive=True) if not f.endswith('HomeScreen.kt')); near=open(J+'tools/builder/NearTools.kt').read(); chain=open(J+'tools/builder/Chain.kt').read()
tr=json.load(open(R+'/android/app/src/main/assets/translations.json'))
S=r'"((?:[^"\\]|\\.)*)"'
tools={}
H=list(re.finditer(r'HTool\(\s*'+S+r',\s*'+S+r',\s*'+S,home))
for m,e in zip(H,[h.start() for h in H[1:]]+[len(home)]):
    r,n,b=m.groups(); rest=home[m.end():e]; k=re.search(r'listOf\(((?:\s*"[^"]*",?)+)\s*\)',rest)
    if r in tools or r=='more': continue
    tools[r]={'name':n,'blurb':b,'keys':re.findall(S,k.group(1)) if k else []}
said={m.group(1):re.findall(S,m.group(2)) for m in re.finditer(S+r' to listOf\(((?:\s*"(?:[^"\\]|\\.)*",?)+)\s*\)',near)}
ids={m.group(1):m.group(2) for m in re.finditer(r'^\s+([A-Z_0-9]+)\("(\w+)",',chain,re.M)}
blocks={m.group(2):{'title':m.group(3),'takes':m.group(4),'gives':m.group(5),'blurb':m.group(6)} for m in re.finditer(r'^\s+([A-Z_0-9]+)\("(\w+)", '+S+r', Kind\.(\w+), Kind\.(\w+), '+S,chain,re.M)}
flows=[]
tmpl=chain[chain.index('object ChainTemplates'):]
C=list(re.finditer(r'Chain\("([\w-]+)", '+S,tmpl))
for m,e in zip(C,[h.start() for h in C[1:]]+[len(tmpl)]):
    body=tmpl[m.end():min(e,m.end()+900)]; st=[ids[x] for x in re.findall(r'Step\(Block\.([A-Z_0-9]+)',body) if x in ids]
    if re.search('collage = true',body): st=['@collage']
    elif re.search('gif = true',body): st=['@gifmaker']
    elif re.search('combine = true',body): st=st+['combine']
    if m.group(1).startswith('voice-'): pass
    n=m.group(2).lower()
    if 'email' in n and 'signature' not in n and 'pull out' not in n: st.append('>email')
    if any(w in n for w in ('where i am','before-and-after','flipbook','email signature')): continue
    if st: flows.append({'name':m.group(2),'steps':st})
def T(s): return {'en':s,**tr.get(s,{})}
out={'tools':{r:{'name':T(t['name']),'blurb':T(t['blurb']),'keys':t['keys']} for r,t in tools.items()},'said':said,
 'blocks':{i:{**b,'title':T(b['title']),'blurb':T(b['blurb'])} for i,b in blocks.items()},'flows':[{'name':T(f['name']),'steps':f['steps']} for f in flows]}
json.dump(out,open('data/app.json','w'),ensure_ascii=False,indent=0)
print(len(tools),len(said),len(blocks),len(flows),sum(len(t['name'])==9 for t in out['tools'].values()),sum(len(f['name'])==9 for f in out['flows']))
print([r for r in said if r not in tools]); print([r for r in tools if r not in said])
