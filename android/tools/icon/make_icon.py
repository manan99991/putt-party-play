# Draws every Android icon layer, the notification-free marks and the store pictures from the iPhone icon. Run in android/.
import numpy as np
from PIL import Image,ImageDraw,ImageFilter,ImageFont
SRC=__import__("sys").argv[1]     # the iPhone icon: ios/HandyTools/Assets.xcassets/AppIcon.appiconset/icon-1024.png
R='./'
res=R+'app/src/main/res/'
o=np.asarray(Image.open(SRC).convert('RGB')).astype(float)
S=4
BOLT=[(599,384),(409.5,599),(517,599),(445.5,819),(650.5,558),(548,558)]
def mask(size,scale,dx,dy):
    m=Image.new('L',(size*S,size*S),0);d=ImageDraw.Draw(m);f=lambda x,y:((x*scale+dx)*S,(y*scale+dy)*S)
    d.rounded_rectangle([f(271,261),f(753,384)],radius=30*scale*S,fill=255); d.polygon([f(*p) for p in BOLT],fill=255)
    return m.resize((size,size),Image.LANCZOS)
def blur(m,r): return np.asarray(m.filter(ImageFilter.GaussianBlur(r))).astype(float)/255
yy,xx=np.mgrid[0:1024,0:1024]; r=np.hypot(xx-512,yy-512)
near=blur(mask(1024,1,0,0),34)>0.004
prof=[]
for k in range(0,724,12):
    q=(r>=k)&(r<k+12)&~near
    prof.append((k+6,np.median(o[q],axis=0)) if q.sum()>30 else None)
P=[p for p in prof if p]; xs=np.array([p[0] for p in P]); ys=np.array([p[1] for p in P])
print('inner profile',P[0],P[1],P[-1])
def bg(size,scale,cx,cy):
    y,x=np.mgrid[0:size,0:size]; rr=np.hypot(x+.5-cx,y+.5-cy)/scale
    c=np.stack([np.interp(rr,xs,ys[:,i]) for i in range(3)],-1)
    # gentle rise to the middle where the mark hides the original
    c+= (np.clip(1-rr/xs[0],0,1)**2*6)[...,None]*np.array([.7,1,.3])
    rng=np.random.default_rng(1); c+=rng.random(c.shape[:2])[...,None]-.5
    return np.clip(c+.5,0,255).astype(np.uint8)
def smooth():
    global ys
    k=np.array([1,2,3,2,1])/9
    pad=np.vstack([ys[:1]]*2+[ys]+[ys[-1:]]*2); ys=np.stack([np.convolve(pad[:,i],k,'valid') for i in range(3)],-1)
smooth()
def fg(size,scale,dx,dy):
    m=mask(size,scale,dx,dy); a=np.asarray(m).astype(float)/255
    inner=blur(m,15*scale); t=np.clip((inner-.5)/.38,0,1)[...,None]
    col=np.array([200,255,64])*(1-t)+np.array([255,255,88])*t
    g1=blur(m,13*scale); g2=blur(m,34*scale)
    glow=np.clip(g1*.62+g2*.42,0,.85)
    gc=np.array([142,208,62])
    A=a+(1-a)*glow
    rgb=(col*a[...,None]+gc*((1-a)*glow)[...,None])/np.maximum(A,1e-4)[...,None]
    return Image.fromarray(np.dstack([np.clip(rgb,0,255),A*255]).astype(np.uint8),'RGBA')
def full(n):   # the square icon at n px
    s=n/1024; b=Image.fromarray(bg(n,s,n/2,n/2)).convert('RGBA'); b.alpha_composite(fg(n,s,0,0)); return b.convert('RGB')
