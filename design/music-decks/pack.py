"""Turns the renders into the pictures of the app: python pack.py RENDERS [DRAFTS]"""
import sys,os
from PIL import Image,ImageFilter
import numpy as np
dirs=sys.argv[1:]; out=os.path.join(os.path.dirname(os.path.abspath(__file__)),'..','..','android','app','src','main','res','drawable-nodpi')
def find(n):
    for d in dirs:
        if os.path.exists(f'{d}/{n}.png'): return f'{d}/{n}.png'
def soft(m,r,down):
    i=Image.fromarray(m.round().astype(np.uint8)).filter(ImageFilter.GaussianBlur(r)); d=round(down)
    o=np.zeros(m.shape,np.float32); o[d:]=np.asarray(i)[:m.shape[0]-d]; return o
total=0
for name in('walk','table','speaker','walkdown','arm','reel','tape','glass','cap','capw'):
    for m in 'ds':
        f=find(f'{name}_{m}')
        if not f: print('missing',name,m); continue
        a=np.asarray(Image.open(f).convert('RGBA')).astype(np.float32); h,w=a.shape[:2]
        if m=='s': # gloss: white, as strong as it is bright
            v=a[...,:3].mean(2)*a[...,3]/255; a=np.dstack([np.full((h,w,3),255.),v])
        elif name in('walk','table','speaker'):
            # The rendered shadow is wider than the picture: an even one, that ends inside it.
            solid=np.where((a[...,3]>=250)|(a[...,:3].max(2)>8),a[...,3],0)
            near=soft(solid,w*.004,w*.003)*.30; far=soft(solid,w*.012,w*.009)*.34
            shade=255-(255-near)*(255-far)/255; black=solid==0
            a[...,:3]=np.where(black[...,None],0,a[...,:3]); a[...,3]=np.maximum(solid,shade)
        elif name in('arm','cap','capw'):
            e=w*.16; y,x=np.mgrid[0:h,0:w]
            k=np.clip(np.minimum.reduce([x,y,w-1-x,h-1-y])/e,0,1); k=k*k*(3-2*k)
            a[...,3]=np.where(a[...,3]<250,a[...,3]*k,a[...,3])
        p=f'{out}/deck_{name}_{m}.webp'; Image.fromarray(a.round().astype(np.uint8),'RGBA').save(p,quality=90,alpha_quality=90,method=6); total+=os.path.getsize(p)
print('KB',total//1024)
