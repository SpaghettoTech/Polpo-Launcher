"""Neutral renders of the music players. The launcher paints flat theme colours,
multiplies them by the *_d image (light on a white model) and adds *_s (gloss).
blender -b --python decks.py -- OUT SCENE MODE SCALE SAMPLES"""
import bpy, math, sys
OUT, SCENE, MODE, SCALE, SAMPLES = sys.argv[sys.argv.index('--')+1:]
SCALE=float(SCALE); SAMPLES=int(SAMPLES); D=MODE=='d'
bpy.ops.wm.read_factory_settings(use_empty=True)
sc=bpy.context.scene
PAD=.05

def mat(name, rough=.45, metal=None, spec=.5, aniso=None, bump=None, white=1.0):
    m=bpy.data.materials.new(name); m.use_nodes=True
    n=m.node_tree.nodes; l=m.node_tree.links; b=n['Principled BSDF']
    b.inputs['Roughness'].default_value=rough
    b.inputs['Specular IOR Level'].default_value=0 if D else spec
    if metal is not None:
        b.inputs['Metallic'].default_value=0 if D else 1
        c=0 if D else metal
    else: c=.82*white if D else 0
    b.inputs['Base Color'].default_value=(c,c,c,1)
    if aniso:
        b.inputs['Anisotropic'].default_value=aniso
        t=n.new('ShaderNodeTangent'); t.direction_type='RADIAL'; t.axis='Z'
        l.new(t.outputs[0],b.inputs['Tangent'])
    if bump: bump(n,l,b)
    return m

def tex(n,l,kind):
    c=n.new('ShaderNodeTexCoord'); return c.outputs['Object']

def brushed(strength=.05):
    def f(n,l,b):
        m=n.new('ShaderNodeMapping'); m.inputs['Scale'].default_value=(6,900,1)
        l.new(tex(n,l,0),m.inputs[0])
        t=n.new('ShaderNodeTexNoise'); t.inputs['Scale'].default_value=1; t.inputs['Detail'].default_value=3
        l.new(m.outputs[0],t.inputs['Vector'])
        u=n.new('ShaderNodeBump'); u.inputs['Strength'].default_value=strength; u.inputs['Distance'].default_value=.002
        l.new(t.outputs[0],u.inputs['Height']); l.new(u.outputs[0],b.inputs['Normal'])
    return f

def grain(scale=700,strength=.12):
    def f(n,l,b):
        t=n.new('ShaderNodeTexNoise'); t.inputs['Scale'].default_value=scale; t.inputs['Detail'].default_value=2
        l.new(tex(n,l,0),t.inputs['Vector'])
        u=n.new('ShaderNodeBump'); u.inputs['Strength'].default_value=strength; u.inputs['Distance'].default_value=.001
        l.new(t.outputs[0],u.inputs['Height']); l.new(u.outputs[0],b.inputs['Normal'])
    return f

def math_node(n,l,op,a,b=None):
    m=n.new('ShaderNodeMath'); m.operation=op
    for i,v in enumerate((a,b)):
        if v is None: continue
        if isinstance(v,(int,float)): m.inputs[i].default_value=v
        else: l.new(v,m.inputs[i])
    return m.outputs[0]

def radius(n,l):
    s=n.new('ShaderNodeSeparateXYZ'); l.new(tex(n,l,0),s.inputs[0])
    return s,math_node(n,l,'SQRT',math_node(n,l,'ADD',math_node(n,l,'MULTIPLY',s.outputs[0],s.outputs[0]),math_node(n,l,'MULTIPLY',s.outputs[1],s.outputs[1])))

def grooves(n,l,b):
    s,r=radius(n,l)
    w=math_node(n,l,'SINE',math_node(n,l,'MULTIPLY',r,900))
    u=n.new('ShaderNodeBump'); u.inputs['Strength'].default_value=.07; u.inputs['Distance'].default_value=.002
    l.new(w,u.inputs['Height']); l.new(u.outputs[0],b.inputs['Normal'])
    # smoother rings between the tracks
    k=n.new('ShaderNodeValToRGB'); e=k.color_ramp; e.interpolation='CONSTANT'
    e.elements[0].position=0; e.elements[0].color=(.30,)*3+(1,)
    e.elements[1].position=.99; e.elements[1].color=(.12,)*3+(1,)
    for p in (.465,.545,.64,.71,.80,.885):
        x=e.elements.new(p); x.color=(.10,)*3+(1,); x=e.elements.new(p+.012); x.color=(.27+.05*math.sin(p*40),)*3+(1,)
    l.new(math_node(n,l,'DIVIDE',r,.40),k.inputs[0]); l.new(k.outputs[0],b.inputs['Roughness'])

