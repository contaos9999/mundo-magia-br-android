import bpy, bmesh, math, random, sys
from mathutils import Vector, Matrix, noise
R=random.Random(7)
def reset(w=810,h=1755,pct=100,spp=96,vol=None,look=True):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    s=bpy.context.scene; s.render.engine='CYCLES'; c=s.cycles
    c.device='CPU'; c.samples=spp; c.use_adaptive_sampling=True; c.adaptive_threshold=.03
    c.use_denoising=True; c.denoiser='OPENIMAGEDENOISE'; c.max_bounces=6; c.volume_bounces=0; c.transparent_max_bounces=12
    c.sample_clamp_indirect=4; c.caustics_reflective=False; c.caustics_refractive=False
    s.render.resolution_x=w; s.render.resolution_y=h; s.render.resolution_percentage=pct
    s.render.threads_mode='FIXED'; s.render.threads=4
    s.view_settings.view_transform='AgX'
    try: s.view_settings.look='AgX - Medium High Contrast'
    except Exception as e: print(e)
    s.world=bpy.data.worlds.new('w'); s.world.use_nodes=True
    return s
def world(col,strength):
    b=bpy.context.scene.world.node_tree.nodes['Background']; b.inputs[0].default_value=(*col,1); b.inputs[1].default_value=strength
def nightsky(low=(.05,.09,.2),high=(.004,.008,.03),strength=1.,stars=1.):
    t=bpy.context.scene.world.node_tree; n=t.nodes; l=t.links; bg=n['Background']
    tc=n.new('ShaderNodeTexCoord'); sep=n.new('ShaderNodeSeparateXYZ'); l.new(tc.outputs['Generated'],sep.inputs[0])
    r=n.new('ShaderNodeValToRGB'); r.color_ramp.elements[0].color=(*low,1); r.color_ramp.elements[1].color=(*high,1); r.color_ramp.elements[1].position=.55
    l.new(sep.outputs[2],r.inputs[0])
    no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=3; no.inputs['Detail'].default_value=9; no.inputs['Distortion'].default_value=.6
    mp=n.new('ShaderNodeMapping'); mp.inputs['Scale'].default_value=(1,1,3.2); l.new(tc.outputs['Generated'],mp.inputs[0]); l.new(mp.outputs[0],no.inputs['Vector'])
    cr=n.new('ShaderNodeValToRGB'); cr.color_ramp.elements[0].position=.48; cr.color_ramp.elements[1].position=.8; cr.color_ramp.elements[0].color=(0,0,0,1); cr.color_ramp.elements[1].color=(.09,.12,.22,1)
    l.new(no.outputs[0],cr.inputs[0])
    a=n.new('ShaderNodeMixRGB'); a.blend_type='ADD'; a.inputs[0].default_value=1; l.new(r.outputs[0],a.inputs[1]); l.new(cr.outputs[0],a.inputs[2])
    v=n.new('ShaderNodeTexVoronoi'); v.inputs['Scale'].default_value=130; l.new(tc.outputs['Generated'],v.inputs['Vector'])
    st=n.new('ShaderNodeValToRGB'); st.color_ramp.elements[0].color=(stars*3,stars*3,stars*3.4,1); st.color_ramp.elements[1].color=(0,0,0,1); st.color_ramp.elements[1].position=.09
    l.new(v.outputs['Distance'],st.inputs[0])
    m2=n.new('ShaderNodeMixRGB'); m2.blend_type='ADD'; m2.inputs[0].default_value=1; l.new(a.outputs[0],m2.inputs[1]); l.new(st.outputs[0],m2.inputs[2])
    l.new(m2.outputs[0],bg.inputs[0]); bg.inputs[1].default_value=strength
def fog(density,center=(0,0,0),size=(200,200,60),col=(.7,.8,1),aniso=.35):
    o=box(center,size,None); m=bpy.data.materials.new('fog'); m.use_nodes=True; t=m.node_tree; t.nodes.clear()
    out=t.nodes.new('ShaderNodeOutputMaterial'); v=t.nodes.new('ShaderNodeVolumeScatter'); v.inputs['Color'].default_value=(*col,1); v.inputs['Density'].default_value=density; v.inputs['Anisotropy'].default_value=aniso
    t.links.new(v.outputs[0],out.inputs['Volume']); o.data.materials.append(m); return o
