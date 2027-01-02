import sys; from lib import *; import avkit as K; from hallkit import book
from math import sin,cos,pi
b_=K.ball
GOLD=(.9,.56,.17); 
def mats():
    global GO,WD,DK,ST,DS,PA,BL,RE,GR,IR,GL,INK,WH
    GO=pbr(GOLD,.22,1); WD=pbr((.36,.17,.065),.42,0,'wood',1.5); DK=pbr((.15,.06,.022),.4,0,'wood',1.5); ST=pbr((.40,.40,.46),.8,0,'rock',3,.5); DS=pbr((.16,.17,.24),.75,0,'rock',3,.5)
    PA=pbr((.82,.68,.42),.85,0,'cloth',5,.15,(.62,.46,.24)); BL=pbr((.06,.17,.55),.5); RE=pbr((.50,.04,.05),.5); GR=pbr((.07,.32,.10),.6); IR=pbr((.10,.11,.14),.35,.9); INK=pbr((.05,.025,.02),.8); WH=pbr((.8,.82,.88),.5)
_e={}
def E(c=(1,.56,.13),s=8,hot=None):
    """luz com miolo quente e borda colorida, para nao virar papel recortado"""
    k=(c,s,hot)
    if k in _e and _e[k] in list(bpy.data.materials): return _e[k]
    m=bpy.data.materials.new('luz'); m.use_nodes=True; t=m.node_tree; t.nodes.clear(); n=t.nodes; o=n.new('ShaderNodeOutputMaterial'); e=n.new('ShaderNodeEmission'); lw=n.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.45
    r=n.new('ShaderNodeValToRGB'); q=max(c); r.color_ramp.elements[0].color=(*[(v/q)**(.55 if hot else 1.0) for v in c],1); r.color_ramp.elements[1].color=(*[(v/q)**1.5 for v in c],1); r.color_ramp.elements[1].position=.75
    g=n.new('ShaderNodeMapRange'); g.inputs[3].default_value=hot or (.8+s*.20); g.inputs[4].default_value=.6+s*.13
    t.links.new(lw.outputs['Facing'],r.inputs[0]); t.links.new(lw.outputs['Facing'],g.inputs[0]); t.links.new(r.outputs[0],e.inputs[0]); t.links.new(g.outputs[0],e.inputs[1]); t.links.new(e.outputs[0],o.inputs[0]); _e[k]=m; return m
def star(r,m,loc=(0,0,0),d=.14,ri=.42,rot=0):
    o=plate([(r*(1 if i%2==0 else ri)*sin(i*pi/5+rot),r*(1 if i%2==0 else ri)*cos(i*pi/5+rot)) for i in range(10)],[],d,m,loc); mo=o.modifiers.new('b','BEVEL'); mo.width=d*.3; mo.segments=3; return o
def ring(r,w,m,loc=(0,0,0),n=64,ax='y',a0=0,a1=2*pi):
    full=abs(a1-a0-2*pi)<1e-4; k=n if full else n+1
    f=lambda a:(loc[0]+r*cos(a),loc[1],loc[2]+r*sin(a)) if ax=='y' else (loc[0]+r*cos(a),loc[1]+r*sin(a),loc[2])
    return tube([f(a0+(a1-a0)*i/n) for i in range(k)],w,m,full)
def circ(r,n=48,cx=0,cz=0): return [(cx+r*cos(2*pi*i/n),cz+r*sin(2*pi*i/n)) for i in range(n)]
def rr(w,h,r,n=6):
    p=[]
    for cx,cz,a in((w/2-r,h/2-r,0),(-w/2+r,h/2-r,pi/2),(-w/2+r,-h/2+r,pi),(w/2-r,-h/2+r,3*pi/2)): p+=[(cx+r*cos(a+pi/2*i/n),cz+r*sin(a+pi/2*i/n)) for i in range(n+1)]
    return p
def pl(o,d,m,loc=(0,0,0),h=[],bev=.02):
    q=plate(o,h,d,m,loc); mo=q.modifiers.new('b','BEVEL'); mo.width=bev; mo.segments=2; return q
def sheet(w,h,m,wave=.06,loc=(0,0,0),n=24,cut=None):
    vs=[];fs=[]
    for j in range(n+1):
        for i in range(n+1): x=(i/n-.5)*w; z=(j/n-.5)*h; vs.append((x+loc[0],loc[1]+wave*sin(x*5)+wave*.5*sin(z*6),z+loc[2]))
    for j in range(n):
        for i in range(n): a=j*(n+1)+i; fs.append((a,a+1,a+n+2,a+n+1))
    me=bpy.data.meshes.new('s'); me.from_pydata(vs,[],fs); me.update(); o=add(me,m,smooth=True); mo=o.modifiers.new('s','SOLIDIFY'); mo.thickness=.02; return o
def rot(fn,rx=0,ry=0,rz=0,loc=(0,0,0),s=1): K.moved(fn,Matrix.Translation(loc)@__import__('mathutils').Euler((rx,ry,rz)).to_matrix().to_4x4()@Matrix.Scale(s,4))
def cloudy(m,loc=(0,0,0),s=1):
    for x,z,r in((-.55,0,.30),(-.2,.16,.42),(.22,.1,.38),(.55,-.02,.28),(0,-.1,.34),(.35,-.12,.28),(-.35,-.12,.28)): b_(r*s,m,(loc[0]+x*s,loc[1],loc[2]+z*s),4,.06,2)
def island(r=.95,z=-.75,g=True):
    b_(r,pbr((.07,.20,.06),.95,0,'cloth',9) if g else ST,(0,0,z-r*.22),4,.10,2,(1,.8,.3))