def fabric(n,l,b):
    s=n.new('ShaderNodeSeparateXYZ'); l.new(tex(n,l,0),s.inputs[0])
    x=math_node(n,l,'MULTIPLY',s.outputs[0],math.pi*150); y=math_node(n,l,'MULTIPLY',s.outputs[1],math.pi*150)
    h=math_node(n,l,'MULTIPLY',math_node(n,l,'SINE',x),math_node(n,l,'SINE',y)); h=math_node(n,l,'ABSOLUTE',h)
    u=n.new('ShaderNodeBump'); u.inputs['Strength'].default_value=.9; u.inputs['Distance'].default_value=.006
    l.new(h,u.inputs['Height']); l.new(u.outputs[0],b.inputs['Normal'])
    if D:
        k=n.new('ShaderNodeMapRange'); k.inputs[3].default_value=.40; k.inputs[4].default_value=.85
        l.new(h,k.inputs[0]); l.new(k.outputs[0],b.inputs['Base Color'])

def rr(x0,y0,x1,y1,r,k=10):
    p=[]
    for cx,cy,a in((x1-r,y0+r,-90),(x1-r,y1-r,0),(x0+r,y1-r,90),(x0+r,y0+r,180)):
        for i in range(k+1):
            t=math.radians(a+90*i/k); p.append((cx+r*math.cos(t),cy+r*math.sin(t)))
    return p
def ci(cx,cy,r,k=96): return [(cx+r*math.cos(2*math.pi*i/k),cy+r*math.sin(2*math.pi*i/k)) for i in range(k)]

def plate(shapes,z0,z1,m,bevel=.004,at=(0,0),seg=4):
    """Filled outline with holes, y counted downwards like on the screen."""
    c=bpy.data.curves.new('c','CURVE'); c.dimensions='2D'; c.fill_mode='BOTH'
    for pts in shapes:
        s=c.splines.new('POLY'); s.points.add(len(pts)-1); s.use_cyclic_u=True
        for i,(x,y) in enumerate(pts): s.points[i].co=(x,-y,0,1)
    c.extrude=max(0,(z1-z0)/2-bevel); c.bevel_depth=bevel; c.bevel_resolution=seg; c.offset=-bevel
    o=bpy.data.objects.new('p',c); o.location=(at[0],-at[1],(z0+z1)/2); c.materials.append(m)
    sc.collection.objects.link(o); return o

def cyl(cx,cy,r,z0,z1,m,bevel=.003): return plate([ci(0,0,r)],z0,z1,m,bevel,(cx,cy))

def screw(cx,cy,r,z,m,dark,turn=30):
    cyl(cx,cy,r,z-.004,z+.004,m,.002)
    for a in(turn,turn+90):
        o=plate([rr(-r*.6,-r*.13,r*.6,r*.13,r*.02,2)],z+.0035,z+.0046,dark,.0002,(cx,cy)); o.rotation_euler[2]=math.radians(a)

def light(x,y,z,sx,sy,e,to=(0,0,0)):
    from mathutils import Vector
    a=bpy.data.lights.new('l','AREA'); a.shape='RECTANGLE'; a.size=sx; a.size_y=sy; a.energy=e
    o=bpy.data.objects.new('l',a); o.location=(x,-y,z); o.rotation_euler=(Vector((to[0],-to[1],to[2]))-o.location).to_track_quat('-Z','Y').to_euler()
    sc.collection.objects.link(o)

def glare(w,h,power):
    """What the gloss reflects straight up: a large softbox with a soft edge."""
    if D: return
    bpy.ops.mesh.primitive_plane_add(size=1,location=(w/2,-h/2,3)); o=bpy.context.object; o.scale=(w*3,h*3,1)
    m=bpy.data.materials.new('g'); m.use_nodes=True; n=m.node_tree.nodes; l=m.node_tree.links; n.clear()
    out=n.new('ShaderNodeOutputMaterial'); e=n.new('ShaderNodeEmission'); g=n.new('ShaderNodeNewGeometry'); s=n.new('ShaderNodeSeparateXYZ')
    l.new(g.outputs['Position'],s.inputs[0])
    v=math_node(n,l,'ADD',math_node(n,l,'MULTIPLY',s.outputs[0],-.55),math_node(n,l,'MULTIPLY',s.outputs[1],.8))
    k=n.new('ShaderNodeValToRGB'); r=k.color_ramp
    r.elements[0].position=0; r.elements[0].color=(.16,)*3+(1,); r.elements[1].position=1; r.elements[1].color=(1,1,1,1)
    x=r.elements.new(.56); x.color=(.30,)*3+(1,); x=r.elements.new(.60); x.color=(.62,)*3+(1,)
    l.new(math_node(n,l,'ADD',math_node(n,l,'DIVIDE',v,h*1.4),.86),k.inputs[0]); l.new(k.outputs[0],e.inputs[0]); e.inputs[1].default_value=power
    l.new(e.outputs[0],out.inputs[0]); o.data.materials.append(m)
    o.visible_camera=False; o.visible_diffuse=False; o.visible_shadow=False

