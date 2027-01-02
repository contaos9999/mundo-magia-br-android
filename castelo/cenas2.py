from cenas_base import *
"cenas de objetos: sempre um bruxo conjurando e o efeito acontecendo em algo de tamanho real"
C0=(.38,.95)
def labareda(c,r,h,f=60,seed=None):
    "chama procedural: coluna que afina para cima, rasgada por ruido que cresce com a altura"
    m=bpy.data.materials.new('chama'); m.use_nodes=True; t=m.node_tree; n=t.nodes; n.clear(); L=t.links; o=n.new('ShaderNodeOutputMaterial'); tc=n.new('ShaderNodeTexCoord'); sd=R.uniform(0,50) if seed is None else seed
    def M(op,a,b=None,c_=None):
        q=n.new('ShaderNodeMath'); q.operation=op
        for k,v in enumerate((a,b,c_)):
            if v is None: continue
            if isinstance(v,(int,float)): q.inputs[k].default_value=v
            else: L.new(v,q.inputs[k])
        return q.outputs[0]
    def N_(ex,ez,esc,de,off):
        mp=n.new('ShaderNodeMapping'); mp.inputs['Scale'].default_value=(ex,ex,ez); mp.inputs['Location'].default_value=(sd+off,sd*.7,off*2); L.new(tc.outputs['Object'],mp.inputs[0]); q=n.new('ShaderNodeTexNoise'); q.inputs['Scale'].default_value=esc; q.inputs['Detail'].default_value=de; q.inputs['Distortion'].default_value=.6; L.new(mp.outputs[0],q.inputs['Vector']); return M('SUBTRACT',q.outputs[0],.5)
    sp=n.new('ShaderNodeSeparateXYZ'); L.new(tc.outputs['Object'],sp.inputs[0]); x,y,z=sp.outputs; a=N_(1,.55,2.2,3,0); b=N_(1,.55,2.2,3,9); g=N_(1,.42,4.5,6,20)
    zx=M('MULTIPLY',z,2.0); X=M('ADD',x,M('MULTIPLY',a,zx)); Y=M('ADD',y,M('MULTIPLY',b,zx)); rr=M('SQRT',M('ADD',M('MULTIPLY',X,X),M('MULTIPLY',Y,Y)))
    Rz=M('MULTIPLY',M('POWER',M('MAXIMUM',M('SUBTRACT',1,z),0),.9),.58); Rz=M('MULTIPLY',Rz,M('MINIMUM',M('ADD',M('MULTIPLY',z,5),.45),1)); corte=M('MULTIPLY',g,M('ADD',M('MULTIPLY',z,1.9),.45)); d=M('MINIMUM',M('MAXIMUM',M('DIVIDE',M('SUBTRACT',M('ADD',Rz,corte),rr),.30),0),1); d=M('MULTIPLY',d,M('MINIMUM',M('MAXIMUM',M('MULTIPLY',M('SUBTRACT',1,z),4),0),1))
    v=n.new('ShaderNodeVolumePrincipled'); v.inputs['Density'].default_value=0; L.new(M('MULTIPLY',d,.3),v.inputs['Density']); v.inputs['Color'].default_value=(.05,.04,.03,1); L.new(M('MULTIPLY',M('POWER',d,1.5),f),v.inputs['Emission Strength']); q=n.new('ShaderNodeValToRGB'); e=q.color_ramp.elements; e[0].color=(1,.06,.002,1); e[1].color=(1,.55,.13,1); e[1].position=.85; k=e.new(.45); k.color=(1,.22,.02,1); L.new(M('MULTIPLY',d,M('SUBTRACT',1.15,M('MULTIPLY',z,.6))),q.inputs[0]); L.new(q.outputs[0],v.inputs['Emission Color']); L.new(v.outputs[0],o.inputs['Volume'])
    x_=lathe([(0,0),(1,0),(1,1),(0,1)],m,(0,0,0),20,False); x_.matrix_world=Matrix.Translation(c)@Matrix.Diagonal((r,r,h,1)); return x_
def fogo_real(c,r,h,f=40,n=3):
    labareda(c,r*1.35,h*1.15,f)
    for k in range(n): a=k*2.4+R.uniform(0,1); labareda((c[0]+r*.45*cos(a),c[1]+r*.35*sin(a),c[2]-.02),r*R.uniform(.55,.8),h*R.uniform(.45,.75),f)
    point((c[0],c[1]-.1,c[2]+h*.35),(1,.42,.12),38*h*h+8,.12); brasas((c[0],c[1],c[2]+h*.9),(r*.7,r*.5,h*.45),50,(1,.45,.12),30,(.0008,.0022),(0,0,1),.05)
def poeira(c,r,d=5.5,cor=(.80,.74,.66)): nuvem(c,r,vol(d,cor,None,0,1.9,7,(.46,.74),dist=2))
def mesa(x=.40,y=.95,h=.78,w=.95,d=.55):
    wo=pbr((.20,.095,.04),.5,0,'wood',1.6,.6); box((x,y,h-.03),(w,d,.06),wo,bev=.008); box((x,y,h-.10),(w-.1,d-.1,.08),wo,bev=.006)
    for a in(-1,1):
        for b in(-1,1): lathe([(.030,0),(.045,.03),(.028,.10),(.040,.30),(.026,.45),(.040,h-.12)],wo,(x+a*(w/2-.07),y+b*(d/2-.07),0),18)
    return h
def vela(x,y,z,h=.16,acesa=True):
    ce=pbr((.88,.80,.64),.55,0,'cloth',20,.15); ce.node_tree.nodes['Principled BSDF'].inputs['Subsurface Weight'].default_value=.4; ce.node_tree.nodes['Principled BSDF'].inputs['Subsurface Radius'].default_value=(.03,.015,.006)
    lathe([(.050,0),(.055,.006),(.050,.012),(.022,.014)],pbr((.42,.28,.10),.35,1),(x,y,z),24); K.ball(.0205,ce,(x,y,z+h*.5),3,.03,2,(1,1,h*26),seed=int(h*100)); cyl((x,y,z+h),(x+.002,y,z+h+.014),.0013,pbr((.02,.02,.02),.9))
    if acesa: nuvem((x,y,z+h+.036),(.010,.010,.030),vol(0,(1,1,1),((1,.35,.04),(1,.80,.42)),900,1,1,(.05,.35),dist=0)); point((x,y,z+h+.04),(1,.60,.28),2.2,.01)
