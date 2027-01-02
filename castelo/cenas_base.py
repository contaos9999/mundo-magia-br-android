import random
from real import *
def corda(P_,r=.013):
    """corda de verdade: tres fios torcidos em volta do caminho"""
    m=pbr((.50,.36,.20),.9,0,'cloth',60,.9); V=[Vector(p) for p in P_]; n=len(V)
    for f in range(3):
        Q=[]
        for i,p in enumerate(V):
            t=(V[min(n-1,i+1)]-V[max(0,i-1)]).normalized(); u=t.cross(Vector((.13,.31,.94))).normalized(); w=t.cross(u); a=i*.62+f*2*pi/3; Q.append(tuple(p+(u*cos(a)+w*sin(a))*r*.56))
        tube(Q,r*.62,m)
def fino(P_,n):
    "reamostra o caminho em n pontos iguais"
    V=[Vector(p) for p in P_]; L=[0]
    for a,b in zip(V,V[1:]): L.append(L[-1]+(b-a).length)
    o=[]; j=0
    for i in range(n):
        s_=L[-1]*i/(n-1)
        while j<len(L)-2 and L[j+1]<s_: j+=1
        o.append(tuple(V[j].lerp(V[j+1],(s_-L[j])/max(1e-9,L[j+1]-L[j]))))
    return o
def molda(c,z,a,folga,d0=.9):
    "ponto da corda encostado na roupa: lanca um raio de fora para dentro"
    d=Vector((cos(a),sin(a),0)); o=Vector((c[0],c[1],z))+d*d0; dg=bpy.context.evaluated_depsgraph_get(); ok,p,nn,_,_,_=bpy.context.scene.ray_cast(dg,o,-d,distance=d0); return ((p-Vector((c[0],c[1],z))).dot(d)+folga) if ok else None
def enrola(c,z0,z1,voltas,n=900,folga=.010,des=.0):
    "a corda estica entre as partes salientes do corpo, como corda apertada de verdade"
    bpy.context.view_layer.update(); A=[k/n*voltas*2*pi+des for k in range(n+1)]; Z=[z0+(z1-z0)*k/n+.020*sin(a*.5+1)+.012*sin(a*1.7) for k,a in enumerate(A)]; r=[molda(c,z,a,folga) for a,z in zip(A,Z)]; u=.2
    for i,x in enumerate(r): u=r[i]=x if x else u
    P_=[Vector((c[0]+q*cos(a),c[1]+q*sin(a),z)) for q,a,z in zip(r,A,Z)]; w=max(3,int(n/voltas*.16))
    for _ in range(3):       # casca convexa local: ponte sobre as reentrancias
        for i in range(w,n+1-w):
            m=(P_[i-w]+P_[i+w])/2; cx=Vector((c[0],c[1],P_[i].z)); 
            if (m-cx).xy.length>(P_[i]-cx).xy.length: P_[i]=Vector((m.x,m.y,P_[i].z))
    return [tuple(p) for p in P_]
def incarcerous():
    salao(); t=conjura('conj',BR,pi-.22,(1,.66,.28),10); J=P.traz('amarrado',(.36,1.05,0),-.15); c=(J('spine02')+J('spine03'))/2; c=(c.x,c.y)
    H=enrola(c,.84,1.34,5.35,des=-pi/2-.3); corda(H,.014); H2=enrola(c,1.30,.98,2.4,500,.030,des=.8); corda(H2,.014)
    for E_,al,fr in((H[-1],.10,0),(H2[-1],-.04,2)):
        Q=[(t[0]+(E_[0]-t[0])*u+.035*sin(u*8+fr)*sin(u*pi),t[1]+(E_[1]-t[1])*u,t[2]+(E_[2]-t[2])*u+al*sin(u*pi)+.02*sin(u*13+fr)*sin(u*pi)) for u in(i/60 for i in range(61))]; corda(fino(Q,240),.014)
        for u in(.1,.3,.5,.75): q=Q[int(u*60)]; brasas(q,(.03,.05,.03),16,(1,.60,.22),30,(.0006,.0018),(0,1,0),.03)
    area((-1.2,-.3,2.3),(.36,1.05,1.3),(1,.74,.48),42,.5); area((1.9,1.9,2.3),(.36,1.05,1.3),(.45,.62,1),55,.5); quadro((.36,.9,1.5))