def shoot(name,x0,y0,x1,y1,px,floor=True):
    if floor and D:
        bpy.ops.mesh.primitive_plane_add(size=8,location=(0,0,0)); bpy.context.object.is_shadow_catcher=True
    c=bpy.data.cameras.new('c'); c.type='ORTHO'; w,h=x1-x0,y1-y0; c.ortho_scale=max(w,h)
    o=bpy.data.objects.new('c',c); o.location=((x0+x1)/2,-(y0+y1)/2,2.5); sc.collection.objects.link(o); sc.camera=o
    r=sc.render; r.engine='CYCLES'; r.resolution_x=round(px*w*SCALE); r.resolution_y=round(px*h*SCALE); r.film_transparent=True
    r.image_settings.file_format='PNG'; r.image_settings.color_mode='RGBA'
    sc.cycles.samples=SAMPLES; sc.cycles.use_denoising=True; sc.cycles.denoiser='OPENIMAGEDENOISE'; sc.cycles.max_bounces=5
    sc.cycles.use_adaptive_sampling=True; sc.cycles.adaptive_threshold=.03
    sc.view_settings.view_transform='Standard'
    w=bpy.data.worlds.new('w'); w.use_nodes=True; w.node_tree.nodes['Background'].inputs[0].default_value=(1,1,1,1)
    w.node_tree.nodes['Background'].inputs[1].default_value=.42 if D else .06; sc.world=w
    r.filepath=f'{OUT}/{name}_{MODE}.png'; bpy.ops.render.render(write_still=True)

def studio(w,h):
    light(-.7,-.9,1.7,.9,.9,17,(w/2,h/2,0)); light(w+1.1,h*.3,1.3,.3,1.2,5,(w/2,h/2,0))

if SCENE.startswith('walk'):
    down=SCENE=='walkdown'; W,H=1,1.50
    paint=mat('paint',.33,bump=brushed(.10)); shell=mat('shell',.42,bump=grain(600,.10)); paper=mat('paper',.85,spec=.15,bump=grain(420,.10))
    dark=mat('dark',.5,white=.25); key=mat('key',.38,bump=grain(900,.08)); steel=mat('steel',.28,.72); lcd=mat('lcd',.6,spec=.2)
    plate([rr(0,0,W,H,.075),rr(.07,.07,.93,.35,.028),rr(.07,.40,.93,1.05,.045),rr(.062,1.102,.938,1.268,.026),rr(.20,1.363,.93,1.407,.022)],0,.09,paint,.012,seg=6)
    # the slot of the volume, with its rail
    plate([rr(.18,1.35,.95,1.42,.02)],0,.045,dark,.001); plate([rr(.215,1.382,.915,1.388,.003)],.044,.052,steel,.001)
    # polished edge round the windows
    plate([rr(.064,.064,.936,.356,.033),rr(.073,.073,.927,.347,.026)],.084,.0925,steel,.002)
    plate([rr(.064,.394,.936,1.056,.050),rr(.074,.404,.926,1.046,.042)],.084,.0935,steel,.0025)
    plate([rr(.05,.05,.95,.37,.03)],0,.066,lcd,.001)
    plate([rr(.05,.38,.95,1.07,.03)],0,.012,dark,.001)
    plate([rr(.05,1.09,.95,1.28,.02)],0,.02,dark,.001)
    kw=.86/3
    for i in range(3):
        z=.082 if down and i==1 else .108
        plate([rr(.07+i*kw+.004,1.11,.07+(i+1)*kw-.004,1.26,.018)],.02,z,key,.008,seg=5)
    x0,y0,x1,y1=.10,.47,.90,.98
    win=rr(.27,.652,.73,.768,.052)
    plate([rr(x0,y0,x1,y1,.024),win],.014,.050,shell,.004)
    plate([rr(.135,.505,.865,.835,.014),rr(.262,.644,.738,.776,.060)],.045,.0525,paper,.0008)
    plate([rr(.262,.644,.738,.776,.060),rr(.272,.654,.728,.766,.050)],.045,.0545,shell,.0015)
    plate([[(.262,.982),(.292,.872),(.708,.872),(.738,.982)],ci(.36,.945,.013,32),ci(.64,.945,.013,32),ci(.435,.935,.010,32),ci(.565,.935,.010,32)],.045,.060,shell,.003)
    for x,y,t in((.122,.492,20),(.878,.492,65),(.122,.958,50),(.878,.958,5),(.5,.905,35)): screw(x,y,.0105,.051 if y<.9 or x!=.5 else .061,steel,dark,t)
    studio(W,H); glare(W,H,.55); 
    if down: shoot(SCENE,.07+kw-.01,1.09,.07+2*kw+.01,1.28,1100,False)
    else: shoot(SCENE,-PAD,-PAD,W+PAD,H+PAD,1000)
