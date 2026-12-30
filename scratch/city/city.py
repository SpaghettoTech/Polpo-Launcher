# Night city behind the Cyberpunk skins. blender -b --factory-startup -P city.py -- <outdir> <names> <samples> <scale%>
import bpy, math, sys, os, random
from mathutils import Vector
OUT,WHAT,SAMPLES,PCT=sys.argv[sys.argv.index('--')+1:][:4]
def lin(h): return tuple(((int(h[i:i+2],16)/255)**2.2) for i in (0,2,4))
VAR={'cy_violet':dict(low='43307A',high='06060B',glow='6E4FD0',win='BFD4FF',a='8A5CFF',b='4FD8F0'),
     'cy_ember':dict(low='6B3A1C',high='080605',glow='C4622A',win='FFD9A8',a='FF6A2A',b='FFB45A'),
     'cy_acid':dict(low='1C4F42',high='040706',glow='2E9A70',win='D2FFE4',a='A8E63C',b='F0418E')}
def build(v):
    random.seed(11); bpy.ops.wm.read_factory_settings(use_empty=True); s=bpy.context.scene
    s.render.engine='CYCLES'; s.cycles.samples=int(SAMPLES); s.cycles.use_denoising=True; s.cycles.max_bounces=3
    s.render.resolution_x=1080; s.render.resolution_y=2400; s.render.resolution_percentage=int(PCT)
    s.render.image_settings.file_format='PNG'; s.view_settings.view_transform='AgX'
    w=bpy.data.worlds.new('w'); s.world=w; w.use_nodes=True; t=w.node_tree; bg=t.nodes['Background']
    g=t.nodes.new('ShaderNodeNewGeometry'); sp=t.nodes.new('ShaderNodeSeparateXYZ'); r=t.nodes.new('ShaderNodeValToRGB'); m=t.nodes.new('ShaderNodeMath'); m.operation='MULTIPLY'; m.inputs[1].default_value=-1
    t.links.new(g.outputs['Incoming'],sp.inputs[0]); t.links.new(sp.outputs[2],m.inputs[0]); t.links.new(m.outputs[0],r.inputs[0]); t.links.new(r.outputs[0],bg.inputs[0])
    e=r.color_ramp.elements; e[0].position=0; e[0].color=(*[c*1.0 for c in lin(v['low'])],1); e[1].position=.62; e[1].color=(*lin(v['high']),1)
    k=e.new(.16); k.color=(*[c*.42 for c in lin(v['low'])],1); bg.inputs[1].default_value=1.0
    def fogged(name,build_shader):
        mt=bpy.data.materials.new(name); mt.use_nodes=True; n=mt.node_tree; [n.nodes.remove(x) for x in list(n.nodes)]
        N=lambda ty,**kw:[setattr(q,a,b) for q in [n.nodes.new(ty)] for a,b in kw.items()] and n.nodes[-1] or n.nodes[-1]
        out=N('ShaderNodeOutputMaterial'); mix=N('ShaderNodeMixShader'); fog=N('ShaderNodeEmission'); fog.inputs[0].default_value=(*lin(v['low']),1); fog.inputs[1].default_value=1.0
        cam=N('ShaderNodeCameraData'); geo=N('ShaderNodeNewGeometry'); sep=N('ShaderNodeSeparateXYZ'); n.links.new(geo.outputs['Position'],sep.inputs[0])
        def math(op,a,b=None):
            q=n.nodes.new('ShaderNodeMath'); q.operation=op
            for i,x in enumerate((a,b)):
                if x is None: continue
                if isinstance(x,(int,float)): q.inputs[i].default_value=x
                else: n.links.new(x,q.inputs[i])
            return q.outputs[0]
        # thicker near the ground and far away
        dens=math('ADD',math('MULTIPLY',math('EXPONENT',math('MULTIPLY',sep.outputs[2],-.055)),.0052),.0009)
        f=math('SUBTRACT',1.0,math('EXPONENT',math('MULTIPLY',math('MULTIPLY',cam.outputs['View Distance'],dens),-1.0)))
        n.links.new(math('MULTIPLY',f,.94),mix.inputs[0]); n.links.new(build_shader(n,math,geo,sep),mix.inputs[1]); n.links.new(fog.outputs[0],mix.inputs[2]); n.links.new(mix.outputs[0],out.inputs[0]); return mt
    def facade(seed,cw,ch,lit):
        def sh(n,math,geo,sep):
            nn=n.nodes.new('ShaderNodeSeparateXYZ'); n.links.new(geo.outputs['Normal'],nn.inputs[0])
            u=math('ADD',math('MULTIPLY',sep.outputs[0],math('ABSOLUTE',nn.outputs[1])),math('MULTIPLY',sep.outputs[1],math('ABSOLUTE',nn.outputs[0])))
            U=math('DIVIDE',u,cw); V=math('DIVIDE',sep.outputs[2],ch)
            co=n.nodes.new('ShaderNodeCombineXYZ'); n.links.new(math('FLOOR',U),co.inputs[0]); n.links.new(math('FLOOR',V),co.inputs[1]); co.inputs[2].default_value=seed
            wn=n.nodes.new('ShaderNodeTexWhiteNoise'); n.links.new(co.outputs[0],wn.inputs[0])
            # whole floors lit now and then
            co2=n.nodes.new('ShaderNodeCombineXYZ'); n.links.new(math('FLOOR',math('DIVIDE',U,9)),co2.inputs[0]); n.links.new(math('FLOOR',V),co2.inputs[1]); co2.inputs[2].default_value=seed+.5
            w2=n.nodes.new('ShaderNodeTexWhiteNoise'); n.links.new(co2.outputs[0],w2.inputs[0])
            on=math('ADD',math('GREATER_THAN',wn.outputs[0],1-lit),math('MULTIPLY',math('GREATER_THAN',w2.outputs[0],.94),.5))
            fu=math('FRACT',U); fv=math('FRACT',V)
            pane=math('MULTIPLY',math('MULTIPLY',math('GREATER_THAN',fu,.16),math('LESS_THAN',fu,.84)),math('MULTIPLY',math('GREATER_THAN',fv,.30),math('LESS_THAN',fv,.78)))
            side=math('LESS_THAN',math('ABSOLUTE',nn.outputs[2]),.5)
            b=n.nodes.new('ShaderNodeBsdfPrincipled'); b.inputs['Base Color'].default_value=(.012,.013,.018,1); b.inputs['Roughness'].default_value=.38
            b.inputs['Emission Color'].default_value=(*lin(v['win']),1)
            n.links.new(math('MULTIPLY',math('MULTIPLY',math('MULTIPLY',on,pane),side),math('MULTIPLY',.75,math('ADD',.4,wn.outputs[0]))),b.inputs['Emission Strength']); return b.outputs[0]
        return sh
    F=[fogged(f'f{i}',facade(i*3.7,random.choice((.20,.26,.34)),random.choice((.34,.40)),random.choice((.07,.12,.2)))) for i in range(9)]
    def neon(col,p):
        def sh(n,math,geo,sep):
            q=n.nodes.new('ShaderNodeEmission'); q.inputs[0].default_value=(*lin(col),1); q.inputs[1].default_value=p; return q.outputs[0]
        return fogged('n'+col+str(p),sh)
    A,B=neon(v['a'],5),neon(v['b'],4); RED=neon('FF3020',5)
    def box(x0,y0,x1,y1,z0,z1,m):
        d=bpy.data.meshes.new('b'); d.from_pydata([(x,y,z) for z in (z0,z1) for x,y in ((x0,y0),(x1,y0),(x1,y1),(x0,y1))],[],[(3,2,1,0),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)]); d.materials.append(m); s.collection.objects.link(bpy.data.objects.new('b',d))
    def ground(n,math,geo,sep):
        b=n.nodes.new('ShaderNodeBsdfPrincipled'); b.inputs['Base Color'].default_value=(.01,.01,.014,1); b.inputs['Roughness'].default_value=.22; return b.outputs[0]
    box(-600,-100,600,900,-1,0,fogged('g',ground))
    pitch=11; road=5
    for i in range(-20,21):
        for j in range(-1,52):
            x=i*pitch+(pitch if i>=0 else 0)*0; y=j*pitch
            if i==0: continue
            sx=x-math.copysign(pitch/2-road*.5,i) if False else x-math.copysign(pitch*.5,i)
            for q in range(random.choice((1,1,2))):
                near=min(1,(abs(i)-1)/3+j/16); hmax=9+40*min(1,max(0,j)/16)*(1.0 if abs(i)<6 else .7)
                h=random.uniform(.35,1)**1.4*hmax+4
                if random.random()<.06 and j>4: h*=1.75
                wx=random.uniform(2.6,3.9); wy=random.uniform(2.6,4.0); cx=sx+random.uniform(-.6,.6)+(q*1.6-.8 if q else 0); cy=y+random.uniform(-1,1)
                m=random.choice(F); box(cx-wx,cy-wy,cx+wx,cy+wy,0,h,m)
                if h>22:  # setbacks, plant rooms and masts
                    k=random.uniform(.55,.8); h2=h+random.uniform(2,8); box(cx-wx*k,cy-wy*k,cx+wx*k,cy+wy*k,h,h2,m)
                    if random.random()<.5: box(cx-.09,cy-.09,cx+.09,cy+.09,h2,h2+random.uniform(3,9),F[0]); box(cx-.16,cy-.16,cx+.16,cy+.16,h2+3,h2+3.35,RED)
                if random.random()<.13:
                    c=random.choice((A,A,B)); ex=cx-math.copysign(wx+.05,i); z1=h-random.uniform(.5,2); z0=max(3,z1-random.uniform(6,16)); yy=cy-wy-.05
                    box(ex-.10,yy-.1,ex+.10,yy+.1,z0,z1,c)
                elif random.random()<.05: box(cx-wx-.04,cy-wy-.05,cx+wx+.04,cy-wy,h-.12,h+.05,random.choice((A,B)))
    for x,c in ((-1.5,B),(-.9,B),(1.0,A),(1.6,A)):
        y=-10
        while y<520: L=random.uniform(3,20); box(x-.05,y,x+.05,y+L,.3,.4,c); y+=L+random.uniform(2,16)
    cd=bpy.data.cameras.new('c'); cd.lens=30; cd.sensor_fit='HORIZONTAL'; cd.sensor_width=20; o=bpy.data.objects.new('c',cd); o.location=(1.0,-52,52); o.rotation_euler=(math.radians(81),0,math.radians(1.5)); cd.clip_end=3000; cd.shift_y=-.10; s.collection.objects.link(o); s.camera=o
    l=bpy.data.lights.new('l','SUN'); l.energy=.25; l.color=lin(v['glow']); lo=bpy.data.objects.new('l',l); lo.rotation_euler=(math.radians(-60),0,0); s.collection.objects.link(lo)
for n in WHAT.split(','):
    build(VAR[n]); bpy.context.scene.render.filepath=os.path.join(OUT,n+'.png'); bpy.ops.render.render(write_still=True); print('DONE',n)
