"""Builds Polpo Launcher's own skeleton fonts: Mall (1990s marker), Comic (hand-lettered
capitals; lower case is a smaller capital) and Panel (engraved equipment labels).
Every glyph is a skeleton of lines and corner curves, inked with a round pen.
Usage: python make_mall.py android/app/src/main/res/font"""
import sys, math, random
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
OUT = sys.argv[1]
CAP, XH, DESC, SL = 700, 530, -200, math.tan(math.radians(5))
O = "M.5 1 C1 1 1 .5 C1 0 .5 0 C0 0 0 .5 C0 1 .5 1 Z "
SIX = "M.84 1 C0 .86 0 .32 C0 0 .5 0 C1 0 1 .31 C1 .61 .52 .61 C.1 .61 0 .34"
U = {  # cap-height glyphs: width, skeleton
"A":(.80,"M0 0 L.5 1 L1 0 M.19 .32 L.81 .32"),"B":(.66,"M.5 .54 C.92 .54 .92 .77 C.92 1 .5 1 L0 1 L0 0 L.5 0 C1 0 1 .27 C1 .54 .5 .54 L0 .54"),
"C":(.72,"M1 .8 C.9 1 .54 1 C0 1 0 .5 C0 0 .54 0 C.9 0 1 .2"),"D":(.74,"M0 0 L0 1 L.38 1 C1 1 1 .5 C1 0 .38 0 L0 0"),
"E":(.58,"M1 1 L0 1 L0 0 L1 0 M0 .52 L.82 .52"),"F":(.56,"M1 1 L0 1 L0 0 M0 .5 L.82 .5"),
"G":(.76,"M.96 .82 C.88 1 .53 1 C0 1 0 .5 C0 0 .53 0 C1 0 1 .43 L.58 .43"),"H":(.70,"M0 0 L0 1 M1 0 L1 1 M0 .52 L1 .52"),
"I":(0,"M0 0 L0 1"),"J":(.54,"M1 1 L1 .32 C1 0 .5 0 C.06 0 0 .26"),"K":(.68,"M0 0 L0 1 M.96 1 L0 .4 M.3 .6 L1 0"),
"L":(.54,"M0 1 L0 0 L1 0"),"M":(.86,"M0 0 L0 1 L.5 .3 L1 1 L1 0"),"N":(.72,"M0 0 L0 1 L1 0 L1 1"),
"O":(.80,O),"P":(.64,"M0 0 L0 1 L.48 1 C1 1 1 .72 C1 .44 .48 .44 L0 .44"),"Q":(.80,O+"M.6 .32 L1 -.03"),
"R":(.66,"M0 0 L0 1 L.48 1 C1 1 1 .73 C1 .46 .48 .46 L0 .46 M.5 .46 L1 0"),
"S":(.60,"M.94 .84 C.82 1 .5 1 C.04 1 .04 .76 C.04 .57 .5 .52 C1 .465 1 .26 C1 0 .48 0 C.12 0 0 .17"),
"T":(.68,"M0 1 L1 1 M.5 1 L.5 0"),"U":(.70,"M0 1 L0 .38 C0 0 .5 0 C1 0 1 .38 L1 1"),"V":(.76,"M0 1 L.5 0 L1 1"),
"W":(1.08,"M0 1 L.24 0 L.5 .8 L.76 0 L1 1"),"X":(.70,"M0 1 L1 0 M1 1 L0 0"),"Y":(.72,"M0 1 L.5 .46 L1 1 M.5 .46 L.5 0"),
"Z":(.64,"M0 1 L1 1 L0 0 L1 0"),
"0":(.62,O),"1":(.34,"M0 .74 L.75 1 L.75 0"),"2":(.62,"M0 .76 C.02 1 .5 1 C.98 1 .98 .73 C.98 .55 .62 .36 L0 0 L1 0"),
"3":(.60,"M.04 .88 C.2 1 .48 1 C.95 1 .95 .77 C.95 .55 .4 .55 M.4 .55 C1 .55 1 .28 C1 0 .46 0 C.12 0 0 .15"),
"4":(.66,"M.74 0 L.74 1 L0 .28 L1 .28"),"5":(.60,"M.92 1 L.14 1 L.07 .55 C.26 .65 .5 .65 C1 .65 1 .33 C1 0 .46 0 C.12 0 0 .14"),
"6":(.62,SIX),"7":(.60,"M0 1 L1 1 L.32 0"),"8":(.62,"M.5 1 C.94 1 .94 .775 C.94 .55 .5 .55 C.06 .55 .06 .775 C.06 1 .5 1 Z M.5 .55 C1 .55 1 .275 C1 0 .5 0 C0 0 0 .275 C0 .55 .5 .55 Z"),
"!":(0,"M0 1 L0 .36 D0 0"),"?":(.54,"M0 .8 C.02 1 .5 1 C1 1 1 .74 C1 .56 .5 .5 L.5 .32 D.5 0"),
"/":(.50,"M0 -.1 L1 1.08"),"\\":(.50,"M0 1.08 L1 -.1"),"|":(0,"M0 1.12 L0 -.2"),"(":(.24,"M1 1.1 C0 .9 0 .45 C0 0 1 -.2"),")":(.24,"M0 1.1 C1 .9 1 .45 C1 0 0 -.2"),
"[":(.24,"M1 1.1 L0 1.1 L0 -.2 L1 -.2"),"]":(.24,"M0 1.1 L1 1.1 L1 -.2 L0 -.2"),
"{":(.32,"M1 1.1 C.4 1.1 .4 .9 L.4 .62 C.4 .45 0 .45 M0 .45 C.4 .45 .4 .28 L.4 0 C.4 -.2 1 -.2"),"}":(.32,"M0 1.1 C.6 1.1 .6 .9 L.6 .62 C.6 .45 1 .45 M1 .45 C.6 .45 .6 .28 L.6 0 C.6 -.2 0 -.2"),
"+":(.56,"M0 .42 L1 .42 M.5 .78 L.5 .06"),"-":(.42,"M0 .42 L1 .42"),"−":(.56,"M0 .42 L1 .42"),"–":(.6,"M0 .42 L1 .42"),"—":(.95,"M0 .42 L1 .42"),"=":(.56,"M0 .59 L1 .59 M0 .25 L1 .25"),
"_":(.60,"M0 -.12 L1 -.12"),"<":(.50,"M1 .8 L0 .42 L1 .04"),">":(.50,"M0 .8 L1 .42 L0 .04"),"~":(.60,"M0 .36 C.05 .54 .27 .54 C.42 .54 .52 .42 C.62 .3 .75 .3 C.95 .3 1 .48"),
"^":(.50,"M0 .66 L.5 1 L1 .66"),"*":(.46,"M.5 1.02 L.5 .52 M.05 .9 L.95 .64 M.95 .9 L.05 .64"),"#":(.70,"M.34 1 L.2 0 M.8 1 L.66 0 M.04 .68 L1 .68 M0 .32 L.96 .32"),
"%":(.86,"M.86 1 L.14 0 M.2 1 C.4 1 .4 .79 C.4 .58 .2 .58 C0 .58 0 .79 C0 1 .2 1 Z M.8 .42 C1 .42 1 .21 C1 0 .8 0 C.6 0 .6 .21 C.6 .42 .8 .42 Z"),
"$":(.60,"M.94 .8 C.82 .92 .5 .92 C.04 .92 .04 .72 C.04 .56 .5 .5 C1 .45 1 .28 C1 .08 .48 .08 C.12 .08 0 .22 M.5 1.1 L.5 -.1"),
"&":(.78,"M1 .46 C.92 0 .42 0 C0 0 0 .27 C0 .45 .38 .56 C.7 .68 .7 .84 C.7 1 .44 1 C.18 1 .18 .8 C.18 .66 .4 .44 L1 0"),
"@":(.92,"M.68 .62 C.62 .68 .5 .68 C.28 .68 .28 .43 C.28 .2 .46 .2 C.68 .2 .7 .5 M.7 .68 L.7 .34 C.7 .2 .84 .2 C1 .2 1 .5 C1 1 .52 1 C0 1 0 .45 C0 -.08 .52 -.08 C.72 -.08 .86 0"),
"'":(0,"M0 1.02 L0 .76"),'"':(.24,"M0 1.02 L0 .76 M1 1.02 L1 .76"),"`":(.2,"M0 1.05 L1 .86"),"´":(.2,"M1 1.05 L0 .86"),"’":(.06,"M1 1.02 L0 .78"),"‘":(.06,"M0 1.02 L1 .78"),
"“":(.30,"M0 1.02 L.2 .78 M.8 1.02 L1 .78"),"”":(.30,"M.2 1.02 L0 .78 M1 1.02 L.8 .78"),
".":(0,"D0 0"),":":(0,"D0 0 D0 .62"),",":(.08,"M1 .02 L0 -.17"),";":(.08,"M1 .02 L0 -.17 D1 .62"),"…":(.62,"D0 0 D.5 0 D1 0"),"·":(0,"D0 .42"),"•":(.12,"B.5 .42"),"●":(.42,"K.5 .42"),
"°":(.36,"M.5 1.04 C1 1.04 1 .82 C1 .6 .5 .6 C0 .6 0 .82 C0 1.04 .5 1.04 Z"),"×":(.44,"M0 .72 L1 .12 M1 .72 L0 .12"),"÷":(.54,"M0 .42 L1 .42 D.5 .8 D.5 .04"),"±":(.54,"M0 .5 L1 .5 M.5 .84 L.5 .18 M0 -.02 L1 -.02"),
"→":(.76,"M0 .42 L1 .42 M.62 .74 L1 .42 L.62 .1"),"←":(.76,"M1 .42 L0 .42 M.38 .74 L0 .42 L.38 .1"),"↑":(.54,"M.5 0 L.5 .92 M0 .56 L.5 .92 L1 .56"),"↓":(.54,"M.5 .92 L.5 0 M0 .36 L.5 0 L1 .36"),
"›":(.26,"M0 .72 L1 .42 L0 .12"),"‹":(.26,"M1 .72 L0 .42 L1 .12"),"«":(.5,"M.45 .72 L0 .42 L.45 .12 M1 .72 L.55 .42 L1 .12"),"»":(.5,"M0 .72 L.45 .42 L0 .12 M.55 .72 L1 .42 L.55 .12"),"❯":(.34,"M0 .86 L1 .42 L0 -.02"),"❮":(.34,"M1 .86 L0 .42 L1 -.02"),
"✓":(.66,"M0 .4 L.36 .04 L1 .84"),"✕":(.60,"M0 .84 L1 0 M1 .84 L0 0"),"✗":(.60,"M0 .84 L1 0 M1 .84 L0 0"),"≡":(.62,"M0 .76 L1 .76 M0 .42 L1 .42 M0 .08 L1 .08"),"☰":(.66,"M0 .76 L1 .76 M0 .42 L1 .42 M0 .08 L1 .08"),"⋮":(0,"D0 .1 D0 .42 D0 .74"),
"€":(.70,"M1 .84 C.9 1 .62 1 C.16 1 .16 .5 C.16 0 .62 0 C.9 0 1 .16 M0 .6 L.74 .6 M0 .38 L.7 .38"),
}
U["9"] = (.62, " ".join(p if not any(ch.isdigit() for ch in p) else p for p in SIX.split()))
BOWL = O
L = {  # x-height glyphs: y 1 = x-height, 2 = ascender, -1 = descender
"a":(.62,BOWL+"M1 1 L1 0"),"b":(.62,"M0 2 L0 0 "+BOWL),"c":(.56,"M1 .8 C.9 1 .54 1 C0 1 0 .5 C0 0 .54 0 C.9 0 1 .2"),"d":(.62,"M1 2 L1 0 "+BOWL),
"e":(.62,"M.03 .5 L1 .5 C1 1 .51 1 C0 1 0 .5 C0 0 .53 0 C.84 0 .96 .18"),"f":(.42,"M1 1.98 C.36 2.06 .36 1.5 L.36 0 M0 1 L.92 1"),
"g":(.62,BOWL+"M1 1 L1 -.3 C1 -1 .5 -1 C.16 -1 .05 -.72"),"h":(.58,"M0 2 L0 0 M0 .52 C.02 1 .52 1 C1 1 1 .55 L1 0"),"i":(0,"M0 1 L0 0 D0 1.75"),"ı":(0,"M0 1 L0 0"),
"j":(.24,"M1 1 L1 -.4 C1 -1 0 -1 D1 1.75"),"k":(.56,"M0 2 L0 0 M.92 1 L0 .36 M.32 .6 L1 0"),"l":(0,"M0 2 L0 0"),
"m":(.94,"M0 1 L0 0 M0 .52 C.02 1 .26 1 C.5 1 .5 .58 L.5 0 M.5 .55 C.52 1 .76 1 C1 1 1 .58 L1 0"),"n":(.58,"M0 1 L0 0 M0 .52 C.02 1 .52 1 C1 1 1 .55 L1 0"),
"o":(.62,O),"p":(.62,"M0 1 L0 -1 "+BOWL),"q":(.62,"M1 1 L1 -1 "+BOWL),"r":(.40,"M0 1 L0 0 M0 .46 C.05 1 .72 1 L1 .97"),
"s":(.52,"M.92 .86 C.8 1 .5 1 C.06 1 .06 .76 C.06 .56 .5 .51 C1 .45 1 .25 C1 0 .47 0 C.12 0 0 .15"),"t":(.42,"M.38 1.6 L.38 .42 C.38 -.04 1 .02 M0 1 L.94 1"),
"u":(.58,"M0 1 L0 .45 C0 0 .5 0 C1 0 1 .48 M1 1 L1 0"),"v":(.60,"M0 1 L.5 0 L1 1"),"w":(.92,"M0 1 L.25 0 L.5 .85 L.75 0 L1 1"),"x":(.56,"M0 1 L1 0 M1 1 L0 0"),
"y":(.60,"M0 1 L.52 0 M1 1 L.28 -1"),"z":(.54,"M0 1 L1 1 L0 0 L1 0"),
}
ACC = {"grave":"M-90 1 L70 -1","acute":"M90 1 L-70 -1","circ":"M-120 -1 L0 1 L120 -1","tilde":"M-125 -.6 C-100 .9 -50 .5 L50 -.5 C100 -.9 125 .6","dier":"D-95 0 D95 0","ring":"M0 1.3 C85 1.3 85 0 C85 -1.3 0 -1.3 C-85 -1.3 -85 0 C-85 1.3 0 1.3 Z"}

