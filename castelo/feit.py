# cenas dos feiticos: lugar + objeto + luz. uso: feit.py pct spp threads saida nomes...
import sys; import objetos as O, obj2, obj3; from objetos import *; from hallkit import *
_sp=K.sparks; _sw=K.swirl
K.sparks=lambda n,c,rr,col,e,r=(.008,.02): _sp(int(n*.8),c,rr,tuple(v**1.5 for v in col),e*.5,(r[0]*.5,r[1]*.55))
K.swirl=lambda c,r0,r1,h,t,col,e,w=.02,ph=0,n=90: _sw(c,r0,r1,h,t,tuple(v**1.6 for v in col),e*.55,w*.7,ph,n)
C=dict(azul=(.35,.6,1),ouro=(1,.66,.22),verde=(.25,1,.45),roxo=(.65,.35,1),fogo=(1,.36,.06),verm=(1,.10,.07),gelo=(.6,.9,1),prata=(.78,.88,1),rosa=(1,.4,.7))
def sala(c,parede=(.25,.23,.27),jan=True,mesa=False):
    world((.05,.06,.14),.30); st=pbr(parede,.85,0,'brick',1.7,.7); ar=pbr(tuple(v*1.25 for v in parede),.8,0,'rock',3,.4)
    box((0,4.2,2),(12,.4,8),st); box((0,1.5,-1.27),(12,9,.2),pbr((.12,.11,.14),.14,0,'floor',1.1,.35,(.05,.05,.07)))
    for x in(-2.9,2.9): lathe([(.42,-1.17),(.42,-1.0),(.30,-.9),(.28,3.2),(.44,3.5)],ar,(x,3.5,0),32)
    if jan: window((0,3.96,.2),1.7,3.3,0,emit((.20,.34,.85),1.3,.8),ar,3,.14)
    for x in(-2.9,2.9): lathe([(0,0),(.12,0),(.16,.10),(.17,.13),(.10,.12)],O.GO,(x,3.05,.75),24); candle((x,3.05,.85),.34,.05,26,40)
    if mesa: box((0,.4,-1.02),(3.6,2.0,.16),O.WD,bev=.03)
    fog(.030,(0,1,1),(12,7,8),(.7,.75,1),.4)
def noite(c,ch=(.030,.085,.038),arv=True,lua=True):
    nightsky(low=(.05,.10,.20),strength=1.2); g=pbr(ch,.95,0,'cloth',6,.5,tuple(v*.5 for v in ch)); f=lambda x,y:-1.15+.20*fbm(x,y,.4)+max(0,abs(x)-3)*.10; grid(f,-14,14,-4,26,110,g,120); pm=pbr((.02,.065,.05),.9)
    if arv: [pine((x,y,f(x,y)-.1),R.uniform(3.2,5.4),pm) for x,y in((-3.6,5),(-4.9,7),(3.9,5.4),(5.4,7.2),(-2.6,9),(2.9,9.5),(-6.6,9.5),(6.9,10))]+[pine((x,y,f(x,y)-.1),R.uniform(3,5),pm) for x,y in((R.uniform(-10,10),R.uniform(12,22)) for _ in range(40))]
    if lua: K.moon(1.9,24,7.2,1.0,2.6)
    fog(.020,(0,8,2),(30,26,8),(.55,.75,1),.4); return f
def lago(c):
    nightsky(low=(.06,.10,.22),strength=1.3); K.water(z=-1.1,y=20,size=60,bump=.35,scale=1.1); ro=pbr((.08,.09,.14),.9,0,'rock',2,.8); [K.ball(r,ro,(x,y,z),4,.5,1.2,(1.6,1,.9),seed=i) for i,(x,y,z,r) in enumerate(((-9,24,-.5,5),(-3,30,-1,6),(8,26,-.6,5.5),(14,30,0,7)))]; K.moon(1.2,40,8.5,1.6,2.8); fog(.014,(0,12,2),(40,30,8),(.6,.75,1),.4)