def flipendo():
    salao(); t=conjura('conj',BR,pi-.22,(.55,.75,1),14); J=P.traz('empurrado',M=Matrix.Translation((.36,1.15,.42))@Eu((-.52,.10,-.12)).to_matrix().to_4x4()); c=(J('spine02')+J('spine01'))/2; q=c+Vector((-.03,-.20,.05)); t=Vector(t)
    # o empurrao: ar comprimido que se abre em cone, com vapor e po, nao um raio solido
    rajada(t,q,(.45,.65,1),.26,.30,0)
    nuvem(tuple(q+Vector((0,.02,0))),(.50,.16,.50),vol(1.2,(.86,.92,1),((.25,.42,.9),(.8,.9,1)),.22,3.0,7,(.48,.72),dist=3)); point(tuple(q+Vector((0,-.12,0))),(.6,.78,1),7,.10)
    nuvem((.3,1.0,.10),(1.5,.9,.30),vol(5.5,(.80,.74,.66),None,0,1.9,7,(.46,.74),dist=2)); nuvem((.62,1.9,.55),(.7,.7,.6),vol(2.5,(.80,.74,.66),None,0,2.1,7,(.46,.74),dist=2))
    st=pbr((.22,.20,.19),.9,0,'rock',5,.6)
    for i in range(70): r=abs(R.gauss(0,.012))+.006; K.ball(r*(1 if i%9 else 2.4),st,(.36+R.gauss(0,.42),1.05+R.gauss(0,.45),abs(R.gauss(0,.38))+.02),2,.35,1.6,(1.2,.9,.8),smooth=False,seed=i)
    area((-1.2,-.3,2.3),(.36,1.05,1.3),(1,.74,.48),46,.5); area((1.9,1.9,2.3),(.36,1.05,1.3),(.45,.62,1),60,.5); quadro(tuple(c),1.18)
def revelio():
    world((.03,.04,.09),.25); st=pbr((.19,.17,.17),.88,0,'brick',1.7,.9); ti=pbr((.23,.20,.19),.9,0,'rock',5,.6); ch=pbr((.11,.10,.12),.32,0,'floor',1.0,.45,(.045,.045,.06)); wo=pbr((.20,.085,.03),.5,0,'wood',1.6,.7); fe=pbr((.06,.055,.055),.42,.9,'rock',9,.4); ar=pbr((.30,.27,.25),.82,0,'rock',4,.6); dx,fy=.38,2.6
    for x0,x1 in((-3,dx-.85),(dx+.85,3)): box(((x0+x1)/2,fy,2),(x1-x0,.35,4.4),st)
    box((dx,fy,3.5),(1.7,.35,1.5),st); box((0,0,-.05),(9,10,.1),ch); box((-2.3,0,2),(.3,9,4.4),st); box((2.5,0,2),(.3,9,4.4),st)
    plate(arch(1.34,2.35),[arch(1.04,2.1)],.28,ar,(dx,fy+.12,0)); [box((dx-.45+.18*k,fy+.10,1.1),(.172,.07,2.2),wo,bev=.008) for k in range(6)]
    for z in(.42,1.55): box((dx,fy+.045,z),(1.0,.03,.085),fe,bev=.006); [b_(.016,fe,(dx-.43+.123*k,fy+.025,z),2) for k in range(8)]
    ring(.062,.011,fe,(dx+.34,fy+.01,1.02)); box((dx+.34,fy+.045,1.06),(.09,.03,.18),fe,bev=.006); halo((dx,fy+.3,1.0),.1,(1,.6,.2),0)
    for s_ in(-1,1):                 # as pedras se soltam da parede e abrem caminho
        for i in range(150):
            z=R.uniform(.02,2.75); u=R.random()**1.5; x=dx+s_*(.58+.55*u+.14*R.random()); so=(1-u)**1.5; y=fy-.14-so*R.uniform(0,.55); b0=box((0,0,0),(.24*R.uniform(.55,1),.13,.105),ti,bev=.012); b0.matrix_world=Matrix.Translation((x,y,z))@Eu((R.uniform(-1,1)*so,R.uniform(-1,1)*so,R.uniform(-.8,.8)*so)).to_matrix().to_4x4()
    for i in range(46): x=dx+R.uniform(-.75,.75); K.ball(R.uniform(.012,.05),ti,(x,fy-R.uniform(.25,1.0),R.uniform(1.9,2.9)),2,.35,1.6,smooth=False,seed=i)
    nuvem((dx,fy-.25,1.2),(1.05,.35,1.55),vol(.9,(.75,.85,1),((.15,.42,.9),(.6,.85,1)),3.2,2.2,7,(.46,.74),dist=2.6)); [point((dx+s_*.72,fy-.35,z),(.45,.75,1),14,.12) for s_ in(-1,1) for z in(.5,1.3,2.1)]
    t=conjura('conj',BR,pi-.22,(.45,.78,1),16); v=Vector((dx,fy-.2,1.35))-Vector(t); m=vol(1.6,(.8,.9,1),((.2,.5,.95),(.6,.85,1)),2.4,2.4,7,(.46,.74),'tubo',dist=2.4); o=lathe([(0,0),(.12,0),(1,1),(0,1)],m,(0,0,0),32,False); o.matrix_world=Matrix.Translation(t)@v.to_track_quat('Z','Y').to_matrix().to_4x4()@Matrix.Diagonal((.55,.55,v.length,1)); brasas((dx,fy-.4,1.3),(.5,.2,.7),45,(.6,.85,1),12,(.0008,.002),(0,-.3,1),.02)
    fog(.020,(0,0,1.5),(9,9,4),(.75,.82,1),.45); area((-1.3,-.2,2.5),(dx,fy,1.1),(1,.76,.5),60,.5); area((1.6,-.9,2.6),(-.4,-.8,1.4),(.45,.62,1),22,.5); quadro((.38,2.5,1.4),1.25)