elif SCENE=='glass':
    # only the reflection of the door: added over the moving reels
    g=mat('g',.06,spec=.9); plate([rr(.07,.40,.93,1.05,.045)],0,.05,g,.006,seg=6); studio(1,1.33); glare(1,1.33,1.6); shoot(SCENE,.07,.40,.93,1.05,1000,False)
elif SCENE=='reel':
    # hub with its six teeth, seen through the window of the cassette
    p=mat('p',.4); R=.047
    pts=[]
    for i in range(6):
        a=i*60
        for da,r in((-30,.030),(-20,.030),(-9,.030),(-7,.0195),(7,.0195),(9,.030),(20,.030)): t=math.radians(a+da); pts.append((r*math.cos(t),r*math.sin(t)))
    plate([ci(0,0,R),pts],0,.022,p,.002); light(-.3,-.4,.8,.5,.5,3); light(.5,.2,.6,.1,.5,.8); glare(.1,.1,.4); shoot(SCENE,-.05,-.05,.05,.05,2200,False)
elif SCENE=='tape':
    def rings(n,l,b):
        s,r=radius(n,l); t=n.new('ShaderNodeTexNoise'); t.noise_dimensions='1D'; t.inputs['Scale'].default_value=260; t.inputs['Detail'].default_value=4
        l.new(r,t.inputs['W']); u=n.new('ShaderNodeBump'); u.inputs['Strength'].default_value=.35; u.inputs['Distance'].default_value=.002
        l.new(t.outputs[0],u.inputs['Height']); l.new(u.outputs[0],b.inputs['Normal'])
    p=mat('p',.30,aniso=.85,bump=rings); cyl(0,0,.2,0,.03,p,.001); light(-.9,-.7,.7,.4,.4,8); light(.9,.5,.7,.3,.5,5); shoot(SCENE,-.2,-.2,.2,.2,1000,False)
elif SCENE in('cap','capw'):
    # the grip of a fader: across a standing slot, or on a lying one
    steel=mat('steel',.24,.78,bump=brushed(.04)); dark=mat('dark',.5,white=.25); x,y=(.036,.024) if SCENE=='cap' else (.030,.043)
    plate([rr(-x,-y,x,y,.007)],.006,.040,steel,.006,seg=6)
    for i in(-1,0,1):
        o=.011*i
        plate([rr(-x+.007,o-.0016,x-.007,o+.0016,.0012) if SCENE=='cap' else rr(o-.0016,-y+.007,o+.0016,y-.007,.0012)],.0385,.0405,dark,.0002)
    light(-.7,-.9,1.7,.9,.9,17); light(1.2,.3,1.0,.3,1.2,5); glare(.2,.2,.8); shoot(SCENE,-.08,-.08,.08,.08,1000)