# ---- aventuras
def lantern(on=True):
    lathe([(0,-.82),(.46,-.82),(.50,-.76),(.46,-.68),(.38,-.64)],GO,seg=6,smooth=False); lathe([(.42,.38),(.50,.42),(.34,.60),(.12,.76),(.05,.80)],GO,seg=6,smooth=False)
    for i in range(6): a=i*pi/3; tube([(.43*cos(a),.43*sin(a),-.68),(.43*cos(a),.43*sin(a),.40)],.032,GO)
    ring(.17,.03,GO,(0,0,.94)); lathe([(0,-.66),(.17,-.66),(.17,-.30),(0,-.30)],pbr((.85,.76,.55),.5))
    if on: lathe([(0,-.28),(.13,-.14),(.15,-.02),(.08,.18),(.001,.36)],E((1,.48,.10),9)); point((0,0,0),(1,.55,.2),45,.1); K.fogball((0,0,-.1),.40,.0001,(1,.6,.2)) if 0 else None
    else: tube([(0,0,-.3),(.02,0,-.2)],.015,INK)
def lighthouse():
    for s,z in((1,-.95),): b_(.62,DS,(0,0,-.95),4,.3,1.6,(1.2,.9,.45))
    pr=[(.36,-.8),(.22,.35)]
    for i in range(5): a=i/5;b=(i+1)/5; lathe([(.36-.14*a,-.8+1.15*a),(.36-.14*b,-.8+1.15*b)],RE if i%2==0 else WH,seg=40)
    lathe([(0,.35),(.33,.35),(.33,.41),(0,.41)],IR); lathe([(0,.41),(.15,.41),(.15,.66),(0,.66)],E((1,.68,.25),9)); [tube([(.19*cos(i*pi/4),.19*sin(i*pi/4),.41),(.19*cos(i*pi/4),.19*sin(i*pi/4),.68)],.014,IR) for i in range(8)]; cone((0,0,.67),.27,.28,RE); b_(.035,GO,(0,0,.97)); ring(.32,.013,IR,(0,0,.53),ax='z')
    for z,y in((-.45,.315),(-.05,.265)): box((0,-y,z),(.12,.06,.2),E(s=5),bev=.02)
    point((0,-.5,.55),(1,.7,.3),14,.1)
def house():
    w=pbr((.55,.42,.30),.8,0,'brick',5); island(); box((0,0,-.32),(1.0,.8,.8),w)
    plate([(-.5,0),(.5,0),(0,.55)],[],.8,w,(0,0,.08)); 
    for s in(-1,1):
        o=box((s*.30,0,.36),(.86,1.0,.07),pbr((.30,.07,.05),.6,0,'slate',4),(0,s*.835,0),.01)
    box((.28,.1,.62),(.16,.16,.4),ST,bev=.01); plate(arch(.28,.48),[],.06,DK,(0,-.41,-.72)); b_(.025,GO,(.08,-.46,-.5))
    for s in(-1,1): box((s*.32,-.41,-.28),(.22,.04,.26),E(s=5),bev=.01); tube([(s*.32,-.44,-.41),(s*.32,-.44,-.15)],.012,DK); tube([(s*.32-.11,-.44,-.28),(s*.32+.11,-.44,-.28)],.012,DK)
    ring(.1,.018,DK,(0,-.41,.27)); b_(.09,E(s=4),(0,-.39,.27),sc=(1,.3,1)); point((0,-1,-.4),(1,.6,.25),12,.1)
def pair():
    person('aluno',-.42,0,-.35,1.32); person('pedra',.44,.1,.35,1.25)
def person(n,x,y,rz,s):
    r_=__import__('hallkit').gente_real(n)
    if r_: return r_(K.at(x,y,-.98,rz,1.18*s))
    with bpy.data.libraries.load(f'd_{n}.blend') as(f,t): t.collections=[n]
    c=bpy.data.collections[n]; e=bpy.data.objects.new(n,None); e.instance_type='COLLECTION'; e.instance_collection=c; e.matrix_world=K.at(x,y,-.98,rz,1.18*s); bpy.context.scene.collection.objects.link(e)
def books():
    for i,(x,z,c,r) in enumerate(((-.5,-.28,(.5,.04,.05),-.25),(.0,.42,(.05,.16,.52),.15),(.55,-.2,(.05,.28,.10),.3))):
        def f():
            m=pbr(c,.5); box((0,0,0),(.6,.06,.8),m,bev=.02); box((.0,.11,0),(.56,.16,.74),PA,bev=.01); box((0,.22,0),(.6,.06,.8),m,bev=.02); box((-.3,.11,0),(.06,.26,.8),m,bev=.025)
            star(.15,GO,(0,-.045,.03),.03); ring(.24,.014,GO,(0,-.035,.03))
        rot(f,.1,r,.35-.3*i,(x,0,z),.95)
        K.swirl((x,0,z-.75),.06,.28,.25,1.2,(1,.6,.2),3,.01,i)
