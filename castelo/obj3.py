import sys; import objetos as O; from objetos import *; from objetos import rr
LF=lambda:pbr((.06,.24,.09),.75,0,'cloth',5,.3,(.02,.10,.05))
def nuvem(o):
    m=pbr((.80,.86,1),.95) if not o else pbr((.45,.52,.70),.95); cloudy(m,(0,0,0) if not o else (-.34,.1,.06),1.0 if not o else .72)
    if o: cloudy(m,(.52,.1,-.12),.55)
def arvore(o):
    bk=pbr((.22,.12,.06),.9,0,'rock',2.5,.8,(.08,.045,.03)); lathe([(.46,-.95),(.30,-.78),(.23,-.45),(.20,-.05),(.24,.30)],bk,seg=24)
    for a in range(5): q=a*1.26; tube([(.2*cos(q),.2*sin(q),-.72),(.42*cos(q),.34*sin(q),-.90),(.62*cos(q),.5*sin(q),-.98)],.075,bk)
    lf=LF()
    for x,y,z,r in((-.40,0,.28,.40),(.42,0,.26,.40),(0,-.05,.62,.42),(0,-.28,.26,.32),(-.22,.2,.5,.4),(.26,.2,.5,.4)): b_(r,lf,(x,y,z),4,.20,5)
    b_(.135,pbr((.012,.006,.004),.95) if o else pbr((.10,.05,.025),.9),(0,-.20,-.38),3,sc=(1,.35,1.3)); tube([(.15*cos(i*pi/12),-.235,-.38+.19*sin(i*pi/12)) for i in range(24)],.032,bk,True)
def arbusto(o):
    lf=LF(); g=.24 if o else 0
    for s in(-1,1):
        for x,y,z,r in((.34,0,-.26,.36),(.62,.05,-.36,.27),(.28,-.16,-.42,.28)): b_(r,lf,(s*(x+g),y,z),4,.22,5)
        for i in range(5): a=i*1.3; b_(.055,pbr((.75,.03,.05),.25),(s*(.42+g+.26*cos(a)),-.36,-.26+.22*sin(a)),3)
    if not o: b_(.46,lf,(0,-.02,-.12),4,.22,5); [b_(.055,pbr((.75,.03,.05),.25),(.22*cos(a),-.42,-.10+.20*sin(a)),3) for a in(0,2,4)]
def bau(o):
    if o:
        box((0,0,-.35),(1.6,.72,.62),O.WD,bev=.03); rot(lambda:(box((0,-.36,0),(1.6,.72,.10),O.WD,bev=.03),[box((x,-.36,0),(.10,.75,.13),O.GO,bev=.015) for x in(-.62,.62)]),-1.15,0,0,(0,.36,-.02)); box((0,-.02,-.03),(1.45,.58,.05),pbr((.12,.01,.03),.95,0,'cloth',14))
        for x in(-.62,.62): box((x,0,-.35),(.10,.76,.66),O.GO,bev=.015)
        pl(rr(.24,.26,.04),.06,O.GO,(0,-.38,-.30)); return
    box((0,0,-.35),(1.6,.80,.62),O.WD,bev=.03)
    vs=[(x,.40*cos(a*pi/12),-.04+.30*sin(a*pi/12)) for a in range(13) for x in(-.80,.80)]; me=bpy.data.meshes.new('t'); me.from_pydata(vs,[],[(2*i,2*i+1,2*i+3,2*i+2) for i in range(12)]+[tuple(range(0,26,2)),tuple(range(25,0,-2))]); add(me,O.WD)
    for x in(-.62,.62): box((x,0,-.35),(.10,.84,.66),O.GO,bev=.015); tube([(x,.42*cos(a*pi/12),-.04+.32*sin(a*pi/12)) for a in range(13)],.05,O.GO)
    box((0,0,-.04),(1.66,.86,.06),O.GO,bev=.015); pl(rr(.26,.30,.04),.06,O.GO,(0,-.44,-.14)); b_(.035,O.INK,(0,-.48,-.12),sc=(1,.5,1.4))
def pedra(o):
    m=pbr((.34,.37,.46),.85,0,'rock',2.2,.7,(.18,.20,.28)); mo=pbr((.06,.20,.07),.95,0,'cloth',9)
    f=lambda:(b_(.72,m,(0,0,0),4,.35,1.3,(1.15,.8,.72)),b_(.30,mo,(-.28,-.10,.40),4,.3,3,(1.2,.9,.35)))
    rot(f,0,.45 if o else 0,0,(.18,0,.10) if o else (0,0,-.42))
    if o: b_(.62,pbr((.012,.012,.02),.95),(0,-.05,-.82),4,.1,2,(1.15,.7,.16))
def cogumelo(o):
    w=pbr((.85,.75,.58),.6); r=pbr((.62,.03,.05),.3); lathe([(.26,-.92),(.20,-.5),(.17,-.1),(.20,.1)],w,seg=32)
    def cap():
        lathe([(.001,.60),(.30,.54),(.58,.34),(.74,.06),(.76,-.04),(.70,-.08)],r,seg=48); lathe([(.70,-.08),(.20,.02),(.001,.02)],w,seg=48)
        for a,h,q in((-1.9,.44,.50),(-1.1,.30,.64),(-2.6,.25,.67),(-1.5,.14,.735),(-.5,.42,.50),(.2,.2,.69),(3.0,.43,.50)): b_(.085,w,(q*cos(a),q*sin(a),h),3,sc=(1,.6,1) if 0 else (1,1,.8))
    rot(cap,0,.38 if o else 0,0,(.10,0,.16) if o else (0,0,.06))
    for x,h in((-.55,.22),(.52,.16)): lathe([(.07,-.92),(.05,-.92+h)],w,(x,-.1,0),20); lathe([(.001,h*.9-.92+.16),(.14,h-.92+.05),(.17,h-.92)],r,(x,-.1,0),24)
U={f'hide_{k}{"_open" if o else ""}':(lambda f=f,o=o:f(o)) for k,f in dict(cloud=nuvem,tree=arvore,bush=arbusto,chest=bau,rock=pedra,mushroom=cogumelo).items() for o in(0,1)}
if __name__=='__main__':
    px,spp,th,out=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]
    for n in sys.argv[5:] or list(U):
        try:
            s=reset(px,px,100,spp); s.render.film_transparent=True; s.render.threads=th; K._au.clear(); O._e.clear(); O.mats(); R.seed(5); world((.16,.17,.26),1.0)
            U[n](); area((-3,-4,4),(0,0,0),(1,.80,.55),330,2.2); area((4,-2,1.2),(0,0,0),(.35,.5,1),150,2.5); area((1.5,3.5,3),(0,0,.1),(.65,.75,1),420,1.6); area((0,-6,.3),(0,0,0),(1,.95,.9),60,3)
            camera((0,-7.6,1.35),(0,0,-.1),98); s.render.image_settings.color_mode='RGBA'; render(f'{out}/{n}.png')
        except Exception as e: import traceback; traceback.print_exc(); print('ERRO',n,repr(e))
