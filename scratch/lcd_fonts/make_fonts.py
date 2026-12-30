"""Builds Polpo Launcher's own LCD fonts (res/font/lcd_*.ttf).
Pocket  : chunky console pixels (double-width stems)
Backlit : 5x7 character-LCD dots with visible gaps
Chrono  : Share Tech Mono (OFL) letters + real 7-segment digits, renamed as OFL asks
U+E000 is the "ghost" cell: every dot / segment switched on.
"""
import sys, os
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.pens.recordingPen import DecomposingRecordingPen
from fontTools.ttLib import TTFont

FONT = sys.argv[1]
COL = """00 00 00 00 00|00 00 5F 00 00|00 07 00 07 00|14 7F 14 7F 14|24 2A 7F 2A 12|23 13 08 64 62|36 49 56 20 50|00 00 07 00 00
00 1C 22 41 00|00 41 22 1C 00|2A 1C 7F 1C 2A|08 08 3E 08 08|00 A0 60 00 00|08 08 08 08 08|00 60 60 00 00|20 10 08 04 02
3E 51 49 45 3E|00 42 7F 40 00|42 61 51 49 46|21 41 45 4B 31|18 14 12 7F 10|27 45 45 45 39|3C 4A 49 49 30|01 71 09 05 03
36 49 49 49 36|06 49 49 29 1E|00 36 36 00 00|00 56 36 00 00|08 14 22 41 00|14 14 14 14 14|00 41 22 14 08|02 01 51 09 06
32 49 79 41 3E|7E 11 11 11 7E|7F 49 49 49 36|3E 41 41 41 22|7F 41 41 22 1C|7F 49 49 49 41|7F 09 09 09 01|3E 41 49 49 7A
7F 08 08 08 7F|00 41 7F 41 00|20 40 41 3F 01|7F 08 14 22 41|7F 40 40 40 40|7F 02 0C 02 7F|7F 04 08 10 7F|3E 41 41 41 3E
7F 09 09 09 06|3E 41 51 21 5E|7F 09 19 29 46|46 49 49 49 31|01 01 7F 01 01|3F 40 40 40 3F|1F 20 40 20 1F|3F 40 38 40 3F
63 14 08 14 63|07 08 70 08 07|61 51 49 45 43|00 7F 41 41 00|02 04 08 10 20|00 41 41 7F 00|04 02 01 02 04|40 40 40 40 40
00 01 02 04 00|20 54 54 54 78|7F 48 44 44 38|38 44 44 44 20|38 44 44 48 7F|38 54 54 54 18|08 7E 09 01 02|18 A4 A4 A4 7C
7F 08 04 04 78|00 44 7D 40 00|40 80 84 7D 00|7F 10 28 44 00|00 41 7F 40 00|7C 04 18 04 78|7C 08 04 04 78|38 44 44 44 38
FC 24 24 24 18|18 24 24 28 FC|7C 08 04 04 08|48 54 54 54 20|04 3F 44 40 20|3C 40 40 20 7C|1C 20 40 20 1C|3C 40 30 40 3C
44 28 10 28 44|1C A0 A0 A0 7C|44 64 54 4C 44|00 08 36 41 00|00 00 7F 00 00|00 41 36 08 00|10 08 08 10 08"""
cells = [c for line in COL.split("\n") for c in line.split("|")]
assert len(cells) == 95, len(cells)
G = {}
for i, c in enumerate(cells):
    G[32 + i] = {(x, y) for x, b in enumerate(c.split()) for y in range(8) if int(b, 16) >> y & 1}

DOTLESS = {(x, y) for x, b in enumerate("00 44 7C 40 00".split()) for y in range(8) if int(b, 16) >> y & 1}
ACC = {"grave": {(1, 0), (2, 1)}, "acute": {(3, 0), (2, 1)}, "circ": {(2, 0), (1, 1), (3, 1)},
       "tilde": {(1, 0), (2, 0), (2, 1), (3, 1)}, "dier": {(1, 0), (3, 0)}, "ring": {(2, 0), (1, 0), (1, 1), (2, 1)}}