elif SCENE=='table':
    W,H=1,1.42; key=mat('key',.34,bump=grain(900,.05)); screen=mat('screen',.10,spec=.45,white=.9)
    paint=mat('paint',.30,bump=grain(500,.05)); steel=mat('steel',.22,.75); black=mat('black',.4,white=.3); vinyl=mat('vinyl',.28,spec=.75,aniso=.92,bump=grooves); rubber=mat('rubber',.7,white=.4,spec=.2)
    plate([rr(0,0,W,H,.055),rr(.07,1.0,.93,1.165,.022)],0,.10,paint,.012,seg=6)
    plate([rr(.05,.98,.95,1.185,.02)],0,.086,screen,.001)
    plate([rr(.064,.994,.936,1.171,.027),rr(.073,1.003,.927,1.162,.019)],.094,.1025,steel,.002)
    for x,r in((.13,.045),(.30,.056),(.50,.072),(.70,.056),(.87,.045)):
        cyl(x,1.285,r+.009,.10,.103,black,.001); cyl(x,1.285,r,.10,.130,key,.007)
    cx,cy=.43,.52
    cyl(cx,cy,.415,.10,.128,steel,.006); cyl(cx,cy,.405,.12,.134,rubber,.002)
    v=cyl(cx,cy,.40,.134,.142,vinyl,.002); cyl(cx,cy,.138,.140,.1435,black,.001)
    px,py=.885,.17
    cyl(px,py,.075,.10,.112,steel,.004); cyl(px,py,.056,.11,.135,black,.004)
    # arm rest, pitch slider, start key
    plate([rr(.868,.545,.902,.580,.006)],.10,.15,black,.004)
    plate([rr(.852,.64,.918,.945,.012)],.10,.104,black,.001); plate([rr(.880,.655,.890,.93,.004)],.103,.1045,steel,.0005)
    for x,y in((.05,.05),(.95,.05),(.05,.95)): screw(x,y,.012,.101,steel,black,25)
    studio(W,H); light(-.75,-.35,.75,.16,.9,16,(cx,cy,.1)); light(1.6,1.4,.75,.16,.9,9,(cx,cy,.1)); glare(W,H,.20); shoot(SCENE,-PAD,-PAD,W+PAD,H+PAD,1000)
elif SCENE=='arm':
    # pivot in 0,0, the needle straight below it at .56
    steel=mat('steel',.20,.80); black=mat('black',.35,white=.35); L=.56
    def tube(pts,r,m):
        c=bpy.data.curves.new('t','CURVE'); c.dimensions='3D'; c.bevel_depth=r; c.bevel_resolution=8; c.use_fill_caps=True
        s=c.splines.new('NURBS'); s.points.add(len(pts)-1); s.use_endpoint_u=True; s.order_u=3
        for i,p in enumerate(pts): s.points[i].co=(p[0],-p[1],p[2],1)
        o=bpy.data.objects.new('t',c); c.materials.append(m); sc.collection.objects.link(o)
    tube([(0,-.05,.06),(0,.10,.06),(0,.36,.06),(.0,.44,.057),(-.012,.50,.052)],.0085,steel)
    tube([(0,-.125,.06),(0,-.07,.06)],.030,black); tube([(0,-.138,.06),(0,-.124,.06)],.024,steel); tube([(0,-.07,.06),(0,-.045,.06)],.014,steel)
    cyl(0,0,.034,.0,.075,steel,.006); cyl(0,0,.020,.07,.082,black,.003)
    o=plate([rr(-.020,-.045,.020,.048,.007)],.035,.058,black,.004,(-.014,.527)); o.rotation_euler[2]=math.radians(-13)
    o=plate([rr(-.013,.0,.013,.030,.004)],.030,.0605,steel,.002,(-.017,.52)); o.rotation_euler[2]=math.radians(-13)
    tube([(.008,.535,.05),(.034,.540,.052),(.042,.530,.056)],.0032,steel)
    light(-.7,-.9,1.7,.9,.9,17,(0,.2,0)); light(1.2,.3,1.0,.3,1.2,5); glare(.4,.8,.8); shoot(SCENE,-.09,-.17,.09,.62,1000)
elif SCENE=='speaker':
    W=H=1; c=.5
    cloth=mat('cloth',.9,spec=.1,bump=fabric); rim=mat('rim',.30,bump=grain(800,.04)); steel=mat('steel',.16,.8); milk=mat('milk',.5,spec=.3); glass=mat('glass',.05,spec=.8,white=.4)
    # a soft body: discs that get narrower towards the edge
    bpy.ops.mesh.primitive_uv_sphere_add(segments=192,ring_count=96,radius=1,location=(c,-c,.02)); s=bpy.context.object; s.scale=(.49,.49,.10)
    bpy.ops.object.shade_smooth(); s.data.materials.append(cloth)
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    cyl(c,c,.372,.08,.139,rim,.006); plate([ci(c,c,.366),ci(c,c,.346)],.13,.1415,milk,.002)
    plate([ci(c,c,.346),ci(c,c,.300)],.13,.146,rim,.004,seg=6)
    plate([ci(c,c,.304,160),ci(c,c,.296,160)],.13,.150,steel,.0025); cyl(c,c,.298,.12,.141,glass,.001)
    studio(W,H); glare(W,H,.7); shoot(SCENE,-PAD,-PAD,W+PAD,H+PAD,1000)
