# Materials of the Paper and Glass themes, drawn from nothing with numpy.
import numpy as np, sys
from PIL import Image, ImageDraw
from scipy.ndimage import gaussian_filter as G, gaussian_filter1d as G1
rng=np.random.default_rng(7)
def save(n,a,**k):
    Image.fromarray(np.clip(a*255+.5,0,255).astype('uint8')).save(f'out/{n}.webp',method=6,**k)
def grain(h,w,wrap='wrap'):
    n=np.zeros((h,w))
    for s,k in ((.7,.5),(1.6,.8),(5,.7),(26,.9)):
        q=G(rng.normal(size=(h,w)),s,mode=wrap); n+=k*q/q.std()
    # fibres
    im=Image.new('L',(w*2,h*2)); d=ImageDraw.Draw(im)
    for _ in range(w*h//900):
        x,y=rng.uniform(0,w*2),rng.uniform(0,h*2); t=rng.uniform(0,6.28); L=rng.uniform(8,30); b=rng.uniform(-.5,.5)
        p=[(x+np.cos(t+b*i/6)*L*i/6,y+np.sin(t+b*i/6)*L*i/6) for i in range(7)]; d.line(p,fill=int(rng.uniform(60,255)),width=1)
    f=np.asarray(im.resize((w,h),Image.LANCZOS))/255.
    return n/n.std()*.8+f*2.2
def emboss(n): # light from the top left
    return (np.roll(n,1,0)-np.roll(n,-1,0)+np.roll(n,1,1)-np.roll(n,-1,1))
# tile: black or white with little alpha
g=grain(256,256); e=emboss(g); v=e/e.std()*.020+(g-g.mean())/g.std()*.012
t=np.zeros((256,256,4)); t[...,:3]=(v>0)[...,None]; t[...,3]=np.clip(np.abs(v)*1.25,0,.14); save('pa_grain',t,lossless=False,quality=40,alpha_quality=40)
def rr(h,w,l,t,r,b,rad,ss=4):
    im=Image.new('L',(w*ss,h*ss)); ImageDraw.Draw(im).rounded_rectangle((l*ss,t*ss,r*ss-1,b*ss-1),rad*ss,fill=255)
    return np.asarray(im.resize((w,h),Image.BOX))/255.
def over(top,bot):
    a=top[...,3:]+bot[...,3:]*(1-top[...,3:]); rgb=(top[...,:3]*top[...,3:]+bot[...,:3]*bot[...,3:]*(1-top[...,3:]))/np.maximum(a,1e-6)
    return np.concatenate([rgb,a],2)
def solid(c,a): return np.concatenate([np.broadcast_to(np.array(c,float),a.shape+(3,)),a[...,None]],2)
# paper: shadow around a hole, lit upper edge. 5 px per dp, margins 3 2 3 5 dp
m=rr(360,360,15,10,345,335,8)
sh=np.clip(.50*np.roll(G(m,3),4,0)+.42*np.roll(G(m,9),10,0),0,.62)*(1-m)
edge=np.clip(m-np.roll(np.roll(m,5,0),2,1),0,1); low=np.clip(m-np.roll(np.roll(m,-5,0),-2,1),0,1)
save('pa_shadow',over(solid((1,1,1),edge*.55),over(solid((.25,.16,.08),low*.20),solid((.16,.11,.08),sh))),quality=85)
# disc, white, to be tinted; radius 48 of 120, centre 60 56
y,x=np.mgrid[0:120,0:120]; d=np.hypot(x-60,y-56); m=np.clip(48.5-d,0,1)
sh=np.clip(.55*np.roll(G(m,2),3,0)+.35*np.roll(G(m,5),6,0),0,.65)*(1-m)
g=grain(120,120); e=emboss(g); L=.955+e/e.std()*.016-.10*np.clip((d-44)/4,0,1)*(y>56)+.05*np.clip((d-44)/4,0,1)*(y<56)
s=np.stack([L]*3,2); save('pa_disc',over(np.concatenate([np.clip(s,0,1),m[...,None]],2),solid((.16,.11,.08),sh)),quality=88)
# torn edge 1080x54: mask of the coloured sheet, and the white core with shadow
def tear(w,base,amp):
    n=sum(k*G1(rng.normal(size=w),s,mode='wrap')*np.sqrt(s) for s,k in ((1.2,.55),(5,.9),(22,1.3),(70,1.1))); return base+n/n.std()*amp
y=np.arange(54)[:,None]; e1=tear(1080,22,3.2); e2=e1+6+np.abs(tear(1080,0,3.0))
a=np.clip(e1-y+.5,0,1); b=np.clip(e2-y+.5,0,1)
save('pa_tear_a',solid((1,1,1),a),quality=85)
sh=np.clip(.45*np.roll(G(b,2.2),3,0)+.25*np.roll(G(b,6),6,0),0,.6); sh[0:4]=sh[4]
g=grain(54,1080); core=.955+(emboss(g)/emboss(g).std())*.022
save('pa_tear_b',over(np.concatenate([np.clip(np.stack([core,core*.985,core*.955],2),0,1),b[...,None]],2),solid((.16,.11,.08),sh)),quality=85)
# paper-cut landscape
W,H=1080,2400; yy,xx=np.mgrid[0:H,0:W].astype(float)
def hexc(h): return np.array([int(h[i:i+2],16)/255 for i in (0,2,4)])
g=grain(H,W); e=emboss(g); tex=1+e/e.std()*.020+(g-g.mean())/g.std()*.010
def sheet(img,mask,col,depth=1.,grad=0.):
    sd=np.clip(.40*np.roll(G(mask,5*depth),int(5*depth),0)+.34*np.roll(G(mask,18*depth),int(16*depth),0),0,.6)
    sd=np.maximum(sd,.35*np.roll(G(mask,10*depth),-int(6*depth),0))
    img*= (1-sd*.62)[...,None]
    ed=np.clip(mask-np.roll(mask,3,0),0,1)*.35; ed[:4]=0
    c=hexc(col)[None,None]*(np.roll(tex,int(rng.integers(0,W)),1)*(1+grad*(yy/H-.5)))[...,None]
    return img*(1-mask[...,None])+np.clip(c+ed[...,None]*.5,0,1)*mask[...,None]
img=np.clip(hexc('F6EDDC')[None,None]*tex[...,None],0,1)
def hill(base,parts,rough=0):
    x=xx[0]; f=base+sum(a*np.sin(x/W*6.2832*k+p) for a,k,p in parts); return np.clip(f[None]*-1+yy+.5,0,1)
# rings of sky around the sun
cx,cy=700,1130
for r,c in ((1010,'F4E6CC'),(800,'F5DDBB'),(610,'F6D2A8'),(440,'F6C391')):
    wob=1+.014*np.sin(3*np.arctan2(yy-cy,xx-cx)+r); img=sheet(img,np.clip(r*wob-np.hypot(xx-cx,yy-cy)+.5,0,1),c,.8)
img=sheet(img,np.clip(255-np.hypot(xx-cx,yy-cy)+.5,0,1),'F08F62',1.2)
def cloud(x,y,s):
    m=np.zeros((H,W))
    for dx,dy,r in ((-1.5,.1,.62),(-.6,-.35,.85),(.45,-.15,.75),(1.35,.12,.55)): m=np.maximum(m,np.clip(r*s-np.hypot(xx-x-dx*s,yy-y-dy*s)+.5,0,1))
    box=np.clip(np.minimum(np.minimum(xx-(x-2.05*s),x+1.85*s-xx),np.minimum(yy-(y-.3*s),y+.55*s-yy))+.5,0,1)
    m=np.maximum(m,box*np.clip(np.where(xx<x-1.5*s,.62*s-np.hypot(xx-x+1.5*s,(yy-y-.1*s)),np.where(xx>x+1.35*s,.55*s-np.hypot(xx-x-1.35*s,yy-y-.12*s),9))+.5,0,1)); return m*np.clip(y+.55*s-yy+.5,0,1)
img=sheet(img,cloud(250,1010,105),'FFFAF0',1.1); img=sheet(img,cloud(900,1330,80),'FFFAF0',1.1)
for b,parts,c in ((1560,((70,1,.4),(34,2,1.2),(12,5,2)),'B9CFC4'),(1690,((80,1,2.6),(36,2,.3),(10,6,1)),'8FB5AC'),(1845,((74,1,4.4),(40,2,2.2),(9,7,.6)),'E9A98C'),(1985,((66,1,1.5),(36,2,4.0),(9,6,3)),'5E958F'),(2110,((60,1,3.6),(30,2,.6),(8,7,2)),'3A6D70'),(2235,((44,1,.2),(26,2,2.9),(8,5,1)),'264C57')):
    m=hill(b,parts)
    img=sheet(img,m,c,1.25)
img[:12]=img[12:24][::-1]; save('pa_bg',img,quality=82)
