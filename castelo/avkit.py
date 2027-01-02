from hallkit import *
def ball(r,mat,loc=(0,0,0),sub=3,am=0,fr=1.,sc=(1,1,1),smooth=True,seed=0):
    b=bmesh.new(); bmesh.ops.create_icosphere(b,subdivisions=sub,radius=r)
    for v in b.verts:
        if am: v.co*=1+am*noise.fractal(v.co*fr/r+Vector((seed*3.7,seed*1.3,0)),1.,2.1,5)
        v.co=Vector((v.co.x*sc[0],v.co.y*sc[1],v.co.z*sc[2]))
    me=bpy.data.meshes.new('b'); b.to_mesh(me); b.free(); return add(me,mat,loc=loc,smooth=smooth)
def moved(fn,M):
    a=set(bpy.context.scene.objects); fn(); bpy.context.view_layer.update()
    for o in set(bpy.context.scene.objects)-a:
        if o.parent is None: o.matrix_world=M@o.matrix_world
def at(x=0,y=0,z=0,rz=0,s=1.): return Matrix.Translation((x,y,z))@Matrix.Rotation(rz,4,'Z')@Matrix.Scale(s,4)
def water(col=(.008,.03,.05),z=0,size=80,bump=.25,scale=1.6,rough=.05,y=0):
    return box((0,y,z-.05),(size,size,.1),pbr(col,rough,0,'rock',scale,bump,tuple(c*.6 for c in col)))
_au={}
def owl(x,y,z,s=1.,rz=0,fly=False,col=None):
    k='a_joy' if fly else 'a_sit'
    if k not in _au:
        with bpy.data.libraries.load('gg/'+k+'.blend') as (f,t): t.collections=[k]
        _au[k]=bpy.data.collections[k]
    e=bpy.data.objects.new('aurora',None); e.instance_type='COLLECTION'; e.instance_collection=_au[k]; e.matrix_world=at(x,y,z,rz,s*1.12); bpy.context.scene.collection.objects.link(e)
def rock(x,y,z,r,M,seed=0,sc=(1,1,.8)): return ball(r,M['rock'],(x,y,z),4,.45,1.3,sc,seed=seed)
def flower(x,y,z,h,col,g,e=0):
    tube([(x,y,z),(x+.03,y,z+h*.6),(x+.02,y-.03,z+h)],.008,g); m=emit(col,e) if e else pbr(col,.6)
    for i in range(6): a=i*math.pi/3; ball(.035,m,(x+.02+.045*math.cos(a),y-.05,z+h+.045*math.sin(a)),1,sc=(1,.4,1))
    ball(.022,emit((1,.7,.2),3 if e else .6),(x+.02,y-.07,z+h),1)
def crystal(col,e):
    k=('c',col,round(e,1))
    from lib import _m
    if k in _m and _m[k] in list(bpy.data.materials): return _m[k]
    m=bpy.data.materials.new('cr'); m.use_nodes=True; t=m.node_tree; n=t.nodes; p=n['Principled BSDF']; p.inputs['Base Color'].default_value=(*[c*.5 for c in col],1); p.inputs['Roughness'].default_value=.12
    lw=n.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.35; mr=n.new('ShaderNodeMapRange'); mr.inputs[3].default_value=e*.12; mr.inputs[4].default_value=e; t.links.new(lw.outputs['Facing'],mr.inputs[0]); p.inputs['Emission Color'].default_value=(*col,1); t.links.new(mr.outputs[0],p.inputs['Emission Strength']); _m[k]=m; return m
def gem(x,y,z,h,r,col,e,rx=0,ry=0):
    o=lathe([(.001,0),(r,h*.08),(r*.85,h*.75),(.001,h)],crystal(col,e) if e else pbr(col,.08),(x,y,z),6,False); o.rotation_euler=(rx,ry,R.random()*3); return o
def sparks(n,c,rr,col,e,r=(.008,.02)):
    for i in range(n):
        p=[c[k]+R.gauss(0,rr[k]) for k in range(3)]; q=R.uniform(*r); lathe([(.001,-q),(q,0),(.001,q)],emit(col,e),tuple(p),6)
def swirl(c,r0,r1,h,turns,col,e,w=.02,ph=0,n=90): 
    return tube([(c[0]+(r0+(r1-r0)*i/n)*math.cos(ph+turns*2*math.pi*i/n),c[1]+(r0+(r1-r0)*i/n)*math.sin(ph+turns*2*math.pi*i/n),c[2]+h*i/n) for i in range(n+1)],w,emit(col,e))
