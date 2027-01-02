from castle import *
def book(x,y,z,w,h,d,col,face=1):
    box((x,y,z+h/2),(w,d,h),pbr(col,.55),bev=.008)
    for f in(.18,.82): box((x,y-face*(d/2),z+h*f),(w*1.02,.012,.018),pbr((.85,.58,.2),.3,1))
def vault(x0,x1,y0,y1,n,hs,rise,stone,rib=.16,shell=None):
    """pointed barrel with ribs along y"""
    w=x1-x0; cx=(x0+x1)/2; a=arch(w,rise+.001,24,1.0); a=[p for p in arch(w,hs+rise,24)][2:]
    for i in range(n+1):
        y=y0+(y1-y0)*i/n; tube([(cx+p,y,q) for p,q in a],rib,stone)
    top=max(q for p,q in a); tube([(cx,y0,top),(cx,y1,top)],rib,stone)
    vs=[(cx+p,y,q+rib*.6) for y in(y0,y1) for p,q in a]; m=len(a); fs=[(i,i+1,m+i+1,m+i) for i in range(m-1)]
    me=bpy.data.meshes.new('v'); me.from_pydata(vs,[],fs); me.update(); add(me,shell or stone)
    return a
def floating(n,xr,yr,zr,h=(.25,.45),r=.03,lit=8,e=25,fl=40,avoid=None):
    for i in range(n):
        x,y,z=R.uniform(*xr),R.uniform(*yr),R.uniform(*zr)
        if avoid and avoid(x,y,z): continue
        candle((x,y,z),R.uniform(*h),r,e if i<lit else 0,fl)
def figure(x,y,z,h,robe,skin,hair,rot=0,arm=None,trim=None,hat=False):
    """robed person seen from any side, simple and stylised"""
    s=h/1.75; Mt=Matrix.Translation((x,y,z))@Matrix.Rotation(rot,4,'Z')@Matrix.Scale(s,4)
    P=lambda a,b,c:tuple(Mt@Vector((a,b,c)))
    objs=[]
    n=40; prof=[(.40,0),(.36,.18),(.29,.55),(.225,.95),(.235,1.2),(.21,1.36),(.09,1.47),(.07,1.5)]
    vs=[];fs=[]
    for r,zz in prof:
        for i in range(n):
            a=2*math.pi*i/n; rr=r*(1+.07*math.sin(a*9+zz*2)*(1-zz/1.5)); vs.append((rr*math.cos(a)*1.08,rr*math.sin(a)*.78,zz))
    for j in range(len(prof)-1):
        for i in range(n): k=(i+1)%n; fs.append((j*n+i,j*n+k,(j+1)*n+k,(j+1)*n+i))
    me=bpy.data.meshes.new('robe'); me.from_pydata(vs,[],fs); me.update(); o=add(me,robe,smooth=True); o.matrix_world=Mt
    lathe([(.001,-.125),(.06,-.11),(.092,-.04),(.098,.03),(.07,.095),(.001,.12)],skin,(0,0,0),20).matrix_world=Mt@Matrix.Translation((0,0,1.62))
    lathe([(.112,-.05),(.115,.03),(.085,.105),(.001,.14)],hair,(0,0,0),20).matrix_world=Mt@Matrix.Translation((0,.018,1.625))
    if trim: tube([P(math.cos(2*math.pi*i/24)*.41*1.08,math.sin(2*math.pi*i/24)*.41*.78,.03) for i in range(24)],.022*s,trim,True)
    if hat: lathe([(.26,0),(.25,.015),(.12,.03),(.1,.15),(.06,.32),(.001,.5)],robe,(0,0,0),20).matrix_world=Mt@Matrix.Translation((0,.01,1.68))
    for side,(e,hnd) in (arm or {}).items():
        sh=(side*.21,0,1.36); tube([P(*sh),P(*e),P(*hnd)],.062*s,robe); q=Vector(e).lerp(Vector(hnd),.72); 
        v=(Vector(hnd)-Vector(e)).normalized(); tube([P(*q),P(*(Vector(hnd)-v*.04))],.085*s,robe); lathe([(.001,-.04),(.04,0),(.001,.045)],skin,P(*(Vector(hnd)+v*.03)),10)
    return P

_lib={}
import os
NOVO=dict(heroi='aprendiz',rival='treino',pupilo='aluno') if os.environ.get('NOVO') else {}
GENTE='/tmp/mmb/castelo/gg/'
def gente_real(n):
    "devolve a funcao que coloca a pessoa realista no lugar do boneco n, com a mesma altura dele"
    n=dict(heroi='aprendiz',rival='treino',pupilo='aluno').get(n,n)
    if not os.path.exists(GENTE+f'x_{n}.json'): return None
    def poe(M):
        import json; d=json.load(open(GENTE+f'x_{n}.json')); k='g_x_'+n
        if bpy.data.collections.get(k) is None:
            with bpy.data.libraries.load(GENTE+f'x_{n}.blend') as(f,t): t.collections=[k]
        c=bpy.data.collections[k]; M=M@Matrix.Scale(d['escala'],4); e=bpy.data.objects.new('i',None); e.instance_type='COLLECTION'; e.instance_collection=c; e.matrix_world=M; bpy.context.scene.collection.objects.link(e)
        v=lambda a:Vector(d['pts'][a]); return {l:M@((v(f'finger3-2.{l}')+v(f'finger1-3.{l}'))/2) for l in 'RL'}
    return poe
def person(n,x,y,z=0,rot=0,s=1.):
    """the character looks to -y when rot=0"""
    n=NOVO.get(n,n); real=gente_real(n)          # pessoa realista no lugar do boneco, quando existe
    if real: return real(Matrix.Translation((x,y,z))@Matrix.Rotation(rot,4,'Z')@Matrix.Scale(s,4))
    if n not in _lib:
        with bpy.data.libraries.load(f'd_{n}.blend' if os.path.exists(f'd_{n}.blend') else f'c_{n}.blend') as (f,t): t.collections=[n]
        _lib[n]=bpy.data.collections[n]
    e=bpy.data.objects.new('i',None); e.instance_type='COLLECTION'; e.instance_collection=_lib[n]; e.location=(x,y,z); e.rotation_euler=(0,0,rot); e.scale=(s,s,s); bpy.context.scene.collection.objects.link(e)
    import json; h=json.loads(_lib[n]['hands']); M=Matrix.Translation((x,y,z))@Matrix.Rotation(rot,4,'Z')@Matrix.Scale(s,4)
    return {k:M@Vector(v) for k,v in h.items()}
def wand(h,d,wood,L=.36):
    d=Vector(d).normalized(); a=h-d*.05; pts=[tuple(a+d*L*i/8) for i in range(9)]
    o=tube(pts,.011,wood); 
    for i,p in enumerate(o.data.splines[0].points): p.radius=1.25-.8*i/8
    lathe([(.001,-.012),(.015,0),(.001,.012)],pbr((.8,.55,.2),.3,1),tuple(a),10); return a+d*L
