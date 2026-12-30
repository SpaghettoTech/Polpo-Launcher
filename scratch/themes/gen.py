import json, os, sys
OUT = sys.argv[1]
def h(s, a=0xFF):
    s = s.lstrip('#'); v = (a << 24) | int(s, 16)
    return v - (1 << 32) if v >= 1 << 31 else v
def rgb(s): s=s.lstrip('#'); return tuple(int(s[i:i+2],16)/255 for i in (0,2,4))
def lum(s):
    def c(x): return x/12.92 if x<=0.03928 else ((x+0.055)/1.055)**2.4
    r,g,b = rgb(s); return 0.2126*c(r)+0.7152*c(g)+0.0722*c(b)
def cr(a,b):
    la,lb = lum(a),lum(b); hi,lo = max(la,lb),min(la,lb); return (hi+0.05)/(lo+0.05)
def blend(fg,bg,a):
    f,b = rgb(fg),rgb(bg); return '#%02X%02X%02X'%tuple(round((f[i]*a+b[i]*(1-a))*255) for i in range(3))

T = [
 dict(slug='midnight_ink', name='Midnight Ink', dark=True,
      desc='Deep navy surfaces with a warm amber accent. Calm and focused at night.',
      base='#0E1424', s1='#151D31', s2='#1C2640', win='#111A2E', text='#E7EAF2', sub='#AAB3C8', sub2='#8590AA',
      accent='#F2B544', accent2='#E58A3A', info='#82B6FF', border='#34415F', divider='#3A4868', good='#8FD6A4',
      onAccent='#141A28', mapRoad='#4A5A80'),
 dict(slug='polar_night', name='Polar Night', dark=True,
      desc='Arctic slate with frost-blue and aurora-green accents. Cool, soft contrast.',
      base='#222833', s1='#2A313E', s2='#333B4A', win='#262D39', text='#ECEFF4', sub='#C3CAD7', sub2='#A2ADBF',
      accent='#8CC7D6', accent2='#A8CB8C', info='#8EA9CC', border='#465165', divider='#4A566C', good='#A8CB8C',
      onAccent='#1C222C', mapRoad='#5B6880'),
 dict(slug='graphite_neon', name='Graphite Neon', dark=True,
      desc='Near-black graphite with one electric-mint accent. A pure terminal feel.',
      base='#0B0D0F', s1='#131619', s2='#1A1E22', win='#101316', text='#DEE4E7', sub='#A0AAB0', sub2='#808C92',
      accent='#3DF5B0', accent2='#2BC890', info='#8CF2CE', border='#2A3035', divider='#2E363C', good='#3DF5B0',
      onAccent='#07110D', mapRoad='#36403F'),
 dict(slug='paper', name='Paper', dark=False,
      desc='Warm off-white paper, ink-black text and a muted terracotta accent.',
      base='#F4EEE3', s1='#FAF6EE', s2='#EDE4D4', win='#FBF7F0', text='#1F1B16', sub='#4D453B', sub2='#675D50',
      accent='#A0482D', accent2='#C2734F', info='#3D6886', border='#D3C6B0', divider='#CDBFA7', good='#4E7A3A',
      onAccent='#FFF8F0', mapRoad='#C9B89C'),
 dict(slug='sage_morning', name='Sage Morning', dark=False,
      desc='Soft sage and cream with a forest-green accent. Fresh and easy on the eyes.',
      base='#E9EFE4', s1='#F5F8F1', s2='#DDE6D5', win='#F6F9F2', text='#1B251F', sub='#3E4C43', sub2='#58665C',
      accent='#2E6A44', accent2='#4F8A5F', info='#3B6A86', border='#C3D1BA', divider='#BCCAB2', good='#2E6A44',
      onAccent='#F4FAF4', mapRoad='#B3C4A8'),
 dict(slug='porcelain_blue', name='Porcelain Blue', dark=False,
      desc='Cool white-grey porcelain with a crisp cobalt accent. Clean and precise.',
      base='#ECEFF4', s1='#F8F9FC', s2='#E1E6EE', win='#F9FAFD', text='#141A25', sub='#384356', sub2='#5A6578',
      accent='#1F4FD1', accent2='#3A6AE0', info='#0C6E7D', border='#C7CFDC', divider='#C0C9D8', good='#1E7A4C',
      onAccent='#F7F9FF', mapRoad='#BBC5D6'),
]
report = []
for t in T:
    d = t['dark']
    A = lambda dark_a, light_a: dark_a if d else light_a
    win_a = A(0xE6, 0xEB)
    s = {
     'is_dark_mode': d,
     'custom_text_color': h(t['text']),
     'custom_subtext_color': h(t['sub']),
     'custom_subtext2_color': h(t['sub2']),
     'custom_top_bar_color': h(t['base'], A(0xEB, 0xF0)),
     'custom_sidebar_color': h(t['base'], A(0xCC, 0xDD)),
     'custom_sidebar_header_color': h(t['s1'], A(0xE6, 0xF0)),
     'custom_input_bar_color': h(t['s1'], A(0xF0, 0xF5)),
     'custom_notif_bg_color': h(t['s2'], A(0xE6, 0xF0)),
     'custom_notif_section_color': 0,
     'custom_command_button_color': h(t['s2'], A(0xE6, 0xF2)),
     'button_border_color': h(t['accent'], A(0x8C, 0x99)),
     'custom_history_bg_color': h(t['s1'], A(0xE6, 0xF0)),
     'custom_floating_window_color': h(t['win'], win_a),
     'float_win_custom_bg_color': h(t['win'], win_a),
     'float_win_custom_border_color': h(t['border']),
     'custom_card_border_color': h(t['accent'], A(0x59, 0x66)),
     'custom_divider_color': h(t['divider']),
     'div_color_mode': 0,
     'custom_selection_color': h(t['accent'], A(0x66, 0x40)),
     'custom_cursor_color': h(t['accent']),
     'custom_media_card_color': h(t['s2'], A(0xE6, 0xF2)),
     'custom_enter_button_color': h(t['accent']),
     'use_custom_glow_colors': True,
     'custom_glow_color1': h(t['accent']),
     'custom_glow_color2': h(t['info']),
     'weather_light_theme_colors': False,
     'custom_map_base_color': h(t['base']),
     'custom_map_road_color': h(t['mapRoad']),
     'custom_map_label_color': h(t['text']),
     'text_element_color_0': h(t['accent']),
     'text_element_color_6': h(t['text']),
     'text_element_color_11': h(t['onAccent']),
     'text_element_color_12': h(t['text']),
     'text_element_color_13': h(t['sub']),
     'text_element_color_17': h(t['accent']),
     'text_element_color_21': h(t['good']),
    }
    snap = {'format':'polpo-theme','version':1,'name':t['name'],'builtin_curated':True,
            'description':t['desc'],'settings':s,
            'palette':{'background':t['base'],'primary':t['accent'],'accent':t['accent2'],'info':t['info']}}
    with open(os.path.join(OUT, t['slug']+'.json'),'w',encoding='utf-8') as f:
        json.dump(snap, f, indent=2)
    # contrast report against the surfaces (composited over base)
    surf = {'window': blend(t['win'], t['base'], win_a/255), 's1': t['s1'], 's2': t['s2'], 'base': t['base']}
    for sn, sc in surf.items():
        report.append('%-14s %-6s text %.1f sub %.1f sub2 %.1f accent %.1f info %.1f' % (t['name'], sn,
            cr(t['text'],sc), cr(t['sub'],sc), cr(t['sub2'],sc), cr(t['accent'],sc), cr(t['info'],sc)))
    report.append('%-14s enter  onAccent/accent %.1f' % (t['name'], cr(t['onAccent'], t['accent'])))
print('\n'.join(report))