def shelf():
    for x in(-.82,.82): box((x,0,0),(.09,.42,1.9),DK,bev=.015)
    for z in(-.92,-.30,.32,.94): box((0,0,z),(1.7,.42,.08),WD,bev=.012)
    box((0,.2,0),(1.6,.03,1.8),DK); rn=random.Random(4); cs=((.45,.05,.05),(.05,.14,.42),(.06,.25,.09),(.38,.20,.05),(.26,.07,.33),(.5,.34,.1))
    for z in(-.88,-.26,.36):
        x=-.74
        while x<.66:
            w=rn.uniform(.08,.14);h=rn.uniform(.38,.50); m=pbr(rn.choice(cs),.55); box((x+w/2,-.02,z+h/2),(w*.94,.3,h),m,bev=.01); [box((x+w/2,-.172,z+h*q),(w*.95,.012,.02),GO) for q in(.2,.8)]; x+=w+(.0 if rn.random()<.85 else .07)
    b_(.13,K.crystal((.35,.6,1),3),(.45,-.14,-.13) if 0 else (0,-.28,1.1))
def openbook(glow=True):
    def f():
        for s in(-1,1):
            vs=[];fs=[];n=20
            for j in(0,1):
                for i in range(n+1): t=i/n; vs.append((s*t*.92,(j-.5)*1.15,.20*sin(t*pi*.9)*(1-.35*t)+.02))
            fs=[(i,i+1,n+2+i,n+1+i) for i in range(n)]
            me=bpy.data.meshes.new('p'); me.from_pydata(vs,[],fs); o=add(me,PA,smooth=True); m=o.modifiers.new('s','SOLIDIFY'); m.thickness=.09; m.offset=-1
            box((s*.48,0,-.10),(.98,1.25,.05),RE,bev=.02)
            for k in range(6): tube([(s*t,.38-k*.15,.20*sin(t/.92*pi*.9)*(1-.35*t/.92)+.032) for t in(.14,.3,.46,.62,.76 if k%3 else .6)],.010,INK)
        box((0,0,-.1),(.12,1.25,.07),GO,bev=.02)
    rot(f,1.0,0,0,(0,0,-.3),.98)
    if glow: star(.20,E(s=6),(0,-.25,.72),.07); K.swirl((0,-.15,0),.05,.42,.62,1.4,(1,.6,.2),3.5,.012); K.sparks(26,(0,-.2,.55),(.35,.1,.22),(1,.65,.25),9,(.01,.026)); point((0,-.6,.4),(1,.65,.3),12,.1)
def feather():
    def f():
        tube([(0,0,-1),(.03,0,-.4),(.0,0,.3),(-.08,0,.95)],.022,WH); n=46
        for s in(-1,1):
            for i in range(n):
                t=i/n; z=-.45+1.38*t; L=.34*sin(min(1,(t+.05)*1.1)*pi)**.6+.02; x=-.09*max(0,t-.3)*1.2
                o=tube([(x,0,z),(x+s*L*.6,-.03,z+.13),(x+s*L,-.01,z+.30)],.019,pbr((.10+.5*t,.25+.4*t,.75),.6)); o.data.splines[0].points[2].radius=.2
        cone((0,0,-.98),.03,-.16,GO)
    rot(f,0,.5,0); K.sparks(14,(-.3,-.1,-.5),(.2,.1,.2),(1,.65,.25),8,(.01,.024))
def mapa(ok=True):
    for s in(-1,1):
        g=0 if ok else .11
        def f():
            sheet(.86,1.25,PA,.03,(0,0,0)); tube([(-.43 if s<0 else .43,.0,-.70),(-.43 if s<0 else .43,0,.70)],.06,WD); [b_(.075,GO,((-.43 if s<0 else .43),0,z)) for z in(-.74,.74)]
            pts=[(-.25,.3),(-.05,.12),(.05,.32),(.3,.18)] if s<0 else [(-.3,.18),(-.1,-.1),(.02,-.3),(.22,-.38)]; [b_(.028,RE,(x+(.0),-.065,z),2,sc=(1,.4,1)) for x,z in [(pts[k][0]+(pts[k+1][0]-pts[k][0])*q/4,pts[k][1]+(pts[k+1][1]-pts[k][1])*q/4) for k in range(3) for q in range(4)]]
            if s<0: plate([(-.16,0),(.16,0),(.16,.2),(.08,.2),(.08,.14),(.03,.14),(.03,.26),(-.03,.26),(-.03,.14),(-.08,.14),(-.08,.2),(-.16,.2)],[],.02,BL,(-.1,-.06,-.42))
            else: star(.13,GO,(.16,-.07,-.42),.03); ring(.14,.014,BL,(.02,-.065,.32)); tube([(.02,-.07,.22),(.02,-.07,.42)],.012,RE)
        rot(f,0,0 if ok else s*.16,s*.10,(s*(.42+g),0,-(0 if ok else g*.5)))
def letter():
    pl(rr(1.55,1.05,.05),.10,PA,bev=.03); tube([(-.74,-.07,.48),(0,-.085,-.06),(.74,-.07,.48)],.022,pbr((.50,.34,.15),.8)); tube([(-.74,-.06,-.48),(-.22,-.065,.08)],.012,pbr((.5,.34,.15),.8)); tube([(.74,-.06,-.48),(.22,-.065,.08)],.012,pbr((.5,.34,.15),.8))
    m=pbr((.55,.02,.03),.3); b_(.23,m,(0,-.1,-.05),4,.05,2,(1,.32,1)); ring(.155,.016,m,(0,-.175,-.05)); star(.10,m,(0,-.18,-.05),.03); K.sparks(16,(0,-.1,.3),(.6,.1,.35),(1,.65,.25),7,(.01,.024))