_cl={}
def livro(c,rx,ry,rz,cor,s=1.,dim=(1,1,1)):
    "livro antigo: capa de couro gasto, lombada redonda com nervuras e filetes de ouro, folhas amareladas"
    if cor not in _cl: _cl[cor]=(pbr(cor,.46,0,'rock',7,.55,tuple(v*.42 for v in cor)),pbr(tuple(v*.6 for v in cor),.5,0,'rock',10,.5))
    if 'au' not in _cl: _cl['au']=pbr((.62,.40,.13),.34,1,'rock',20,.3); _cl['pa']=pbr((.66,.55,.36),.9,0,'wood',9,.7,(.42,.32,.18))
    co,ne=_cl[cor]; au,pa=_cl['au'],_cl['pa']; a0=set(bpy.context.scene.objects); w,h,e=.19*dim[0],.26*dim[1],.060*dim[2]
    for q in(-1,1): box((0,0,q*e/2),(w,h,.005),co,bev=.002)
    box((-.002,0,0),(w-.012,h-.014,e-.004),pa)
    lo=lathe([(0,-h/2),(e/2+.002,-h/2),(e/2+.0025,-h/2+.003),(e/2+.0025,h/2-.003),(e/2+.002,h/2),(0,h/2)],co,(0,0,0),40); lo.matrix_world=Matrix.Translation((-w/2+.004,0,0))@Matrix.Diagonal((.42,1,1,1))@Matrix.Rotation(pi/2,4,'X')
    for k in(-.34,-.17,.05,.22,.38):
        o=ring(e/2+.0032,.0026,ne,(0,0,0),40,'z'); o.matrix_world=Matrix.Translation((-w/2+.004,h*k,0))@Matrix.Diagonal((.45,1,1,1))@Matrix.Rotation(pi/2,4,'X')
        for dy in(-.006,.006): o=ring(e/2+.0028,.0009,au,(0,0,0),40,'z'); o.matrix_world=Matrix.Translation((-w/2+.004,h*k+dy,0))@Matrix.Diagonal((.45,1,1,1))@Matrix.Rotation(pi/2,4,'X')
    for q in(-1,1):
        z=q*(e/2+.0027); a_,b_2=w*.40,h*.42; tube([(-a_,-b_2,z),(a_,-b_2,z),(a_,b_2,z),(-a_,b_2,z),(-a_,-b_2,z)],.0011,au); o=ring(w*.17,.0012,au,(0,0,z),40,'z'); K.ball(w*.035,au,(0,0,z),2,0,1,(1,1,.25))
    bpy.context.view_layer.update(); M_=Matrix.Translation(c)@Eu((rx,ry,rz)).to_matrix().to_4x4()@Matrix.Scale(s,4)
    for o in set(bpy.context.scene.objects)-a0:
        o['grupo']='livro%.2f_%.2f'%(M_.translation.x,M_.translation.z)
        if o.parent is None: o.matrix_world=M_@o.matrix_world
def folha(c,rx,ry,rz,s=1.):
    me=bpy.data.meshes.new('fo'); n=10; V=[((i/n-.5)*.17,(j/n-.5)*.24,.022*sin(i/n*3+rx)*cos(j/n*2)) for i in range(n+1) for j in range(n+1)]; me.from_pydata(V,[],[(i*(n+1)+j,(i+1)*(n+1)+j,(i+1)*(n+1)+j+1,i*(n+1)+j+1) for i in range(n) for j in range(n)]); [setattr(p,'use_smooth',True) for p in me.polygons]; rot(lambda:add(me,pbr((.80,.72,.54),.85,0,'cloth',25,.3)),rx,ry,rz,c,s)
CO=((.20,.022,.022),(.022,.045,.13),(.022,.075,.040),(.17,.080,.022),(.075,.030,.014),(.10,.085,.060),(.050,.020,.040))
def frente(nome,cor,w,alto=1.52,rz=.55):
    "retrato de quem conjura, com a varinha na frente do rosto"
    J=P.traz(nome,(.22,.55,0),rz); m=J('wrist.R'); d=(J('finger3-1.R')-m).normalized(); palma=(J('finger3-2.R')+J('finger1-3.R'))/2; d=(d+Vector((-.05,0,.9))).normalized(); a=palma-d*.055; b=a+d*.34; varinha_real(a,b,cor,w); return J,b
def lumos():
    salao(False); J,b=frente('conja',(.80,.90,1),13); nuvem(tuple(b),.30,vol(.5,(.9,.95,1),((.35,.55,1),(.85,.93,1)),1.6,2.2,6,(.35,.75),dist=2)); cab=J('head'); area((1.5,1.6,2.3),tuple(cab),(.35,.50,1),22,.5); alvo=(cab*.55+b*.45)-Vector((0,0,.10)); de=alvo+Vector((-.25,-2.0,.02)); filme(tuple(alvo),tuple(de),62,(cab-de).length-.06,2.8)
def nox():
    salao(False); J,b=frente('conja',None,0); cab=J('head'); b_(.0035,emit((1,.28,.08),14),tuple(b),2); point(tuple(b),(1,.3,.1),.25,.01)
    for k in range(9): h=k/8; nuvem((b.x+.05*sin(h*5)*h,b.y,b.z+.03+.34*h),(.018+.055*h,.018+.05*h,.06),vol(26*(1-h*.75),(.80,.86,1),None,0,3.2,7,(.42,.68),dist=3))
    vela(.62,1.0,.0,.5,False); area((1.4,1.5,2.5),tuple(cab),(.35,.50,1),55,.5); area((-1.5,.2,2.4),(b.x,b.y,1.5),(.40,.55,1),16,.4); alvo=(cab*.55+b*.45)-Vector((0,0,.06)); de=alvo+Vector((-.25,-2.0,.02)); filme(tuple(alvo),tuple(de),60,(cab-de).length-.06,2.8)
def lumos_maxima():
    salao(False,3.6); t=conjura('conj',BR,pi-.22,(.85,.92,1),25); c=Vector((.18,.95,1.95)); cor=((.55,.72,1),(1,.98,.92)); b_(.075,emit((1,.97,.90),60),tuple(c),4); nuvem(tuple(c),.55,vol(.2,(1,1,1),cor,5,2.4,7,(.30,.75),dist=2.4)); nuvem(tuple(c),1.5,vol(.15,(1,1,1),cor,.45,1.3,7,(.42,.78),dist=2.4)); point(tuple(c),(1,.95,.86),330,.10); rajada(t,c,(.6,.78,1),.10,1.2)
    for x in(-.9,1.25): vela(x+.2,2.7,0,.3,False)
    quadro(tuple(c),1.45,44)
def estante(x0,x1,y,z,vao=None):
    "fileira de livros antigos, cada um com sua altura, espessura e inclinacao"
    x=x0
    while x<x1-.03:
        e=R.uniform(.55,1.55); l=.066*e
        if vao and vao[0]<x+l/2<vao[1]: x=vao[1]; continue
        if x+l>x1: break
        h=R.uniform(.82,1.28); t_=R.choice((0,0,0,0,.05,-.04)); livro((x+l/2,y+R.uniform(-.012,.02),z+.13*h+abs(t_)*.02),pi/2,t_,pi/2,R.choice(CO),1.,(1,h,e)); x+=l+.003+abs(t_)*.10
def accio():
    salao(); cor=(1,.74,.36); t=conjura('conja',BR,pi-.22,cor,8); c=Vector((.30,.55,1.42)); livro(tuple(c),1.15,.35,.5,CO[0],1.15); e=pbr((.20,.095,.04),.5,0,'wood',1.6,.6)
    for z in(.5,.95,1.4,1.85): box((.72,2.75,z),(1.3,.32,.04),e,bev=.006); estante(.11,1.33,2.70,z+.02,(.60,.76) if z==1.4 else None)
    for x in(.05,1.39): box((x,2.75,1.1),(.05,.34,2.1),e,bev=.006)
    o=Vector((.68,2.5,1.56)); [folha(tuple(o.lerp(c,.25+.62*k/7)+Vector((R.gauss(0,.10),0,R.gauss(0,.10)))),R.uniform(0,3),R.uniform(0,3),R.uniform(0,3),R.uniform(.7,.95)) for k in range(8)]; rajada(o,c+Vector((0,.1,0)),cor,.17,.45,1); brasas(tuple(o.lerp(c,.6)),(.14,.5,.12),50,(1,.72,.35),18,(.0008,.002),(-.2,-1,-.1),.06); luzes((.5,1.8,1.3)); quadro(tuple(c),1.34)