def luzes(c,q=46,f=60): area((-1.2,-.3,2.3),c,(1,.74,.48),q,.5); area((1.9,1.9,2.3),c,(.45,.62,1),f,.5)
def rajada(t,q,cor,larg=.34,f=1.0,nuc=3):
    "feitico em voo: nevoa de luz que se abre no caminho, sem linha reta"
    t,q=Vector(t),Vector(q); v=q-t; c2=tuple(min(1,x*.5+.5) for x in cor); jato(t,tuple(q),.055,cor,nuc*.45); m=vol(2.2,(.9,.93,1),(cor,c2),f,2.6,7,(.46,.74),'tubo',dist=2.6); o=lathe([(0,0),(.25,0),(1,1),(0,1)],m,(0,0,0),32,False); o.matrix_world=Matrix.Translation(t)@v.to_track_quat('Z','Y').to_matrix().to_4x4()@Matrix.Diagonal((larg,larg,v.length,1))
def expelliarmus():
    salao(); cor=(1,.22,.10); t=conjura('conj',BR,pi-.22,cor,10); J=P.traz('desarmado',(.42,1.10,0),-.1); m=J('finger3-3.R'); rajada(t,m+Vector((-.02,-.14,-.06)),cor,.12,1.0)
    a=m+Vector((-.02,-.42,.03)); varinha_real(a,a+Vector((-.30,-.06,.17)).normalized()*.36,None); brasas(tuple(m+Vector((0,-.2,0))),(.06,.06,.06),40,(1,.42,.14),25,(.0008,.002),(-.5,-.2,.6),.05); point(tuple(m+Vector((0,-.25,0))),cor,5,.06); area((-.1,-.9,2.4),tuple(a),(1,.8,.6),8,.3); luzes((.42,1.1,1.3)); quadro((.42,.95,1.5),1.36)
def stupefy():
    salao(); cor=(1,.10,.05); t=conjura('conj',BR,pi-.22,cor,12); J=P.traz('atordoado',M=Matrix.Translation((.38,1.15,.10))@Eu((-.30,.14,-.10)).to_matrix().to_4x4()); c=(J('spine02')+J('spine01'))/2; q=c+Vector((-.03,-.20,.05)); rajada(t,q,cor,.22,1.4,5); nuvem(tuple(q),(.34,.14,.34),vol(2,(1,.9,.88),(cor,(1,.55,.35)),1.5,3,7,(.48,.72),dist=3)); point(tuple(q+Vector((0,-.15,0))),cor,10,.1); brasas(tuple(q),(.14,.1,.14),40,(1,.34,.12),25,(.0008,.002),(0,-.4,.6),.05); luzes((.38,1.1,1.3)); quadro(tuple(c),1.2)
def petrificus_totalus():
    salao(); cor=(.55,.75,1); t=conjura('conj',BR,pi-.22,cor,8); J=P.traz('petrificado',M=Matrix.Translation((.30,1.15,.02))@Eu((-.16,.30,-.10)).to_matrix().to_4x4()); c=(J('spine02')+J('spine01'))/2
    for z,r in((.35,.34),(.9,.30),(1.35,.30),(1.7,.22)): nuvem((.30+.30*z,1.05,z),(r,.26,.26),vol(1.6,(.85,.92,1),((.3,.5,1),(.8,.92,1)),.5,3.2,7,(.50,.72),dist=3))
    rajada(t,c+Vector((-.1,-.2,0)),cor,.20,.7); nuvem((.3,1.1,.06),(.9,.6,.16),vol(5,(.8,.75,.68),None,0,2,7,(.46,.74),dist=2)); luzes((.38,1.1,1.3)); quadro(tuple(c),1.14)