def glassm():
    ring(.55,.085,GO,(-.15,0,.22)); b_(.52,K.crystal((.45,.7,1),1.2),(-.15,.03,.22),4,sc=(1,.12,1)); rot(lambda:lathe([(.05,0),(.085,.06),(.065,.15),(.10,.28),(.10,.62),(.06,.72),(0,.74)],WD),0,2.36,0,(.25,0,-.18)); rot(lambda:lathe([(.10,0),(.12,.05),(.1,.1)],GO),0,2.36,0,(.27,0,-.2)); tube([(-.42,-.07,.35),(-.33,-.07,.52),(-.18,-.07,.60)],.028,E((.8,.9,1),2)); star(.17,GO,(-.12,-.1,.16),.04)
def sign():
    lathe([(.075,-1),(.07,.9),(0,.95)],DK,seg=12)
    for z,s,t in((.52,1,.08),(.02,-1,-.07)):
        rot(lambda:pl([(-.62*s,-.18),(.5*s,-.18),(.74*s,0),(.5*s,.18),(-.62*s,.18)][::s],.09,WD,(0,0,0)),0,t,0,(.06*s,-.09,z)); star(.1,GO,(.28*s,-.16,z),.03); tube([(-.45*s,-.15,z+.02),(.05*s,-.15,z)],.022,INK)
    b_(.5,pbr((.07,.20,.06),.95,0,'cloth',9),(0,0,-1.05),4,.1,2,(1,.8,.3)); [K.flower(x,-.25,-.95,.25,c,GR) for x,c in((-.28,(.7,.2,.5)),(.25,(.9,.7,.2)))]
def shield():
    o=[(-.72,.68),(-.35,.74),(0,.9),(.35,.74),(.72,.68)]; o+=[(.72*cos(a)*1.0,-.05-.9*sin(a)) for a in [i*pi/2/10 for i in range(11)]]; o+=[(-.72*cos(a),-.05-.9*sin(a)) for a in [i*pi/2/10 for i in range(9,-1,-1)]]
    o=o[::-1]; pl(o,.14,GO,bev=.04); pl([(x*.84,z*.84+.0) for x,z in o],.16,pbr((.03,.10,.42),.3,.3),(0,-.02,0)); star(.40,GO,(0,-.13,.08),.10); [b_(.045,GO,(x*.92,-.09,z*.92),2) for x,z in(o[2],o[7],o[14],o[-3],o[-2])]
def rain(ok=True):
    cloudy(pbr((.42,.47,.62),.9),(0,.1,.62),.95); rn=random.Random(3)
    for i in range(16):
        x=-.75+1.5*(i%8)/7; z=rn.uniform(.0,.25) if ok else rn.uniform(-.8,.15); 
        lathe([(.001,0),(.035,.04),(.028,.09),(.001,.2)],K.crystal((.35,.6,1),2.5),(x,rn.uniform(-.2,.1),z),10)
    if ok: K.shell((0,0,-.40),.58,(.35,.65,1),3); ring(.58,.016,E((.3,.6,1),5),(0,0,-.40))
    tube([(-.12,-.1,-.80),(.12,-.1,-.25)],.03,DK); b_(.06,E((.5,.75,1),8),(.13,-.1,-.21))
def wands():
    for s,c in((-1,(1,.55,.16)),(1,(.35,.6,1))):
        rot(lambda:lathe([(0,-.95),(.075,-.94),(.085,-.8),(.06,-.7),(.08,-.55),(.055,-.45),(.05,-.3),(.022,.75),(0,.76)],DK if s<0 else WD,seg=20),0,s*.6,0,(0,s*.06,0)); rot(lambda:[lathe([(.07,z),(.085,z+.02),(.07,z+.05)],GO) for z in(-.72,-.47)],0,s*.6,0,(0,s*.06,0))
        x=s*.44;z=.64; star(.17,E(c,7),(x,-.06,z),.06); K.sparks(12,(x,-.1,z),(.14,.08,.14),c,9,(.008,.022))
def hourglass():
    g=K.crystal((.55,.75,1),.5); g2=bpy.data.materials.new('vid'); g2.use_nodes=True; p=g2.node_tree.nodes['Principled BSDF']; p.inputs['Transmission Weight'].default_value=1; p.inputs['Roughness'].default_value=.02; p.inputs['IOR'].default_value=1.12; p.inputs['Base Color'].default_value=(.85,.93,1,1)
    lathe([(.42,-.76),(.46,-.55),(.40,-.3),(.16,-.07),(.05,0),(.16,.07),(.40,.3),(.46,.55),(.42,.76)],g2,seg=48)
    for s in(-1,1): lathe([(0,s*.76),(.60,s*.76),(.64,s*.82),(.60,s*.90),(.45,s*.95),(0,s*.95)],GO,seg=48)
    for i in range(4): a=pi/4+i*pi/2; lathe([(.04,-.78),(.06,-.4),(.035,0),(.06,.4),(.04,.78)],GO,(.52*cos(a),.52*sin(a),0),14)
    sa=emit((1,.42,.07),1.1,9); lathe([(0,-.74),(.38,-.74),(.40,-.6),(.2,-.45),(.001,-.33)],sa); lathe([(.001,.06),(.12,.10),(.34,.3),(.33,.34),(0,.30)],sa); tube([(0,0,.08),(0,0,-.4)],.012,sa)