def moon(x,y,z,r,e=3): ball(r,emit((.85,.9,1),e,1.2/r),(x,y,z),4)
def tree(x,y,z,h,r,bark,seed=0,roots=True):
    rr=random.Random(seed); pts=[(x+rr.uniform(-.25,.25)*i/6*r*4,y+rr.uniform(-.1,.1)*i,z+h*i/8) for i in range(9)]
    o=tube(pts,r,bark); 
    for i,p in enumerate(o.data.splines[0].points): p.radius=1.35-.9*i/8
    if roots:
        for k in range(7):
            a=k*.9+rr.random(); L=r*rr.uniform(2.5,4.5); q=tube([(x+r*.5*math.cos(a),y+r*.5*math.sin(a),z+r*1.6),(x+L*.4*math.cos(a),y+L*.4*math.sin(a),z+r*.5),(x+L*math.cos(a+.3),y+L*math.sin(a+.3),z-.05)],r*.3,bark)
            q.data.splines[0].points[2].radius=.3
    for k in range(9):
        t=rr.uniform(.45,1); i=min(7,int(t*8)); b=Vector(pts[i]); a=rr.uniform(0,6.28); L=h*rr.uniform(.12,.3); m=b+Vector((math.cos(a)*L*.5,math.sin(a)*L*.5,L*.25)); e=b+Vector((math.cos(a)*L,math.sin(a)*L,L*rr.uniform(.1,.6)))
        q=tube([tuple(b),tuple(m),tuple(e)],r*.3,bark); q.data.splines[0].points[1].radius=.6; q.data.splines[0].points[2].radius=.15
def leaves(c,rr,n,mat,s=.12):
    vs=[];fs=[]
    for i in range(n):
        p=Vector([c[k]+R.gauss(0,rr[k]) for k in range(3)]); u=Vector((R.gauss(0,1),R.gauss(0,1),R.gauss(0,1))).normalized()*s; v=Vector((R.gauss(0,1),R.gauss(0,1),R.gauss(0,1))).normalized()*s*.6; b=len(vs)
        vs+=[tuple(p-u),tuple(p+v),tuple(p+u),tuple(p-v)]; fs.append((b,b+1,b+2,b+3))
    me=bpy.data.meshes.new('lv'); me.from_pydata(vs,[],fs); me.update(); return add(me,mat,uv=False)
def gear(x,y,z,r,n,t,mat,rot=0,rx=0,rz=0,spokes=5):
    pts=[]
    for i in range(n):
        for da,rr in((-.30,r*.88),(-.16,r),(.16,r),(.30,r*.88)): a=rot+2*math.pi*(i+da*1.)/n; pts.append((rr*math.cos(a),rr*math.sin(a)))
    hs=[]
    for k in range(spokes):
        a0=rot+2*math.pi*(k+.13)/spokes; a1=rot+2*math.pi*(k+.87)/spokes
        hs.append([(r*.74*math.cos(a0+(a1-a0)*j/8),r*.74*math.sin(a0+(a1-a0)*j/8)) for j in range(9)]+[(r*.26*math.cos(a1-(a1-a0)*j/5),r*.26*math.sin(a1-(a1-a0)*j/5)) for j in range(6)])
    o=plate(pts,hs,t,mat,(x,y,z),rz); return o
def shade(): return pbr((.05,.02,.1),.9)

def shell(c,r,col,e,blend=.12):
    m=bpy.data.materials.new('esc'); m.use_nodes=True; t=m.node_tree; t.nodes.clear(); o=t.nodes.new('ShaderNodeOutputMaterial'); lw=t.nodes.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=blend; em=t.nodes.new('ShaderNodeEmission'); em.inputs[0].default_value=(*col,1); em.inputs[1].default_value=e; tr=t.nodes.new('ShaderNodeBsdfTransparent'); mx=t.nodes.new('ShaderNodeMixShader'); pw=t.nodes.new('ShaderNodeMath'); pw.operation='POWER'; pw.inputs[1].default_value=2.2; t.links.new(lw.outputs['Facing'],pw.inputs[0]); t.links.new(pw.outputs[0],mx.inputs[0]); t.links.new(tr.outputs[0],mx.inputs[1]); t.links.new(em.outputs[0],mx.inputs[2]); t.links.new(mx.outputs[0],o.inputs[0]); return ball(r,m,c,5)

def fogball(c,r,d,col):
    o=ball(r,None,c,2); m=bpy.data.materials.new('fb'); m.use_nodes=True; t=m.node_tree; t.nodes.clear(); ou=t.nodes.new('ShaderNodeOutputMaterial'); v=t.nodes.new('ShaderNodeVolumeScatter'); v.inputs['Color'].default_value=(*col,1); v.inputs['Density'].default_value=d; t.links.new(v.outputs[0],ou.inputs['Volume']); o.data.materials.append(m); return o