def alohomora():
    salao(False); wo=pbr((.20,.085,.03),.5,0,'wood',1.6,.7); fe=pbr((.06,.055,.055),.42,.9,'rock',9,.4); la=pbr((.55,.36,.12),.28,1,'rock',14,.15); aco=pbr((.55,.56,.60),.25,1); cor=(1,.70,.30)
    box((.40,2.2,1.3),(1.5,.03,2.6),emit((1,.62,.26),.9)); [box((x,1.35,1.3),(.22,.5,2.7),pbr((.24,.21,.20),.85,0,'rock',4,.6),bev=.015) for x in(-.33,1.33)]; box((1.02,1.37,1.3),(.50,.46,2.7),pbr((.24,.21,.20),.85,0,'rock',4,.6),bev=.015)
    def po():
        for k in range(5): box((.09+.19*k,0,1.2),(.182,.07,2.4),wo,bev=.006)
        for z in(.45,1.9): box((.48,-.045,z),(.94,.025,.09),fe,bev=.005); [b_(.014,fe,(.07+.115*k,-.06,z),2) for k in range(8)]
        ring(.06,.010,fe,(.86,-.07,1.28))
    rot(po,0,0,.80,(-.20,1.15,0)); area((.5,1.9,1.5),(.35,.3,1.1),cor,50,.5); nuvem((.72,1.4,1.1),(.40,.5,1.2),vol(.9,(1,.9,.75),((1,.5,.15),(1,.8,.5)),.7,1.9,7,(.44,.76),dist=2))
    c=(.22,.10,1.30)   # o cadeado abre no ar, com a chave girando por dentro
    def cad():
        pl(rr(.115,.105,.016),.040,la,(0,.020,0),bev=.006); pl(rr(.098,.088,.012),.046,pbr((.45,.28,.08),.4,1,'rock',20,.2),(0,.023,0),bev=.004); tube([(-.036,0,.045)]+[(-.036*cos(a*pi/14),0,.100+.042*sin(a*pi/14)) for a in range(15)]+[(.036,0,.082)],.0085,aco); lathe([(0,0),(.0115,0),(.0115,.004),(0,.004)],pbr((.02,.015,.01),.6),(0,-.024,.006),20).rotation_euler=(pi/2,0,0); box((0,-.026,-.014),(.007,.004,.024),pbr((.02,.015,.01),.6))
    rot(cad,.05,.10,.20,c,2.0); t=conjura('conj',BR,pi-.22,cor,7); rajada(t,(c[0],c[1]-.03,c[2]),cor,.045,1.2,2); point((c[0],c[1]-.16,c[2]),cor,1.2,.03); brasas((c[0],c[1]-.02,c[2]+.06),(.05,.03,.06),36,(1,.66,.25),25,(.0007,.0018),(0,-.3,1),.04)
    area((-1.2,-.5,2.3),c,(1,.80,.58),30,.4); area((1.6,-.3,2.3),c,(.45,.62,1),22,.4); quadro(c,1.34,58,f=3.2)
def wingardium_leviosa():
    salao(); cor=(.70,.82,1); t=conjura('conja',BR,pi-.22,cor,7); h=mesa(.42,.90); livro((.68,.95,h+.035),0,0,.35,CO[1]); livro((.67,.94,h+.10),0,0,-.2,CO[0]); vela(.16,1.02,h,.15); vela(.90,1.05,h,.10); c=Vector((.34,.62,1.42)); pena(c+Vector((.17,-.05,-.22)),Vector((-.62,0,.78)),.66,pbr((.98,.97,.94),.7,0,'cloth',40,.25))
    nuvem((.34,.66,1.12),(.13,.13,.36),vol(1.4,(.9,.95,1),((.3,.5,1),(.8,.9,1)),.9,2.6,7,(.46,.74),dist=3)); point((.34,.45,1.2),cor,3,.08); point((.05,.25,1.75),(1,.88,.70),5,.15); brasas((.34,.62,1.25),(.09,.06,.18),22,(.75,.85,1),12,(.0006,.0015),(0,0,1),.03); luzes((.4,.9,1.1)); quadro(tuple(c),1.26,56)
def floresta(nev=.035):
    world((.03,.05,.11),.5); nightsky(low=(.04,.08,.17),strength=1.0); g=pbr((.030,.055,.028),.95,0,'cloth',6,.6); grid(lambda x,y:.10*fbm(x,y,.6)+max(0,abs(x)-1.6)*.10,-14,14,-4,26,110,g,120); pm=pbr((.015,.045,.035),.9); ca=pbr((.07,.05,.04),.9,0,'rock',3,1.)
    for i,(x,y,r) in enumerate(((-1.9,2.6,.20),(1.75,2.2,.17),(2.6,3.9,.24),(-2.7,4.4,.22),(.9,5.6,.18),(-1.0,6.3,.20))): tube([(x+.10*sin(k*.7+i),y,k*.5-.1) for k in range(14)],r,ca)
    [pine((x,y,0),R.uniform(4,7),pm) for x,y in((R.uniform(-10,10),R.uniform(7,20)) for _ in range(46))]; K.moon(-1.6,24,8.9,.9,2.0); fog(nev,(0,5,1.5),(24,18,5),(.55,.72,1),.45); nuvem((.2,2.4,.15),(3.2,2.4,.45),vol(1.6,(.7,.82,1),None,0,1.4,7,(.42,.75),dist=2)); area((1.5,3.2,4.0),(0,0,1.2),(.45,.62,1),150,1.2)
def expecto_patronum():
    floresta(); cor=(.50,.76,1); t=conjura('conj',BR,pi-.22,cor,5); m=vol(6,(.8,.92,1),((.20,.48,1),(.72,.90,1)),15,7,6,(.30,.72),dist=1.6); n=m.node_tree.nodes
    import patrono,os; b=os.environ.get('PATRONO','cervo'); alvo=Vector((.58,1.02,1.34))
    if hasattr(patrono.cria,'c'): del patrono.cria.c
    patrono.ATUAL=(b,tuple(alvo),patrono.cria(b,tuple(alvo)))
    nuvem(tuple(alvo+Vector((-.05,.10,-.10))),(.75,.32,.52),vol(.22,(.8,.9,1),((.08,.28,1),(.4,.72,1)),.22,2.2,8,(.46,.76),dist=3.2)); nuvem((.45,1.3,.62),(.85,.45,.20),vol(.5,(.8,.9,1),((.10,.30,1),(.5,.8,1)),.35,1.8,7,(.44,.74),dist=2.6)); fim_=alvo+Vector((-.36,-.02,-.04)); v_=fim_-Vector(t); nuvem(tuple(Vector(t).lerp(fim_,.55)),(v_.length*.62,.05,.055),vol(.3,(.9,.95,1),((.12,.38,1),(.6,.86,1)),5,3.2,8,(.42,.74),dist=2.4),tuple(v_.to_track_quat('X','Z').to_euler())); LZ=[area(tuple(alvo+Vector((.7,-.55,1.35))),tuple(alvo),(.90,.96,1),9,.22),area(tuple(alvo+Vector((-.7,1.1,1.0))),tuple(alvo),(.72,.88,1),24,.36)]; [setattr(l,'visible_volume_scatter',False) for l in LZ if l]; brasas(tuple(alvo),(.6,.35,.42),110,(.6,.82,1),9,(.0005,.0012),(0,-.3,.6),.012); [setattr(l.data,'energy',l.data.energy*.55) for l in bpy.context.scene.objects if l.type=='LIGHT' and l.data.type in('AREA','SUN') and l.location.y>1.6]; quadro((.50,1.10,1.34),1.31,54); K_=bpy.context.scene.camera; K_.location.x+=.09