def acc(chars, bases, name):
    for ch, b in zip(chars, bases):
        base = DOTLESS if b == "i" else G[ord(b)]
        up = 3 if b.isupper() else 0
        G[ord(ch)] = set(base) | {(x, y - up) for x, y in ACC[name]}
acc("àèìòùÀÈÌÒÙ", "aeiouAEIOU", "grave"); acc("áéíóúýÁÉÍÓÚ", "aeiouyAEIOU", "acute")
acc("âêîôûÂÊÎÔÛ", "aeiouAEIOU", "circ"); acc("äëïöüÄËÏÖÜ", "aeiouAEIOU", "dier")
acc("ãñõÃÑÕ", "anoANO", "tilde"); acc("åÅ", "aA", "ring")
G[ord("ç")] = G[ord("c")] | {(2, 7)}; G[ord("Ç")] = G[ord("C")] | {(2, 7)}

def rows(ch, txt, dy=0):
    G[ord(ch)] = {(x, y + dy) for y, r in enumerate(txt.split("/")) for x, c in enumerate(r) if c == "#"}
rows("°", ".##../#..#./#..#./.##..")
rows("·", "##/##", 3); G[ord("·")] = {(x + 1, y) for x, y in G[ord("·")]}
rows("•", ".###/.###/.###", 2)
rows("—", "#####", 3); rows("–", ".####", 3); rows("−", "#####", 3)
rows("…", "#.#.#", 6)
rows("×", "#...#/.#.#./..#../.#.#./#...#", 1); rows("÷", "..#../...../#####/...../..#..", 1)
rows("±", "..#../..#../#####/..#../..#../...../#####")
rows("“", "#..#./.#..#"); rows("”", ".#..#/#..#."); rows("‘", ".#../..#."); rows("’", "..#../.#..")
rows("«", "..#.#/.#.#./#.#../.#.#./..#.#", 1); rows("»", "#.#../.#.#./..#.#/.#.#./#.#..", 1)
rows("‹", "...#/..#./.#../..#./...#", 1); rows("›", ".#../..#./...#/..#./.#..", 1)
rows("❯", ".##../..##./...##/..##./.##..", 1); rows("❮", "..##./.##../##.../.##../..##.", 1)
rows("▸", ".#.../.##../.###./.##../.#...", 1); rows("▾", "#####/.###./..#..", 2)
rows("▴", "..#../.###./#####", 2); rows("▶", "##.../####./#####/####./##...", 1)
rows("◀", "...##/.####/#####/.####/...##", 1); rows("▼", "#####/#####/.###./..#..", 2); rows("▲", "..#../.###./#####/#####", 2)
rows("✓", "....#/...##/#.##./###../.#...", 1); rows("✕", "##.##/.###./..#../.###./##.##", 1); G[ord("✗")] = G[ord("✕")]
rows("●", ".###./#####/#####/#####/.###.", 1); rows("○", ".###./#...#/#...#/#...#/.###.", 1)
rows("■", "#####/#####/#####/#####/#####", 1)
rows("→", "..#../...#./#####/...#./..#..", 1); rows("←", "..#../.#.../#####/.#.../..#..", 1)
rows("↑", "..#../.###./#.#.#/..#../..#..", 1); rows("↓", "..#../..#../#.#.#/.###./..#..", 1)
rows("↗", ".####/...##/..#.#/.#..#/#....", 1); rows("⤓", "..#../..#../#.#.#/.###./..#../...../#####")
rows("↔", ".#.#./#####/.#.#.", 2); rows("↕", "..#../.###./..#../..#../..#../.###./..#..")
rows("↺", "#.##./##..#/###.#/....#/.###.", 1); rows("↻", ".##.#/#..##/#.###/#..../.###.", 1); G[ord("⟳")] = G[ord("↻")]
rows("↵", "....#/....#/..#.#/.####/..#..", 1); rows("⏎", "....#/....#/.#..#/#####/.#...", 1)
rows("☰", "#####/...../#####/...../#####", 1); rows("≡", "#####/...../#####/...../#####", 1)
rows("⋮", "..#../...../..#../...../..#..", 1); rows("⠿", ".#.#./...../.#.#./...../.#.#.", 1)
rows("♪", "..##./..#.#/..#../.##../.##..", 1)
rows("♫", ".####/.#..#/.#..#/##.##/##.##", 1)
rows("★", "...#.../...#.../#######/.#####./..###../.##.##./.#...#.")
rows("▣", "#######/#.....#/#.###.#/#.###.#/#.###.#/#.....#/#######")
rows("▦", "#######/#..#..#/#######/#..#..#/#######/#..#..#/#######")
rows("▤", "#######/#.....#/#.###.#/#.....#/#.###.#/#.....#/#######")
rows("◷", ".#####./#..#..#/#..#..#/#..##.#/#.....#/#.....#/.#####.")
rows("◔", "..###../..#.#../.#...#./.#...#./.#...#./#######/...#...")   # bell: notifications widget
rows("∑", "#####/#..../.#.../..#../.#.../#..../#####")
rows("⌖", "...#.../..###../.#...#./##.#.##/.#...#./..###../...#...")
rows("☼", "#..#..#/.#...#./..###../#.###.#/..###../.#...#./#..#..#")
rows("✎", ".....#./....###/...###./..###../.###.../##...../#......")
rows("⚙", "..#.#../.#####./.#...#./##...##/.#...#./.#####./..#.#..")
rows("⚠", "...#.../..#.#../..#.#../.#.#.#./.#...#./#..#..#/#######")
rows("⌫", "..#####/.#....#/#.#.#.#/#..#..#/#.#.#.#/.#....#/..#####")
rows("⏮", "#...#/#..##/#.###/#..##/#...#", 1); rows("⏭", "#...#/##..#/###.#/##..#/#...#", 1)
for ch, t in {"┌": "...../...../...../..###/..#../..#../..#..", "┐": "...../...../...../###../..#../..#../..#..",
              "└": "..#../..#../..#../..###", "┘": "..#../..#../..#../###..", "│": "..#../..#../..#../..#../..#../..#../..#.."}.items():
    rows(ch, t)