def garden(ok=True):
    lathe([(0,-.95),(.42,-.95),(.56,-.45),(.62,-.45),(.62,-.33),(.52,-.33),(.5,-.38),(0,-.38)],pbr((.45,.17,.08),.75,0,'rock',5,.2)); b_(.5,pbr((.06,.03,.015),.95),(0,0,-.42),3,.05,3,(1,1,.18))
    for x,h,c in((-.34,.72,(.85,.16,.42)),(.02,1.08,(1,.55,.10)),(.38,.78,(.45,.22,.9))):
        if ok:
            tube([(x*.6,0,-.4),(x*.9,0,-.4+h*.5),(x,-.05,-.4+h)],.025,GR); P=(x,-.1,-.4+h)
            for r,n,w in((.19,8,.12),(.11,6,.08)):
                for i in range(n): a=2*pi*i/n+r*9; b_(w,emit(c,.0) if 0 else pbr(c,.5),(P[0]+r*cos(a),P[1]-(.19-r)*.5,P[2]+r*sin(a)),3,sc=(1,.35,1))
            b_(.08,E(s=3),(P[0],P[1]-.07,P[2]),sc=(1,.6,1))
        else:
            d=.30*(1 if x>=0 else -1); tube([(x*.6,0,-.4),(x*.8,0,-.4+h*.55),(x+d*.6,-.03,-.4+h*.62),(x+d,-.06,-.4+h*.36)],.022,pbr((.20,.17,.06),.8)); [b_(.07,pbr((.24,.15,.12),.9),(x+d+.07*cos(i*2*pi/6),-.08,-.4+h*.30+.04*sin(i*2*pi/6)),2,sc=(.7,.4,1.2)) for i in range(6)]
        for s in(-1,1): b_(.14,GR if ok else pbr((.20,.17,.06),.8),(x*.8+s*.13,-.02,-.2+(.1 if ok else -.03)),3,sc=(1,.25,.4))
    if ok: K.sparks(18,(0,-.1,.5),(.45,.1,.3),(1,.7,.3),8,(.008,.02))
def ice():
    island(.9,-.72,False)
    for x,y,h,r,a in((0,0,1.6,.24,0),(-.36,.05,1.05,.17,-.28),(.37,0,1.15,.18,.26),(-.18,-.25,.7,.12,-.15),(.2,-.25,.62,.11,.2),(.62,.1,.6,.11,.5),(-.62,.1,.55,.1,-.5)): K.gem(x,y,-.78,h,r,(.45,.75,1),2.2,0,a)
def cloud():
    cloudy(pbr((.72,.76,.9),.95),(0,0,.0),1.25); K.moon(.45,.5,.5,.38,1.6); K.sparks(14,(0,-.3,-.45),(.5,.1,.15),(.7,.85,1),8,(.01,.024))
def boat():
    n=24;m=10;vs=[];fs=[]
    for j in range(n+1):
        t=j/n*2-1; w=.34*(1-abs(t)**2.6)+.01; d=.38*(1-t**4*.35)
        for i in range(m+1): a=pi*i/m; vs.append((t*.92,-w*cos(a),-.38-d*sin(a)*.75+.28*abs(t)**3+.0))
    for j in range(n):
        for i in range(m): a=j*(m+1)+i; fs.append((a,a+1,a+m+2,a+m+1))
    me=bpy.data.meshes.new('bt'); me.from_pydata(vs,[],fs); o=add(me,WD,smooth=True); q=o.modifiers.new('s','SOLIDIFY'); q.thickness=.05
    for s in(-1,1): tube([(-.92+1.84*j/n,s*(.35*(1-abs(j/n*2-1)**2.6)+.01),-.37+.28*abs(j/n*2-1)**3) for j in range(n+1)],.03,GO)
    lathe([(.035,-.6),(.025,.9),(0,.92)],DK,(0,0,0),12); 
    vs=[(.05,-.02,-.2),(.72,-.02,-.2),(.05,-.02,.82)]; sheetm=pbr((.85,.78,.62),.9,0,'cloth',6,.15,(.7,.6,.45))
    for s,w in((1,.75),(-1,.5)):
        V=[];F=[];k=12
        for j in range(k+1):
            for i in range(k+1): u=i/k;v=j/k; V.append((s*(.05+u*w*(1-v)),-.02-.16*sin(u*pi)*(1-v),-.22+1.0*v))
        for j in range(k):
            for i in range(k): a=j*(k+1)+i; F.append((a,a+1,a+k+2,a+k+1))
        me=bpy.data.meshes.new('v'); me.from_pydata(V,[],F); add(me,sheetm,smooth=True)
    star(.13,RE,(.26,-.2,.05),.02); b_(.05,GO,(0,0,.95)); K.water((.02,.10,.20),-.78,1.9,.5,3) if 0 else b_(.98,pbr((.02,.12,.28),.08,0,'rock',5,.5),(0,0,-.86),4,.03,3,(1,.7,.13))
def key():
    def f():
        for i in range(3): a=pi/2+i*2*pi/3; ring(.19,.055,GO,(.23*cos(a),0,.62+.23*sin(a)))
        b_(.13,K.crystal((.25,.5,1),3),(0,-.02,.62),3,sc=(1,.6,1)); lathe([(.06,-.95),(.06,.28),(.11,.30),(.11,.36),(.06,.38)],GO); lathe([(.1,.1),(.12,.13),(.1,.17)],GO); pl([(0,0),(.36,0),(.36,.14),(.26,.14),(.26,.08),(.16,.08),(.16,.20),(.36,.20),(.36,.34),(0,.34)],.09,GO,(.03,0,-.93))
    rot(f,0,.55,0)