def aguamenti():
    salao(); cor=(.45,.72,1); t=conjura('conja',BR,pi-.22,cor,5); ag=agua_mat()
    wo=pbr((.20,.095,.04),.5,0,'wood',1.6,.6); fe=pbr((.12,.11,.11),.4,.9); y0=.95; x0=.42; lathe([(.0,.02),(.20,.02),(.245,.40),(.262,.40),(.215,0),(0,0)],wo,(x0,y0,.50),40); [lathe([(.212+.045*z,z*.4),(.222+.045*z,z*.4),(.224+.045*z,z*.4+.03),(.214+.045*z,z*.4+.03)],fe,(x0,y0,.50),40) for z in(.15,.75)]; box((x0,y0,.25),(.62,.5,.50),pbr((.25,.22,.21),.82,0,'rock',4,.6),bev=.02)
    lathe([(0,.335),(.12,.34),(.236,.335)],ag,(x0,y0,.50),48); A=Vector(t); E_=Vector((x0-.04,y0-.05,.85)); P_=[A.lerp(E_,u)+Vector((0,0,.30*4*u*(1-u))) for u in(k/60 for k in range(61))]
    for f in range(5):
        fa=R.uniform(0,6.3); o=tube([tuple(p+Vector((cos(k*.21+fa)*.010*(1+k/25),sin(k*.27+fa)*.008,sin(k*.17+fa)*.010*(1+k/30)))) for k,p in enumerate(P_)],.013,ag)
        for k,pt in enumerate(o.data.splines[0].points): pt.radius=.45+.55*abs(sin(k*.33+fa*2))+.01*k
    for i in range(190): k=int(R.triangular(6,60,52)); p=P_[k]; d=.012+.0011*k; K.ball(abs(R.gauss(0,.0035))+.0016,ag,(p.x+R.gauss(0,d),p.y+R.gauss(0,d),p.z+R.gauss(0,d)),2,.1,1)
    for i in range(90): a=R.uniform(0,6.3); r=abs(R.gauss(0,.12)); K.ball(abs(R.gauss(0,.004))+.0015,ag,(E_.x+r*cos(a),E_.y+r*sin(a),.86+abs(R.gauss(0,.11))),2,.1,1)
    nuvem((x0,y0,.95),(.30,.28,.20),vol(1.6,(.9,.95,1),None,0,2.4,7,(.46,.74),dist=2)); area((.9,1.9,1.3),(.25,.7,1.05),(.75,.88,1),14,.3); luzes((.4,.9,1.1)); quadro((x0,y0*.75,1.1),1.18)
def pedras(c,n,rr,rm=.02,mat=None):
    st=mat or pbr((.22,.20,.19),.9,0,'rock',5,.6)
    for i in range(n): d=Vector((R.gauss(0,1),R.gauss(0,1)-.5,R.gauss(0,1)+.15)).normalized()*rr*R.uniform(.35,1); K.ball(rm*R.uniform(.35,1)*(2.6 if i%11==0 else 1),st,tuple(Vector(c)+d),2,.35,1.6,(1.2,.9,.8),smooth=False,seed=i)
def estouro(c,r,quente=True,f=1.0):
    "explosao: miolo de fogo, casca de fumaca e poeira que avanca"
    c=Vector(c)
    if quente: nuvem(tuple(c),r*.75,vol(3,(.25,.2,.18),((1,.12,.005),(1,.62,.16)),22*f,2.0,8,(.38,.68),dist=1.8)); point(tuple(c+Vector((0,-r*.7,0))),(1,.45,.14),90*r*f,.2)
    nuvem(tuple(c+Vector((0,.05,r*.15))),(r*1.35,r,r*1.2),vol(8,(.34,.30,.28) if quente else (.75,.72,.68),None,0,1.7,8,(.47,.66),dist=1.6)); brasas(tuple(c),(r*.7,r*.5,r*.6),90,(1,.45,.12) if quente else (.6,.8,1),30,(.0009,.0028),(0,-.6,.5),.09)
def bombarda():
    salao(False,2.3); cor=(1,.55,.20); t=conjura('conj',BR,pi-.22,cor,9); c=(.42,2.0,1.25); K.ball(.62,pbr((.008,.007,.009),1),(c[0],2.16,c[2]),4,.30,1.4,(1,.12,1.05),seed=4); ti=pbr((.23,.20,.19),.9,0,'rock',5,.6)
    for i in range(70): a=R.uniform(0,6.3); u=R.random()**.6; r=.50+.55*u; y=2.0-u*R.uniform(.1,1.2); b0=box((0,0,0),(.24*R.uniform(.4,1),.13,.105),ti,bev=.010); b0.matrix_world=Matrix.Translation((c[0]+r*cos(a),y,max(.05,c[2]+r*sin(a))))@Eu([R.uniform(-1.6,1.6)*u for _ in range(3)]).to_matrix().to_4x4()
    estouro((c[0],1.75,c[2]),.62); pedras((c[0],1.5,c[2]),90,1.0,.022,ti); poeira((.4,1.4,.10),(1.5,.9,.30)); rajada(t,(c[0],1.5,c[2]),cor,.12,1,3); luzes((.4,1.9,1.3),40,55); quadro((c[0],1.7,1.3),1.2)
def confringo():
    salao(); cor=(1,.42,.12); t=conjura('conja',BR,pi-.22,cor,9); c=(.42,1.25,.75); wo=pbr((.17,.075,.03),.6,0,'wood',1.8,.7); fe=pbr((.10,.09,.09),.45,.9)
    for i in range(26): a=i*2*pi/26; u=R.uniform(.25,1); r=.30+.42*u; b0=box((0,0,0),(.085,.020,.62*R.uniform(.35,1)),wo,bev=.004); b0.matrix_world=Matrix.Translation((c[0]+r*cos(a),c[1]+r*sin(a)*.8,c[2]+R.uniform(-.25,.60)))@Eu((R.uniform(-1,1)*u*1.6,R.uniform(-1,1)*u*1.6,a+pi/2)).to_matrix().to_4x4()
    for z,a in((.35,.5),(1.15,-.7)): o=lathe([(.300,-.030),(.310,-.032),(.312,.030),(.302,.032),(.300,-.030)],fe,(0,0,0),60); o.matrix_world=Matrix.Translation((c[0]+.1*a,c[1]-.15,z))@Eu((a,.3*a,0)).to_matrix().to_4x4()
    estouro(c,.60); fogo_real((c[0],c[1],.45),.42,1.1,40,3); poeira((.4,1.1,.10),(1.3,.9,.26)); rajada(t,c,cor,.12,1,3); luzes((.4,1.2,1)); quadro((.42,1.1,1.0),1.14)
def expulso():
    salao(False); cor=(.45,.68,1); t=conjura('conj',BR,pi-.22,cor,10); c=Vector((.42,1.35,1.15)); h=mesa(.42,1.45,.66)
    for i in range(20): d=Vector((R.gauss(0,1),R.gauss(0,.7)-.35,R.gauss(0,.9)+.35)).normalized()*R.uniform(.35,.85); p=c+d; (livro if i%5<3 else folha)(tuple(p),R.uniform(0,3),R.uniform(0,3),R.uniform(0,3),*((CO[i%4],) if i%5<3 else (1,)))
    nuvem(tuple(c),.50,vol(.5,(.9,.95,1),((.2,.45,1),(.8,.92,1)),2.6,2.2,8,(.40,.72),dist=2.6)); nuvem(tuple(c),(1.0,.8,.9),vol(1.6,(.85,.92,1),((.15,.35,.9),(.6,.8,1)),.35,2.2,8,(.48,.72),dist=3)); point(tuple(c+Vector((0,-.4,0))),cor,50,.2); rajada(t,c,cor,.12,1,3); luzes((.4,1.2,1.2)); quadro(tuple(c),1.24)
def suave(pr,n=6):
    "perfil torneado: curva continua entre os pontos"
    P=[Vector((a,b)) for a,b in pr]; r=[P[0][:]]
    for i in range(len(P)-1):
        a,b,c,d=P[max(0,i-1)],P[i],P[i+1],P[min(len(P)-1,i+2)]
        for k in range(1,n+1): t=k/n; q=.5*((2*b)+(c-a)*t+(2*a-5*b+4*c-d)*t*t+(3*b-a-3*c+d)*t**3); r.append((max(0,q.x),q.y))
    return r