G[0x2500] = {(x, 3) for x in range(6)}            # box line: joins its neighbour
GHOST = 0xE000

def pixel_font(path, family, upm, px, adv_cols, bold, gap):
    names, cmap, glyphs, metrics = [".notdef"], {}, {}, {}
    def draw(pts):
        pen = TTGlyphPen(None)
        if gap == 0:                                # merge runs: fewer contours, no seams
            done = set()
            for (x, y) in sorted(pts, key=lambda p: (p[1], p[0])):
                if (x, y) in done: continue
                e = x
                while (e + 1, y) in pts: e += 1
                f = y
                while all((k, f + 1) in pts and (k, f + 1) not in done for k in range(x, e + 1)): f += 1
                for k in range(x, e + 1):
                    for j in range(y, f + 1): done.add((k, j))
                sq(pen, x * px, (7 - f - 1) * px, (e + 1) * px, (7 - y) * px)
        else:
            for x, y in pts:
                sq(pen, x * px + gap, (6 - y) * px + gap, (x + 1) * px - gap, (7 - y) * px - gap)
        return pen.glyph()
    def sq(pen, a, b, c, d):
        pen.moveTo((round(a), round(b))); pen.lineTo((round(a), round(d)))
        pen.lineTo((round(c), round(d))); pen.lineTo((round(c), round(b))); pen.closePath()
    glyphs[".notdef"] = draw({(x, y) for x in range(5) for y in range(7) if x in (0, 4) or y in (0, 6)})
    metrics[".notdef"] = (round(adv_cols * px), 0)
    src = dict(G)
    src[GHOST] = {(x, y) for x in range(5) for y in range(7)}
    if bold:
        WIDE = {"M": "##...##/###.###/#######/##.#.##/##...##/##...##/##...##", "W": "##...##/##...##/##...##/##.#.##/#######/###.###/##...##",
                "m": "......./......./###.##./#######/##.#.##/##.#.##/##.#.##", "w": "......./......./##...##/##.#.##/##.#.##/#######/.##.##.",
                "N": "##...##/###..##/####.##/##.####/##..###/##...##/##...##", "#": ".##.##./#######/.##.##./.##.##./.##.##./#######/.##.##.",
                "%": "##...##/##..##./...##../..##.../.##..../##..##./#...##.", "@": ".#####./##...##/##.####/##.####/##.###./##...../.#####.",
                "*": "......./.##.##./..###../#######/..###../.##.##.", "&": "..###../.##.##./..###../.###.##/##.###./##..##./.###.##",
                "$": "...#.../.######/##.#.../.#####./...#.##/######./...#...", "x": "......./......./##..##./.####../..##.../.####../##..##.",
                "X": "##..##./##..##./.####../..##.../.####../##..##./##..##.", "K": "##..##./##.##../####.../###..../####.../##.##../##..##.",
                "k": "##...../##...../##..##./##.##../####.../##.##../##..##.", "V": "##..##./##..##./##..##./##..##./##..##./.####../..##...",
                "v": "......./......./##..##./##..##./##..##./.####../..##...", "Y": "##..##./##..##./.####../..##.../..##.../..##.../..##...",
                "0": ".####../##..##./##.###./######./###.##./##..##./.####..", "s": "......./......./.#####./##...../.####../....##./#####..",
                "e": "......./......./.####../##..##./######./##...../.####..", "a": "......./......./.####../....##./.#####./##..##./.#####.",
                "2": ".####../##..##./....##./...##../..##.../.##..../######.", "Z": "######./....##./...##../..##.../.##..../##...../######.",
                "z": "......./......./######./...##../..##.../.##..../######."}
        def fat(p):
            w = max((x for x, _ in p), default=0)
            return p | {(x + 1, y) for x, y in p} if w <= 4 else p
        keep = set("—–−…●○■☰≡★▣▦▤◷◔⌖☼✎⚙⚠⌫⠿─×÷±→←↑↓↗↔↕▸▾▴▶◀▼▲«»‹›“”⏮⏭⤓↺↻⟳♪♫∑✓✕✗❯❮")
        bsrc = {}
        for k, p in src.items():
            ch = chr(k)
            if ch in WIDE:
                p = {(x, y) for y, r in enumerate(WIDE[ch].split("/")) for x, c in enumerate(r) if c == "#"}
            elif ch not in keep and k != GHOST: p = fat(p)
            bsrc[k] = p
        for up, chs in (("a", "àáâäãå"), ("e", "èéêë")):          # accents over redrawn bases
            for ch in chs:
                bsrc[ord(ch)] = bsrc[ord(up)] | {(x, y) for x, y in fat(src[ord(ch)]) if y < 2}
        src = bsrc
    for k, p in sorted(src.items()):
        n = f"uni{k:04X}"; names.append(n); cmap[k] = n
        glyphs[n] = draw(p)
        w = max((x for x, _ in p), default=0) + 1
        cols = max(adv_cols, w + 1 if w >= 7 else 0)
        if k == 0x2500: cols = 6
        metrics[n] = (round(cols * px), 0)
    cmap[0xA0] = "uni0020"
    fb = FontBuilder(upm, isTTF=True)
    fb.setupGlyphOrder(names); fb.setupCharacterMap(cmap); fb.setupGlyf(glyphs)
    gl = fb.font["glyf"]
    fb.setupHorizontalMetrics({n: (metrics[n][0], getattr(gl[n], "xMin", 0) or 0) for n in names})
    fb.setupHorizontalHeader(ascent=round(upm * .95), descent=-round(upm * .24))
    fb.setupNameTable({"familyName": family, "styleName": "Regular", "fullName": family, "psName": family.replace(" ", "") + "-Regular"})
    fb.setupOS2(sTypoAscender=round(upm * .95), sTypoDescender=-round(upm * .24), usWinAscent=round(upm * .95),
                usWinDescent=round(upm * .24), sCapHeight=round(7 * px), sxHeight=round(5 * px))
    fb.setupPost(isFixedPitch=0); fb.save(path)