def parse(s):
    out, i = [], 0
    toks = s.replace("M"," M ").replace("L"," L ").replace("C"," C ").replace("Z"," Z ").replace("D"," D ").replace("B"," B ").replace("K"," K ").split()
    while i < len(toks):
        c = toks[i]; n = {"M":2,"L":2,"C":4,"Z":0,"D":2,"B":2,"K":2}[c]
        out.append((c, [float(v) for v in toks[i+1:i+1+n]])); i += 1 + n
    return out

def contours(cmds, mx, my, s):
    """Skeleton to inked polygons, all wound the same way (holes reversed)."""
    polys, path, r = [], [], s / 2
    def flush(closed=False):
        nonlocal path
        if len(path) > 1: polys.extend(ink(path, r, closed))
        path = path[-1:]
    def disc(x, y, q): polys.append([(x + q*math.cos(-a*math.pi/12), y + q*math.sin(-a*math.pi/12)) for a in range(24)])
    for c, a in cmds:
        if c == "M": flush(); path = [(mx(a[0]), my(a[1]))]
        elif c == "L": path.append((mx(a[0]), my(a[1])))
        elif c == "C":
            p0 = path[-1]; k = (mx(a[0]), my(a[1])); p1 = (mx(a[2]), my(a[3])); K = .60
            c0 = tuple(p0[i] + (k[i]-p0[i])*K for i in (0,1)); c1 = tuple(p1[i] + (k[i]-p1[i])*K for i in (0,1))
            for j in range(1, 13):
                t = j/12; u = 1-t
                path.append(tuple(u**3*p0[i]+3*u*u*t*c0[i]+3*u*t*t*c1[i]+t**3*p1[i] for i in (0,1)))
        elif c == "Z": flush(True); path = []
        else:
            flush(); path = []; disc(mx(a[0]), my(a[1]), {"D": s*.62, "B": s*.62+38, "K": s*.3+190}[c])
    flush(); return polys