def porcelana(H):
    "louca branca esmaltada com faixas e ramos azuis pintados a mao"
    m=bpy.data.materials.new('louca'); m.use_nodes=True; t=m.node_tree; N_=t.nodes.new; L=t.links.new; p=t.nodes['Principled BSDF']; p.inputs['Roughness'].default_value=.16; p.inputs['Coat Weight'].default_value=.5; p.inputs['Coat Roughness'].default_value=.05
    tc=N_('ShaderNodeTexCoord'); se=N_('ShaderNodeSeparateXYZ'); L(tc.outputs['Object'],se.inputs[0]); dv=N_('ShaderNodeMath'); dv.operation='DIVIDE'; dv.inputs[1].default_value=H; L(se.outputs[2],dv.inputs[0]); cr=N_('ShaderNodeValToRGB'); cr.color_ramp.interpolation='CONSTANT'; E_=cr.color_ramp.elements; B,Z=(0,0,0,1),(1,1,1,1); E_[0].position=0; E_[0].color=B; E_[1].position=.10; E_[1].color=Z
    for a,c in((.125,B),(.17,Z),(.18,B),(.66,Z),(.67,B),(.71,Z),(.735,B),(.955,Z)): e=E_.new(a); e.color=c
    L(dv.outputs[0],cr.inputs[0]); no=N_('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=2.3/H; no.inputs['Detail'].default_value=2; no.inputs['Distortion'].default_value=2.2; L(tc.outputs['Object'],no.inputs['Vector']); sb=N_('ShaderNodeMath'); sb.operation='SUBTRACT'; sb.inputs[1].default_value=.5; L(no.outputs[0],sb.inputs[0]); ab=N_('ShaderNodeMath'); ab.operation='ABSOLUTE'; L(sb.outputs[0],ab.inputs[0]); lt=N_('ShaderNodeMath'); lt.operation='LESS_THAN'; lt.inputs[1].default_value=.022; L(ab.outputs[0],lt.inputs[0])
    wb=N_('ShaderNodeValToRGB'); wb.color_ramp.interpolation='CONSTANT'; W_=wb.color_ramp.elements; W_[0].position=0; W_[0].color=B; W_[1].position=.20; W_[1].color=Z; e=W_.new(.65); e.color=B; L(dv.outputs[0],wb.inputs[0]); mu=N_('ShaderNodeMath'); mu.operation='MULTIPLY'; L(lt.outputs[0],mu.inputs[0]); L(wb.outputs[0],mu.inputs[1]); mx=N_('ShaderNodeMath'); mx.operation='MAXIMUM'; L(mu.outputs[0],mx.inputs[0]); L(cr.outputs[0],mx.inputs[1])
    mi=N_('ShaderNodeMix'); mi.data_type='RGBA'; L(mx.outputs[0],mi.inputs[0]); mi.inputs[6].default_value=(.52,.50,.455,1); mi.inputs[7].default_value=(.018,.05,.22,1); L(mi.outputs[2],p.inputs['Base Color']); return m
def cacos(me,sem):
    "quebra a louca como ela quebra: cada caco tem bordas limpas"
    import bmesh as bm_; r=[]
    for k,a in enumerate(sem):
        b=bm_.new(); b.from_mesh(me)
        for i,c in enumerate(sem):
            if i!=k and b.verts: bm_.ops.bisect_plane(b,geom=b.verts[:]+b.edges[:]+b.faces[:],plane_co=(a+c)/2+Vector((R.gauss(0,.004),)*3),plane_no=(c-a).normalized(),clear_outer=True)
        if not b.faces: b.free(); r.append(None); continue
        m=bpy.data.meshes.new('caco'); b.to_mesh(m); b.free(); m.shade_smooth(); r.append(m)
    return r
def reducto():
    salao(); cor=(.50,.72,1); t=conjura('conj',BR,pi-.22,cor,8); ma=pbr((.72,.69,.64),.5,0,'rock',3,.25); box((.44,1.15,.35),(.42,.42,.70),pbr((.25,.22,.21),.82,0,'rock',4,.6),bev=.02); pr=[(0,0),(.10,0),(.12,.03),(.07,.07),(.06,.11),(.15,.26),(.20,.42),(.185,.56),(.10,.68),(.085,.74),(.13,.82)]
    lo=porcelana(.82); o=lathe(suave(pr),lo,(.44,1.15,.70),96); sem=[Vector((.17*cos(R.uniform(0,6.28)),.17*sin(R.uniform(0,6.28)),R.uniform(.05,.82))) for _ in range(38)]; ms=cacos(o.data,sem); lo_=[m for m,q in zip(ms,sem) if m and -q.x*1.0+q.z*.55-.16+.10*K.noise.noise(q*9)<=.06]
    for k,m in enumerate(lo_): m.materials.clear(); q=add(m,lo,(.44,1.15,.70),smooth=True,uv=False); so=q.modifiers.new('s','SOLIDIFY'); so.thickness=.012; q.name='resto%d'%k
    fora=[(m,q) for m,q in zip(ms,sem) if m and m not in lo_]; bpy.data.objects.remove(o)
    for k,(m,q) in enumerate(fora): m.materials.clear(); w=add(m,lo,(0,0,0),smooth=True,uv=False); so=w.modifiers.new('s','SOLIDIFY'); so.thickness=.012; d=Vector((-.30-.35*R.random(),-.15*R.random()+q.y,.10+.25*(R.random()-.3))); w.matrix_world=Matrix.Translation(Vector((.44,1.15,.70))+q+d)@Eu([R.uniform(-1.4,1.4) for _ in range(3)]).to_matrix().to_4x4()@Matrix.Translation(-q)
    for i in range(150): u=R.random()**.7; K.ball(.022*(1-u*.8)*R.uniform(.4,1.2)+.002,ma,(.40-u*.75+R.gauss(0,.09),1.10-u*.25+R.gauss(0,.08),1.28+u*.15+R.gauss(0,.13+.10*u)),1,.75,1.1,(1.5,.35,.9),smooth=False,seed=i)
    nuvem((.05,.95,1.38),(.55,.35,.34),vol(5,(.82,.79,.74),None,0,2.4,8,(.45,.72),dist=2.5)); rajada(t,(.34,1.05,1.30),cor,.13,1.1,3); point((.25,.85,1.3),cor,2.5,.08); poeira((.35,1.0,.08),(1.0,.7,.2)); luzes((.42,1.1,1.2)); quadro((.4,1.1,1.3),1.26,54)
def caixote(c,rx,ry,rz,s=.55):
    wo=pbr((.24,.12,.05),.62,0,'wood',1.8,.7); wd=pbr((.15,.07,.03),.62,0,'wood',1.8,.7)
    def f():
        for k in range(5): box((-.4+.2*k,0,0),(.192,.92,.92),wo,bev=.008)
        for x in(-.47,.47):
            for y in(-.47,.47): box((x,y,0),(.10,.10,1.04),wd,bev=.008)
            for z in(-.47,.47): box((x,0,z),(.10,.92,.10),wd,bev=.008)
        for y in(-.47,.47):
            for z in(-.47,.47): box((0,y,z),(.92,.10,.10),wd,bev=.008)
        rot(lambda:box((0,-.47,0),(.09,.03,1.15),wd,bev=.006),0,.78,0)
    rot(f,rx,ry,rz,c,s)
def depulso():
    salao(); cor=(.50,.72,1); t=conjura('conja',BR,pi-.22,cor,8); c=(.48,1.45,.95); caixote(c,.35,.30,.45,.60); rajada(t,(c[0]-.08,c[1]-.34,c[2]+.05),cor,.34,.8,2); nuvem((c[0]-.05,c[1]-.40,c[2]),(.48,.14,.48),vol(2.4,(.86,.92,1),((.25,.45,1),(.8,.9,1)),.7,3,7,(.48,.72),dist=3)); pedras((c[0],c[1]-.1,.55),46,.8,.014); poeira((.45,1.2,.12),(1.3,1.1,.34)); luzes((.45,1.3,1)); quadro(c,1.12)
def descendo():
    salao(); cor=(.62,.80,1); t=conjura('conj',BR,pi-.22,cor,7); c=(.45,1.15,.95); rot(chest,.05,.10,.30,c,.42)
    nuvem((c[0],c[1],1.62),(.40,.34,.62),vol(4.0,(.86,.92,1),((.25,.45,1),(.8,.9,1)),.45,2.4,8,(.47,.72),dist=3)); poeira((c[0],1.05,.10),(1.0,.75,.24),7); pedras((c[0],1.05,.15),40,.6,.010); rajada(t,(c[0]-.08,c[1]-.15,1.45),cor,.16,.7,2); point((c[0],.8,1.6),cor,10,.15); luzes((.45,1.1,1)); quadro(c,1.14)
def immobulus():
    salao(); cor=(.55,.78,1); t=conjura('conja',BR,pi-.22,cor,7); ag=agua_mat()
    ce=pbr((.10,.20,.42),.22,0,'rock',5,.1); rot(lambda:lathe([(0,0),(.075,0),(.085,.02),(.115,.12),(.10,.22),(.055,.29),(.06,.34),(.075,.36),(.068,.36),(.05,.335),(.046,.29),(.09,.21),(.10,.12),(.07,.03),(0,.02)],ce,(0,0,-.18),56),.5,-1.25,.2,(.56,1.0,1.42),1.15)
    for f in range(4):
        fa=R.uniform(0,6.3); o=tube([(.34-.28*u+.02*sin(u*8+fa),.92-.10*u+.02*cos(u*7+fa),1.36-.10*u-.38*u*u+.02*sin(u*9+fa)) for u in(k/30 for k in range(31))],.020,ag)
        for k,pt in enumerate(o.data.splines[0].points): pt.radius=(1.1-.028*k)*(.6+.4*abs(sin(k*.5+fa)))
    for i in range(130): u=R.random(); K.ball(abs(R.gauss(0,.007))+.002,ag,(.34-.34*u+R.gauss(0,.07),.90-.10*u+R.gauss(0,.06),1.34-.45*u*u+R.gauss(0,.09)),3,.12,1)
    [folha((x,y,z),a,a*1.7,a*.6,.8) for x,y,z,a in((.86,1.3,1.75,.6),(.74,1.1,.98,1.9),(.12,1.5,1.85,2.7))]; nuvem((.42,1.0,1.3),(.62,.45,.60),vol(.8,(.85,.93,1),((.2,.45,.9),(.7,.88,1)),.32,1.8,8,(.44,.76),dist=3)); rajada(t,(.34,.85,1.34),cor,.13,.7,2); point((.3,.5,1.5),cor,7,.1); luzes((.4,1.0,1.3)); quadro((.42,.95,1.3),1.26,56,f=3.5)
def incendio():
    salao(False); cor=(1,.45,.12); t=conjura('conj',BR,pi-.22,cor,8); ar=pbr((.25,.22,.21),.82,0,'rock',4,.6); wo=pbr((.10,.055,.03),.9,0,'wood',2,.9); fe=pbr((.06,.055,.055),.5,.9,'rock',9,.4); c=(.44,1.15)
    lathe([(0,.50),(.22,.52),(.36,.64),(.40,.74),(.42,.74),(.38,.62),(.24,.48),(.05,.44),(.06,.10),(.22,.02),(.22,0),(0,0)],fe,(c[0],c[1],0),48); [cyl((c[0]-.22*cos(a),c[1]-.22*sin(a),.66+.03*k),(c[0]+.22*cos(a),c[1]+.22*sin(a),.74+.03*k),.035,wo) for k,a in enumerate((.2,1.3,2.4))]
    fogo_real((c[0],c[1],.66),.34,1.05,24,4); nuvem((c[0],c[1]+.1,2.1),(.45,.4,.6),vol(2.4,(.3,.27,.26),None,0,1.9,8,(.46,.72),dist=2)); rajada(t,(c[0]-.05,c[1]-.10,.95),(1,.28,.04),.13,3,6); luzes((.4,1.1,1.1),14,40); quadro((c[0],c[1]-.1,1.2),1.22)
def reparo():
    salao(); cor=(1,.80,.50); t=conjura('conja',BR,pi-.22,cor,7); h=mesa(.42,.95); ce=pbr((.78,.75,.70),.25,0,'rock',3,.05); az=pbr((.06,.14,.42),.25); c=Vector((.42,.92,h)); pr=[(0,0),(.055,0),(.065,.015),(.10,.10),(.105,.17),(.07,.25),(.045,.30),(.06,.34)]
    import bmesh as bm_; NN=20; sem=[Vector((R.uniform(-.1,.1),R.uniform(-.1,.1),R.uniform(0,.34))) for _ in range(NN)]; ce=porcelana(.34); base=lathe(suave(pr),ce,(0,0,0),96); ms=cacos(base.data,sem)
    for k in range(NN):
        me=ms[k]
        if not me: continue
        me.materials.clear(); o=add(me,ce,smooth=True,uv=False); so=o.modifiers.new('s','SOLIDIFY'); so.thickness=.007; cen=sem[k]; lon=max(0,cen.z-.10)*1.15*R.uniform(.5,1.2); d=Vector((cen.x*7+R.uniform(-.3,.3),cen.y*5,R.uniform(.2,.9)))*lon*1.5; o.matrix_world=Matrix.Translation(c+d*1.0+cen*1.35)@Eu([R.uniform(-2.2,2.2)*lon*2.4 for _ in range(3)]).to_matrix().to_4x4()@Matrix.Scale(1.35,4)@Matrix.Translation(-cen)
    base.hide_render=True; nuvem((c.x,c.y,c.z+.30),(.24,.22,.34),vol(1,(1,.95,.85),((1,.55,.2),(1,.85,.55)),.45,2.6,8,(.47,.74),dist=3)); point((c.x,c.y-.3,c.z+.35),cor,2.0,.06); brasas((c.x,c.y,c.z+.3),(.12,.1,.14),40,(1,.75,.38),20,(.0007,.0018),(0,0,-1),.03); rajada(t,(c.x,c.y-.05,c.z+.38),cor,.08,1,2); vela(.84,1.0,h,.12); livro((.78,.85,h+.035),0,0,.4,CO[1]); luzes((.4,.9,1.1)); quadro((c.x,c.y,1.1),1.20,58)
def aranha_real(M_,ergue=.0):
    "aranha de verdade: corpo peludo, oito olhos pequenos e patas com juntas"
    a0=set(bpy.context.scene.objects); co=pbr((.055,.035,.022),.75,0,'rock',16,.7); es=pbr((.025,.016,.012),.45,0,'rock',24,.4); ol=pbr((.004,.004,.006),.05); pe=pbr((.16,.105,.065),.8); V=[];F_=[]
    def pelo(p,d,l,w=.0016):
        d=Vector(d).normalized(); q=d.cross(Vector((R.gauss(0,1),R.gauss(0,1),R.gauss(0,1)))).normalized()*w; i=len(V); V.extend([tuple(Vector(p)-q),tuple(Vector(p)+q),tuple(Vector(p)+d*l+Vector((0,0,-l*.25)))]); F_.append((i,i+1,i+2))
    for c,r,sc,n in(((0,.30,.03),.21,(1,1.28,.92),3200),((0,-.05,0),.145,(1,1.12,.72),1300)):
        K.ball(r,co,c,4,.05,2.2,sc)
        for _ in range(n): d=Vector((R.gauss(0,1),R.gauss(0,1),R.gauss(0,1))).normalized(); p=Vector((c[0]+d.x*r*sc[0],c[1]+d.y*r*sc[1],c[2]+d.z*r*sc[2])); pelo(p,d+Vector((0,.7,0)),R.uniform(.02,.055))
    for x,z,r in((.022,.050,.017),(.060,.056,.012),(.030,.082,.010),(.068,.085,.009)):
        for s_ in(-1,1): b_(r,ol,(s_*x,-.195+x*.35,z),3)
    for s_ in(-1,1):
        tube([(s_*.035,-.18,-.01),(s_*.045,-.235,-.05),(s_*.040,-.235,-.11)],.030,co); tube([(s_*.040,-.240,-.105),(s_*.030,-.225,-.15),(s_*.016,-.205,-.175)],.009,ol); tube([(s_*.075,-.15,0),(s_*.12,-.27,.05),(s_*.10,-.34,-.04)],.014,co)
        for k in range(4):
            an=-1.05+k*.66; ux,uy=cos(an),sin(an); up=ergue if k==0 else 0; J_=[Vector((s_*.10,-.13+.065*k,0)),Vector((s_*(.10+.16*ux),-.13+.065*k+.16*uy,.10+up*.25)),Vector((s_*(.10+.36*ux),-.13+.065*k+.36*uy,.26+up*.55)),Vector((s_*(.10+.58*ux),-.13+.065*k+.58*uy,.06+up*.95)),Vector((s_*(.10+.68*ux),-.13+.065*k+.70*uy,-.20+up*1.15)),Vector((s_*(.10+.72*ux),-.13+.065*k+.76*uy,-.27+up*1.25))]
            for q,(w0,w1) in enumerate(((.030,.033),(.033,.027),(.024,.018),(.016,.010),(.009,.005))):
                A_,B_=J_[q],J_[q+1]; o=tube([tuple(A_.lerp(B_,u/6)) for u in range(7)],1.,co if q%2==0 else es)
                for u,pt in enumerate(o.data.splines[0].points): pt.radius=(w0+(w1-w0)*u/6)*(1+.14*sin(u/6*pi))
                for _ in range(170): u=R.random(); d=Vector((R.gauss(0,1),R.gauss(0,1),R.gauss(0,1))); ax=(B_-A_).normalized(); d=(d-ax*d.dot(ax)).normalized(); pelo(A_.lerp(B_,u)+d*(w0+(w1-w0)*u)*.9,d+ax*.8,R.uniform(.015,.045))
    me=bpy.data.meshes.new('pelos'); me.from_pydata(V,[],F_); add(me,pe); bpy.context.view_layer.update()
    for o in set(bpy.context.scene.objects)-a0:
        o['grupo']='aranha%.2f'%M_.translation.x
        if o.parent is None: o.matrix_world=M_@o.matrix_world
def arania_exumai():
    floresta(.012); cor=(.75,.88,1); t=conjura('conj',BR,pi-.22,cor,8); E3=lambda *a:Eu(a).to_matrix().to_4x4()
    aranha_real(Matrix.Translation((.66,1.62,1.02))@E3(-.34,.10,.14)@Matrix.Scale(1.02,4),.62); aranha_real(Matrix.Translation((-.10,3.4,.42))@E3(0,0,2.6)@Matrix.Scale(.9,4)); aranha_real(Matrix.Translation((1.35,3.0,.42))@E3(0,0,.5+pi)@Matrix.Scale(.9,4))
    q=(.27,.72,1.34); rajada(t,q,cor,.10,.9,2); nuvem(q,(.20,.07,.24),vol(.4,(.9,.95,1),((.3,.55,1),(.9,.96,1)),1.1,3.4,8,(.48,.72),dist=2.8)); point((.22,.60,1.42),cor,11,.08); area((1.5,2.4,2.5),(.56,1.35,1.1),(.45,.62,1),130,.5); area((-.5,-.2,2.4),(.66,1.6,1.0),(.92,.94,1),48,.4); brasas(q,(.10,.06,.12),36,(.75,.88,1),18,(.0008,.002),(.5,.8,.2),.08); quadro((.5,1.1,1.15),1.26,52)
def gelo_mat(geada=(.46,.62)):
    "gelo: vidro rachado com geada branca nas bordas"
    m=bpy.data.materials.new('gelo'); m.use_nodes=True; t=m.node_tree; n=t.nodes; n.clear(); L=t.links; o=n.new('ShaderNodeOutputMaterial'); g=n.new('ShaderNodeBsdfPrincipled'); g.inputs['Base Color'].default_value=(.82,.94,1,1); g.inputs['Transmission Weight'].default_value=1; g.inputs['IOR'].default_value=1.12; g.inputs['Roughness'].default_value=.05
    w=n.new('ShaderNodeBsdfPrincipled'); w.inputs['Base Color'].default_value=(.82,.92,1,1); w.inputs['Roughness'].default_value=.55; w.inputs['Subsurface Weight'].default_value=.6; w.inputs['Subsurface Radius'].default_value=(.03,.04,.05); tc=n.new('ShaderNodeTexCoord'); no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=15; no.inputs['Detail'].default_value=9; L.new(tc.outputs['Object'],no.inputs['Vector']); r=n.new('ShaderNodeMapRange'); r.inputs[1].default_value,r.inputs[2].default_value=geada; r.inputs[4].default_value=.9; L.new(no.outputs[0],r.inputs[0]); lw=n.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.35; a=n.new('ShaderNodeMath'); a.operation='MAXIMUM'; L.new(r.outputs[0],a.inputs[0]); fa=n.new('ShaderNodeMath'); fa.operation='MULTIPLY'; fa.inputs[1].default_value=.75; L.new(lw.outputs['Facing'],fa.inputs[0]); L.new(fa.outputs[0],a.inputs[1]); mx=n.new('ShaderNodeMixShader'); L.new(a.outputs[0],mx.inputs[0]); L.new(g.outputs[0],mx.inputs[1]); L.new(w.outputs[0],mx.inputs[2]); L.new(mx.outputs[0],o.inputs[0]); bu=n.new('ShaderNodeBump'); bu.inputs['Strength'].default_value=.35; L.new(no.outputs[0],bu.inputs['Height']); L.new(bu.outputs[0],g.inputs['Normal']); L.new(bu.outputs[0],w.inputs['Normal']); return m
def rosa(c,r,m,ve,inc=(0,0,0)):
    "rosa aberta: petalas curvas em espiral, as de fora viradas para tras"
    T=Matrix.Translation(c)@Eu(inc).to_matrix().to_4x4(); V=[];F_=[]; nu,nv=14,12
    for k in range(30):
        q=k/29; a0=k*2.39996+R.uniform(-.15,.15); w=1.25-.35*q; ra=r*(.10+.52*q); H=r*(1.05-.50*q)*R.uniform(.92,1.08); fl=r*(.02+.62*q**1.6); b=len(V)
        for j in range(nv+1):
            v=j/nv; la=w*(sin(pi*(.12+.80*v))**.6)
            for i in range(nu+1):
                u=i/nu*2-1; rr=ra*(.25+.75*v**.55)+fl*v**3+.045*r*sin(u*5+k)*v**2-.10*r*(1-u*u)*(v>2); z=H*v**.9*(1-.16*abs(u)**3)-fl*.55*v**4*(1+.3*cos(u*3)); an=a0+u*la; V.append(tuple(T@Vector((rr*cos(an),rr*sin(an),z-r*.30*q))))
        F_+=[(b+j*(nu+1)+i,b+j*(nu+1)+i+1,b+(j+1)*(nu+1)+i+1,b+(j+1)*(nu+1)+i) for j in range(nv) for i in range(nu)]
    me=bpy.data.meshes.new('rosa'); me.from_pydata(V,[],F_); [setattr(f,'use_smooth',True) for f in me.polygons]; o=add(me,m); so=o.modifiers.new('s','SOLIDIFY'); so.thickness=.0012
    for k in range(5): a=k*2*pi/5; o=b_(r*.42,ve,(0,0,0),3,sc=(1,.34,.10)); o.matrix_world=T@Matrix.Translation((r*.42*cos(a),r*.42*sin(a),-r*.36))@Matrix.Rotation(a,4,'Z')@Matrix.Rotation(.35,4,'Y')
def glacius():
    salao(); cor=(.62,.84,1); t=conjura('conja',BR,pi-.22,cor,7); h=mesa(.42,.90,.86); ge=gelo_mat(); cl=gelo_mat((.60,.74)); ver=pbr((.60,.015,.035),.5); ve=pbr((.03,.16,.06),.55); c=Vector((.40,.84,h)); e=1.55
    tube([tuple(c+Vector((.015*sin(k*.6),0,.022*k*e))) for k in range(14)],.0075,ve)
    rosa(tuple(c+Vector((.03,-.01,.285*e))),.125,ver,ve,(-.38,.10,0))
    for z,a in((.10,.5),(.17,2.6)): K.moved(lambda:b_(.046*e,ve,sc=(1,.10,.45)),Matrix.Translation(c+Vector((.04*e*cos(a),.04*e*sin(a),z*e)))@Matrix.Rotation(a,4,'Z'))
    # o gelo sobe pela haste e ja cobre metade da flor
    K.ball(.125*e,cl,tuple(c+Vector((.01,0,.155*e))),4,.16,1.6,(.72,.66,1.35),smooth=False,seed=3); [lathe([(H*.13,0),(H*.15,H*.5),(H*.08,H*.85),(0,H)],ge,(0,0,0),6,False).__setattr__('matrix_world',Matrix.Translation(c+Vector((rr*cos(a),rr*.62*sin(a),-.006)))@Eu((-.55*sin(a),.65*cos(a),a)).to_matrix().to_4x4()) for a,rr,H in((R.uniform(0,6.3),q_,R.uniform(.10,.24)*(1.35-q_*2.3)) for q_ in(R.uniform(.07,.40) for _ in range(80)))]
    grid(lambda x,y:h+.004+.010*max(0,fbm(x*9,y*9,1.))-(.03 if ((x-c.x)/.34)**2+((y-c.y)/.20)**2>1+.9*fbm(x*6,y*6,1.) else 0),-.12,.92,.58,1.16,120,ge,90)
    nuvem(tuple(c+Vector((0,-.05,.05))),(.60,.36,.10),vol(7,(.86,.93,1),None,0,2.6,8,(.46,.72),dist=2.4)); rajada(t,tuple(c+Vector((-.05,-.12,.36))),cor,.14,.8,2); brasas(tuple(c+Vector((0,-.05,.35))),(.22,.14,.2),36,(.8,.92,1),5,(.0008,.0016),(0,-.2,-.6),.010); area((1.15,.9,1.9),tuple(c+Vector((0,0,.2))),(.72,.88,1),14,.25); area((-.9,-.3,2.1),tuple(c),(1,.86,.70),14,.4); luzes((.4,.9,1.1),30,36); quadro((c.x,c.y,1.15),1.28,62)
def salvio_hexia():
    floresta(); cor=(.50,.74,1); J=P.traz('subindo',M=Matrix.Translation((.10,1.5,.02))@Eu((0,0,pi-.3)).to_matrix().to_4x4()); m=J('wrist.R'); d=(J('finger3-1.R')-m).normalized(); palma=(J('finger3-2.R')+J('finger1-3.R'))/2; b=palma+d*.29; varinha_real(palma-d*.055,b,cor,14); c=Vector((.10,1.5,.05)); E=bolha(c,1.0,cor); o=bpy.context.scene.objects[-1]
    import cenas_base as cb; x=lathe([(2.05*sin(i/40*pi/2),2.35*cos(i/40*pi/2)) for i in range(41)],E.data.materials[0],tuple(c),128); E.hide_render=True; [nd.inputs[4].__setattr__('default_value',.45) for nd in E.data.materials[0].node_tree.nodes if nd.type=='MAP_RANGE']; nuvem(tuple(b),.30,vol(.3,(1,1,1),((.25,.5,1),(.8,.92,1)),2.4,2.4,7,(.38,.74),dist=2)); rajada(b,(c.x,c.y,2.38),cor,.16,1.2,3); point((c.x,c.y-.5,1.9),cor,45,.3)
    for k,(x_,z_) in enumerate(((-1.35,1.55),(1.6,1.1))): p=c+Vector((x_,-.55,z_)); nuvem(tuple(p),(.20,.20,.20),vol(.5,(1,.9,.85),((1,.18,.05),(1,.62,.3)),5,3,7,(.42,.70),dist=3)); rajada(p+Vector((x_*.9,-.4,.3)),p,(1,.22,.08),.09,1.6,3); brasas(tuple(p),(.10,.08,.10),40,(1,.45,.15),25,(.001,.0025),(x_,-.3,.3),.08); point(tuple(p),(1,.3,.1),8,.06)
    area((-1.5,-.9,2.6),(.1,1.5,1.3),(.9,.92,1),60,.6); filme((.10,1.5,1.28),(.35,-4.2,1.25),40,5.6,2.8)
def agua_mat():
    "agua em movimento: vidro liquido com espuma clara onde o jato se quebra"
    m=bpy.data.materials.new('agua'); m.use_nodes=True; t=m.node_tree; n=t.nodes; n.clear(); L=t.links; o=n.new('ShaderNodeOutputMaterial'); g=n.new('ShaderNodeBsdfPrincipled'); g.inputs['Base Color'].default_value=(.90,.97,1,1); g.inputs['Transmission Weight'].default_value=1; g.inputs['IOR'].default_value=1.20; g.inputs['Roughness'].default_value=.02
    tl=n.new('ShaderNodeBsdfTranslucent'); tl.inputs[0].default_value=(.80,.92,1,1); d=n.new('ShaderNodeBsdfDiffuse'); d.inputs[0].default_value=(.80,.92,1,1); a=n.new('ShaderNodeMixShader'); L.new(tl.outputs[0],a.inputs[1]); L.new(d.outputs[0],a.inputs[2]); e=n.new('ShaderNodeEmission'); e.inputs[0].default_value=(.45,.72,1,1); e.inputs[1].default_value=.10; ad=n.new('ShaderNodeAddShader'); L.new(a.outputs[0],ad.inputs[0]); L.new(e.outputs[0],ad.inputs[1])
    tc=n.new('ShaderNodeTexCoord'); no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=34; no.inputs['Detail'].default_value=7; no.inputs['Distortion'].default_value=1.5; L.new(tc.outputs['Object'],no.inputs['Vector']); r=n.new('ShaderNodeMapRange'); r.inputs[1].default_value=.40; r.inputs[2].default_value=.64; r.inputs[3].default_value=.18; r.inputs[4].default_value=.85; L.new(no.outputs[0],r.inputs[0]); mx=n.new('ShaderNodeMixShader'); L.new(r.outputs[0],mx.inputs[0]); L.new(g.outputs[0],mx.inputs[1]); L.new(ad.outputs[0],mx.inputs[2]); L.new(mx.outputs[0],o.inputs[0]); return m
DOIS='lumos nox lumos_maxima accio alohomora wingardium_leviosa expecto_patronum aguamenti bombarda confringo expulso reducto depulso descendo immobulus incendio reparo arania_exumai glacius salvio_hexia'.split()