def chest():
    box((0,0,-.45),(1.45,.85,.75),WD,bev=.03)
    def lid():
        V=[(.72*0+.43*cos(a),.43*sin(a)*.8) for a in [pi*i/14 for i in range(15)]]
        o=plate(V,[],1.45,WD,(0,0,0),pi/2)
    rot(lid,-.75,0,0,(0,.42-.0,-.05)) if 0 else rot(lambda:K.moved(lid,Matrix.Translation((0,-.43,0))),-.95,0,0,(0,.43,-.07))
    for x in(-.52,.52): box((x,-.01,-.45),(.12,.9,.79),GO,bev=.015)
    pl(rr(.28,.3,.05),.07,GO,(0,-.45,-.28)); b_(.045,INK,(0,-.49,-.26),sc=(1,.4,1)); tube([(0,-.5,-.26),(0,-.5,-.36)],.016,INK)
    rn=random.Random(2); [b_(.10,GO,(rn.uniform(-.55,.55),rn.uniform(-.25,.2),-.08+rn.uniform(-.03,.08)),2,sc=(1,1,.35)) for i in range(38)]; [K.gem(x,-.15,-.06,.24,.1,c,2.5,.3,.3) for x,c in((-.3,(1,.15,.25)),(.05,(.2,.6,1)),(.35,(.2,1,.45)))]; K.sparks(22,(0,0,.4),(.4,.1,.25),(1,.68,.3),9,(.01,.025)); point((0,-.1,.25),(1,.65,.25),16,.1)
def door(ok=True):
    a=arch(1.0,1.75); fr=[(x,y-(.0)) for x,y in arch(1.36,1.95)]; plate(fr,[a],.34,ST,(0,0,-.95))
    for i in range(3): box((0,-.15-.13*i,-.97-.03*i),(1.4+.1*i,.3,.08),DS,bev=.015)
    if ok: plate(a,[],.02,E((1,.62,.22),3.5),(0,.15,-.95)); point((0,-.4,-.2),(1,.65,.3),22,.1)
    def leaf():
        plate([(x+.5,y) for x,y in arch(1.0,1.75)],[],.09,WD,(0,0,0)); [tube([(x,-.055,.05),(x,-.055,1.25)],.012,DK) for x in(.25,.5,.75)]; [box((.5,-.06,z),(.92,.03,.08),IR,bev=.008) for z in(.3,1.05)]; ring(.08,.018,GO,(.82,-.09,.68))
    rot(leaf,0,0,1.15*-1 if ok else 0,(-.5,-.05,-.95))
    if not ok: pl(rr(.34,.28,.05),.12,GO,(0,-.24,-.35)); ring(.11,.03,ST,(0,-.24,-.2),a0=0,a1=pi); b_(.035,INK,(0,-.31,-.33))
def bridge(ok=True):
    for s in(-1,1): b_(.42,DS,(s*.95,0,-.45),4,.25,2,(.75,.9,1.1)); [lathe([(.06,0),(.06,.62),(0,.66)],DK,(s*.68,y,-.15),10) for y in(-.3,.3)]
    n=11
    for i in range(n):
        t=i/(n-1)*2-1; x=t*.64; z=-.08-.20*(1-t*t)
        if not ok and i in(4,5,6): rot(lambda:box((0,0,0),(.10,.58,.05),WD,bev=.012),.4*(i-5),.7*(i-4.5),.3,(x,0,-.62-.1*(i%2))); continue
        box((x,0,z),(.105,.62,.05),WD,(0,-t*.35,0),.012)
    for y in(-.3,.3):
        P=[((i/20*2-1)*.68,y,.42-.24*(1-(i/20*2-1)**2)) for i in range(21)]
        if ok: tube(P,.024,pbr((.55,.40,.22),.9)); [tube([(x,y,z),(x,y,z-.46)],.012,pbr((.55,.40,.22),.9)) for x,_,z in P[2:-1:3]]
        else: tube(P[:7],.024,pbr((.55,.40,.22),.9)); tube(P[14:],.024,pbr((.55,.40,.22),.9))
    b_(.5,pbr((.02,.12,.28),.08,0,'rock',5,.5),(0,0,-.95),4,.03,3,(1.3,.9,.12))
    if ok: K.sparks(16,(0,-.3,.1),(.4,.1,.2),(1,.68,.3),8,(.01,.022))
def moonp():
    o=[(.85*cos(a),.85*sin(a)) for a in [pi*.28+i*(2*pi-pi*.56)/40 for i in range(41)]]; c=.42; r=math.hypot(o[0][0]-c,o[0][1]); a0=math.atan2(o[0][1],o[0][0]-c); o+=[(c+r*cos(a),r*sin(a)) for a in [-a0-(2*pi-2*a0)*i/40 for i in range(1,40)]]
    m=pbr((.95,.78,.40),.55,0,'rock',3,.5,(.75,.52,.2)); q=pl(o,.26,m,(-.1,0,0),bev=.09); q.modifiers['b'].segments=5
    for x,z,r in((.52,.45,.16),(.72,-.05,.11),(.45,-.42,.13)): star(r,E(s=4),(x,-.1,z),.05)
def owlp(): K.owl(0,0,-.98,2.75,0)
def link():
    for s,c in((-1,GO),(1,pbr((.55,.60,.72),.2,1))): rot(lambda:tube([(x,0,z) for x,z in rr(.95,.56,.27,10)],.095,c,True),.5*s,-.55,0,(s*.33,0,s*.20))
    K.sparks(14,(0,-.25,0),(.2,.1,.2),(1,.68,.3),8,(.01,.025))