pixel_font(f"{FONT}/lcd_pocket_face.ttf", "FL Pocket LCD", 1000, 90, 7.2, True, 0)
pixel_font(f"{FONT}/lcd_backlit_face.ttf", "FL Backlit LCD", 1000, 100, 6, False, 4)

# ── Chrono ──
f = TTFont(f"{FONT}/sharetechmono.ttf")
gs = f.getGlyphSet(); cm = f.getBestCmap(); glyf = f["glyf"]; hmtx = f["hmtx"]
cap = glyf[cm[ord("H")]].yMax; adv = hmtx[cm[ord("0")]][0]
W = adv * .80; X0 = (adv - W) / 2; T = adv * .185; g = T * .13; SL = .07
SEG = {"0": "abcdef", "1": "bc", "2": "abged", "3": "abgcd", "4": "fgbc", "5": "afgcd", "6": "afgedc", "7": "abc", "8": "abcdefg", "9": "abcdfg"}
def seg_glyph(segs):
    pen = TTGlyphPen(None); H = cap; h = T / 2; L, R, M = X0 + h, X0 + W - h, H / 2
    def hor(y):
        a, b = L + g, R - g
        return [(a, y), (a + h, y + h), (b - h, y + h), (b, y), (b - h, y - h), (a + h, y - h)]
    def ver(x, y0, y1):
        a, b = y0 + g, y1 - g
        return [(x, a), (x - h, a + h), (x - h, b - h), (x, b), (x + h, b - h), (x + h, a + h)]
    S = {"a": hor(H - h), "g": hor(M), "d": hor(h), "f": ver(L, M, H - h), "b": ver(R, M, H - h), "e": ver(L, h, M), "c": ver(R, h, M)}
    for s in segs:
        p = [(round(x + (y - H / 2) * SL), round(y)) for x, y in S[s]]
        pen.moveTo(p[0]); [pen.lineTo(q) for q in p[1:]]; pen.closePath()
    r = pen.glyph(); r.recalcBounds(glyf); return r
