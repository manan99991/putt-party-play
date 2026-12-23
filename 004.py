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
kill(); share(["IMG_2041.jpg","IMG_2042.jpg","IMG_2043.jpg","IMG_2044.jpg"]); wait("receipt",20); shot("s2"); ui(); down(.5); shot("s2b"); ui()