def medal(ok=True):
    g=GO if ok else pbr((.32,.35,.42),.4,.8); r=pbr((.48,.03,.06),.7,0,'cloth',12) if ok else pbr((.18,.20,.27),.8)
    for s in(-1,1): rot(lambda:pl([(-.18,0),(.18,0),(.18,-.85),(0,-.68),(-.18,-.85)][::-1],.05,r),0,-s*.30,0,(s*.16,.08,-.12))
    lathe_=lambda:lathe([(0,-.08),(.62,-.08),(.66,-.03),(.66,.05),(.60,.09),(.55,.05),(0,.05)],g,seg=64); rot(lathe_,pi/2,0,0,(0,0,.28)); [b_(.05,g,(.66*cos(i*pi/12),0,.28+.66*sin(i*pi/12)),2) for i in range(24)]
    star(.42,pbr((1,.72,.25),.15,1) if ok else pbr((.20,.22,.28),.5,.6),(0,-.10,.28),.10)
def stairs(ok=True):
    for i in range(7): box((-.72+.24*i,.1,-.85+.24*i*.5+0),(.25,.75,.24*i+.16),ST,bev=.015); ok and b_(.05,E(s=9),(-.72+.24*i,-.34,-.70+.24*i),2)
    plate([(x,y) for x,y in arch(.42,.62)],[],.04,E(s=4) if ok else DK,(.72,.42,.72)) if 0 else None
    star(.2,E(s=6) if ok else DS,(.72,.1,1.0),.07)
def starp(ok=True):
    star(.95,pbr((1,.66,.18),.2,.9) if ok else pbr((.30,.26,.20),.7,.2),d=.26)
    if ok: K.sparks(22,(0,-.2,0),(.6,.1,.55),(1,.72,.35),9,(.01,.026))
    else: [tube(p,.03,INK) for p in([(.05,-.16,.75),(-.12,-.16,.25),(.14,-.16,-.08),(-.05,-.16,-.45)],[(.14,-.16,-.08),(.42,-.16,.1)])]
def dome():
    lathe([(0,-.9),(.74,-.9),(.74,-.8),(.64,-.78),(.64,-.1),(.72,-.06),(.72,.02),(0,.02)],ST,seg=48); lathe([(.68*cos(a),.68*sin(a)*1.02) for a in [i*pi/2/16 for i in range(17)]],pbr((.07,.16,.36),.25,.7),(0,0,.02),48)
    box((0,-.50,.42),(.20,.5,.74),INK,(-.62,0,0),.02); rot(lambda:lathe([(0,-.3),(.09,-.3),(.09,.35),(.12,.36),(.12,.44),(0,.44)],GO),.75,0,0,(0,-.60,.50)); [plate(arch(.18,.36),[],.05,E(s=5),(.645*sin(a),-.645*cos(a),-.62),a) for a in(-.8,0,.8)]; K.sparks(12,(0,-.2,.9),(.6,.1,.12),(.8,.9,1),9,(.01,.022))
def runes():
    for i in range(6):
        x=(-.62,0,.62)[i%3]; z=.36 if i<3 else -.40; c=((1,.55,.16),(.35,.6,1),(.3,1,.5),(1,.25,.3),(.75,.4,1),(.3,.9,.95))[i]; b_(.30,DS,(x,0,z),4,.08,1.5,(1,.5,1),seed=i); e=E(c,6)
        g=([(-.1,-.12),(0,.14),(.1,-.12)],[(0,-.15),(0,.15),(.1,.03)],[(-.1,.1),(.1,.1),(-.1,-.1),(.1,-.1)],[(-.1,-.1),(.1,.1)],[(-.1,.12),(0,0),(.1,.12),(0,0),(0,-.15)],[(-.1,0),(0,.13),(.1,0),(0,-.13),(-.1,0)])[i]; tube([(x+a,-.17,z+b) for a,b in g],.018,e)
# ---- casa
def bulb(on=True,z=0,s=1,x=0):
    m=E((1,.56,.13),6,5) if on else pbr((.55,.60,.70),.12,.1); lathe([(0,.86),(.26,.80),(.43,.62),(.50,.38),(.46,.14),(.33,-.10),(.24,-.28),(.22,-.38),(0,-.38)],m,(x,0,z),40)
    for k in range(4): ring(.215-.012*k,.035,pbr((.55,.55,.6),.25,1),(x,0,z-.44-.085*k),ax='z')
    lathe([(.2,-.38),(.19,-.76),(.1,-.84),(0,-.86)],pbr((.35,.35,.4),.35,1),(x,0,z),24)
def tv(on=True,s=1):
    pl(rr(1.85,1.15,.07),.12,DK,(0,0,.14)); pl(rr(1.72,1.02,.04),.02,pbr((.006,.01,.02),.06) if not on else emit((.03,.10,.40),1.1),(0,-.075,.14)); [tube([(x,-.07,z+.14) for x,z in rr(1.77,1.07,.05)],.016,GO,True)]
    lathe([(.07,-.72),(.07,-.42)],GO); lathe([(0,-.80),(.42,-.80),(.42,-.75),(.1,-.71),(0,-.71)],GO,seg=40)
    if on: star(.30,E(s=5),(0,-.12,.14),.04); K.sparks(16,(0,-.15,.14),(.4,.03,.2),(1,.8,.5),7,(.008,.02)); point((0,-.9,.1),(.4,.55,1),10,.2)
def newlamp():
    c=pbr((.48,.28,.12),.85,0,'cloth',7,.15); box((0,0,-.55),(1.2,.85,.75),c,bev=.02); [box((s*.80,0,-.05),(.5,.85,.03),c,(0,s*.55,0)) for s in(-1,1)]; star(.17,GO,(0,-.44,-.55),.03); rot(lambda:bulb(True),0,0,0,(0,0,.40),.58); K.sparks(16,(0,-.2,.5),(.45,.1,.3),(1,.68,.3),8,(.01,.024))
