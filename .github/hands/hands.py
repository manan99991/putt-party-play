"""A phone driven one step at a time: takes N.py from the branch tenzy-hands-in, runs it, and puts what was said and the pictures on tenzy-hands-out."""
import subprocess as sp, time, os, io, re, sys, traceback, contextlib, xml.etree.ElementTree as ET
import uiautomator2 as u2
from PIL import Image
PKG='com.tenzy.toolkit'; IN='/tmp/in'; OUT='/tmp/out'
def adb(*a, t=120):
    r=sp.run(['adb',*a],capture_output=True,timeout=t); return (r.stdout+r.stderr).decode('utf8','replace')
def sh(c, t=120): return adb('shell',c,t=t)
d=None; now=''; n=0
def shot(name=''):
    global n; n+=1
    try: im=Image.open(io.BytesIO(sp.run(['adb','exec-out','screencap','-p'],capture_output=True,timeout=60).stdout)).convert('RGB')
    except Exception as e: print('no picture',e); return
    im.thumbnail((540,1300)); im.save(f'{OUT}/{now}/{n:03d}-{name}.jpg',quality=80)
def tree(): return ET.fromstring(d.dump_hierarchy(compressed=False))
def nodes():
    o=[]
    for e in tree().iter('node'):
        a=e.attrib; b=[int(x) for x in re.findall(r'-?\d+',a['bounds'])]
        o.append(dict(t=a.get('text',''),d=a.get('content-desc',''),c=a['class'].split('.')[-1],k=a['clickable']=='true',e=a['enabled']=='true',s=a['scrollable']=='true',ck=a.get('checked')=='true',b=b,p=a['package']))
    return o
def ui(show=True):
    s=[]
    for x in nodes():
        w=(x['t'] or '')+(('{'+x['d']+'}') if x['d'] and x['d']!=x['t'] else '')
        if w.strip() and x['p']!='com.android.systemui': s.append(w.replace('\n',' / ')+('' if x['e'] else ' (off)')+(' [x]' if x['ck'] else ''))
    r=' | '.join(s)
    if show: print(r[:6000])
    return r
def find(q,exact=False):
    q=q.lower(); hit=[]
    for x in nodes():
        for w in (x['t'],x['d']):
            if w and (w.lower()==q or (not exact and q in w.lower())): hit.append((w.lower()!=q,len(w),x)); break
    hit.sort(key=lambda h:(h[0],h[1])); return [h[2] for h in hit]
def has(q): return bool(find(q))
def wait(q,s=30):
    qs=[q] if isinstance(q,str) else q; end=time.time()+s
    while time.time()<end:
        r=ui(False).lower()
        for w in qs:
            if w.lower() in r: return w
        time.sleep(.7)
    print('WAITED IN VAIN for',qs); return None
def tap(q,i=0,s=12,scroll=True):
    end=time.time()+s; tries=0
    while time.time()<end:
        f=find(q)
        W,H=d.window_size()
        f=[x for x in f if x['b'][3]>x['b'][1] and x['b'][1]>=0 and x['b'][3]<=H+2]
        if len(f)>i:
            b=f[i]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(1.2); return True
        if scroll and tries<8: down()
        tries+=1; time.sleep(.4)
    print('COULD NOT TAP',q); return False
def down(p=.55): W,H=d.window_size(); d.swipe(W/2,H*.75,W/2,H*(.75-p),.25); time.sleep(.7)
def up(p=.55): W,H=d.window_size(); d.swipe(W/2,H*.3,W/2,H*(.3+p),.25); time.sleep(.7)
def typ(t,clear=False):
    e=d(focused=True)
    if clear and e.exists: e.clear_text()
    d.send_keys(t); time.sleep(.6)
def back(): d.press('back'); time.sleep(1)
def home(): d.press('home'); time.sleep(1)
def kill(): sh(f'am force-stop {PKG}'); time.sleep(.6)
def app(fresh=True):
    if fresh: kill()
    sh(f'monkey -p {PKG} -c android.intent.category.LAUNCHER 1'); time.sleep(4)