def ink(p, r, closed):
    q = [p[0]]
    for pt in p[1:]:
        if math.dist(pt, q[-1]) > .5: q.append(pt)
    p = q
    if len(p) < 2: return []
    def nrm(a, b):
        d = math.dist(a, b); return (-(b[1]-a[1])/d, (b[0]-a[0])/d)
    if closed:
        if math.dist(p[0], p[-1]) < 1: p = p[:-1]
        n = len(p); left, right = [], []
        for i in range(n):
            a = nrm(p[i-1], p[i]); b = nrm(p[i], p[(i+1) % n]); m = (a[0]+b[0], a[1]+b[1]); d = math.hypot(*m) or 1
            m = (m[0]/d, m[1]/d)
            left.append((p[i][0]+m[0]*r, p[i][1]+m[1]*r)); right.append((p[i][0]-m[0]*r, p[i][1]-m[1]*r))
        def area(z): return sum(z[i][0]*z[(i+1)%n][1]-z[(i+1)%n][0]*z[i][1] for i in range(n))
        outer, inner = (left, right) if abs(area(left)) > abs(area(right)) else (right, left)
        if area(outer) > 0: outer = outer[::-1]
        if area(inner) < 0: inner = inner[::-1]
        return [outer, inner]
    runs, cur = [], [p[0]]                      # split at sharp corners: round joins
    for i in range(1, len(p)):
        cur.append(p[i])
        if i < len(p)-1:
            a, b = nrm(p[i-1], p[i]), nrm(p[i], p[i+1])
            if a[0]*b[0]+a[1]*b[1] < math.cos(math.radians(32)): runs.append(cur); cur = [p[i]]
    runs.append(cur); res = []
    for q in runs:
        L_, R_ = [], []
        for i in range(len(q)):
            ns = ([nrm(q[i-1], q[i])] if i else []) + ([nrm(q[i], q[i+1])] if i < len(q)-1 else [])
            m = (sum(v[0] for v in ns), sum(v[1] for v in ns)); d = math.hypot(*m); m = (m[0]/d, m[1]/d)
            L_.append((q[i][0]+m[0]*r, q[i][1]+m[1]*r)); R_.append((q[i][0]-m[0]*r, q[i][1]-m[1]*r))
        def cap(c, frm):
            a0 = math.atan2(frm[1]-c[1], frm[0]-c[0]); return [(c[0]+r*math.cos(a0-k*math.pi/8), c[1]+r*math.sin(a0-k*math.pi/8)) for k in range(1, 8)]
        res.append(L_ + cap(q[-1], L_[-1]) + R_[::-1] + cap(q[0], R_[0]))
    return res