if __name__=='__main__':
    for d,k in dict(mdpi=1,hdpi=1.5,xhdpi=2,xxhdpi=3,xxxhdpi=4).items():
        n=int(108*k); s=72*k/1024; off=18*k
        Image.fromarray(bg(n,s,n/2,n/2)).save(f'{res}mipmap-{d}/ic_launcher_background.png',optimize=True)
        fg(n,s,off,off).save(f'{res}mipmap-{d}/ic_launcher_foreground.png',optimize=True)
        m=mask(n,s,off,off); w=Image.new('RGBA',(n,n),(255,255,255,0)); w.putalpha(m); w.save(f'{res}mipmap-{d}/ic_launcher_monochrome.png',optimize=True)
        # the mark alone, for the launch screen and the app's own pages
        q=int(120*k); fg(q,q/760,-132*q/760,-160*q/760).save(f'{res}drawable-{d}/tenzy_mark.png',optimize=True) if __import__('os').makedirs(f'{res}drawable-{d}',exist_ok=True) is None else 0
    im=R+'fastlane/metadata/android/en-US/images/'
    full(512).save(im+'icon.png',optimize=True)
    # feature graphic
    W,H=1024,500; b=bg(1024,1,300,300)[50:550]
    y,x=np.mgrid[0:H,0:W]; rr=np.hypot(x-285,(y-250))
    base=np.stack([np.interp(rr*1.25,xs,ys[:,i]) for i in range(3)],-1)+(np.random.default_rng(2).random((H,W))-.5)[...,None]
    F=Image.fromarray(np.clip(base+.5,0,255).astype(np.uint8)).convert('RGBA')
    F.alpha_composite(fg(560,560/1024,0,0).crop((90,60,470,530)),(80,18))
    d=ImageDraw.Draw(F); N=res+'font/'
    f1=ImageFont.truetype(N+'nunito_extrabold.ttf' if __import__('os').path.exists(N+'nunito_extrabold.ttf') else N+'nunito_bold.ttf',132); f2=ImageFont.truetype(N+'nunito_bold.ttf',46)
    d.text((452,236),'Tenzy',font=f1,fill=(255,255,255),anchor='ls'); d.text((458,318),'The Everything App',font=f2,fill=(214,255,96),anchor='ls')
    F.convert('RGB').save(im+'featureGraphic.png',optimize=True)
    # look at it: masks, sizes, wallpapers, beside the iPhone's
    B=432; layers=Image.open(res+'mipmap-xxxhdpi/ic_launcher_background.png').convert('RGBA'); layers.alpha_composite(Image.open(res+'mipmap-xxxhdpi/ic_launcher_foreground.png')); v=layers.crop((72,72,360,360))
    def cut(im,shape):
        n=im.width; m=Image.new('L',(n*4,n*4),0); q=ImageDraw.Draw(m)
        if shape=='circle': q.ellipse([0,0,n*4,n*4],fill=255)
        elif shape=='rounded': q.rounded_rectangle([0,0,n*4,n*4],radius=n*4*.2237,fill=255)
        else:
            Y,X=np.mgrid[0:n*4,0:n*4]; m=Image.fromarray((((np.abs(X/(2*n)-1)**4+np.abs(Y/(2*n)-1)**4)<=1)*255).astype(np.uint8))
        z=im.convert('RGBA').copy(); z.putalpha(m.resize((n,n),Image.LANCZOS)); return z
    T=Image.new('RGB',(1500,860),(20,22,30)); q=ImageDraw.Draw(T)
    walls=[((228,234,242),(196,214,235)),((14,16,34),(50,28,78))]
    ios=Image.open(SRC).convert('RGB').resize((288,288),Image.LANCZOS); lab=ImageFont.truetype(N+'nunito_bold.ttf',22)
    for w,(c1,c2) in enumerate(walls):
        g=np.linspace(0,1,430)[:,None,None]*(np.array(c2)-np.array(c1))+np.array(c1); T.paste(Image.fromarray(np.repeat(g,1500,1).astype(np.uint8)),(0,w*430))
        ink=(20,20,30) if w==0 else (240,240,250)
        for i,(nm,ic) in enumerate([('Circle (Pixel)',cut(v,'circle')),('Squircle (Samsung)',cut(v,'squircle')),('Rounded square',cut(v,'rounded')),('iPhone',cut(ios,'rounded'))]):
            x0=40+i*365; T.paste(ic.resize((250,250),Image.LANCZOS),(x0,w*430+20),ic.resize((250,250),Image.LANCZOS)); q.text((x0,w*430+280),nm,font=lab,fill=ink)
            s=ic.resize((60*2,60*2),Image.LANCZOS); T.paste(s,(x0,w*430+305),s); s=ic.resize((60,60),Image.LANCZOS); T.paste(s,(x0+150,w*430+335),s)
    mo=Image.open(res+'mipmap-xxxhdpi/ic_launcher_monochrome.png').crop((72,72,360,360)); th=Image.new('RGBA',(288,288),(38,58,36,255)); tint=Image.new('RGBA',(288,288),(196,232,170,255)); tint.putalpha(mo.getchannel('A')); th.alpha_composite(tint); th=cut(th,'circle').resize((110,110),Image.LANCZOS); T.paste(th,(1380,730),th)
    __import__('os').makedirs('../docs/visual',exist_ok=True); T.save('../docs/visual/icon-1.0.25.png')