_m={}
def emit(col,st,var=0,name=None):
    k=('e',col,st,var)
    if k in _m and _m[k] in list(bpy.data.materials): return _m[k]
    m=bpy.data.materials.new('emit'); m.use_nodes=True; t=m.node_tree; t.nodes.clear(); n=t.nodes
    out=n.new('ShaderNodeOutputMaterial'); e=n.new('ShaderNodeEmission'); e.inputs[0].default_value=(*col,1); e.inputs[1].default_value=st
    if var:
        tc=n.new('ShaderNodeTexCoord'); no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=var; t.links.new(tc.outputs['Object'],no.inputs['Vector'])
        mr=n.new('ShaderNodeMapRange'); mr.inputs[1].default_value=.3; mr.inputs[2].default_value=.7; mr.inputs[3].default_value=st*.25; mr.inputs[4].default_value=st*1.5
        t.links.new(no.outputs[0],mr.inputs[0]); t.links.new(mr.outputs[0],e.inputs[1])
    t.links.new(e.outputs[0],out.inputs[0]); _m[k]=m; return m
def pbr(col,rough=.7,metal=0,kind=None,scale=1.,bump=.4,col2=None):
    k=('p',col,rough,metal,kind,scale,bump,col2)
    if k in _m and _m[k] in list(bpy.data.materials): return _m[k]
    m=bpy.data.materials.new(kind or 'pbr'); m.use_nodes=True; t=m.node_tree; n=t.nodes; l=t.links; p=n['Principled BSDF']
    p.inputs['Base Color'].default_value=(*col,1); p.inputs['Roughness'].default_value=rough; p.inputs['Metallic'].default_value=metal
    c2=col2 or tuple(c*.45 for c in col)
    if kind:
        tc=n.new('ShaderNodeTexCoord'); no=n.new('ShaderNodeTexNoise'); no.inputs['Detail'].default_value=8
        bp=n.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=bump; l.new(bp.outputs[0],p.inputs['Normal'])
        ramp=n.new('ShaderNodeValToRGB'); ramp.color_ramp.elements[0].color=(*c2,1); ramp.color_ramp.elements[1].color=(*col,1); ramp.color_ramp.elements[0].position=.3; ramp.color_ramp.elements[1].position=.7
        if kind in('brick','slate','floor'):
            no.inputs['Scale'].default_value=1.4*scale; l.new(tc.outputs['UV'],no.inputs['Vector'])
            b=n.new('ShaderNodeTexBrick'); l.new(tc.outputs['UV'],b.inputs['Vector']); b.inputs['Scale'].default_value=scale
            b.inputs['Brick Width'].default_value={'brick':.75,'slate':.3,'floor':1.1}[kind]; b.inputs['Row Height'].default_value={'brick':.34,'slate':.22,'floor':1.1}[kind]
            b.inputs['Mortar Size'].default_value=.02; b.inputs['Mortar Smooth'].default_value=.4; b.inputs['Bias'].default_value=0
            b.inputs['Color1'].default_value=(1,1,1,1); b.inputs['Color2'].default_value=(.5,.5,.52,1); b.inputs['Mortar'].default_value=(.16,.16,.17,1)
            l.new(no.outputs[0],ramp.inputs[0]); mx=n.new('ShaderNodeMixRGB'); mx.blend_type='MULTIPLY'; mx.inputs[0].default_value=1; l.new(ramp.outputs[0],mx.inputs[1]); l.new(b.outputs[0],mx.inputs[2]); l.new(mx.outputs[0],p.inputs['Base Color'])
            n2=n.new('ShaderNodeTexNoise'); n2.inputs['Scale'].default_value=9*scale; n2.inputs['Detail'].default_value=6; l.new(tc.outputs['UV'],n2.inputs['Vector'])
            ad=n.new('ShaderNodeMath'); ad.operation='MULTIPLY_ADD'; ad.inputs[1].default_value=-1.; l.new(b.outputs['Fac'],ad.inputs[0]); l.new(n2.outputs[0],ad.inputs[2]); l.new(ad.outputs[0],bp.inputs['Height']); bp.inputs['Distance'].default_value=.06/scale
        elif kind=='wood':
            mp=n.new('ShaderNodeMapping'); mp.inputs['Scale'].default_value=(1.2*scale,9*scale,1); l.new(tc.outputs['UV'],mp.inputs[0]); no.inputs['Scale'].default_value=2; no.inputs['Distortion'].default_value=1; l.new(mp.outputs[0],no.inputs['Vector']); l.new(no.outputs[0],ramp.inputs[0]); l.new(ramp.outputs[0],p.inputs['Base Color']); l.new(no.outputs[0],bp.inputs['Height']); bp.inputs['Distance'].default_value=.01
        else: # rock, cloth
            no.inputs['Scale'].default_value=scale; l.new(tc.outputs['Object'],no.inputs['Vector']); l.new(no.outputs[0],ramp.inputs[0]); l.new(ramp.outputs[0],p.inputs['Base Color']); l.new(no.outputs[0],bp.inputs['Height']); bp.inputs['Distance'].default_value=.3/scale
    _m[k]=m; return m