def build(path, family, style, weight, s, slant=5, ws=1.0, caps=0.0, wobble=0.0):
    SL = math.tan(math.radians(slant)); rnd = random.Random(7)
    names, cmap, gl, met = [".notdef"], {}, {}, {}
    side = 62 - s*.12
    def pen_of(polys):
        pen = TTGlyphPen(None)
        if wobble:
            # Every letter leans, grows and sits a little differently.
            a, k, dy = (rnd.uniform(-1, 1) * wobble for _ in range(3))
            polys = [[(x + y*a*.022, y*(1 + k*.018) + dy*7 + x*a*.012) for x, y in q] for q in polys]
        for q in polys:
            pts = [(round(x + y*SL), round(y)) for x, y in q]
            pts = [pt for i, pt in enumerate(pts) if pt != pts[i-1]]
            if len(pts) < 3: continue
            pen.moveTo(pts[0]); [pen.lineTo(z) for z in pts[1:]]; pen.closePath()
        return pen.glyph()
    def upper(w, sk, tab=None, H=CAP):
        w = w*ws*H/CAP
        W = w*CAP - (s-84)*.25 if w else 0
        W = max(W, w*CAP*.8); adv = W + s + 2*side; x0 = side + s/2
        if tab: x0 += (tab-adv)/2; adv = tab
        return contours(parse(sk), lambda x: x0 + x*W, lambda y: s/2 + y*(H-s), s), adv, x0 + W/2
    def lower(w, sk):
        w = w*ws
        W = w*CAP - (s-84)*.2 if w else 0; adv = W + s + 2*side; x0 = side + s/2
        def my(y):
            if y < 0: return s/2 + (-y)*(DESC + s/2 - s/2)
            if y <= 1: return s/2 + y*(XH-s)
            return XH - s/2 + (y-1)*(CAP+25-XH)
        return contours(parse(sk), lambda x: x0 + x*W, my, s), adv, x0 + W/2
    def add(ch, polys, adv):
        n = f"uni{ord(ch):04X}"; names.append(n); cmap[ord(ch)] = n; gl[n] = pen_of(polys); met[n] = round(adv)
    tab = .62*ws*CAP + s + 2*side
    for ch, (w, sk) in U.items():
        if ch == "9":
            polys, adv, _ = upper(.62, SIX, tab)
            polys = [[(adv-x, CAP-y) for x, y in q] for q in polys]
        else: polys, adv, _ = upper(w, sk, tab if ch.isdigit() else None)
        add(ch, polys, adv)
    def small(ch):
        if caps: return upper(*U["I" if ch == "ı" else ch.upper()], H=CAP*caps)
        return lower(*L[ch])
    low = CAP*caps if caps else XH
    for ch, (w, sk) in L.items():
        polys, adv, _ = small(ch); add(ch, polys, adv)
    marks = [("àèìòùÀÈÌÒÙ","aeiouAEIOU","grave"),("áéíóúýÁÉÍÓÚ","aeiouyAEIOU","acute"),("âêîôûÂÊÎÔÛ","aeiouAEIOU","circ"),("äëïöüÄËÏÖÜ","aeiouAEIOU","dier"),("ãñõÃÑÕ","anoANO","tilde"),("åÅ","aA","ring")]
    for chars, bases, m in marks:
        for ch, b in zip(chars, bases):
            up = b.isupper(); polys, adv, cx = upper(*U[b]) if up else small("ı" if b == "i" else b)
            cy = (CAP if up else low) + 70 + s*.4; ms = s*.82 if not up else s*.72
            half = 62 if not up else 45
            polys = polys + contours(parse(ACC[m]), lambda x: cx + x, lambda y: cy + y*half, ms); add(ch, polys, adv)
    for ch, b in (("ç","c"),("Ç","C")):
        polys, adv, cx = upper(*U[b]) if b == "C" else small(b)
        add(ch, polys + contours(parse("M20 0 L-30 -1"), lambda x: cx+x, lambda y: -10+y*110, s*.8), adv)
    names.append("space"); cmap[32] = cmap[0xA0] = "space"; gl["space"] = TTGlyphPen(None).glyph(); met["space"] = 300
    polys, adv, _ = upper(.6, "M0 0 L0 1 L1 1 L1 0 L0 0"); gl[".notdef"] = pen_of(polys); met[".notdef"] = round(adv)
    fb = FontBuilder(1000, isTTF=True); fb.setupGlyphOrder(names); fb.setupCharacterMap(cmap); fb.setupGlyf(gl)
    g = fb.font["glyf"]
    # Overlapping strokes: tell the rasteriser to join them.
    for n in names:
        if g[n].numberOfContours > 0: g[n].flags[0] |= 0x40
    fb.setupHorizontalMetrics({n: (met[n], getattr(g[n], "xMin", 0) or 0) for n in names})
    fb.setupHorizontalHeader(ascent=960, descent=-250)
    fb.setupNameTable({"familyName":family,"styleName":style,"fullName":family+" "+style,"psName":family.replace(" ","")+"-"+style})
    fb.setupOS2(sTypoAscender=960, sTypoDescender=-250, usWinAscent=960, usWinDescent=250, usWeightClass=weight, sCapHeight=CAP, sxHeight=round(low))
    fb.setupPost(); fb.save(path)
XML = '''<?xml version="1.0" encoding="utf-8"?>
<!-- Polpo Launcher's own font, see scratch/lcd_fonts/make_mall.py -->
<font-family xmlns:android="http://schemas.android.com/apk/res/android">
    <font android:font="@font/%s_regular" android:fontStyle="normal" android:fontWeight="400" />
    <font android:font="@font/%s_bold" android:fontStyle="normal" android:fontWeight="700" />
</font-family>
'''
for name, family, thin, thick, kw in (
        ("retro_mall", "FL Mall", 98, 138, {}),
        ("skin_comic", "FL Comic", 96, 146, dict(slant=6, ws=.86, caps=.84, wobble=1.0)),
        ("skin_panel", "FL Panel", 80, 118, dict(slant=0, ws=.84))):
    build(f"{OUT}/{name}_regular.ttf", family, "Regular", 400, thin, **kw)
    build(f"{OUT}/{name}_bold.ttf", family, "Bold", 700, thick, **kw)
    open(f"{OUT}/{name}.xml", "w").write(XML % (name, name))