def varinha(p,d,s=1.1,luz=None):
    """varinha apontada: ponta em p, vindo da direcao d"""
    a=Vector(p); q=a+Vector(d).normalized()*1.7*s; v=(a-q)
    o=lathe([(0,0),(.062*s,.01),(.07*s,.12),(.045*s,.20),(.065*s,.34),(.043*s,.42),(.040*s,.55),(.016*s,1.7*s),(0,1.7*s)],O.DK,(0,0,0),24); o.matrix_world=Matrix.Translation(q)@v.to_track_quat('Z','Y').to_matrix().to_4x4()
    for z in(.20,.42): g=lathe([(.055*s,z-.02),(.075*s,z),(.055*s,z+.02)],O.GO,(0,0,0),24); g.matrix_world=o.matrix_world.copy()
    if luz: star(.15*s,O.E(luz,9),tuple(a),.07); point(tuple(a+Vector((0,-.25,0))),luz,45,.15); K.sparks(50,tuple(a),(.22,.16,.22),luz,11,(.006,.018))
def chama(h,w,col,seed):
    """chama macia: gota torcida, clara embaixo e por dentro, vermelha e transparente na ponta"""
    m=bpy.data.materials.new('ch'); m.use_nodes=True; t=m.node_tree; n=t.nodes; n.clear(); L=t.links; o=n.new('ShaderNodeOutputMaterial'); tc=n.new('ShaderNodeTexCoord'); sp=n.new('ShaderNodeSeparateXYZ'); L.new(tc.outputs['Generated'],sp.inputs[0]); r=n.new('ShaderNodeValToRGB'); e=r.color_ramp.elements; e[0].color=(1,.50,.02,1); e[1].color=(*col,1); e[1].position=.55; L.new(sp.outputs[2],r.inputs[0])
    em=n.new('ShaderNodeEmission'); L.new(r.outputs[0],em.inputs[0]); em.inputs[1].default_value=.95; lw=n.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.5; a=n.new('ShaderNodeMapRange'); a.inputs[3].default_value=.80; a.inputs[4].default_value=0; L.new(lw.outputs['Facing'],a.inputs[0]); b=n.new('ShaderNodeMapRange'); b.inputs[1].default_value=.45; b.inputs[2].default_value=1; b.inputs[3].default_value=1; b.inputs[4].default_value=.05; L.new(sp.outputs[2],b.inputs[0]); mu=n.new('ShaderNodeMath'); mu.operation='MULTIPLY'; L.new(a.outputs[0],mu.inputs[0]); L.new(b.outputs[0],mu.inputs[1]); tr=n.new('ShaderNodeBsdfTransparent'); mx=n.new('ShaderNodeMixShader'); L.new(mu.outputs[0],mx.inputs[0]); L.new(tr.outputs[0],mx.inputs[1]); L.new(em.outputs[0],mx.inputs[2]); L.new(mx.outputs[0],o.inputs[0])
    ob=lathe([(0,0)]+[(w*(sin(pi*min(1,(k/20)**.62)))**.9*(1-.25*k/20),h*k/20) for k in range(1,20)]+[(0,h)],m,(0,0,0),28)
    for v in ob.data.vertices:
        z=v.co.z/h; v.co.x+=w*.75*z*sin(z*5+seed); v.co.y+=w*.4*z*cos(z*4+seed*1.7)
    return ob