def protego():
    salao(); cor=(1,.22,.10); t=conjura('conj',BR,pi-.22,(.5,.75,1),10); J=P.traz('rival',(.62,1.9,0),-.28); m=J('wrist.R'); d=(J('finger3-1.R')-m).normalized(); palma=(J('finger3-2.R')+J('finger1-3.R'))/2; varinha_real(palma-d*.055,palma+d*.29,cor,8); b=palma+d*.29
    c=Vector((.28,.28,1.32)); E=bolha(c,.62,(.45,.70,1)); h=c+Vector((.10,.28,.10)); rajada(b,h,cor,.12,1.6,6); brasas(tuple(h),(.10,.04,.10),70,(1,.45,.15),30,(.0008,.002),(0,.6,.1),.07); nuvem(tuple(h),(.24,.07,.24),vol(1,(1,.9,.85),(cor,(1,.7,.4)),2.2,4,7,(.46,.72),dist=3)); point(tuple(h+Vector((0,.1,0))),cor,10,.08); luzes((.55,1.7,1.3)); quadro((.45,1.1,1.4),1.28,50)
def bolha(c,r,cor):
    "escudo de ar denso: curva de vidro quase invisivel, com ondas e borda acesa"
    m=bpy.data.materials.new('escudo'); m.use_nodes=True; t=m.node_tree; n=t.nodes; n.clear(); L=t.links; o=n.new('ShaderNodeOutputMaterial'); tr=n.new('ShaderNodeBsdfTransparent'); gl=n.new('ShaderNodeBsdfGlossy'); gl.inputs['Roughness'].default_value=.08; em=n.new('ShaderNodeEmission'); em.inputs[0].default_value=(*cor,1); em.inputs[1].default_value=1.6; a=n.new('ShaderNodeAddShader'); L.new(gl.outputs[0],a.inputs[0]); L.new(em.outputs[0],a.inputs[1]); mx=n.new('ShaderNodeMixShader'); lw=n.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.22; no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=5; no.inputs['Detail'].default_value=6; no.inputs['Distortion'].default_value=2.5; r_=n.new('ShaderNodeMapRange'); r_.inputs[1].default_value=.42; r_.inputs[2].default_value=.75; L.new(no.outputs[0],r_.inputs[0]); mu=n.new('ShaderNodeMath'); mu.operation='MULTIPLY_ADD'; L.new(lw.outputs['Facing'],mu.inputs[0]); L.new(r_.outputs[0],mu.inputs[1]); mu.inputs[2].default_value=.03; L.new(mu.outputs[0],mx.inputs[0]); L.new(tr.outputs[0],mx.inputs[1]); L.new(a.outputs[0],mx.inputs[2]); L.new(mx.outputs[0],o.inputs[0]); bu=n.new('ShaderNodeBump'); bu.inputs['Strength'].default_value=.4; L.new(no.outputs[0],bu.inputs['Height']); L.new(bu.outputs[0],gl.inputs['Normal'])
    x=lathe([(r*sin(i/24*1.25),r*cos(i/24*1.25)-r*.72) for i in range(25)],m,(0,0,0),96); x.matrix_world=Matrix.Translation(c)@Vector((.12,1,.06)).to_track_quat('Z','Y').to_matrix().to_4x4(); return x
def ascendio():
    salao(); J=P.traz('subindo',M=Matrix.Translation((.05,.9,1.05))@Eu((-.10,.10,.12)).to_matrix().to_4x4()); m=J('wrist.R'); d=(J('finger3-1.R')-m).normalized(); palma=(J('finger3-2.R')+J('finger1-3.R'))/2; b=palma+d*.29; cor=(1,.72,.34); varinha_real(palma-d*.055,b,cor,14)
    for z,r,f in((.10,.75,1.2),(.45,.42,1.0),(.85,.30,.7)): nuvem((.05,.9,z),(r,r*.8,.34),vol(5,(.86,.80,.72),((1,.5,.16),(1,.8,.5)),f*.5,2.4,7,(.46,.74),dist=2.5))
    point((.05,.7,.25),cor,18,.2); st=pbr((.22,.20,.19),.9,0,'rock',5,.6)
    for i in range(60): a=R.uniform(0,6.3); r=R.uniform(.3,1.1); K.ball(abs(R.gauss(0,.012))+.006,st,(.05+r*cos(a),.9+r*.8*sin(a),abs(R.gauss(0,.4))+.02),2,.35,1.6,(1.2,.9,.8),smooth=False,seed=i)
    luzes((.05,.9,1.9),60,70); de=Vector((.30,-2.9,.55)); filme((.05,.9,1.62),tuple(de),40,3.8,2.8)
