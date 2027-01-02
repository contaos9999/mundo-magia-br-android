from cenas2 import *
"os outros 32 feiticos: o efeito descrito no app acontecendo diante de quem conjura"
M4=Matrix; T_=lambda *a:Matrix.Translation(a); E4=lambda *a:Eu(a).to_matrix().to_4x4()
def quem(cor,q='conj',w=8,tocha=True): salao(tocha); return conjura(q,BR,pi-.22,cor,w)
def peito(J): return (J('spine02')+J('spine01'))/2
def topo(J): return J('head')+Vector((0,0,.10))
def brilho(c,r,cor,f=2.,d=.4,esc=3,corte=(.44,.72)): nuvem(tuple(c),r,vol(d,(.95,.95,1),(cor,tuple(min(1,x*.5+.5) for x in cor)),f,esc,7,corte,dist=2.8))
def raio_(a,b,r,cor,n=5,seed=1,f=34):
    "descarga eletrica ramificada, como um raio fotografado"
    import random; rr=random.Random(seed); a,b=Vector(a),Vector(b); pts=[a,b]; amp=(b-a).length*.13; cl=tuple(min(1,x*.70+.30) for x in cor)
    for _ in range(6):
        nv=[pts[0]]
        for u,v in zip(pts,pts[1:]): nv+=[(u+v)/2+Vector([rr.gauss(0,1) for _ in range(3)])*amp*.55,v]
        pts=nv; amp*=.52
    o=tube([tuple(q) for q in pts],1,emit(cl,f)); L=len(pts)
    for k,pp in enumerate(o.data.splines[0].points): pp.radius=r*.34*(1-.85*k/L)
    o2=tube([tuple(q) for q in pts],1,vol(0,(1,1,1),(cor,cl),9,6,3,(.25,.7),'livre',dist=1.5))
    for k,pp in enumerate(o2.data.splines[0].points): pp.radius=r*5*(1-.75*k/L)
    for j in range(n): k=rr.randrange(8,L-6); dd=(pts[-1]-pts[0]).normalized()+Vector([rr.gauss(0,.7) for _ in range(3)]); raio_(pts[k],pts[k]+dd*(b-a).length*rr.uniform(.18,.42),r*.45,cor,n//3,seed*7+j,f*.7)
def fiapo(P_,r,cor,f=9,d=.0):
    "fio de luz solta, grosso e desfeito como fumaca"
    o=tube(fino(P_,60),1,vol(d,(1,1,1),(cor,tuple(min(1,x*.5+.5) for x in cor)),f,9,6,(.34,.66),'livre',dist=2.5))
    for k,p in enumerate(o.data.splines[0].points): p.radius=r*(.35+.65*sin(min(1,(k+2)/50)*pi)**.7)
def abobora(c,s,seed=0,rz=0):
    la=pbr((.62,.20,.022),.42,0,'rock',3,.25,(.42,.11,.012)); ta=pbr((.10,.13,.04),.8,0,'wood',4,.8); n,m=96,40; V=[]
    for j in range(m+1):
        t=j/m*pi
        for i in range(n): a=i/n*2*pi; g=1-.13*abs(cos(a*5))**6*sin(t)**.4*0-.12*(1-abs(sin(a*5))**.5)*sin(t)**.5; r=sin(t)*g; V.append((r*cos(a)*1.04,r*sin(a),cos(t)*.76*(1-.22*math.exp(-(t/.34)**2))))
    me=bpy.data.meshes.new('ab'); me.from_pydata(V,[],[(j*n+i,j*n+(i+1)%n,(j+1)*n+(i+1)%n,(j+1)*n+i) for j in range(m) for i in range(n)]); [setattr(f,'use_smooth',True) for f in me.polygons]; K.moved(lambda:(add(me,la),tube([(0,0,.55),(.02,.0,.74),(.09,.02,.88),(.18,.03,.95)],.065,ta)),T_(c[0],c[1],c[2]+.74*s)@Matrix.Rotation(rz,4,'Z')@Matrix.Scale(s,4))
def arresto_momentum():
    cor=(.55,.75,1); t=quem(cor); J=P.traz('empurrado',M=T_(.20,1.75,1.10)@E4(-1.38,0,-1.2)@Matrix.Rotation(1.0,4,'Z')@T_(0,0,-.9)); c=(J('spine02')+J('spine01'))/2
    nuvem((.42,1.2,.46),(.85,.55,.30),vol(3.0,(.86,.92,1),(cor,(.85,.95,1)),1.0,2.2,8,(.44,.72),dist=3)); nuvem((.42,1.2,.14),(1.2,.8,.20),vol(4,(.82,.80,.78),None,0,2,7,(.46,.74),dist=2)); rajada(t,(c.x+.05,c.y-.25,.50),cor,.16,.16,.5); point((.4,.9,.55),cor,16,.2); pedras((.42,1.1,.6),50,.7,.010); brasas((.42,1.1,.6),(.4,.25,.2),50,(.7,.85,1),9,(.0007,.0018),(0,0,1),.02); luzes((.4,1.2,1.2)); quadro((.4,1.1,1.1),1.16,50)
def bau_aberto(c,s=.5,rz=.3): rot(chest,0,0,rz,c,s)
def petrificus_totalus():
    cor=(.50,.72,1); salao(); t=conjura('conj',BR,pi-.22,cor,9); J,c=alvo_('petrificus',(.54,1.40,0),-.50); rajada(t,c,cor,.16,1.3,3); [nuvem((c.x,c.y+.05,z),(r,.24,.24),vol(1.2,(.88,.94,1),((.35,.55,1),(.85,.94,1)),.5,3.2,7,(.50,.72),dist=3)) for z,r in((.5,.26),(1.0,.26),(1.45,.24))]
    point(tuple(c+Vector((0,-.25,0))),cor,12,.1); brasas(tuple(c),(.16,.10,.35),60,(.75,.88,1),16,(.0006,.0016),(0,0,.3),.05); luzes((.5,1.6,.9),38,62); quadro((.50,1.45,.98),1.42,44)
def stupefy():
    cor=(1,.10,.05); salao(); t=conjura('conj',BR,pi-.22,cor,12); J,c=alvo_('stupefy',(.32,1.10,0),-.42); rajada(t,c,cor,.18,1.9,5); brilho(c,(.28,.14,.28),cor,2.2,.15,4); point(tuple(c+Vector((0,-.18,0))),cor,22,.09); brasas(tuple(c),(.12,.08,.12),80,(1,.34,.12),25,(.0008,.002),(0,.3,.5),.10); nuvem((.5,2.1,.12),(1.3,1.1,.18),vol(2.0,(.80,.74,.68),None,0,2,7,(.46,.74),dist=2)); luzes((.5,1.7,.9),38,60); quadro((.50,1.50,.98),1.42,44)
def flipendo():
    cor=(.55,.75,1); salao(); t=conjura('conj',BR,pi-.22,cor,12); J,c=alvo_('flipendo',(.34,1.10,0),-.34); rajada(t,c,(.45,.65,1),.24,.5,1); nuvem(tuple(c),(.40,.16,.40),vol(1.2,(.86,.92,1),((.25,.42,.9),(.8,.9,1)),.35,3.0,7,(.48,.72),dist=3)); point(tuple(c+Vector((0,-.15,0))),(.6,.78,1),12,.1); pedras((.5,1.6,.10),80,.7,.012); poeira((.5,1.9,.14),(1.2,1.0,.22),3); brasas(tuple(c),(.14,.08,.14),40,(.7,.85,1),16,(.0006,.0018),(0,.5,.3),.08); luzes((.5,1.7,1.0),40,62); quadro((.50,1.55,1.05),1.44,45)
def expelliarmus():
    cor=(1,.22,.10); salao(); t=conjura('conj',BR,pi-.22,cor,10); J,c=alvo_('desarma',(.58,1.45,0),-.30); m=J('wrist.R'); d=(J('finger3-1.R')-m).normalized(); pa=(J('finger3-2.R')+J('finger1-3.R'))/2; a0=set(bpy.context.scene.objects); varinha_real(pa-d*.055,pa+d*.29,None); P.VISTOS.pop()
    cl_=pbr((.60,.36,.15),.35,0,'wood',9,.5)
    for o in set(bpy.context.scene.objects)-a0:
        o['solta']=1
        if o.type=='MESH': o.data.materials.clear(); o.data.materials.append(cl_)
    import acoes; acoes.ALVO[0]=tuple(pa); rajada(t,pa,cor,.12,1.5,3); brilho(pa,(.16,.14,.16),cor,1.8,.12,4); point(tuple(pa+Vector((0,-.18,0))),cor,14,.07); brasas(tuple(pa),(.06,.06,.06),70,(1,.42,.14),25,(.0008,.002),(-.4,-.2,.6),.10); luzes((.46,1.4,1.1),42,60); quadro((.44,1.20,1.16),1.42,46)
def cistem_aperio():
    cor=(1,.72,.30); t=quem(cor,'conja'); rot(chest,0,0,.32,(.44,1.15,.62),.56); box((.44,1.2,.075),(1.25,.95,.15),pbr((.25,.22,.21),.82,0,'rock',4,.6),bev=.02)
    brilho((.44,1.12,1.12),(.40,.28,.46),cor,1.6,.3,2.4); point((.44,.95,1.15),cor,26,.12); rajada(t,(.36,.95,.95),cor,.10,1.1,2); brasas((.44,1.1,1.25),(.22,.15,.3),90,(1,.74,.32),22,(.0007,.002),(0,0,1),.04); luzes((.44,1.1,.9)); quadro((.44,1.1,.95),1.18,52)
def diffindo():
    cor=(.70,.85,1); t=quem(cor); au=pbr((.62,.40,.13),.34,1,'rock',20,.3); c=(.30,.014,.022); y=1.45; fn=lambda u:1.42+.22*(u-.5)+.030*K.noise.noise((u*9,3,1))+.012*K.noise.noise((u*40,7,2))
    for lado in(1,-1):
        nx,nz=60,50; V=[]
        for j in range(nz+1):
            v=j/nz
            for i in range(nx+1):
                u=i/nx; z0=fn(u); z=z0+(2.62-z0)*v if lado>0 else (z0-.16-.10*u)-(z0-.45)*v; cur=.10*(1-v)**2*(1 if lado>0 else 1.6); V.append((-.18+u*1.24+(.05*(1-v) if lado<0 else 0),y-.045*sin(u*pi*7+v*2)*(.5+.5*v)-cur,z-(0 if lado>0 else .03*sin(u*5))))
        me=bpy.data.meshes.new('t'); me.from_pydata(V,[],[(j*(nx+1)+i,j*(nx+1)+i+1,(j+1)*(nx+1)+i+1,(j+1)*(nx+1)+i) for j in range(nz) for i in range(nx)]); so=add(me,pbr(c,.95,0,'cloth',26,.6,tuple(v*.5 for v in c)),smooth=True).modifiers.new('s','SOLIDIFY'); so.thickness=.012
        fr=pbr((.45,.06,.06),.95,0,'cloth',60,.3)
        for i in range(0,nx+1): b=Vector(V[i]); [tube([tuple(b),tuple(b+Vector((R.gauss(0,.006),-.01,-lado*R.uniform(.01,.045))))],.0012,fr) for _ in range(5)]
    tube([(-.28,y,2.64),(1.16,y,2.64)],.022,au); g=[Vector((-.16+1.2*u,y-.14,fn(u)-.07-.05*u)) for u in(i/40 for i in range(41))]; fiapo(g,.045,cor,7); point((.35,y-.4,1.36),cor,12,.10); brasas((.4,y-.15,1.36),(.45,.05,.06),80,(.8,.9,1),22,(.0007,.002),(.9,-.2,.2),.05); rajada(t,tuple(g[8]),cor,.06,1.2,3); luzes((.4,1.4,1.4)); quadro((.4,1.3,1.4),1.34,50)
def dissendium():
    world((.03,.04,.09),.25); cor=(1,.70,.34); st=pbr((.19,.17,.17),.88,0,'brick',1.7,.9); ar=pbr((.25,.22,.21),.82,0,'rock',4,.6); ch=pbr((.11,.10,.12),.32,0,'floor',1.0,.45,(.045,.045,.06)); fy=2.3; t=conjura('conj',BR,pi-.22,cor,8)
    for x0,x1 in((-3,-.06),(.98,3)): box(((x0+x1)/2,fy,2),(x1-x0,.4,4.4),st)
    box((.46,fy,3.2),(1.04,.4,1.9),st); box((0,0,-.05),(9,fy*2+.4,.1),ch); box((-2.3,0,2),(.3,9,4.4),st); box((2.5,0,2),(.3,9,4.4),st)
    [box((.46,fy+.1+.30*k,-.10-.19*k),(1.04,.34,.20),ar,bev=.01) for k in range(9)]; [box((x,fy+2.2,.2),(.3,4.6,5),st) for x in(-.22,1.14)]; box((.46,fy+4.6,0),(2,.3,6),st); box((.46,fy+2.4,2.5),(1.5,4.6,.3),st); point((.46,fy+1.5,1.0),(1,.60,.25),75,.15); area((.46,fy+2.6,1.9),(.46,fy-1,.6),(1,.64,.30),70,.5)
    b=box((0,0,0),(1.06,.34,2.24),st,bev=.02); b.matrix_world=T_(1.30,fy-.48,1.12)@Matrix.Rotation(-.50,4,'Z'); ga=pbr((.27,.25,.24),.8,0,'rock',4,.7)
    # a estatua da bruxa corcunda, de um olho so, esconde a passagem e gira junto com a parede
    pe=pbr((.33,.32,.30),.85,0,'rock',7,.6); a0=set(bpy.context.scene.objects); F0=T_(.46,fy-.03,1.12); D=b.matrix_world@F0.inverted(); J=P.traz('bruxa',(.46,1.72,.34),-.22); g=next(o for o in bpy.context.scene.objects if o.type=='EMPTY' and o not in a0)
    for o in g.instance_collection.objects:
        if o.data: o.data.materials.clear(); o.data.materials.append(pe)
    box((.46,1.74,.17),(.78,.62,.34),pe,bev=.03); hd=J('head'); pu=(J('finger3-2.R')+J('finger1-3.R'))/2; K.ball(.19,pe,tuple(J('spine01')+Vector((.06,.14,.02))),4,.06,3,(1,.8,1)); tube([(pu.x,pu.y,.34),(pu.x+.01,pu.y,.8),(pu.x,pu.y,pu.z+.10),(pu.x+.05,pu.y-.02,pu.z+.16)],.017,pe); ol=(J('eye.R') if 0 else hd)+Vector((-.045,-.115,.085)); K.ball(.026,pbr((.02,.02,.02),.9),tuple(ol),3,.02,2,(1.3,.45,1))
    bpy.context.view_layer.update()
    for o in set(bpy.context.scene.objects)-a0: o['estatua']=1; o.matrix_world=D@o.matrix_world
    poeira((.5,fy-.5,.20),(1.0,.5,.34),7); poeira((.95,fy-.4,1.3),(.35,.3,1.1),2.5); pedras((.6,fy-.5,.1),60,.7,.014); rajada(t,(.42,fy-.1,1.25),cor,.14,.7,2); brasas((.45,fy-.2,1.2),(.4,.1,.6),60,(1,.72,.34),18,(.0008,.002),(0,-.6,.2),.04); fog(.03,(0,1,1.5),(5,6,4),(.9,.8,.7),.4); luzes((.45,2,1.2),30,46); quadro((.45,1.9,1.2),1.20,48)
def engorgio():
    cor=(1,.62,.20); t=quem(cor,'conja'); h=mesa(.44,1.10,.62,1.25,.75); abobora((-.02,.86,h),.065,1,.3); abobora((.20,.90,h),.12,2,1); abobora((.66,1.18,h),.40,3,.2)
    nuvem((.60,1.1,h+.34),(.62,.50,.50),vol(.5,(1,.95,.88),((1,.5,.14),(1,.85,.5)),.6,2.4,8,(.50,.74),dist=3)); rajada(t,(.46,.82,h+.48),cor,.20,.9,2); point((.35,.5,1.35),cor,7,.1); brasas((.55,.9,h+.4),(.35,.2,.3),60,(1,.72,.34),16,(.0008,.002),(.3,0,1),.03); luzes((.5,1.1,1.0)); quadro((.5,1.0,1.0),1.18,52)
def reducio():
    cor=(.50,.72,1); t=quem(cor); h=mesa(.44,1.10,.62,1.25,.75); rot(chest,0,0,.30,(.76,1.28,h+.28),.30); rot(chest,0,0,.30,(.34,1.0,h+.145),.155); rot(chest,0,0,.30,(.08,.84,h+.064),.068)
    for c,r,f in(((.76,1.25,h+.28),.46,.45),((.34,.98,h+.16),.25,.8),((.08,.84,h+.08),.13,1.8)): brilho(c,r,cor,f,.3,3.4,(.50,.74))
    rajada(t,(.28,.80,h+.24),cor,.10,1.2,2); point((.1,.6,h+.35),cor,5,.06); brasas((.3,.95,h+.25),(.3,.15,.12),60,(.75,.88,1),16,(.0007,.0018),(-1,-.5,-.3),.05); luzes((.45,1.1,.9)); quadro((.3,.95,.9),1.16,56)
def planta(c,s,n=11,rz=0,flor=False):
    ve=pbr((.035,.16,.035),.45,0,'rock',9,.5,(.02,.09,.02)); ca=pbr((.07,.12,.035),.6); va=pbr((.34,.12,.05),.8,0,'rock',5,.4)
    def f():
        for k in range(n):
            a=k*2.4; z=.10+.055*k; L=.16+.10*sin(k/n*pi); H=[(0,0,z*.8),(L*.35*cos(a),L*.35*sin(a),z+.05),(L*.8*cos(a),L*.8*sin(a),z+.07)]; tube(H,.006,ca); V=[]; nu,nv=8,14; d=Vector((cos(a),sin(a),.15)); w=Vector((-sin(a),cos(a),0))
            for j in range(nv+1):
                v=j/nv; W=.085*sin(pi*v**.8)**.8*(1+.10*sin(v*40)); p=Vector(H[-1])+d*v*.26+Vector((0,0,-.16*v*v))
                for i in range(nu+1): u=i/nu*2-1; V.append(tuple(p+w*u*W+Vector((0,0,.035*abs(u)+.008*sin(v*26+abs(u)*5)))))
            me=bpy.data.meshes.new('f'); me.from_pydata(V,[],[(j*(nu+1)+i,j*(nu+1)+i+1,(j+1)*(nu+1)+i+1,(j+1)*(nu+1)+i) for j in range(nv) for i in range(nu)]); add(me,ve,smooth=True)
        tube([(0,0,0),(.01,0,.3),(-.01,.01,.06*n)],.011,ca); lathe([(0,-.16),(.10,-.16),(.125,-.02),(.14,-.02),(.14,.02),(.115,.02),(.11,0),(0,0)],va,(0,0,0),40); K.ball(.105,pbr((.05,.03,.02),.95,0,'rock',20,1),(0,0,-.005),3,.1,3,(1,1,.25))
    K.moved(f,T_(*c)@Matrix.Rotation(rz,4,'Z')@Matrix.Scale(s,4))
def episkey():
    cor=(1,.80,.42); t=quem(cor,'conja',6); J=P.traz('rindo',(.40,1.02,0),-.20); m=(J('wrist.R')+J('wrist.L'))/2; brilho(m,(.20,.16,.18),cor,1.1,.1,4); rajada(t,m+Vector((-.03,-.08,0)),cor,.10,.9,1.5); point(tuple(m+Vector((0,-.16,.03))),cor,4,.06); brasas(tuple(m),(.13,.08,.12),60,(1,.84,.48),14,(.0006,.0016),(0,0,1),.02)
    fx=pbr((.80,.74,.62),.95,0,'cloth',60,.6); a,b=J('wrist.L'),J('lowerarm01.L'); d=(b-a); Q=d.to_track_quat('Z','Y').to_matrix().to_4x4(); o=tube([tuple(T_(*(a+d*(.06+.5*k/160)))@Q@Vector(((.049+.010*k/160)*cos(k*.33),(.049+.010*k/160)*sin(k*.33),0))) for k in range(160)],.0085,fx); luzes((.4,1,1.3)); quadro((.4,1.0,1.3),1.24,58)
def finite_incantatem():
    cor=(.62,.80,1); t=quem(cor); h=mesa(.46,1.25,.62,1.1,.6)
    for x,z,a,k in((.10,1.62,.5,0),(.52,1.42,1.2,1),(.90,1.70,2.2,3),(.34,1.02,.2,2),(.82,1.00,2.9,4)): livro((x,1.18,z),a*.6,a*.3,a,CO[k],.9,(1,1,1.2)); nuvem((x,1.18,z+.22),(.16,.12,.26),vol(1.6,(.85,.90,1),(cor,(.9,.96,1)),.30,3.4,8,(.47,.72),dist=3))
    livro((.46,1.22,h+.036),0,0,.5,CO[2]); rajada(t,(.45,1.0,1.35),cor,.34,.5,2); nuvem((.48,1.15,1.35),(.72,.35,.62),vol(1.3,(.86,.92,1),(cor,(.9,.96,1)),.25,2.2,8,(.50,.74),dist=3)); point((.4,.8,1.5),cor,12,.15); brasas((.5,1.1,1.35),(.4,.15,.35),90,(.75,.88,1),14,(.0007,.0018),(0,0,-1),.05); luzes((.48,1.2,1.2)); quadro((.48,1.1,1.25),1.25,52)
def homenum_revelio():
    cor=(.30,.62,1); salao(False,4.6); t=conjura('conj',BR,pi-.22,cor,8)
    for n,x,y,rz in(('atordoado',-.02,2.5,.3),('rindo',.62,1.75,-.4),('correndo',1.02,3.1,-.5)):
        J=P.traz(n,(x,y,0),rz); c=peito(J); nuvem((x,y,1.0),(.42,.40,1.02),vol(.35,(.85,.93,1),((.10,.35,1),(.55,.82,1)),.85,2.6,8,(.46,.72),dist=3)); area((x,y+.9,1.9),(x,y,1.1),(.35,.66,1),55,.5); area((x-.8,y-.6,.4),(x,y,1.0),(.35,.66,1),18,.4)
    P.VISTOS[1:]=P.VISTOS[1:3]; rajada(t,(.30,1.5,1.25),cor,.60,.35,2); nuvem((.4,2.3,.15),(1.9,1.3,.25),vol(3,(.55,.75,1),None,0,1.8,7,(.46,.74),dist=2)); area((-1,-.6,2.3),(.4,2,1.2),(.9,.9,1),14,.5); quadro((.45,2.0,1.1),1.22,46)
def muffliato():
    cor=(.60,.66,1); salao(True,3.8); t=conjura('conj',BR,pi-.22,cor,6); J=P.traz('atordoado',(.10,2.05,0),.85); J2=P.traz('rindo',(.72,2.05,0),-.85); import cenas_base as cb; E=bolha((.41,2.0,0),1.0,(.34,.40,.9)); m=E.data.materials[0]; E.hide_render=True; lathe([(1.02*sin(i/40*pi/2),2.02*cos(i/40*pi/2)) for i in range(41)],m,(.41,2.05,0),96); [nd.inputs[4].__setattr__('default_value',.55) for nd in m.node_tree.nodes if nd.type=='MAP_RANGE']
    rajada(t,(.20,1.15,1.45),cor,.16,.7,1.5); nuvem((.41,2.0,.16),(1.15,.9,.22),vol(3.5,(.70,.72,.95),None,0,2,7,(.46,.74),dist=2)); area((.4,1.9,2.9),(.41,2.05,1.2),(.85,.85,1),40,.6); point((.41,1.5,1.5),(1,.85,.7),9,.2); luzes((.41,2,1.3),40,50); quadro((.41,1.9,1.2),1.24,48)
def obliviate():
    cor=(.70,.82,1); t=quem(cor,'conja',6); J=P.traz('petrificado',(.38,1.02,0),-.25); h=topo(J)+Vector((-.07,-.06,.02)); tv=Vector(t)
    for k in range(7): fa=k*.9; am=.05+.018*k; fiapo([tuple(h.lerp(tv,u)+Vector((.02*sin(u*9+fa),.03*cos(u*7+fa),am*sin(u*pi)+.022*sin(u*11+fa)))) for u in(i/40 for i in range(41))],.026+.006*(k%3),(.55,.72,1),10)
    brilho(h,(.12,.10,.12),cor,1.6,.1,5); nuvem(tuple(h.lerp(tv,.5)+Vector((0,0,.10))),(.30,.12,.16),vol(.9,(.9,.95,1),(cor,(.95,.98,1)),.5,4,8,(.48,.72),dist=3)); point(tuple(h.lerp(tv,.4)+Vector((0,-.10,.1))),cor,5,.06); brasas(tuple(h.lerp(tv,.5)),(.2,.05,.06),40,(.85,.92,1),12,(.0005,.0014),(-1,-.5,0),.03); luzes((.38,1,1.4),34,50); quadro((.35,1.0,1.55),1.36,62)
def passaro(c,d,s,fase,seed=0):
    "passaro pequeno em voo: corpo, cabeca, bico, cauda e asas de penas separadas"
    pr=pbr((.035,.045,.075),.55,0,'cloth',18,.5,(.018,.022,.045)); bc=pbr((.45,.24,.04),.4); cl=pbr((.20,.19,.20),.8,0,'cloth',20,.4)
    def pen(a,b,w):
        a,b=Vector(a),Vector(b); v=b-a; n_=v.cross(Vector((0,0,1))); n_=(n_.normalized() if n_.length>1e-4 else Vector((1,0,0)))*w; V=[]
        for j in range(9): q=j/8; W=sin(pi*min(1,.12+q*.88))**.55 if q<.97 else .1; p=a+v*q+Vector((0,0,-.03*q*q)); V+=[tuple(p-n_*W*.6),tuple(p+Vector((0,0,.004))),tuple(p+n_*W)]
        me=bpy.data.meshes.new('pn'); me.from_pydata(V,[],[(j*3+i,j*3+i+1,j*3+i+4,j*3+i+3) for j in range(8) for i in range(2)]); add(me,pr,smooth=True)
    def f():
        K.ball(.10,pr,(0,0,0),3,.05,2,(.85,1.7,.85)); K.ball(.085,cl,(0,-.05,-.022),3,.04,2,(.8,1.4,.75)); K.ball(.066,pr,(0,-.185,.045),3,.03,2); lathe([(.018,0),(.010,.03),(.001,.055)],bc,(0,0,0),10).matrix_world=T_(0,-.240,.042)@Matrix.Rotation(pi/2,4,'X'); [b_(.011,pbr((.005,.005,.005),.05),(s_*.048,-.215,.062),2) for s_ in(-1,1)]; [pen((.012*k,.12,0),(.045*k,.36,-.01),.022) for k in range(-3,4)]
        for s_ in(-1,1):
            J1=Vector((s_*.07,-.04,.03)); J2=J1+Vector((s_*.20,-.05,.20*sin(fase)+.02)); J3=J2+Vector((s_*.20,.03,.16*sin(fase-.6)))
            for k in range(7): u=k/6; p=J1.lerp(J2,u); pen(p,p+Vector((s_*.03*u,.20+.02*k,-.01)),.030)
            for k in range(9): u=k/8; p=J2.lerp(J3,u); pen(p,p+Vector((s_*(.04+.20*u),.24-.17*u,.06*u*sin(fase-.6))),.026)
            tube([tuple(J1),tuple(J2),tuple(J3)],.016,pr)
    K.moved(f,T_(*c)@Vector(d).to_track_quat('-Y','Z').to_matrix().to_4x4()@Matrix.Scale(s,4))
def oppugno():
    cor=(1,.72,.30); t=quem(cor,'conja'); J=P.traz('atordoado',(.55,1.7,0),-.25); al=peito(J)+Vector((0,0,.25)); tv=Vector(t); R.seed(11)
    rosto=peito(J)+Vector((0,0,.34)); ro=[(-.34,-.30,.34,.62),(-.02,-.26,.50,.58),(.34,-.20,.40,.60),(.46,-.24,.06,.62),(-.40,-.45,.02,.66),(.20,-.40,-.34,.56),(-.16,-.55,-.20,.60),(-.58,-.70,.24,.64)]
    for k,(x,y,z,e) in enumerate(ro): p=rosto+Vector((x,y,z)); passaro(p,(rosto-p)+Vector((0,.05,R.gauss(0,.05))),e,R.uniform(-.6,1.0),k)
    rajada(t,al.lerp(tv,.35),cor,.26,.35,1.5); point(tuple(tv+Vector((.05,.05,.05))),cor,6,.06); brasas(tuple(tv.lerp(al,.4)),(.3,.2,.2),60,(1,.76,.36),14,(.0006,.0016),tuple((al-tv).normalized()),.05); luzes((.5,1.5,1.4),60,70); quadro((.45,1.3,1.45),1.28,54,f=4)
def accio_dittany():
    cor=(.45,1,.50); t=quem((1,.80,.42),'conja'); wo=pbr((.20,.095,.04),.5,0,'wood',1.6,.6); box((.85,2.3,1.0),(1.1,.36,.05),wo,bev=.006); [planta((x,2.3,1.16),.75,9,x*3) for x in(.55,1.18)]
    K.moved(lambda:planta((0,0,0),1.,13),T_(.30,.62,1.34)@E4(.42,-.30,.3)@Matrix.Scale(.52,4)); rajada((.82,2.2,1.35),(.34,.72,1.42),cor,.16,.45,1); ve=pbr((.035,.16,.035),.5); brasas((.5,1.2,1.4),(.16,.4,.12),60,(.55,1,.55),14,(.0007,.0018),(-.3,-1,0),.05); point((.25,.35,1.55),(1,.9,.7),4,.1); luzes((.5,1.5,1.3)); quadro((.3,.62,1.45),1.33,56)
def accio_firebolt():
    cor=(1,.76,.38); t=quem(cor); wo=pbr((.17,.065,.025),.28,0,'wood',2.4,.5); pa=pbr((.36,.20,.07),.7,0,'wood',9,.6,(.20,.10,.03)); au=pbr((.62,.40,.13),.3,1,'rock',20,.2)
    def v():
        o=tube([(0,-.95+1.9*.66*k/30,.035*sin(k/30*5)) for k in range(31)],.020,wo); [lathe([(.022,0),(.034,.008),(.034,.030),(.022,.038)],au,(0,0,0),24).__setattr__('matrix_world',T_(0,y,0)@Matrix.Rotation(-pi/2,4,'X')) for y in(.27,.40)]; lathe([(0,0),(.003,.02),(.012,.05),(.019,.09)],au,(0,0,0),16).matrix_world=T_(0,-1.0,0)@Matrix.Rotation(-pi/2,4,'X')
        for k in range(430): a=R.uniform(0,6.3); r=R.random()**.5; L=R.uniform(.55,.78); q=lambda u:(r*cos(a)*(.022+.10*sin(pi*min(1,u*.72))),.26+L*u,r*sin(a)*(.022+.10*sin(pi*min(1,u*.72)))); tube([q(u/7) for u in range(8)],.0022,pa)
    M_=T_(.50,1.05,1.47)@E4(.16,-.10,-1.02)@Matrix.Scale(.70,4); K.moved(v,M_); area((.0,-.3,2.2),(.5,1.05,1.47),(1,.90,.76),6,.3); area((.9,.6,2.2),(.42,1.3,1.5),(1,.86,.66),22,.4); nuvem((.66,2.0,1.45),(.35,.7,.24),vol(.9,(1,.96,.9),(cor,(1,.92,.75)),.08,2.6,8,(.48,.74),dist=3)); brasas((.6,1.7,1.5),(.22,.5,.14),80,(1,.76,.36),16,(.0007,.002),(.4,1,-.1),.08); point((.2,.7,1.9),(1,.84,.6),9,.15); luzes((.5,1.6,1.4),15,36); quadro((.42,1.2,1.5),1.34,52,f=4)
def accio_locket():
    cor=(1,.74,.36); t=quem(cor,'conja'); au=pbr((.66,.43,.14),.25,1,'rock',18,.25); ru=pbr((.50,.01,.02),.06); ru.node_tree.nodes['Principled BSDF'].inputs['Transmission Weight'].default_value=.7; h=mesa(.60,1.45,.66,.9,.5); rot(chest,0,0,.3,(.62,1.48,h+.20),.24)
    c=Vector((.26,.52,1.40)); Q=T_(*c)@E4(pi/2-.15,.1,.35)
    def m():
        lathe([(0,-.018),(.075,-.018),(.090,-.008),(.094,0),(.090,.010),(.078,.016),(.070,.012),(.045,.016),(0,.018)],au,(0,0,0),96); [b_(.0065,au,(.083*cos(k*pi/20),.083*sin(k*pi/20),.012),2) for k in range(40)]; K.ball(.040,ru,(0,0,.014),2,0,1,(1,1.15,.42),smooth=False); ring(.043,.0045,au,(0,0,.018),60,'z')
        for k in range(8): a=k*pi/4; tube([(.050*cos(a),.050*sin(a),.016),(.062*cos(a+.16),.062*sin(a+.16),.020),(.070*cos(a),.070*sin(a),.015)],.0028,au)
        ring(.014,.0035,au,(0,.106,0),24,'z')
    K.moved(m,Q); p0=Q@Vector((0,.118,0)); H=[p0+Vector((.10*u+.16*sin(u*2.6)*1.0,.95*u,.10*sin(u*3.2)+.02*sin(u*14))) for u in(k/80 for k in range(81))]
    for k in range(0,80,1): a,b=H[k],H[k+1]; d=(b-a); o=ring(.0095,.0022,au,(0,0,0),16,'z'); o.matrix_world=T_(*((a+b)/2))@d.to_track_quat('X','Z').to_matrix().to_4x4()@Matrix.Rotation(k%2*pi/2,4,'X')@Matrix.Diagonal((1.15,.65,1,1))
    rajada((.62,1.4,1.05),c+Vector((.05,.15,-.02)),cor,.12,.4,1); brasas((.45,.95,1.3),(.12,.35,.08),60,(1,.76,.36),14,(.0006,.0016),(-.4,-1,.1),.05); point((.12,.25,1.62),(1,.9,.75),2.6,.08); luzes((.4,1,1.3)); quadro(tuple(c),1.33,60)
def duelo(cor1,cor2,q='rival'):
    salao(False); t=conjura('conj',BR,pi-.22,cor1,10); J=P.traz(q,(.62,2.1,0),-.24); m=J('wrist.R'); d=(J('finger3-1.R')-m).normalized(); pa=(J('finger3-2.R')+J('finger1-3.R'))/2; b=pa+d*.29; varinha_real(pa-d*.055,b,cor2,10); return Vector(t),b,J
def alvo_(nome,loc,rz): J=P.traz('at_'+nome,loc,rz); c=peito(J)+Vector((0,-.14,.06)); import acoes; acoes.ALVO[0]=tuple(c); return J,c
def avada_kedavra():
    cor=(.08,1,.20); salao(False); t=conjura('conj',BR,pi-.22,cor,10); J,c=alvo_('avada',(.34,1.25,0),-.50); tv=Vector(t); [raio_(tv,c+Vector((.02*k,0,.04*k-.04)),.0060,cor,5,3+k*4) for k in range(3)]; rajada(t,c,cor,.16,1.9,3)
    brilho(c,(.24,.14,.26),(.25,1,.35),2.6,.15,4); brasas(tuple(c),(.10,.06,.10),90,(.45,1,.45),22,(.0007,.002),(0,-.3,.4),.12); point(tuple(c+Vector((0,-.18,.02))),cor,26,.08); point(tuple(tv+Vector((.03,.08,.05))),cor,10,.05)
    nuvem((.4,1.6,.12),(1.6,1.3,.20),vol(2.2,(.55,.85,.6),None,0,2,7,(.46,.74),dist=2)); luzes((.5,1.7,.9),34,60); quadro((.50,1.45,.98),1.42,44)
def bombarda_maxima():
    cor=(1,.50,.16); salao(False,3.6); t=conjura('conj',BR,pi-.22,cor,9); ti=pbr((.23,.20,.19),.9,0,'rock',5,.6); c=(.44,2.9,1.35); K.ball(1.05,pbr((.008,.007,.009),1),(c[0],3.44,c[2]),4,.30,1.4,(1,.12,1.15),seed=6)
    for i in range(150): a=R.uniform(0,6.3); u=R.random()**.5; r=.70+1.0*u; y=3.2-u*R.uniform(.2,2.3); b0=box((0,0,0),(.30*R.uniform(.4,1.1),.17,.13),ti,bev=.012); b0.matrix_world=T_(c[0]+r*cos(a),y,max(.05,c[2]+r*sin(a)))@E4(*[R.uniform(-2,2)*u for _ in range(3)])
    estouro((c[0],2.6,c[2]),1.05); labareda((c[0]-.35,2.7,.55),.45,1.9,26); labareda((c[0]+.45,2.8,.50),.45,1.7,26); pedras((c[0],2.1,c[2]),170,1.5,.028,ti); nuvem((c[0],2.9,2.6),(1.5,.8,.7),vol(3.2,(.35,.31,.29),None,0,1.8,8,(.45,.72),dist=2.4)); poeira((.4,1.7,.14),(2.0,1.3,.40)); rajada(t,(c[0]-.05,2.2,c[2]),cor,.12,1.4,3); point((c[0],1.9,c[2]),(1,.5,.18),90,.3); luzes((.4,1.9,1.3),24,50); quadro((c[0],2.1,1.3),1.24,46)
def confundus():
    cor=(.74,.52,1); t=quem(cor); J=P.traz('atordoado',M=T_(.40,1.10,.02)@E4(-.06,.20,-.25)); h=topo(J)
    for k in range(5): fa=k*1.25; r=.19+.02*k; fiapo([tuple(h+Vector((r*cos(u*7+fa),r*.85*sin(u*7+fa),-.08+.05*k+.05*sin(u*9+fa)))) for u in(i/50 for i in range(51))],.020,cor,4,.4)
    nuvem(tuple(h),(.30,.27,.22),vol(.8,(.92,.88,1),(cor,(.93,.85,1)),.45,4,8,(.50,.73),dist=4)); rajada(t,h+Vector((-.10,-.18,-.02)),cor,.10,1,2); point(tuple(h+Vector((-.1,-.35,.15))),cor,4,.08); brasas(tuple(h),(.18,.15,.1),50,(.86,.74,1),12,(.0006,.0016),(1,0,0),.04); luzes((.4,1.1,1.4),40,55); quadro(tuple(h+Vector((0,0,-.2))),1.32,58); bpy.context.scene.camera.rotation_euler.rotate_axis('Z',-.07)
def crucio():
    cor=(1,.07,.05); salao(False); t=conjura('conj',BR,pi-.22,cor,9); J,c=alvo_('crucio',(.44,1.30,0),-.10); tv=Vector(t); [raio_(tv,c+Vector((.03*k-.03,0,.05*k-.14)),.0045,cor,3,3+k) for k in range(2)]
    for k in range(5): a=R.uniform(2.6,6.8); b=c+Vector((.20*cos(a),-.02,.30*sin(a))); raio_(c+Vector((.05*cos(a),-.03,.08*sin(a))),b,.0030,cor,3,20+k)
    rajada(t,c,cor,.13,1.3,2); brilho(c,(.24,.16,.34),cor,1.2,.12,4); point(tuple(c+Vector((0,-.25,.05))),cor,18,.1); brasas(tuple(c),(.14,.08,.2),70,(1,.35,.15),22,(.0007,.002),(0,-.2,.5),.10); nuvem((.4,1.5,.12),(1.5,1.1,.18),vol(2.0,(.75,.55,.52),None,0,2,7,(.46,.74),dist=2)); luzes((.46,1.35,.9),38,60); quadro((.46,1.30,1.0),1.42,44)
def finita():
    cor=(1,.84,.55); t=quem(cor,'conja'); J=P.traz('amarrado',(.38,1.05,0),-.15); c=peito(J); cx=(c.x,c.y); cor2=pbr((.50,.36,.20),.9,0,'cloth',60,.9)
    H=enrola(cx,.84,1.34,5.35,des=-pi/2-.3); n=len(H)
    for a,b,q in((40,150,.0),(230,330,.05),(430,520,.10),(640,720,.16)): corda([tuple(Vector(p)+Vector((R.gauss(0,.002),-q*(1+.6*sin(k*.06)),-q*.9+.03*sin(k*.09)*q*8))) for k,p in enumerate(H[a:b])],.014)
    for p in H[::26]: p=Vector(p); nuvem(tuple(p+Vector((0,-.05,-.03))),(.07,.05,.06),vol(.5,(1,.95,.85),((1,.5,.14),(1,.84,.5)),2.2,8,6,(.46,.70),dist=3)); brasas(tuple(p+Vector((0,-.06,-.05))),(.04,.03,.06),7,(1,.66,.26),22,(.0007,.002),(0,-.3,-1),.05)
    rajada(t,c+Vector((-.05,-.22,.05)),cor,.14,.9,2); point(tuple(c+Vector((0,-.4,.05))),(1,.72,.38),7,.1); luzes((.36,1.05,1.3),42,55); quadro((.36,.9,1.4),1.2)
def imperio():
    cor=(.86,.80,.22); t=quem(cor); J,c=alvo_('imperio',(.46,1.35,0),-.35); h=topo(J); tv=Vector(t); import acoes; acoes.ALVO[0]=tuple(h)
    for k in range(3): fa=k*1.9; P_=[tv.lerp(h+Vector((-.13,-.10,-.02)),u)+Vector((.02*sin(u*8+fa),.02*cos(u*7+fa),.03*sin(u*pi*2+fa))) for u in(i/24 for i in range(25))]; fiapo([tuple(p) for p in P_],.016,cor,7,.1)
    nuvem(tuple(h),(.22,.20,.15),vol(.5,(1,.98,.8),(cor,(1,.96,.65)),.45,4,8,(.50,.73),dist=3.5)); point(tuple(h+Vector((-.12,-.30,.05))),cor,4,.07); brasas(tuple(h),(.14,.13,.09),40,(1,.92,.45),12,(.0006,.0016),(1,0,0),.03); luzes((.46,1.35,1.0),38,58); quadro((.46,1.25,1.06),1.42,46)
def levicorpus():
    cor=(.50,.72,1); t=quem(cor); J=P.traz('empurrado',M=T_(.44,1.35,2.52)@E4(.08,pi-.10,.35)@T_(0,0,-.0)); p=(J('foot.L')+J('foot.R'))/2; c=peito(J); brilho(J('foot.R'),(.17,.17,.15),cor,2.4,.2,4); fiapo([tuple(Vector(t).lerp(J('foot.R'),u)+Vector((.05*sin(u*9),.03*cos(u*8),.10*sin(u*pi)))) for u in(i/30 for i in range(31))],.030,cor,8,.2); point(tuple(J('foot.R')+Vector((-.1,-.25,0))),cor,9,.08); [folha((x,1.2,z),a,a*2,a*.7,.8) for x,z,a in((.75,.75,.6),(.15,.55,1.8),(.50,.30,2.6))]; brasas(tuple(p),(.15,.1,.2),50,(.72,.86,1),14,(.0006,.0018),(0,0,-1),.05); luzes((.44,1.3,1.5),55,65); quadro((.44,1.2,1.45),1.42,42)
def caldeirao(c,s=1.,rx=0,ry=0,rz=0):
    fe=pbr((.045,.045,.05),.45,.85,'rock',8,.5); ag=pbr((.05,.30,.12),.08,0,'rock',5,.3)
    def f(): lathe([(0,0),(.14,.015),(.24,.09),(.285,.20),(.27,.32),(.235,.39),(.265,.42),(.27,.44),(.235,.44),(.215,.39),(.25,.31),(.262,.20),(.22,.10),(.12,.03),(0,.02)],fe,(0,0,0),64); lathe([(0,.33),(.245,.33)],ag,(0,0,0),48,False); [tube([(.17*cos(a),.17*sin(a),.05),(.21*cos(a),.21*sin(a),-.03),(.20*cos(a),.20*sin(a),-.11)],.022,fe) for a in(.5,2.6,4.7)]; tube([(.262*cos(a),.03,.40+.24*sin(a)) for a in(pi*k/24 for k in range(25))],.010,fe); ring(.255,.010,fe,(0,0,.36),64,'z')
    rot(f,rx,ry,rz,c,s)
def levioso():
    cor=(.72,.62,1); t=quem(cor,'conja'); caldeirao((.56,1.25,1.32),.95,.18,-.14,.3); wo=pbr((.17,.075,.03),.55,0,'wood',1.8,.6)
    def banco(): lathe([(0,.0),(.19,0),(.20,.02),(.19,.04),(0,.04)],wo,(0,0,0),40); [tube([(.11*cos(a),.11*sin(a),0),(.17*cos(a),.17*sin(a),-.42)],.018,wo) for a in(.4,2.5,4.6)]
    rot(banco,.35,.25,0,(.20,1.45,1.05),.9); livro((.10,1.1,1.68),.5,.3,.6,CO[1]); livro((.92,1.35,1.84),-.4,.5,1.4,CO[0]); [nuvem(c,r,vol(1.6,(.9,.9,1),(cor,(.92,.88,1)),.55,2.8,8,(.47,.73),dist=3)) for c,r in(((.56,1.2,1.05),(.34,.28,.26)),((.20,1.4,.62),(.25,.2,.2)),((.5,1.2,.2),(1.0,.6,.24)))]; rajada(t,(.45,1.0,1.30),cor,.18,.7,2); point((.45,.85,1.05),cor,12,.15); brasas((.5,1.15,1.1),(.4,.15,.4),80,(.85,.78,1),13,(.0007,.002),(0,0,1),.05); luzes((.5,1.25,1.4)); quadro((.5,1.15,1.35),1.30,50)
def lumos_solem():
    cor=(1,.80,.42); salao(False,3.6); t=conjura('conja',BR,pi-.22,cor,26); tv=Vector(t); ve=pbr((.045,.085,.03),.7,0,'wood',5,.9); q=Vector((.62,3.3,1.75))
    for k in range(34):       # a planta das sombras se encolhe para longe do sol
        a=R.uniform(0,6.3); r0=.62+R.random()*.15; b=Vector((.55+r0*cos(a),3.35,1.6+r0*1.1*sin(a))); tube([tuple(b+Vector((cos(a+.5*sin(u*6+k))*u*.9,-.55*u*sin(u*3+k%3),sin(a+.5*sin(u*6+k))*u*1.1))) for u in(i/22 for i in range(23))],R.uniform(.016,.040),ve)
    v=q-tv; m=vol(.55,(1,.96,.88),((1,.66,.26),(1,.95,.78)),.62,1.6,5,(.20,.80),'tubo',dist=.6); o=lathe([(0,0),(.05,0),(1,1),(0,1)],m,(0,0,0),48,False); o.matrix_world=T_(*tv)@v.to_track_quat('Z','Y').to_matrix().to_4x4()@Matrix.Diagonal((.62,.62,v.length,1)); nuvem(tuple(tv+v*.02),.13,vol(.1,(1,1,1),(cor,(1,.97,.9)),14,2,4,(.15,.7),dist=1)); nuvem(tuple(q),(.75,.25,.75),vol(.4,(1,1,1),(cor,(1,.95,.8)),.45,2,6,(.35,.75),dist=2)); point(tuple(tv+v*.04),(1,.90,.66),60,.06); point(tuple(q+Vector((0,-.7,0))),(1,.84,.52),110,.25); brasas(tuple(tv+v*.5),(.25,.9,.25),110,(1,.86,.5),12,(.0007,.002),tuple(v.normalized()),.03); quadro((.5,2.4,1.6),1.36,46)
def caveira(M_,m):
    "cranio esculpido: massas fundidas numa peca so, orbitas e nariz cavados de verdade, dentes com raiz"
    a0=set(bpy.context.scene.objects); pr=pbr((.0,.02,.005),1)
    def bola(r,c,sc,rz=0): bpy.ops.mesh.primitive_uv_sphere_add(segments=40,ring_count=24,radius=1); o=bpy.context.object; o.matrix_world=T_(*c)@E4(0,rz,0)@Matrix.Diagonal((r*sc[0],r*sc[1],r*sc[2],1)); return o
    def junta(L_):
        bpy.context.view_layer.update(); me=bpy.data.meshes.new('cr'); vs=[];fs=[]
        for o in L_:
            k=len(vs); vs+=[tuple(o.matrix_world@v.co) for v in o.data.vertices]; fs+=[tuple(k+q for q in p.vertices) for p in o.data.polygons]; bpy.data.objects.remove(o)
        me.from_pydata(vs,[],fs); me.update(); o=bpy.data.objects.new('cr',me); bpy.context.scene.collection.objects.link(o); return o
    def aplica(o):
        bpy.context.view_layer.update(); me=bpy.data.meshes.new_from_object(o.evaluated_get(bpy.context.evaluated_depsgraph_get())); o.modifiers.clear(); o.data=me
    def corpo(L_,vox,it):
        o=junta(L_); q=o.modifiers.new('r','REMESH'); q.mode='VOXEL'; q.voxel_size=vox; z=o.modifiers.new('s','SMOOTH'); z.iterations=it; z.factor=.5; aplica(o); return o
    c=corpo([bola(.52,(0,.06,.30),(.90,1.10,.88)),bola(.40,(0,-.16,.30),(1.02,.78,.72)),*[bola(.12,(s_*.17,-.44,.335),(1.55,.62,.55),-s_*.10) for s_ in(-1,1)],*[bola(.10,(s_*.325,-.33,.03),(1.05,.95,.50),s_*.35) for s_ in(-1,1)],*[bola(.055,(s_*.43,-.12,.02),(.8,4.2,.8)) for s_ in(-1,1)],*[bola(.07,(s_*.385,-.33,.20),(.55,.7,1.9)) for s_ in(-1,1)],bola(.24,(0,-.30,-.10),(.95,.72,.85)),bola(.225,(0,-.30,-.255),(1.22,.86,.44)),bola(.05,(0,-.50,.15),(.75,1.0,1.9))],.020,9)
    x=junta([*[bola(.135,(s_*.185,-.50,.165),(1.08,1.30,.98),s_*.22) for s_ in(-1,1)],*[bola(.062,(s_*.046,-.49,-.085),(.80,2.6,1.9),s_*.30) for s_ in(-1,1)],*[bola(.10,(s_*.30,-.33,-.20),(.9,1.4,1.1)) for s_ in(-1,1)]]); w=x.modifiers.new('r','REMESH'); w.mode='VOXEL'; w.voxel_size=.016; aplica(x); b_o=c.modifiers.new('b','BOOLEAN'); b_o.object=x; b_o.operation='DIFFERENCE'; b_o.solver='EXACT'; aplica(c); bpy.data.objects.remove(x); q=c.modifiers.new('r','REMESH'); q.mode='VOXEL'; q.voxel_size=.014; z=c.modifiers.new('s','SMOOTH'); z.iterations=4; aplica(c)
    G=[bola(.075,(.30*sin(a),-.05-.40*cos(a)+.0,-.66),(1.05,1.05,.95)) for a in(-1.25,-.95,-.65,-.35,-.1,.1,.35,.65,.95,1.25)]+[bola(.075,(s_*.315,.02,-.66+.085*k),(.55,1.35,1.1)) for s_ in(-1,1) for k in range(8)]+[bola(.10,(0,-.45,-.71),(1.1,.7,.75))]; g=corpo(G,.018,6)
    for o in(c,g):
        o.data.materials.clear(); o.data.materials.append(m)
        for p in o.data.polygons: p.use_smooth=True; p.material_index=0
    for z_,w_,k_ in((-.345,.0,1),(-.545,.0,-1)):
        for k in range(-5,6): a=k*.235; o=bola(.030,(.245*sin(a),-.27-.215*cos(a) if k_>0 else -.245-.215*cos(a),z_),(.86,.62,1.75 if abs(k)!=2 else 2.0)); o.data.materials.append(m); [setattr(p,'use_smooth',True) for p in o.data.polygons]
    for s_ in(-1,1): K.ball(.135,pr,(s_*.185,-.33,.165),4,.0,2)
    bpy.context.view_layer.update()
    for o in set(bpy.context.scene.objects)-a0: o.matrix_world=M_@o.matrix_world
def ceu_livre():
    'tira os troncos da frente do sinal no ceu e afasta a lua da varinha'
    bpy.context.view_layer.update()
    for o in list(bpy.context.scene.objects):
        if o.type=='CURVE' and len(o.data.splines)==1:
            y=o.data.splines[0].points[0].co.y
            if 5<y<7: o.hide_render=True
        if o.type=='MESH' and o.location.y>20: o.location.x-=14
def morsmorde():
    floresta(.02); ceu_livre(); cor=(.16,1,.38); J=P.traz('subindo',M=T_(-.40,1.2,.02)@E4(0,0,pi-.25)); w_=J('wrist.R'); d=(J('finger3-1.R')-w_).normalized(); pa=(J('finger3-2.R')+J('finger1-3.R'))/2; b=pa+d*.29; varinha_real(pa-d*.055,b,cor,16); m=bpy.data.materials.new('cv'); m.use_nodes=True; n=m.node_tree.nodes; L=m.node_tree.links; e=n.new('ShaderNodeEmission'); ao=n.new('ShaderNodeAmbientOcclusion'); ao.inputs['Distance'].default_value=.45; no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=3.2; no.inputs['Detail'].default_value=8; no.inputs['Distortion'].default_value=1.5; mu=n.new('ShaderNodeMath'); mu.operation='MULTIPLY'; pw=n.new('ShaderNodeMath'); pw.operation='POWER'; pw.inputs[1].default_value=2.4; L.new(ao.outputs['AO'],pw.inputs[0]); L.new(pw.outputs[0],mu.inputs[0]); L.new(no.outputs[0],mu.inputs[1]); m2=n.new('ShaderNodeMath'); m2.operation='MULTIPLY'; m2.inputs[1].default_value=3.2; L.new(mu.outputs[0],m2.inputs[0]); L.new(m2.outputs[0],e.inputs[1]); lw=n.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.45; cr_=n.new('ShaderNodeValToRGB'); E_=cr_.color_ramp.elements; E_[0].color=(.30,.95,.48,1); E_[1].color=(.015,.22,.06,1); L.new(lw.outputs['Facing'],cr_.inputs[0]); mc=n.new('ShaderNodeVectorMath'); mc.operation='SCALE'; mc.inputs['Scale'].default_value=.40; L.new(cr_.outputs[0],mc.inputs[0]); L.new(mc.outputs[0],e.inputs[0]); L.new(e.outputs[0],n['Material Output'].inputs[0])
    C=T_(.78,6.8,5.95)@E4(.10,0,-.16)@Matrix.Scale(1.72,4); caveira(C,m); S_=[C@Vector((.46*sin(u*8.2)*min(1,u*4),-.40-.22*sin(u*5),-.44-1.12*u)) for u in(i/60 for i in range(61))]; o=tube([tuple(p) for p in S_],1,m)
    for k,p in enumerate(o.data.splines[0].points): p.radius=.155*(1-.30*k/60)
    a0=set(bpy.context.scene.objects); pr=pbr((0,.02,.005),1); H=S_[-1]; dz=(S_[-1]-S_[-6]).normalized()
    def cab():
        K.ball(.27,m,(0,0,0),5,.03,2,(.80,1.35,.52)); K.ball(.17,m,(0,-.34,-.01),4,.03,2,(.95,1.1,.50)); [K.ball(.055,pr,(s_*.135,-.17,.095),3,.01,2,(.9,1.3,.8)) for s_ in(-1,1)]; [K.ball(.016,pr,(s_*.05,-.52,.02),2,.01,2) for s_ in(-1,1)]; tube([(0,-.50,-.05),(0,-.66,-.07),(0,-.74,-.05)],.016,m); [tube([(0,-.74,-.05),(s_*.05,-.84,-.03),(s_*.10,-.90,.01)],.011,m) for s_ in(-1,1)]
    K.moved(cab,T_(*H)@E4(.62,0,.85)@Matrix.Scale(1.02,4)); bpy.context.view_layer.update()
    for o in set(bpy.context.scene.objects)-a0: o['cab']=1
    nuvem((.75,10.4,6.1),(4.2,1.6,2.9),vol(.75,(.55,.9,.65),((.02,.35,.10),(.25,.9,.42)),.16,1.4,8,(.45,.74),dist=3)); point((.5,6,4.5),cor,420,1.2); point(tuple(b),cor,10,.06); area((-1.4,-.8,2.4),(0,1.2,1.3),(.9,.95,1),34,.6); filme((.16,2.4,2.20),(.30,-3.6,1.05),34,5.0,3.2)
def oculos(c,s,inteiro=.0,rx=0,rz=0):
    fe=pbr((.02,.02,.024),.25,.9); vi=pbr((.95,.98,1),.02); vi.node_tree.nodes['Principled BSDF'].inputs['Transmission Weight'].default_value=1; vi.node_tree.nodes['Principled BSDF'].inputs['IOR'].default_value=1.25; import bmesh as bm_
    tc_=pbr((.55,.63,.70),.25)
    def f():
        for s_ in(-1,1):
            il=plate([(.0585*cos(q*pi/24),.0585*sin(q*pi/24)) for q in range(48)],[],.0024,vi,(0,0,0)); il.matrix_world=T_(s_*.078,0,0)@E4(pi/2,0,0); il['lente_nova']=1
            ring(.060,.0045,fe,(s_*.078,0,0),80,'y'); tube([(s_*.138,0,.01),(s_*.150,.02,.012),(s_*.152,.14,.010),(s_*.150,.20,-.02),(s_*.146,.225,-.05)],.0040,fe); R.seed(3+s_); SE=[(R.uniform(-.058,.058),R.uniform(-.058,.058)) for _ in range(11)]
            for k,(sx,sz) in enumerate(SE):
                P_=[(-.058,-.058),(.058,-.058),(.058,.058),(-.058,.058)]; P_=[(.058*cos(q*pi/24),.058*sin(q*pi/24)) for q in range(48)]
                for j,(tx,tz) in enumerate(SE):       # recorte de Voronoi: cada caco tem bordas retas
                    if j==k: continue
                    mx,mz,nx_,nz_=(sx+tx)/2,(sz+tz)/2,tx-sx,tz-sz; N=[]
                    for (ax,az),(bx,bz) in zip(P_,P_[1:]+P_[:1]):
                        da=(ax-mx)*nx_+(az-mz)*nz_; db=(bx-mx)*nx_+(bz-mz)*nz_
                        if da<=0: N.append((ax,az))
                        if da*db<0: u=da/(da-db); N.append((ax+(bx-ax)*u,az+(bz-az)*u))
                    P_=N
                    if len(P_)<3: break
                if len(P_)<3: continue
                gx=sum(p[0] for p in P_)/len(P_); gz=sum(p[1] for p in P_)/len(P_); o=plate([((x-gx)*.97,(z-gz)*.97) for x,z in P_],[],.0026,vi,(0,0,0)); lon=(0 if s_<0 and k%4 else R.uniform(.02,.11)); o.matrix_world=T_(s_*.078+gx*(1+lon*5),-lon*.9,gz*(1+lon*5)+lon*.2)@E4(*[R.uniform(-1,1)*lon*9 for _ in range(3)])@E4(pi/2,0,0); o['inteiro']=[v for r_ in (o.matrix_world.inverted()@T_(s_*.078+gx,0,gz)@E4(pi/2,0,0)) for v in r_]; o['lente']=1; tr=tube([((x-gx)*.97,(z-gz)*.97,.0016) for x,z in P_+P_[:2]],.00035,tc_); tr.matrix_world=o.matrix_world.copy(); tr['trinca']=o.name
        tube([(-.020,0,.018),(-.008,-.006,.028),(.008,-.006,.028),(.020,0,.018)],.0045,fe)
    rot(f,rx,0,rz,c,s)
def oculus_reparo():
    cor=(1,.80,.46); t=quem(cor,'conja',6); h=mesa(.40,.86,.98,.95,.60); c=(.36,.74,h+.062*2.1+.010); oculos(c,2.1,rx=-.10,rz=.22); livro((.72,1.02,h+.035),0,0,.35,CO[1]); vela(.08,1.04,h,.13); rajada(t,(c[0]-.04,c[1]-.06,c[2]+.03),cor,.10,.9,2); brilho((c[0],c[1]-.02,c[2]),(.34,.12,.20),cor,.45,.1,4,(.50,.74)); point((c[0]-.05,c[1]-.34,c[2]+.25),cor,2.0,.06); brasas(c,(.22,.07,.10),60,(1,.82,.46),16,(.0005,.0014),(0,0,1),.03); area((.95,.1,1.9),c,(.75,.85,1),9,.3); luzes(c,26,46); quadro(c,1.16,62)
def partis_temporus():
    cor=(1,.48,.14); salao(False,5.2); t=conjura('conj',BR,pi-.22,cor,8); J=P.traz('correndo',(.42,3.2,0),.05)
    for x,y,r,h in((-.62,1.75,.42,2.1),(-.95,2.5,.46,2.4),(-.75,3.4,.44,2.3),(1.46,1.75,.42,2.1),(1.78,2.5,.46,2.4),(1.58,3.4,.44,2.3)): labareda((x,y,0),r,h,24); point((x,y-.1,.9),(1,.42,.12),34,.2)
    rajada(t,(.42,2.0,1.35),cor,.20,.5,2); brasas((.42,2.2,1.6),(1.1,.8,.8),150,(1,.48,.14),24,(.001,.003),(0,0,1),.06); nuvem((.42,3.4,2.6),(1.8,1.4,.6),vol(1.8,(.35,.30,.28),None,0,1.9,8,(.46,.72),dist=2)); area((.42,2.4,3.2),(.42,3.2,1.1),(1,.72,.45),60,.6); luzes((.4,2,1.2),16,30); quadro((.42,2.8,1.2),1.24,44)
def periculum():
    floresta(.02); ceu_livre(); cor=(1,.10,.05); J=P.traz('subindo',M=T_(-.40,1.2,.02)@E4(0,0,pi-.25)); w_=J('wrist.R'); d=(J('finger3-1.R')-w_).normalized(); pa=(J('finger3-2.R')+J('finger1-3.R'))/2; b=Vector(pa+d*.29); varinha_real(pa-d*.055,b,cor,16); o=Vector((.35,5.0,5.2)); fiapo([tuple(b.lerp(o,u)+Vector((.10*sin(u*7),0,0))) for u in(i/50 for i in range(51))],.05,cor,6,.2); em=emit((1,.34,.16),46); ev=emit((1,.07,.03),5)
    for k in range(420):      # fogo de sinal: cada centelha cai com seu rastro
        dd=Vector((R.gauss(0,1),R.gauss(0,1),R.gauss(0,1))).normalized()*R.uniform(.9,1.75); P_=[o+dd*u+Vector((0,0,-.75*u*u)) for u in(i/10 for i in range(3,11))]; q=tube([tuple(p) for p in P_],1,ev); [p.__setattr__('radius',(.0006+.0030*i/7)) for i,p in enumerate(q.data.splines[0].points)]; b_(.0095*R.uniform(.4,1.3),em,tuple(P_[-1]),1)
    nuvem(tuple(o),(1.5,1.3,1.3),vol(.6,(.8,.5,.5),((.7,.03,.02),(1,.35,.2)),.35,2,8,(.44,.74),dist=3)); point(tuple(o),cor,520,.6); point(tuple(b),cor,10,.06); point((.2,2.2,3.2),cor,60,.5); area((-1.4,-.8,2.4),(0,1.2,1.3),(.9,.92,1),30,.6); filme((.16,2.4,2.15),(.30,-3.6,1.05),34,5.0,3.2)
def cupula(c,r,h,cor,al=.45):
    E=bolha(c,1.0,cor); m=E.data.materials[0]; E.hide_render=True; lathe([(r*sin(i/40*pi/2),h*cos(i/40*pi/2)) for i in range(41)],m,tuple(c),128); [nd.inputs[4].__setattr__('default_value',al) for nd in m.node_tree.nodes if nd.type=='MAP_RANGE']
def tenda(c,s,rz):
    lo=pbr((.34,.26,.16),.95,0,'cloth',14,.6,(.24,.18,.10)); wo=pbr((.16,.075,.03),.6,0,'wood',2,.6)
    def f():
        n=40
        for s_ in(-1,1): V=[(s_*(.95*v+.02*sin(u*22)*v),-1+2*u,1.25*(1-v)-.10*sin(pi*v)*(1+.25*sin(u*9))) for v in(j/16 for j in range(17)) for u in(i/n for i in range(n+1))]; me=bpy.data.meshes.new('te'); me.from_pydata(V,[],[(j*(n+1)+i,j*(n+1)+i+1,(j+1)*(n+1)+i+1,(j+1)*(n+1)+i) for j in range(16) for i in range(n)]); add(me,lo,smooth=True)
        plate([(-.93,0),(-.16,0),(0,.95),(0,1.22)],[],.02,lo,(0,-.98,0)); plate([(.93,0),(.16,0),(0,.95),(0,1.22)],[],.02,lo,(0,-.98,0)); plate([(-.9,0),(.9,0),(0,1.2)],[],.02,lo,(0,.98,0)); [cyl((0,y,0),(0,y,1.4),.025,wo) for y in(-1.0,1.0)]; tube([(0,-1.1,1.27),(0,1.1,1.27)],.022,wo); point((0,.1,.55),(1,.62,.28),22,.12)
    K.moved(f,T_(*c)@Matrix.Rotation(rz,4,'Z')@Matrix.Scale(s,4))
def protego_totalum():
    floresta(.02); cor=(.46,.74,1); t=conjura('conja',BR,pi-.22,cor,9); tenda((.62,4.3,.02),.95,-.45); cupula((.55,4.3,0),2.0,2.35,(.36,.58,1),.40); fo=Vector((-.35,3.5,.12)); labareda(tuple(fo),.14,.45,40); point(tuple(fo+Vector((0,-.1,.25))),(1,.5,.18),18,.1); fiapo([tuple(Vector(t).lerp(Vector((.55,3.6,2.25)),u)+Vector((.08*sin(u*8),0,.35*sin(u*pi)))) for u in(i/40 for i in range(41))],.035,cor,6,.2); point((.5,2.6,2.3),cor,40,.3); area((1.8,2.0,3.2),(.55,4.3,.8),(.6,.75,1),70,.8); brasas((.5,3,2),(.9,.4,.4),70,(.8,.9,1),12,(.001,.0025),(0,0,-1),.03); quadro((.55,3.6,1.1),1.30,44)
def repello_muggletum():
    floresta(.02); cor=(.66,.46,1); t=conjura('conj',BR,pi-.22,cor,8); cupula((-.10,1.2,0),1.28,2.45,(.44,.28,.95),.16); [P.traz(n,(x,y,0),rz) for n,x,y,rz in(('atordoado',.55,3.3,pi+.5),('correndo',1.20,4.1,pi-.4))]; P.VISTOS[2:]=[]; rajada(t,(.42,1.65,1.65),cor,.20,.8,2); nuvem((.5,2.5,.3),(1.1,.35,.4),vol(.5,(.80,.76,1),(cor,(.9,.82,1)),.04,1.9,8,(.47,.73),dist=3)); point((.5,1.8,1.7),cor,7,.2); area((1.9,2.4,2.8),(.7,3.5,1.1),(.72,.68,1),26,.7); area((-.5,2.0,2.6),(.7,3.5,1.1),(1,.9,.8),14,.5); brasas((.4,2.3,1.4),(.6,.2,.6),70,(.84,.74,1),12,(.0008,.002),(.2,1,0),.04); quadro((.6,3.0,1.25),1.28,46)
FAT={}; FILMANDO=False
def sectumsempra():
    cor=(.95,.90,1); salao(False); t=conjura('conj',BR,pi-.22,cor,10); J,c=alvo_('sectum',(.28,1.40,0),-.25)
    for k,(x0,z0,x1,z1) in enumerate(((-.34,.26,.30,-.10),(.32,.30,-.28,-.16),(-.30,-.02,.34,.06),(-.22,.36,.24,-.30),(.30,-.06,-.30,-.34))):       # cortes invisiveis: so o fio de luz da lamina no ar
        a=c+Vector((x0,-.10-.02*k,z0)); b=c+Vector((x1,-.12+.01*k,z1)); o=tube([tuple(a.lerp(b,u)+Vector((0,-.05*sin(u*pi),.06*sin(u*pi)))) for u in(i/24 for i in range(25))],1,emit((.90,.88,1),40)); o['corte']=k+1
        for i,q in enumerate(o.data.splines[0].points): q.radius=.0052*sin(pi*(i+.5)/25)
    rajada(t,c,(.75,.72,1),.10,.8,2); point(tuple(c+Vector((0,-.25,.05))),(.85,.85,1),12,.1); brasas(tuple(c),(.20,.06,.20),60,(1,.85,.75),20,(.0006,.0018),(.3,0,.2),.06); luzes((.46,1.45,.9),36,58); quadro((.58,1.45,.98),1.42,45)
def serpensortia():
    cor=(.35,1,.45); t=quem(cor); es=pbr((.045,.11,.035),.35,0,'rock',5,.25,(.10,.15,.04)); n=es.node_tree.nodes; L=es.node_tree.links; q=n['Principled BSDF']; vo=n.new('ShaderNodeTexVoronoi'); vo.inputs['Scale'].default_value=1; tc=n.new('ShaderNodeTexCoord'); vo.inputs['Scale'].default_value=62; L.new(tc.outputs['Object'],vo.inputs['Vector']); bp=n.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=.9; bp.inputs['Distance'].default_value=.012; bp.invert=True; L.new(vo.outputs['Distance'],bp.inputs['Height']); L.new(bp.outputs[0],q.inputs['Normal']); ba=pbr((.42,.40,.20),.45,0,'rock',9,.3)
    P_=[(1.35,2.1,.05),(1.0,1.75,.05),(.45,1.95,.05),(.05,1.65,.05),(.35,1.28,.05),(.85,1.32,.06),(.92,1.58,.10),(.55,1.72,.22),(.42,1.50,.48),(.52,1.38,.78),(.50,1.40,1.06),(.44,1.26,1.24),(.40,1.08,1.27)]; import bisect
    def cat(u): 
        u=u*(len(P_)-1); i=min(len(P_)-2,int(u)); f=u-i; g=[Vector(P_[max(0,min(len(P_)-1,i+k))]) for k in(-1,0,1,2)]; return .5*((2*g[1])+(-g[0]+g[2])*f+(2*g[0]-5*g[1]+4*g[2]-g[3])*f*f+(-g[0]+3*g[1]-3*g[2]+g[3])*f**3)
    N=320; C=[cat(i/N) for i in range(N+1)]; V=[]; nv=28; u0=Vector((0,0,1))
    for i in range(N+1):
        u=i/N; d=(C[min(N,i+1)]-C[max(0,i-1)]).normalized(); lat=d.cross(Vector((0,-.25,1)) if u>.62 else Vector((0,0,1))).normalized(); cima=lat.cross(d); r=.062*min(1,u*3.2)**.7*(1-.25*max(0,(u-.55)/.45)); cap=math.exp(-((u-.86)/.055)**2); cab=math.exp(-((u-.965)/.030)**2); W=r*(1+1.9*cap+.55*cab)*(1 if u<.99 else .55); H_=r*(1-.35*cap-.10*cab)*(1 if u<.99 else .55)
        for j in range(nv): a=2*pi*j/nv; V.append(tuple(C[i]+lat*W*cos(a)+cima*H_*sin(a)))
    me=bpy.data.meshes.new('se'); me.from_pydata(V,[],[(i*nv+j,i*nv+(j+1)%nv,(i+1)*nv+(j+1)%nv,(i+1)*nv+j) for i in range(N) for j in range(nv)]+[tuple(range(N*nv,N*nv+nv))]); o=add(me,es,smooth=True); o.data.materials.append(ba)
    for f in o.data.polygons:
        j=f.index%nv
        if .60*N<f.index//nv<.985*N and 17<=j<=25: f.material_index=1
    d=(C[-1]-C[-8]).normalized(); hd=C[-6]; lat=d.cross(Vector((0,0,1))).normalized(); oc=pbr((.60,.36,.02),.05); [ (b_(.0115,oc,tuple(hd+lat*s_*.034+Vector((0,0,.022))),3),b_(.005,pbr((.004,.004,.004),.05),tuple(hd+lat*s_*.043+d*.004+Vector((0,0,.024))),2)) for s_ in(-1,1)]; li=pbr((.35,.02,.02),.4); tube([tuple(C[-1]-d*.02),tuple(C[-1]+d*.06)],.0035,li); [tube([tuple(C[-1]+d*.06),tuple(C[-1]+d*.10+lat*s_*.018+Vector((0,0,.008)))],.0025,li) for s_ in(-1,1)]
    nuvem((.45,1.35,.14),(.95,.7,.22),vol(5,(.60,.72,.58),None,0,2.1,8,(.46,.73),dist=2.5)); FILMANDO and fiapo([tuple(Vector(t).lerp(Vector((.60,1.62,.25)),u)+Vector((.04*sin(u*8),0,.10*sin(u*pi)))) for u in(i/40 for i in range(41))],.060,cor,3.5,.5); point((.25,.8,1.05),cor,5,.1); brasas((.4,1.2,.6),(.3,.2,.4),60,(.55,1,.55),13,(.0006,.0018),(0,0,1),.04); luzes((.5,1.4,.9),58,70); quadro((.48,1.3,1.0),1.14,52)
TRES='arresto_momentum cistem_aperio diffindo dissendium engorgio episkey finite_incantatem homenum_revelio muffliato obliviate oppugno reducio accio_dittany accio_firebolt accio_locket avada_kedavra bombarda_maxima confundus crucio finita imperio levicorpus levioso lumos_solem morsmorde oculus_reparo partis_temporus periculum protego_totalum repello_muggletum sectumsempra serpensortia'.split()