for d, s in SEG.items():
    n = cm[ord(d)]; glyf[n] = seg_glyph(s); hmtx[n] = (adv, glyf[n].xMin)
order = f.getGlyphOrder()
glyf["ghostcell"] = seg_glyph("abcdefg"); hmtx["ghostcell"] = (adv, glyf["ghostcell"].xMin)
if "ghostcell" not in order: f.setGlyphOrder(order + ["ghostcell"])
for t in f["cmap"].tables:
    if t.isUnicode(): t.cmap[GHOST] = "ghostcell"
for tag in ("fpgm", "prep", "cvt ", "gasp", "hdmx", "LTSH", "VDMX", "DSIG", "GSUB"):
    if tag in f: del f[tag]
for n in f.getGlyphOrder():
    if hasattr(glyf[n], "removeHinting"): glyf[n].removeHinting()
for r in f["name"].names:
    if r.nameID in (1, 3, 4, 16): r.string = "FL Chrono LCD"
    if r.nameID == 6: r.string = "FLChronoLCD-Regular"
f.save(f"{FONT}/lcd_chrono_face.ttf")
for n in ("pocket", "chrono", "backlit"):
    open(f"{FONT}/lcd_{n}.xml", "w").write('<?xml version="1.0" encoding="utf-8"?>\n<!-- Same face for both weights: no synthetic bold smearing the pixels. -->\n<font-family xmlns:android="http://schemas.android.com/apk/res/android">\n'
        + "".join(f'    <font android:font="@font/lcd_{n}_face" android:fontStyle="normal" android:fontWeight="{w}" />\n' for w in (400, 700)) + "</font-family>\n")
