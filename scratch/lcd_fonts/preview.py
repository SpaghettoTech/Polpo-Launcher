import sys
from PIL import Image,ImageDraw,ImageFont
im=Image.new("RGB",(1500,1080),"white");d=ImageDraw.Draw(im);y=8
T=["ABCDEFGHIJKLMNOPQRSTUVWXYZ 0123456789","abcdefghijklmnopqrstuvwxyz !?@#$%&*()[]","root@polpo:~  Perché così? È già lunedì, città","12:45 +18° ▸▾✓✕●○★▣▦◷∑⌖◔☰▤☼✎⠿♫→←↑↓↗⚙⚠⌫ \ue000\ue000"]
for n in ("pocket","chrono","backlit"):
    f=ImageFont.truetype(f"{sys.argv[1]}/lcd_{n}_face.ttf",40)
    for t in T: d.text((8,y),t,font=f,fill="black");y+=58
    d.text((8,y),T[2]+T[1],font=ImageFont.truetype(f"{sys.argv[1]}/lcd_{n}_face.ttf",28),fill="black");y+=54
    d.text((8,y),"Tuesday 22 December 2026 the quick brown fox",font=ImageFont.truetype(f"{sys.argv[1]}/lcd_{n}_face.ttf",24),fill="black");y+=56
im.save(sys.argv[2])
