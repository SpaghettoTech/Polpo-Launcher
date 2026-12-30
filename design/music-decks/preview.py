import sys
from PIL import Image,ImageDraw,ImageChops
O=sys.argv[1]
def hexc(h): return tuple(int(h[i:i+2],16) for i in(0,2,4))
def mix(a,b,t): return tuple(round(x+(y-x)*t) for x,y in zip(a,b))
themes=[('101216','E8ECF2','74D2EE'),('F3EFE6','20242A','C2572B'),('1A2238','F2E9D8','F2B544')]
out=[]
for bg,tx,ac in themes:
    bg,tx,ac=map(hexc,(bg,tx,ac)); row=[]
    for n in('walk','table','speaker'):
        d=Image.open(f'{O}/{n}_d.png').convert('RGBA'); s=Image.open(f'{O}/{n}_s.png').convert('RGBA'); w,h=d.size; k=w/1.1
        body=mix(bg,tx,.24); c=Image.new('RGB',d.size,body); g=ImageDraw.Draw(c)
        R=lambda x0,y0,x1,y1,f:g.rectangle([(v+.05)*k for v in(x0,y0,x1,y1)],fill=f)
        C=lambda x,y,r,f:g.ellipse([(v+.05)*k for v in(x-r,y-r,x+r,y+r)],fill=f)
        if n=='walk':
            R(.068,.068,.932,.352,mix(bg,ac,.75)); R(.07,.40,.93,1.05,mix(bg,(0,0,0),.55)); R(.10,.47,.90,.98,mix(bg,tx,.34)); R(.135,.505,.865,.835,mix(ac,(255,255,255),.55)); R(.262,.644,.738,.776,mix(bg,(0,0,0),.5)); R(.07,1.11,.93,1.26,mix(bg,tx,.80))
        if n=='table': C(.43,.52,.415,(26,26,28)); C(.43,.52,.137,ac)
        if n=='speaker': C(.5,.5,.367,(240,240,240)); C(.5,.5,.346,body); C(.5,.5,.298,mix(bg,ac,.4))
        rgb=ImageChops.multiply(c,d.convert('RGB')); sr=Image.new('RGB',d.size); sr.paste(s.convert('RGB'),(0,0),s)
        rgb=ImageChops.add(rgb,sr); p=Image.new('RGB',d.size,bg); p.paste(rgb,(0,0),d.getchannel('A')); row.append(p)
    H=max(p.height for p in row); r=Image.new('RGB',(sum(p.width for p in row),H),bg); x=0
    for p in row: r.paste(p,(x,0)); x+=p.width
    out.append(r)
im=Image.new('RGB',(out[0].width,sum(r.height for r in out))); y=0
for r in out: im.paste(r,(0,y)); y+=r.height
im.save(f'{O}/preview.png')