def impedimenta():
    salao(); cor=(.45,.62,1); t=conjura('conj',BR,pi-.22,cor,8); J=P.traz('correndo',(.40,1.05,.03),-.15); c=(J('spine02')+J('spine01'))/2
    nuvem(tuple(c+Vector((0,.05,-.25))),(.95,.75,1.05),vol(1.7,(.75,.85,1),((.18,.30,.7),(.55,.72,1)),.30,1.7,8,(.44,.74),dist=3.5)); nuvem((c.x,c.y,.35),(.9,.7,.45),vol(5,(.72,.80,.95),((.2,.35,.8),(.6,.75,1)),.22,2.0,8,(.46,.74),dist=3)); rajada(t,c+Vector((0,-.3,-.1)),cor,.34,.6)
    luzes((.4,1.1,1.3)); quadro(tuple(c),1.14)
def rictusempra():
    salao(); cor=(1,.62,.20); t=conjura('conja',BR,pi-.22,cor,6); J=P.traz('rindo',M=Matrix.Translation((.36,1.0,0))@Eu((.16,.06,-.12)).to_matrix().to_4x4()); c=(J('spine02')+J('spine03'))/2; q=c+Vector((-.02,-.18,0)); pe=pbr((.92,.86,.74),.8,0,'cloth',40,.3); 
    for i in range(11):
        a=R.uniform(-1.2,1.2)-pi/2; p=c+Vector((cos(a)*.26,sin(a)*.24,R.uniform(-.22,.30))); pena(p,Vector((-cos(a)*.5+R.gauss(0,.3),-sin(a)*.2,R.uniform(-.4,.7))),.17,pe)
    rajada(t,q+Vector((0,0,-.05)),cor,.16,.25,.5); luzes((.36,1.0,1.3),40,50); quadro(tuple(c+Vector((0,0,.35))),1.36,62)
def pena(p,d,l,m):
    "pena de verdade: haste curva, duas lâminas cheias e curvadas com barbas em relevo, pequenas falhas e penugem na base"
    d=d.normalized(); u=d.cross(Vector((.2,-.9,.3))).normalized(); w=d.cross(u); eixo=lambda x:p+d*l*x+w*.05*l*sin(x*2.4)+u*.035*l*sin(x*pi); o=tube([tuple(eixo(k/40)) for k in range(41)],1,m)
    for k,q in enumerate(o.data.splines[0].points): q.radius=.0042*(1-.8*k/40)
    V=[];F_=[]; n=260; c_=7
    for s_ in(-1,1):
        R_=random.Random(7+s_); cortes=sorted(R_.uniform(.15,.92) for _ in range(6)); i0=len(V)
        for k in range(n+1):
            x=.12+.88*k/n; g=(.17 if s_>0 else .125)*l*min(1,((x-.12)/.16))**.6*max(0,1-((x-.12)/.90)**4)**.5; fal=min([1]+[abs(x-q)/.012 for q in cortes]); g*=.80+.20*min(1,fal)+R_.uniform(-.012,.012)
            for j in range(c_+1): t=j/c_; V.append(tuple(eixo(x)+(u*s_*t+d*.62*t**1.25)*g-w*(.030*l*t*t)+w*(.0011 if k%2 else -.0011)*min(1,t*4)))
        for k in range(n):
            if any(abs(.12+.88*(k+.5)/n-q)<.0022 for q in cortes): a=3
            else: a=c_
            F_+=[(i0+k*(c_+1)+j,i0+k*(c_+1)+j+1,i0+(k+1)*(c_+1)+j+1,i0+(k+1)*(c_+1)+j) for j in range(a)]
    me=bpy.data.meshes.new('pena'); me.from_pydata(V,[],F_); add(me,m); R_=random.Random(3)
    for k in range(46): x=R_.uniform(.07,.17); a=eixo(x); s_=R_.choice((-1,1)); g=l*R_.uniform(.05,.10); tube([tuple(a+(u*s_*t+d*.3*t)*g+w*.02*l*sin(t*3+k)) for t in(0,.35,.7,1)],.0007,m)
U=dict(expelliarmus=expelliarmus,stupefy=stupefy,petrificus_totalus=petrificus_totalus,protego=protego,ascendio=ascendio,impedimenta=impedimenta,rictusempra=rictusempra,incarcerous=incarcerous,flipendo=flipendo,revelio=revelio)