def uvbox(o):
    me=o.data
    if not me.uv_layers: me.uv_layers.new(name='u')
    uv=me.uv_layers.active.data; mw=o.matrix_world
    nm=mw.to_3x3()
    for p in me.polygons:
        n=nm@p.normal; a=max(range(3),key=lambda i:abs(n[i]))
        for li in p.loop_indices:
            c=mw@me.vertices[me.loops[li].vertex_index].co
            uv[li].uv=(c.y,c.z) if a==0 else (c.x,c.z) if a==1 else (c.x,c.y)
def add(me,mat,loc=(0,0,0),rot=(0,0,0),smooth=False,uv=True):
    o=bpy.data.objects.new('o',me); bpy.context.scene.collection.objects.link(o)
    o.matrix_world=Matrix.LocRotScale(Vector(loc),__import__('mathutils').Euler(rot),None)
    if mat: me.materials.append(mat)
    if smooth:
        for p in me.polygons: p.use_smooth=True
    if uv: uvbox(o)
    return o
def bm_obj(f,mat,**k):
    b=bmesh.new(); f(b); me=bpy.data.meshes.new('m'); bmesh.ops.recalc_face_normals(b,faces=b.faces); b.to_mesh(me); b.free(); return add(me,mat,**k)
def box(c,s,mat,rot=(0,0,0),bev=0):
    def f(b):
        bmesh.ops.create_cube(b,size=1); bmesh.ops.scale(b,vec=s,verts=b.verts)
        if bev: bmesh.ops.bevel(b,geom=b.edges[:],offset=bev,segments=2,affect='EDGES')
    return bm_obj(f,mat,loc=c,rot=rot)