def hub(): house()
def bridgeh():
    pl(rr(.95,.62,.14),.42,WH,(0,0,-.55)); ring(.15,.03,E((.3,.6,1),7),(0,-.23,-.55)); K.sparks(10,(0,-.2,0),(.4,.05,.15),(.5,.75,1),8,(.01,.02))
    for x in(-.6,0,.6): tube([(x*.4,0,-.24),(x*.8,0,.05),(x,0,.2)],.012,E((.3,.6,1),3)); rot(lambda:bulb(True),0,0,0,(x,0,.55 if x else .68),.42)
def tools(): 
    K.gear(-.22,0,.12,.66,12,.2,GO,0); K.gear(.58,.06,-.48,.38,9,.18,pbr((.5,.55,.66),.25,1),.2)
def control():
    rot(lambda:(pl(rr(.66,1.75,.16),.2,pbr((.05,.06,.11),.35)),b_(.085,E((1,.15,.1),4),(0,-.11,.66),sc=(1,.4,1)),ring(.19,.035,GO,(0,-.11,.28)),b_(.08,GO,(0,-.11,.28),sc=(1,.4,1)),[b_(.062,pbr((.6,.66,.8),.4),(x,-.11,z),sc=(1,.4,1)) for x in(-.18,0,.18) for z in(-.12,-.32,-.52)]),0,.28,-.25); [ring(r,.022,E((.35,.65,1),4),(.38,0,.80),a0=.0,a1=pi*.42) for r in(.2,.34,.48)] if 0 else None
def search(): rot(lambda:tv(False),0,0,0,(-.12,.3,.12),.82); rot(glassm,0,0,0,(.32,-.35,-.32),.62)
def wifi():
    pl(rr(1.1,.3,.1),.55,pbr((.06,.08,.16),.35),(0,0,-.72)); [b_(.035,E((.3,1,.5),6),(x,-.29,-.72),2) for x in(-.3,-.15,0)]; [lathe([(.04,0),(.03,.5),(0,.52)],pbr((.06,.08,.16),.35),(s*.44,.1,-.58),12) for s in(-1,1)]
    b_(.085,E((.3,.6,1),6),(0,0,-.30)); [ring(r,.05,E((.3,.6,1),4),(0,0,-.30),a0=pi*.22,a1=pi*.78) for r in(.35,.65,.95)]
def certificate():
    pl(rr(1.6,1.15,.03),.05,PA,(0,0,.1)); [tube([(x,-.03,z+.1) for x,z in rr(1.45,1.0,.03)],.012,GO,True)]; [tube([(-w,-.035,z),(w,-.035,z)],.02,INK) for w,z in((.45,.42),(.55,.22),(.5,.05),(.25,-.12))]; rot(lambda:medal(True),0,0,0,(.45,-.12,-.42),.42)
def runestone():
    b_(.92,DS,(0,0,0),5,.05,1.4,(1,.5,1)); ring(.66,.035,GO,(0,-.42,0))
def phonep():
    rot(lambda:(pl(rr(.86,1.75,.13),.11,pbr((.04,.05,.09),.25,.5)),pl(rr(.78,1.66,.1),.02,emit((.03,.10,.40),1.1),(0,-.062,0)),star(.24,E(s=5),(0,-.1,.1),.04),b_(.02,INK,(0,-.08,.76))),0,.18,-.25); K.sparks(16,(0,-.3,.1),(.5,.05,.5),(1,.7,.35),8,(.01,.022))
T=dict(lantern=lantern,lantern_off=lambda:lantern(False),lighthouse=lighthouse,house=house,pair=pair,books=books,shelf=shelf,openbook=openbook,feather=feather,map=mapa,map_off=lambda:mapa(False),letter=letter,glass=glassm,sign=sign,shield=shield,rain=rain,rain_off=lambda:rain(False),wands=wands,hourglass=hourglass,garden=garden,garden_off=lambda:garden(False),ice=ice,cloud=cloud,boat=boat,key=key,box=chest,door=door,door_off=lambda:door(False),bridge=bridge,bridge_off=lambda:bridge(False),moon=moonp,owl=owlp,link=link,medal=medal,medal_off=lambda:medal(False),stairs=stairs,stairs_off=lambda:stairs(False),star=starp,star_off=lambda:starp(False),dome=dome,runes=runes,lamp=bulb,lamp_off=lambda:bulb(False),tv=tv,tv_off=lambda:tv(False),new_lamp=newlamp,hue=bridgeh,tools=tools,control=control,search=search,wifi=wifi,certificate=certificate,rune_stone=runestone,phone=phonep)
if __name__=='__main__':
    px,spp,th,out=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]; ns=sys.argv[5:] or list(T)
    for n in ns:
        try:
            s=reset(px,px,100,spp); s.render.film_transparent=True; s.render.threads=th; K._au.clear(); _e.clear(); mats(); R.seed(5); world((.16,.17,.26),1.0)
            T[n](); area((-3,-4,4),(0,0,0),(1,.80,.55),330,2.2); area((4,-2,1.2),(0,0,0),(.35,.5,1),150,2.5); area((1.5,3.5,3),(0,0,.1),(.65,.75,1),420,1.6); area((0,-6,.3),(0,0,0),(1,.95,.9),60,3)
            camera((0,-7.6,1.35),(0,0,.0),102); s.render.image_settings.color_mode='RGBA'; render(f'{out}/{n}.png')
        except Exception as e: print('ERRO',n,repr(e))
