# Grade: neutral blacks, soft foreground, quiet foot. Writes the wallpapers.
import numpy as np
from PIL import Image
from scipy.ndimage import gaussian_filter as G
D='../android/app/src/main/res/drawable-nodpi/'
o=Image.new('RGB',(1620,1200)); rng=np.random.default_rng(1)
for i,(n,base) in enumerate((('violet','0A0B11'),('ember','0B0A09'),('acid','090C0B'))):
    a=np.asarray(Image.open(f'city/cy_{n}.png').convert('RGB'))/255.; H,W,_=a.shape
    b=np.array([int(base[k:k+2],16)/255 for k in (0,2,4)])
    lum=a.mean(2,keepdims=True); a=lum+(a-lum)*(.62+.38*np.clip(lum*2.2,0,1))
    y=np.linspace(0,1,H)[:,None,None]; out=np.zeros_like(a); tot=0
    lv=[0,3,8,18]; B=[a]+[np.stack([G(a[...,c]**2.2,s)**(1/2.2) for c in range(3)],2) for s in lv[1:]]
    t=np.clip((y-.44)/.42,0,1)*3
    for k in range(4): out+=B[k]*np.clip(1-np.abs(t-k),0,1)
    glow=np.stack([G(a[...,c]**2.2,26) for c in range(3)],2)**(1/2.2)
    out=1-(1-out)*(1-glow*.10)
    fade=.60-.30*np.clip((y-.55)/.45,0,1); out=b+(out-b)*fade
    out=np.clip(out+rng.normal(size=(H,W,1))*.004,0,1); im=Image.fromarray((out*255+.5).astype('uint8'))
    im.save(D+f'cy_{n}.webp',quality=80,method=6); o.paste(im.resize((540,1200)),(540*i,0))
o.save('city/s.png')