def put(*names, to='Download'):
    """Files onto the phone as if they had been saved there, and known to the phone's own lists."""
    for f in names:
        adb('push',f'{IN}/files/{f}',f'/sdcard/{to}/{f}',t=300)
    sh(f'content call --uri content://media --method scan_volume --arg external_primary'); time.sleep(2)
def ids(kind='images', like='%'):
    r=sh(f"content query --uri content://media/external/{kind} --projection _id:_display_name:mime_type"); return [(m[0],m[1],m[2]) for m in re.findall(r'_id=(\d+), _display_name=(.*?), mime_type=(\S+)',r)]
def uri(name):
    for k in ('images/media','video/media','audio/media','file'):
        for i,f,m in ids(k):
            if f==name: return f'content://media/external/{k}/{i}',m
    print('not on the phone:',name); return None,None
def share(names, mime=None, act=None):
    """Another app's Share sheet choosing Tenzy."""
    us=[uri(x) for x in names]; m=mime or (us[0][1] if len({u[1] for u in us})==1 else '*/*')
    if m in ('NULL','null'): m='*/*'
    many=len(us)>1; ex=','.join(u[0] for u in us)
    c=f"am start -a android.intent.action.{act or ('SEND_MULTIPLE' if many else 'SEND')} -t '{m}' --grant-read-uri-permission "
    c+= (f"--eua android.intent.extra.STREAM '{ex}'" if many else f"--eu android.intent.extra.STREAM '{us[0][0]}'")+f" -p {PKG}"
    print(sh(c).strip()[-300:]); time.sleep(4)
def view(name,mime=None):
    u,m=uri(name); print(sh(f"am start -a android.intent.action.VIEW -d '{u}' -t '{mime or m}' --grant-read-uri-permission -p {PKG}").strip()[-300:]); time.sleep(4)
def crashed(): 
    r=sh("logcat -d -b crash -v brief | tail -40"); print('CRASH LOG:',r[-2500:] if r.strip() else 'none'); sh('logcat -b crash -c')
def pull(path,name=None):
    """A file Tenzy made, to be opened and checked."""
    name=name or os.path.basename(path); r=sp.run(['adb','exec-out','run-as',PKG,'cat',path] if not path.startswith('/sdcard') else ['adb','exec-out','cat',path],capture_output=True,timeout=300).stdout
    open(f'{OUT}/{now}/{name}','wb').write(r); print('pulled',name,len(r))
def made(m=10): print(sh(f"run-as {PKG} find . -type f -mmin -{m} -size +0 | grep -v -E 'shared_prefs|databases|code_cache|mlkit|profile' | head -60"))
def git(*a,c=OUT): return sp.run(['git','-C',c,*a],capture_output=True,timeout=300)
# A real sharer (am can't pass on the right to read a file), a lighter phone, and shortcuts.
def light():
    global d
    sh('wm size 720x1600; wm density 280; settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0'); time.sleep(3); d=u2.connect()
J='''
import android.content.*; import android.net.Uri; import java.util.*; import java.lang.reflect.*;
public class Sh { public static void main(String[] a) throws Exception {
  // action mime uri...
  Intent i=new Intent("android.intent.action."+a[0]).setPackage("com.tenzy.toolkit"); i.setType(a[1]); i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_ACTIVITY_NEW_TASK);
  ArrayList<Uri> u=new ArrayList<>(); for(int k=2;k<a.length;k++) u.add(Uri.parse(a[k]));
  if(a[0].equals("VIEW")) i.setDataAndType(u.get(0),a[1]);
  else { if(u.size()==1) i.putExtra(Intent.EXTRA_STREAM,u.get(0)); else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM,u);
    ClipData c=ClipData.newRawUri("",u.get(0)); for(int k=1;k<u.size();k++) c.addItem(new ClipData.Item(u.get(k))); i.setClipData(c); }
  Object am=Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
  for(Method m: am.getClass().getMethods()) if(m.getName().equals("startActivityAsUserWithFeature")){ Class<?>[] p=m.getParameterTypes(); Object[] v=new Object[p.length]; int s=0;
    for(int k=0;k<p.length;k++){ if(p[k]==int.class) v[k]=0; else if(p[k]==String.class){ v[k]= s==0?"com.android.shell": s==2?a[1]:null; s++; } else if(p[k]==Intent.class) v[k]=i; else v[k]=null; }
    System.out.println("shared: "+m.invoke(am,v)); return; }
} }
'''
os.makedirs('/tmp/sh',exist_ok=True); open('/tmp/sh/Sh.java','w').write(J)
A=os.environ['ANDROID_HOME']; import glob
jar=sorted(glob.glob(A+'/platforms/*/android.jar'))[-1]; d8=sorted(glob.glob(A+'/build-tools/*/d8'))[-1]
def run(c): r=sp.run(c,shell=True,capture_output=True); return (r.stdout+r.stderr).decode()[-900:]
print(run(f'cd /tmp/sh && javac --release 11 -cp {jar} Sh.java 2>&1; {d8} --lib {jar} --output . Sh.class; ls')); print(adb('push','/tmp/sh/classes.dex','/data/local/tmp/sh.dex'))
def send(act,mime,us):
    return sh('CLASSPATH=/data/local/tmp/sh.dex app_process / Sh '+act+" '"+mime+"' "+' '.join(us)).strip()[-500:]