def lathe(prof,mat,loc=(0,0,0),seg=32,smooth=True,uvs=True):
    me=bpy.data.meshes.new('l'); vs=[];fs=[]
    for r,z in prof:
        for i in range(seg): a=2*math.pi*i/seg; vs.append((r*math.cos(a),r*math.sin(a),z))
    for j in range(len(prof)-1):
        for i in range(seg): k=(i+1)%seg; fs.append((j*seg+i,j*seg+k,(j+1)*seg+k,(j+1)*seg+i))
    me.from_pydata(vs,[],fs); me.update(); o=add(me,mat,loc=loc,smooth=smooth,uv=False)
    u=me.uv_layers.new(name='u').data; rm=max(r for r,z in prof)
    for f in me.polygons:
        i=f.index%seg; 
        for li,(di,dj) in zip(f.loop_indices,((0,0),(1,0),(1,1),(0,1))): u[li].uv=((i+di)/seg*2*math.pi*rm,prof[f.index//seg+dj][1]+loc[2])
    return o
def arch(w,h,n=12,k=1.0):
    """gothic arch outline: base at y=0"""
    r=w*k; s=h-math.sqrt(max(r*r-(r-w/2)**2,0)); a=math.acos((r-w/2)/r)
    p=[(-w/2,0),(w/2,0)]
    p+=[(w/2-r+r*math.cos(a*i/n),s+r*math.sin(a*i/n)) for i in range(n+1)]
    p+=[(-(w/2-r+r*math.cos(a*i/n)),s+r*math.sin(a*i/n)) for i in range(n-1,-1,-1)]
    return p
def plate(outer,holes,depth,mat,loc,rotz=0,smooth=False):
    """2D shape in XZ plane, thickness along Y"""
    cu=bpy.data.curves.new('c','CURVE'); cu.dimensions='2D'; cu.fill_mode='BOTH'; cu.extrude=depth/2
    for pts in [outer]+holes:
        sp=cu.splines.new('POLY'); sp.points.add(len(pts)-1); sp.use_cyclic_u=True
        for q,(x,y) in zip(sp.points,pts): q.co=(x,y,0,1)
    t=bpy.data.objects.new('t',cu); bpy.context.scene.collection.objects.link(t); bpy.context.view_layer.update()
    me=bpy.data.meshes.new_from_object(t.evaluated_get(bpy.context.evaluated_depsgraph_get())); bpy.data.objects.remove(t); me.materials.clear()
    return add(me,mat,loc=loc,rot=(math.pi/2,0,rotz),smooth=smooth)
def tube(pts,r,mat,cyc=False):
    cu=bpy.data.curves.new('c','CURVE'); cu.dimensions='3D'; cu.bevel_depth=r; cu.bevel_resolution=2
    sp=cu.splines.new('POLY'); sp.points.add(len(pts)-1); sp.use_cyclic_u=cyc
    for q,c in zip(sp.points,pts): q.co=(*c,1)
    o=bpy.data.objects.new('t',cu); bpy.context.scene.collection.objects.link(o); cu.materials.append(mat); return o
def window(loc,w,h,rotz,glass,stone,bars=2,frame=.12,rose=False):
    m=Matrix.Translation(loc)@Matrix.Rotation(rotz,4,'Z')
    pt=lambda x,y,z: tuple(m@Vector((x,y,z)))
    a=arch(w,h); plate(a,[],.02,glass,loc,rotz)
    fr=arch(w+frame*2,h+frame*1.6); fr=[(x,y-(frame if y==0 else 0)) for x,y in fr]
    plate(fr,[a],frame*2.2,stone,loc,rotz)
    d=-frame*.5
    if bars:
        n=bars; th=w*.035
        spring=h-w*.86
        for i in range(1,n): x=-w/2+w*i/n; tube([pt(x,d,0),pt(x,d,spring)],th,stone)
        for i in range(n):
            x=-w/2+w*(i+.5)/n; q=arch(w/n,w/n*.95); tube([pt(x+a_,d,spring+b_) for a_,b_ in q[2:]],th*.8,stone)
        rr=w*.2; tube([pt(rr*math.cos(t*math.pi/12),d,spring+w*.5+rr*math.sin(t*math.pi/12)) for t in range(24)],th*.8,stone,True)
        if h>3:
            for z in [k*spring/4 for k in (1,2,3)]: tube([pt(-w/2,d,z),pt(w/2,d,z)],th*.5,stone)
def cone(loc,r,h,mat,seg=24,smooth=False): return lathe([(r,0),(r*.72,h*.22),(r*.4,h*.55),(.02,h)],mat,loc,seg,smooth)
def tower(x,y,z,r,h,rh,stone,roof,glass,gold,face=-math.pi/2,rows=3,cren=True,ang=(0,)):
    lathe([(r*1.15,0),(r,h*.08),(r,h*.86),(r*1.16,h*.92),(r*1.16,h)],stone,(x,y,z),40,True)
    if cren:
        n=max(8,int(r*7))
        for i in range(n):
            a=2*math.pi*i/n; box((x+r*1.1*math.cos(a),y+r*1.1*math.sin(a),z+h+.18*r**.5),(r*.2,2*math.pi*r*1.1/n*.55,.42*r**.5),stone,(0,0,a))
    cone((x,y,z+h+.05),r*1.12,rh,roof,28)
    lathe([(0.02,0),(.05*r**.5,.1),(.05*r**.5,.35),(.16*r**.5,.5),(.02,.75),(.01,1.5*r**.5)],gold,(x,y,z+h+rh-.1),10)
    for k in range(rows):
        for da in ang:
            a=face+da+(k%2)*.35-.17; hh=min(1.5*r**.5,h*.13); ww=hh*.38
            window((x+math.cos(a)*(r+.01),y+math.sin(a)*(r+.01),z+h*(.2+.66*k/rows)),ww,hh,a+math.pi/2,glass if R.random()<.85 else pbr((.02,.03,.06),.2),stone,0,ww*.22)
def hall(x,y,z,w,d,h,rh,stone,roof,glass,wins=4,winh=None,rotz=0,gablewin=True,butt=True):
    """gabled building; width along local x, gable faces local -y"""
    M=Matrix.Translation((x,y,z))@Matrix.Rotation(rotz,4,'Z')
    P=lambda a,b,c: M@Vector((a,b,c))
    pent=[(-w/2,0),(w/2,0),(w/2,h),(0,h+rh),(-w/2,h)]
    plate(pent,[],d,stone,tuple(P(0,0,0)),rotz)
    sl=math.hypot(w/2,rh); a=math.atan2(rh,w/2)
    for s in(-1,1):
        o=box((0,0,0),(sl+.5,d+.5,.16),roof); 
        o.matrix_world=M@Matrix.Translation((s*(w/4+.06),0,h+rh/2+.1))@Matrix.Rotation(s*a,4,'Y')
        me=o.data; u=me.uv_layers.active.data
        for f in me.polygons:
            for li in f.loop_indices: c=me.vertices[me.loops[li].vertex_index].co; u[li].uv=(c.y,c.x)
    if gablewin:
        gw=w*.42; gh=(h+rh*.45)*.72; window(tuple(P(0,-d/2-.02,h*.22)),gw,gh,rotz,glass,stone,3 if gw>1.6 else 2,gw*.07)
    wh=winh or h*.55
    for s in(-1,1):
        for i in range(wins):
            yy=-d/2+d*(i+.5)/wins; window(tuple(P(s*(w/2+.02),yy,h*.22)),min(d/wins*.45,wh*.42),wh,rotz+s*math.pi/2,glass,stone,2 if wh>2 else 0,.09)
            if butt: 
                b=P(s*(w/2+.2),-d/2+d*i/wins,h*.42); box(tuple(b),(.7,.4,h*.84),stone,(0,0,rotz))
    for s in(-1,1): 
        c=P(s*w/2,-d/2,0); lathe([(.3,0),(.3,h+.5),(.42,h+.6),(.42,h+.9),(.02,h+2.4)],stone,tuple(c),8,False)
def grid(fn,x0,x1,y0,y1,n,mat,m=None):
    m=m or n; vs=[];fs=[]
    for j in range(m+1):
        for i in range(n+1):
            x=x0+(x1-x0)*i/n;y=y0+(y1-y0)*j/m; vs.append((x,y,fn(x,y)))
    for j in range(m):
        for i in range(n): a=j*(n+1)+i; fs.append((a,a+1,a+n+2,a+n+1))
    me=bpy.data.meshes.new('g'); me.from_pydata(vs,[],fs); me.update(); return add(me,mat,smooth=True)
def fbm(x,y,s=1,o=6): return noise.fractal(Vector((x*s,y*s,3.1)),1.,2.1,o)
_tree=[]
def pine(loc,h,mat):
    if not _tree or _tree[0][0].name not in bpy.data.meshes:
        _tree.clear()
        for v in range(3):
            vs=[];fs=[];rr=random.Random(v)
            for k in range(26):
                z=.1+.9*k/26; rad=.24*(1-k/26)**.85+.012; n=11
                for i in range(n):
                    a=2*math.pi*(i+rr.random())/n; L=rad*rr.uniform(.65,1.15); w=.035*(1.2-k/26); b=len(vs)
                    d=Vector((math.cos(a),math.sin(a),0)); q=Vector((-d.y,d.x,0))
                    vs+= [tuple(Vector((0,0,z+.03))),tuple(d*L*.6+q*w+Vector((0,0,z-.02))),tuple(d*L+Vector((0,0,z-.055))),tuple(d*L*.6-q*w+Vector((0,0,z-.02)))]; fs.append((b,b+1,b+2,b+3))
            for i in range(5): a=2*math.pi*i/5; vs.append((.012*math.cos(a),.012*math.sin(a),0)); 
            b=len(vs); vs.append((0,0,1)); fs+=[(b-5+i,b-5+(i+1)%5,b) for i in range(5)]
            me=bpy.data.meshes.new('pine'); me.from_pydata(vs,[],fs); me.update(); me.materials.append(mat); _tree.append((me,))
    o=bpy.data.objects.new('p',R.choice(_tree)[0]); bpy.context.scene.collection.objects.link(o); o.location=loc; o.rotation_euler=(0,0,R.random()*6); o.scale=(h*R.uniform(.9,1.2),)*2+(h,)
def point(loc,col,e,r=.05):
    d=bpy.data.lights.new('p','POINT'); d.color=col; d.energy=e; d.shadow_soft_size=r; o=bpy.data.objects.new('p',d); o.location=loc; bpy.context.scene.collection.objects.link(o); return o
def area(loc,target,col,e,s,sy=None,spread=math.pi):
    d=bpy.data.lights.new('a','AREA'); d.color=col; d.energy=e; d.size=s; d.spread=spread
    if sy: d.shape='RECTANGLE'; d.size_y=sy
    o=bpy.data.objects.new('a',d); o.location=loc; o.rotation_euler=(Vector(target)-Vector(loc)).to_track_quat('-Z','Y').to_euler(); bpy.context.scene.collection.objects.link(o); return o
def sun(dirn,col,e,ang=.02):
    d=bpy.data.lights.new('s','SUN'); d.color=col; d.energy=e; d.angle=ang; o=bpy.data.objects.new('s',d); o.rotation_euler=Vector(dirn).to_track_quat('-Z','Y').to_euler(); bpy.context.scene.collection.objects.link(o)
def camera(loc,target,lens=28,dof=None,f=2.8,shift=0):
    c=bpy.data.cameras.new('c'); c.lens=lens; c.sensor_fit='VERTICAL'; c.sensor_height=36; c.shift_y=shift; o=bpy.data.objects.new('c',c); o.location=loc; o.rotation_euler=(Vector(target)-Vector(loc)).to_track_quat('-Z','Y').to_euler(); bpy.context.scene.collection.objects.link(o); bpy.context.scene.camera=o
    if dof: c.dof.use_dof=True; c.dof.focus_distance=dof; c.dof.aperture_fstop=f
    return o
def candle(loc,h=.35,r=.035,light=0,fl=40):
    lathe([(0,0),(r,0),(r,h),(r*.8,h-.012),(0.001,h-.015)],pbr((.85,.75,.55),.5),loc,10)
    lathe([(0.001,0),(r*.5,r*.8),(r*.42,r*1.6),(.001,r*3.6)],emit((1,.5,.13),fl),(loc[0],loc[1],loc[2]+h+.01),8)
    if light: point((loc[0],loc[1],loc[2]+h+r*4),(1,.55,.22),light,.04)
def cyl(p,q,r,mat): 
    return tube([p,q],r,mat)
def render(path):
    import os
    tx=os.path.join(os.path.dirname(os.path.abspath(__file__)),'gg','tx')
    for i in bpy.data.images:      # textura gravada com a pasta de outra maquina: usa a copia do pacote
        if i.source=='FILE' and not i.packed_file and not os.path.exists(bpy.path.abspath(i.filepath)):
            q=os.path.join(tx,os.path.basename(i.filepath.replace('\\','/')))
            if os.path.exists(q): i.filepath=q; i.reload()
    falta=[i.filepath for i in bpy.data.images if i.source=='FILE' and not i.packed_file and not os.path.exists(bpy.path.abspath(i.filepath))]
    if falta: sys.exit('TEXTURA FALTANDO: '+', '.join(falta))      # nunca sai um quadro com a cor errada
    bpy.context.scene.render.filepath=path; bpy.context.scene.render.image_settings.file_format='PNG'; bpy.ops.render.render(write_still=True)