def fogo(c,n,rx,h,col=(1,.17,.0)):
    for i in range(max(7,n//5)):
        a=R.uniform(0,6.3); q=R.random()**.6*rx; H=h*R.uniform(.55,1)*(1.25-q/rx*.75); K.moved(lambda:chama(H,H*R.uniform(.17,.24),col,R.uniform(0,6)),K.at(c[0]+q*cos(a),c[1]+q*sin(a)*.5,c[2]))
def arco(a,b,alt,n=40): return [(a[0]+(b[0]-a[0])*t,a[1]+(b[1]-a[1])*t,a[2]+(b[2]-a[2])*t+alt*4*t*(1-t)) for t in(i/n for i in range(n+1))]
def cadeado(ab=.0):
    b=O.GO; si=pbr((.72,.75,.82),.22,1); [pl(rr(1.15-k*.07,.94-k*.07,.16),.07,b,(0,y,-.28)) for k,y in((1,-.24),(0,-.17),(0,-.10),(0,-.03),(0,.04),(0,.11),(1,.18))]
    tube([(-.36,0,.1)]+[(-.36*cos(a*pi/14),0,.30+ab+.42*sin(a*pi/14)) for a in range(15)]+[(.36,0,.1+ab*1.5)],.085,si); b_(.10,emit((1,.7,.25),5),(0,-.29,-.20),sc=(1,.3,1)); pl([(-.045,-.28),(.045,-.28),(.07,-.02),(-.07,-.02)],.03,emit((1,.7,.25),5),(0,-.29,-.22)); ring(.21,.026,b,(0,-.29,-.27)); [b_(.035,b,(x*.43,-.28,-.28+z*.33)) for x in(-1,1) for z in(-1,1)]
def alohomora():
    sala(0,jan=False); wo=pbr((.30,.14,.05),.5,0,'wood',1.2); ir=pbr((.05,.05,.07),.4,.8,'rock',4,.3)
    box((.0,4.0,1.2),(3.9,.05,4.9),emit((1,.70,.30),2.2)); halo((1.05,2.5,.9),1.5,(1,.62,.2),1.6)
    def folha():
        for k in range(4): box((.37+k*.75,0,1.2),(.72,.22,4.9),wo,bev=.03)
        for z in(-.35,2.5): box((1.5,-.16,z),(2.9,.08,.26),ir,bev=.02); [b_(.07,ir,(.35+i*.75,-.22,z)) for i in range(4)]
    rot(folha,0,0,-.42,(-1.9,3.2,0)); [box((x,3.5,1.2),(.5,.7,5.2),pbr((.34,.31,.34),.85,0,'rock',3,.5),bev=.04) for x in(-2.15,2.15)]
    rot(lambda:cadeado(.28),-.05,0,.25,(0,.3,.25),1.05); varinha((-.62,-.75,-.30),(-.75,-.75,-.75),1,C['ouro']); [K.swirl((0,.3,-.75),.9+.15*k,1.05,2.0,.8,(1,.68,.25),3.2,.010,k*2.1) for k in range(3)]; K.sparks(150,(0,0,.3),(.8,.5,.8),C['ouro'],10,(.006,.02)); point((0,1.6,.3),C['ouro'],160,.5)
def L_fumo(a):
    m=bpy.data.materials.new('fu'); m.use_nodes=True; t=m.node_tree; n=t.nodes; n.clear(); L=t.links; o=n.new('ShaderNodeOutputMaterial'); lw=n.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.5; q=n.new('ShaderNodeMapRange'); q.inputs[3].default_value=a; q.inputs[4].default_value=0; L.new(lw.outputs['Facing'],q.inputs[0]); e=n.new('ShaderNodeEmission'); e.inputs[0].default_value=(.45,.52,.70,1); e.inputs[1].default_value=.7; tr=n.new('ShaderNodeBsdfTransparent'); mx=n.new('ShaderNodeMixShader'); L.new(q.outputs[0],mx.inputs[0]); L.new(tr.outputs[0],mx.inputs[1]); L.new(e.outputs[0],mx.inputs[2]); L.new(mx.outputs[0],o.inputs[0]); return m
def halo(c,r,col,e=1.2):
    "clarao suave que some na borda"
    m=bpy.data.materials.new('ha'); m.use_nodes=True; t=m.node_tree; n=t.nodes; n.clear(); L=t.links; o=n.new('ShaderNodeOutputMaterial'); tc=n.new('ShaderNodeTexCoord'); g=n.new('ShaderNodeTexGradient'); g.gradient_type='SPHERICAL'; L.new(tc.outputs['Object'],g.inputs[0]); mp=n.new('ShaderNodeMath'); mp.operation='POWER'; mp.inputs[1].default_value=2.4; L.new(g.outputs[1],mp.inputs[0]); em=n.new('ShaderNodeEmission'); em.inputs[0].default_value=(*col,1); mu=n.new('ShaderNodeMath'); mu.operation='MULTIPLY'; mu.inputs[1].default_value=e; L.new(mp.outputs[0],mu.inputs[0]); L.new(mu.outputs[0],em.inputs[1]); tr=n.new('ShaderNodeBsdfTransparent'); ad=n.new('ShaderNodeAddShader'); L.new(tr.outputs[0],ad.inputs[0]); L.new(em.outputs[0],ad.inputs[1]); L.new(ad.outputs[0],o.inputs[0])
    me=bpy.data.meshes.new('q'); me.from_pydata([(-1,0,-1),(1,0,-1),(1,0,1),(-1,0,1)],[],[(0,1,2,3)]); ob=bpy.data.objects.new('q',me); me.materials.append(m); ob.location=c; ob.scale=(r,r,r); ob.visible_shadow=False; bpy.context.scene.collection.objects.link(ob)
def lumos():
    sala(0,jan=True); varinha((.10,-.2,.55),(.55,-.5,-1.2),1.25,C['gelo']); b_(.17,emit((.85,.95,1),9),(.10,-.2,.55),4); K.shell((.10,-.2,.55),.42,(.5,.75,1),1.6); point((.10,-.5,.6),(.75,.88,1),420,.3)
    halo((.10,-.1,.55),1.9,(.55,.75,1),1.7); halo((.10,-.45,.55),.62,(.85,.93,1),3.0)
    K.sparks(160,(.1,0,.6),(1.0,.9,.9),(.8,.92,1),8,(.005,.016))
def incendio():
    sala(0,jan=False); ir=pbr((.05,.05,.07),.4,.8,'rock',4,.3); ar=pbr((.32,.28,.27),.85,0,'rock',3,.5)
    fo=arch(3.4,3.0); fi=arch(2.4,2.1); plate(fo,[fi],.9,ar,(0,3.6,-1.17)); box((0,3.95,.2),(2.6,.1,3),pbr((.02,.015,.015),.95)); box((0,3.0,2.0),(4.2,.9,.22),ar,bev=.04)
    for i,(x,a) in enumerate(((-.5,.2),(.4,-.25),(0,.05))): cyl((x-.6,2.9+a,-.98+.16*(i==2)),(x+.6,2.9-a,-.94+.16*(i==2)),.13,pbr((.10,.05,.025),.9,0,'wood',2,.8))
    fogo((0,2.95,-.95),75,.85,1.5); point((0,2.3,-.3),(1,.36,.09),330,.4); varinha((-.55,-.5,.1),(-.55,-.9,-.55),1.1,C['fogo']); o=tube(arco((-.55,-.5,.1),(0,2.8,-.5),.35),.05,O.E((1,.35,.05),6,hot=3)); K.sparks(190,(0,1.8,.4),(.8,1,.8),(1,.45,.1),11,(.006,.018))
def leviosa():
    sala(0,mesa=True); rot(openbook if 0 else feather,0,0,.15,(.15,0,.75),.95); [K.swirl((.1,0,-.8),.95-.1*k,.5,1.7,1.3,(.75,.82,1),2.6,.009,k*2.1) for k in range(3)]; varinha((-.75,-.5,-.25),(-.8,-.8,-.55),1,C['prata'])
    for i,(x,c) in enumerate(((1.1,(.45,.05,.06)),(1.15,(.05,.14,.45)),(1.05,(.04,.25,.11)))): box((x,.55,-.84+i*.17),(.85,.62,.15),pbr(c,.5),(0,0,.15*i-.2),.02); box((x+.02,.52,-.84+i*.17),(.82,.60,.11),O.PA,(0,0,.15*i-.2))
    candle((-1.25,.7,-.94),.45,.07,30,40); K.sparks(110,(.1,0,.6),(.7,.5,.9),(.85,.9,1),8,(.005,.015)); area((0,-1,3.2),(0,0,.5),(.6,.75,1),140,1)
def patrono():
    f=noite(0); au=bpy.data.materials.new('pat'); au.use_nodes=True; t=au.node_tree; n=t.nodes; n.clear(); o=n.new('ShaderNodeOutputMaterial'); lw=n.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.5; e=n.new('ShaderNodeEmission'); e.inputs[0].default_value=(.40,.70,1,1); mr=n.new('ShaderNodeMapRange'); mr.inputs[3].default_value=.8; mr.inputs[4].default_value=6; tr=n.new('ShaderNodeBsdfTransparent'); mx=n.new('ShaderNodeMixShader'); m2=n.new('ShaderNodeMapRange'); m2.inputs[3].default_value=.45; m2.inputs[4].default_value=1
    L=t.links; L.new(lw.outputs['Facing'],mr.inputs[0]); L.new(lw.outputs['Facing'],m2.inputs[0]); L.new(mr.outputs[0],e.inputs[1]); L.new(m2.outputs[0],mx.inputs[0]); L.new(tr.outputs[0],mx.inputs[1]); L.new(e.outputs[0],mx.inputs[2]); L.new(mx.outputs[0],o.inputs[0])
    with bpy.data.libraries.load('a_fly.blend') as (a,b): b.collections=['a_fly']
    c=bpy.data.collections['a_fly']
    for ob in c.all_objects:
        if ob.type in('MESH','CURVE'):
            for k in range(len(ob.data.materials)): ob.data.materials[k]=au
    e_=bpy.data.objects.new('p',None); e_.instance_type='COLLECTION'; e_.instance_collection=c; e_.matrix_world=K.at(.12,.2,-.10,.22,2.15); bpy.context.scene.collection.objects.link(e_)
    for k in range(5): tube([(-1.5+.9*cos(k+q*.12)*q/24,-.3+q*.12,-.75+.05*q+.25*sin(q*.25+k*1.3)) for q in range(25)],.008,emit((.5,.78,1),3.5))
    halo((.15,1.0,.45),2.3,(.25,.5,1),1.0)
    varinha((-1.05,-.9,-.55),(-.5,-.8,-.8),.9,C['gelo']); point((.1,-.6,.6),(.5,.75,1),260,.5); K.sparks(260,(0,.8,.5),(1.2,1,.8),(.65,.85,1),9,(.005,.018))
def aguamenti():
    lago(0); w=pbr((.30,.62,.95),.04,.15); p=(-.75,-.5,.15); varinha(p,(-.8,-.7,-.5),1.05,C['azul'])
    for k in range(9):
        b=(.9+.25*sin(k*2.1),1.6+.4*cos(k*1.7),-1.05); A=arco(p,b,.85+.12*sin(k*1.3)); A=[(x+.09*sin(i*.35+k),y,z+.05*cos(i*.5+k*2)) for i,(x,y,z) in enumerate(A)]; o=tube(A,.055,w if k%3 else emit((.45,.75,1),1.6)); [setattr(q,'radius',.25+1.1*i/40) for i,q in enumerate(o.data.splines[0].points)]
    for i in range(170): t=R.random(); q=arco(p,(.9,1.6,-1.05),.9)[int(t*40)]; b_(R.uniform(.012,.045),w,(q[0]+R.gauss(0,.10+.15*t),q[1]+R.gauss(0,.2),q[2]+R.gauss(0,.12+.12*t)),2)
    for k in range(5): ring(.35+.28*k,.018,w,(.9,1.6,-1.07),64,'z')
    for i in range(60): a=R.uniform(0,6.3); h=R.random(); b_(R.uniform(.015,.05),w,(.9+(.25+.5*h)*cos(a),1.6+(.2+.4*h)*sin(a),-1.0+.9*h*(1-h)*2.2),2)
    point((.5,.3,.9),(.45,.7,1),190,.3); area((-3,-3,3),(0,.5,0),(.8,.88,1),260,2)
def reparo():
    sala(0,mesa=True); ce=pbr((.05,.20,.62),.12,.05); pr=[(.22,-.92),(.30,-.86),(.24,-.76),(.42,-.50),(.60,-.10),(.58,.22),(.40,.52),(.22,.68),(.24,.84),(.36,.98)]
    lathe(pr,ce,(0,0,0),64); [lathe([(r+.004,z-.02),(r+.018,z),(r+.004,z+.02)],O.GO,(0,0,0),64) for r,z in((.30,-.86),(.24,.80),(.36,.98))]
    G=emit((1,.66,.2),7); se=lambda a,z:(lambda r:((r+.006)*cos(a),(r+.006)*sin(a),z))(__import__('numpy').interp(z,[q[1] for q in pr],[q[0] for q in pr]))
    for s in range(6):
        a=-pi/2+R.uniform(-1.3,1.3); z=R.uniform(-.7,.5); P=[]
        for i in range(9): P.append(se(a,z)); a+=R.uniform(-.16,.22); z=min(.75,max(-.75,z+R.uniform(-.10,.16)))
        tube(P,.011,G)
    for i in range(12): a=R.uniform(0,6.3); r=R.uniform(.80,1.25); h=R.uniform(-.6,1.1); o=pl([(R.uniform(.10,.19)*cos(q),R.uniform(.10,.19)*sin(q)) for q in(0,1.3,2.6,4.1,5.2)],.03,ce,(0,0,0)); o.matrix_world=Matrix.Translation((r*cos(a),r*sin(a)*.6,h))@__import__('mathutils').Euler((R.uniform(-1,1),R.uniform(-2,2),0)).to_matrix().to_4x4(); tube([(r*cos(a),r*sin(a)*.6,h),(r*.75*cos(a+.15),r*.45*sin(a+.15),h*.9)],.006,G)
    [K.swirl((0,0,-.9),1.1,.6,1.9,.7,(1,.7,.25),3,.007,k*3.1) for k in range(1)]; varinha((-.85,-.8,-.1),(-.8,-.8,-.55),1,C['ouro']); K.sparks(140,(0,-.2,.1),(.7,.5,.7),C['ouro'],9,(.006,.018)); point((0,-1.1,.4),C['ouro'],60,.4)
def protego():
    sala(0); hero_=lambda:None
    with bpy.data.libraries.load('d_heroi.blend' if os.path.exists('d_heroi.blend') else 'd_raio.blend') as (a,b): b.collections=list(a.collections); 
    c=b.collections[0]; e_=bpy.data.objects.new('h',None); e_.instance_type='COLLECTION'; e_.instance_collection=c; e_.matrix_world=K.at(0,.6,-1.17,0,1.15); bpy.context.scene.collection.objects.link(e_)
    K.shell((0,.5,-.1),1.30,(.30,.60,1),3.4,.35); halo((0,2.0,-.1),1.9,(.25,.5,1),.8); area((0,-3.4,1.2),(0,.6,0),(1,.88,.74),260,1.2); [ring(1.31,.008,emit((.6,.82,1),3),(0,.5,-.1),96,'y')]
    for i in range(14):
        a=R.uniform(.3,2.8); b=R.uniform(-1.1,1.1); p=(1.3*sin(b)*1,.5-1.3*cos(b)*sin(a),-.1+1.3*cos(a)*cos(b)); K.sparks(10,p,(.04,.03,.04),(.6,.82,1),9,(.006,.016))
    point((0,-.9,.5),(.45,.7,1),120,.4); area((-2.5,-3,2.5),(0,.5,0),(1,.82,.6),170,2); K.sparks(140,(0,.3,0),(1.3,.6,.9),(.5,.75,1),8,(.005,.015))
import os
U=dict(alohomora=alohomora,lumos=lumos,incendio=incendio,wingardium_leviosa=leviosa,expecto_patronum=patrono,aguamenti=aguamenti,reparo=reparo,protego=protego)
if __name__=='__main__':
    pct,spp,th,out=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]
    for n in sys.argv[5:]:
        try:
            s=reset(640,800,pct,spp); s.render.threads_mode='FIXED'; s.render.threads=th; K._au.clear(); O._e.clear(); O.mats(); R.seed(len(n)*7+ord(n[0])); U[n]()
            area((-3,-4,3.5),(0,0,0),(1,.82,.60),150,2); area((3.2,-2.5,2),(0,0,.2),(.40,.55,1),110,2.2); camera((0,-5.6,.45),(0,1,.12),52); render(f'{out}/{n}.png')
        except Exception as e: import traceback; traceback.print_exc(); print('ERRO',n,repr(e))