def share(names,mime=None,act=None):
    us=[uri(x) for x in names]; ms={u[1] for u in us}; m=mime or (us[0][1] if len(ms)==1 else (us[0][1].split('/')[0]+'/*' if len({x.split('/')[0] for x in ms})==1 else '*/*'))
    if m in ('NULL','null'): m='*/*'
    print(m,send(act or ('SEND_MULTIPLE' if len(us)>1 else 'SEND'),m,[u[0] for u in us])); time.sleep(4)
def view(name,mime=None): u,m=uri(name); print(send('VIEW',mime or m,[u])); time.sleep(4)
def go(q,name,t=5):
    app(); tap('What do you need'); typ(q); time.sleep(2); H=d.window_size()[1]
    f=[x for x in find(name) if x['b'][1]>H*.2]
    if not f: print('NOT OFFERED',q,name,ui(False)[:500]); return
    b=f[0]['b']; d.click((b[0]+b[2])/2,(b[1]+b[3])/2); time.sleep(t); shot(q[:12]); print('\n##',q); ui()
def deny():
    for w in ['Don’t allow',"Don't allow"]:
        if has(w): tap(w); return True
def T(names,label,tool,t=6):
    print('\n=====',label); kill(); share(names); time.sleep(5); tap(tool,s=60); time.sleep(t); shot(label); ui()
def last(ext,name,m=2):
    f=[x for x in sh(f'run-as {PKG} sh -c "find . -name \\"*.{ext}\\" -mmin -{m} | grep -v arrived"').split('\n') if x.strip()]; print(f[:6]); f and pull(f[-1].strip(),name)
def main():
    global d,now,n
    d=u2.connect(); light(); d.implicitly_wait(3); G=globals(); done=set(); start=time.time(); last=time.time()
    while time.time()-start<5.4*3600 and time.time()-last<70*60:
        git('pull','-q','--ff-only',c=IN)
        todo=sorted(f for f in os.listdir(IN) if re.fullmatch(r'\d+\.py',f) and f not in done)
        if not todo: time.sleep(4); continue
        f=todo[0]; done.add(f); now=f[:-3]; n=0; last=time.time()
        if os.path.exists(f'{OUT}/{now}/said.txt'): continue
        os.makedirs(f'{OUT}/{now}',exist_ok=True); b=io.StringIO()
        with contextlib.redirect_stdout(b):
            try: exec(open(f'{IN}/{f}').read(),G)
            except SystemExit: pass
            except Exception: traceback.print_exc(file=sys.stdout)
        open(f'{OUT}/{now}/said.txt','w').write(b.getvalue()+f'\n[{int(time.time()-last)} s]\n'); last=time.time()
        for i in range(5):
            git('add','-A'); git('commit','-qm',f'step {now}'); 
            if git('push','-q','origin','HEAD').returncode==0: break
            git('pull','-q','--rebase'); time.sleep(3)
        if 'STOP' in b.getvalue(): break
main()
