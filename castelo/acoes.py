"o que se move em cada feitico, alem da luz, da fumaca e da respiracao das pessoas"
import math,random,bpy; from math import sin,cos,pi; from mathutils import Matrix,Vector,Euler,noise
T=lambda *a:Matrix.Translation(a if len(a)==3 else a[0]); E=lambda *a:Euler(a).to_matrix().to_4x4(); S=lambda *a:Matrix.Diagonal((*(a if len(a)==3 else a*3),1))
def em(c,M): "aplica M em torno do ponto c"; return T(Vector(c))@M@T(-Vector(c))
def ctr(o,J): return J[o.name]@(sum((Vector(b) for b in o.bound_box),Vector())/8)
def perto(O,J,h,c,r,mx=9,tags=('coisa',)): c=Vector(c); return [o for o in O if o.type in('MESH','CURVE') and h.t_(o) in tags and (ctr(o,J)-c).length<r and max(o.dimensions)<mx]
def por(obs,J,M):
    for o in obs: o.matrix_world=M@J[o.name]
def vis(obs,v):
    for o in obs: o.hide_render=not v
def solta(h,t): return 1-h.sm(h.FIM-.5,h.FIM,t)      # 1 enquanto ha movimento livre, 0 na figura final
def boia(h,t,k=0,a=.025): r=solta(h,t); return T(a*.6*sin(t*1.5+k)*r,0,a*sin(t*2.1+k)*r)@E(0,0,0)
def outro(h,i=0): return [o for o in h.gente if not o.name.startswith('conj')][i]
def pose(g,J,de,u): q=de.to_quaternion(); M=J[g.name]; g.matrix_world=Matrix.LocRotScale(de.translation.lerp(M.translation,u),q.slerp(M.to_quaternion(),max(0,min(1,u))),None)
def deita(o,M):
    "giro que deixa o pedaco apoiado no lado maior, e metade da altura que ele tem assim"
    b=[Vector(q) for q in o.bound_box]; sc=M.to_scale(); d=[(max(q[i] for q in b)-min(q[i] for q in b))*abs(sc[i]) for i in range(3)]; i=d.index(min(d)); n=M.to_3x3().normalized()@Vector([1. if q==i else 0 for q in range(3)]); n=n if n.z>=0 else -n
    return n.rotation_difference(Vector((0,0,1))).to_matrix().to_4x4(),max(.006,d[i]/2)
def voa_cai(o,M,c0,p,t0,giro_,tp=.38,g=7.,piso=0.,lim=(-1.6,2.1,3.0)):
    "sai com forca do ponto c0, passa perto de p, cai com o proprio peso, quica de leve e fica no chao"
    c0,p=Vector(c0),Vector(p); R,h2=deita(o,M); ctr_=M@(sum((Vector(q) for q in o.bound_box),Vector())/8); ponto=lambda q:c0+(p-c0)*1.2*(1-math.exp(-1.79*q/tp)); z0=c0.z
    fx=ponto(9); zf=(piso(fx) if callable(piso) else piso)+h2; z0=max(z0,zf); vz=(p.z-z0)/tp+g*tp/2; tl=max(.05,(vz+math.sqrt(max(0,vz*vz+2*g*(z0-zf))))/g); vq=.22*max(0,g*tl-vz); L=Matrix.Translation(-ctr_)@M
    def f(t):
        q=t-t0
        if q<0: return None
        a=min(q,tl); x=ponto(a); z=z0+vz*a-g/2*a*a; r=q-tl
        if r>0: z=zf+max(0,vq*r-g/2*r*r); x=ponto(tl)
        x.x=max(lim[0],min(lim[1],x.x)); x.y=min(lim[2],x.y); x.z=max(zf,z); w=max(0,tl-q); N=Matrix.Translation(x)@E(*(k*w for k in giro_))@R
        return N@L
    return f
def explode(obs,J,h,c,ini=.15,gira=6.,gr=.25,v=3.0,esconde=True,seed=3,piso=0.,g=7.,tp=.38,lim=(-1.6,2.1,3.0)):
    "cada pedaco e arremessado do centro, cai com o peso e fica no chao"
    c=Vector(c); rr=random.Random(seed); D=[]
    for o in obs: p=ctr(o,J); D.append((o,voa_cai(o,J[o.name],c.lerp(p,ini),p,h.BATE,[rr.uniform(-gira,gira) for _ in range(3)],tp*rr.uniform(.85,1.3),g,piso,lim=lim)))
    def f(t):
        for o,k in D:
            M=k(t); o.hide_render=esconde and M is None
            if M is not None: o.matrix_world=M
    return f
def chega(obs,J,h,de,c,rot=(0,0,0),esc=1.,dur=1.5,arco=.15,a=.018,t0=None):
    "voa do lugar de origem ate o lugar final"
    de,c=Vector(de),Vector(c); t0=h.BATE if t0 is None else t0
    def f(t): u=h.sm(t0,t0+dur,t); w=1-u; por(obs,J,T((de-c)*w+Vector((0,0,arco*4*u*w)))@boia(h,t,1,a*u)@em(c,E(*(x*w for x in rot))@S(1+(esc-1)*w)))
    return f
def atinge(h,J,g,de,dur=.6,balanco=.03):
    def f(t): pose(g,J,de,h.mola(h.BATE,dur,t)); g.matrix_world=g.matrix_world@E(balanco*sin(t*3)*solta(h,t)*(t>h.BATE),balanco*.6*sin(t*2.2)*solta(h,t),0)
    return f
def em_pe(g,J,dx=0,dy=0): M=J[g.name]; l=M.translation; return T(l.x+dx,l.y+dy,0)@Matrix.Rotation(M.to_euler().z,4,'Z')
# ---- levitar
def wingardium_leviosa(O,J,h):
    "a pena repousa na mesa, estremece e sobe girando devagar"
    c=Vector((.34,.60,1.42)); obs=[o for o in perto(O,J,h,c,.34,.9) if ctr(o,J).z>1.0]; deita=Vector((-.62,0,.78)).rotation_difference(Vector((-.94,.30,.05))); chao=Vector((.42,.80,.812)); I=Matrix.Identity(4).to_quaternion()
    def f(t):
        u=h.sm(h.BATE,h.BATE+2.0,t); r=solta(h,t); tr=math.exp(-((t-h.BATE)/.25)**2)*.05*sin(t*40); q=deita.slerp(I,u).to_matrix().to_4x4(); por(obs,J,T((chao-c)*(1-u)+Vector((.05*sin(t*1.7)*u*r,0,.03*sin(t*2.3)*u*r+.10*u*(1-u))))@em(c,E(tr+.10*sin(t*1.9)*r*u,.16*sin(t*1.5)*u*r,0)@q))
    return [f]
def levioso(O,J,h):
    F=[]
    for c,r,dz,ro,k in(((.56,1.25,1.50),.42,-1.15,(-.18,.14,0),0),((.20,1.45,.85),.36,-.62,(-.35,-.25,0),1)):
        obs=perto(O,J,h,c,r,1.); O=[o for o in O if o not in obs]
        def f(t,obs=obs,c=c,dz=dz,ro=ro,k=k): w=1-h.sm(h.BATE+.1*k,h.BATE+1.7+.1*k,t); por(obs,J,T(0,0,dz*w)@boia(h,t,k*2,.03*(1-w))@em(c,E(*(x*w for x in ro))))
        F.append(f)
    for c,ang,ini,yaw,k in(((.10,1.1,1.68),(.5,.3,.6),(.20,1.45,.515),.5,2),((.92,1.35,1.84),(-.4,.5,1.4),(1.0,1.15,.034),1.1,3)):      # livros deitados no banquinho e no chao
        ob=perto(O,J,h,c,.20,1.); q0=(Matrix.Rotation(yaw,4,'Z')@E(*ang).inverted()).to_quaternion(); I=Matrix.Identity(4).to_quaternion()
        def g(t,ob=ob,c=Vector(c),ini=Vector(ini),q0=q0,k=k): u=h.sm(h.BATE+.1*k,h.BATE+1.7+.1*k,t); por(ob,J,T(ini.lerp(c,u))@boia(h,t,k*2,.03*u)@q0.slerp(I,u).to_matrix().to_4x4()@T(-c))
        F.append(g)
    return F
def levicorpus(O,J,h):
    "o fio de luz prende o tornozelo, puxa para cima e continua preso nele"
    a=ator(outro(h)); pa=[]
    for k,o in enumerate([o for o in O if o.type=='MESH' and o.data.name.startswith('fo')]):      # os papeis escorregam do bolso quando ele vira e pousam no chao
        pa.append((o,voa_cai(o,J[o.name],(.44,1.15,1.35),(.44+.16*(k%3-1),.95,1.0),h.BATE+.95+.22*k,((1.5,2.,1.),(-2.,1.,2.),(1.,-2.,1.5))[k%3],.45,2.2)))
    def papeis(t):
        for o,f in pa:
            M=f(t); o.hide_render=M is None
            if M is not None: o.matrix_world=M
    return [segue(O,J,h,a,a.pe(h.BATE),'pe',.6),papeis]
def ascendio(O,J,h):
    g=h.gente[0]; M=J[g.name]; seg=('nuvem','brasa'); wd=[o for o in O if o.type in('MESH','LIGHT','CURVE') and ((o.location if o.type=='LIGHT' else ctr(o,J))-h.tip).length<.3 and (o.type=='LIGHT' or max(o.dimensions)<.5)]
    def f(t):        # a varinha, o brilho e as brasas da ponta sobem com a pessoa
        w=1-h.mola(h.BATE-.1,.9,t); D=T(0,0,-1.03*max(0,min(1.03,w))+.02*sin(t*2)*solta(h,t)); g.matrix_world=D@M
        for o in wd: o.matrix_world=D@(o.matrix_world.copy() if 'mao' in o or h.t_(o) in seg and o.type!='LIGHT' else J[o.name])
    return [f]
# ---- trazer para a mao
def papeis(O,J,h,de,chao,t0=.05,passo=.09):
    "folhas soltas que escapam depois do feitico, planam e pousam no chao; antes nao aparecem"
    rr=random.Random(5); D=[]
    for k,o in enumerate([o for o in O if o.type=='MESH' and o.data.name.startswith('fo')]):
        p=Vector(de).lerp(Vector((chao[0]+rr.uniform(-1,1)*chao[2],chao[1]+rr.uniform(-1,1)*chao[3],de[2]-.1)),.8); D.append((o,voa_cai(o,J[o.name],de,p,h.BATE+t0+passo*k,[rr.uniform(-2.2,2.2) for _ in range(3)],rr.uniform(.4,.6),1.7)))
    def f(t):
        for o,g in D:
            M=g(t); o.hide_render=M is None
            if M is not None: o.matrix_world=M
    return f
def accio(O,J,h): c=(.30,.55,1.42); fo=papeis(O,J,h,(.68,2.45,1.56),(.55,1.7,.45,.5)); L_=[o for o in perto(O,J,h,c,.22,.6) if not o.data.name.startswith('fo')]; return [chega(L_,J,h,(.68,2.55,1.56),c,(1.0,-.6,1.2),.8,1.2,.12),fo]
def accio_dittany(O,J,h): c=(.30,.62,1.40); return [chega(perto(O,J,h,c,.45,.8),J,h,(.84,2.2,1.25),c,(-.5,.6,1.4),1,1.4,.15)]
def accio_firebolt(O,J,h): c=(.50,1.05,1.47); return [chega(perto(O,J,h,c,1.1,1.7),J,h,(3.3,1.75,1.85),c,(.05,.30,-.30),1,1.15,.06,.03)]
def accio_locket(O,J,h):
    "a joia sai de dentro do bau: antes do feitico ela nao aparece"
    c=(.26,.52,1.40); obs=perto(O,J,h,c,1.05,.2)+perto(O,J,h,c,.13,.5); g=chega(obs,J,h,(.62,1.48,.90),c,(.8,.5,1.5),.35,1.3,.18)
    def f(t): vis(obs,t>h.BATE+.05); g(t)
    return [f]
# ---- pessoas que recebem o feitico
def flipendo(O,J,h): return [atuar(h,O,J,'flipendo'),apaga(O,J,h,h.BATE+.10,h.BATE+.55,perto_=(.3,.7,1.35),raio=.85)]
def stupefy(O,J,h): return [atuar(h,O,J,'stupefy'),apaga(O,J,h,h.BATE+.12,h.BATE+.55,perto_=(.3,.7,1.35),raio=.85)]
def expelliarmus(O,J,h):
    "a varinha e arrancada da mao, sobe girando e cai longe, no chao"
    va=[o for o in O if o.get('solta')]; c=ctr(va[0],J); fim=Vector((.84,1.00,.018)); dq=J[va[0].name].to_quaternion()
    def g(t):
        x=max(0,t-h.BATE)/1.5; u=min(1,x); q=max(0,t-h.BATE-1.5); pos=c.lerp(fim,u)+Vector((-.12*sin(pi*u),-.45*sin(pi*u),1.0*4*u*(1-u))); pos.z=max(.018,pos.z); R=Matrix.Rotation(13*u+1.3*(1-math.exp(-4*q)),4,Vector((.3,.5,.8)).normalized()) if u<1 else Matrix.Identity(4)
        if t>=h.BATE:
            deita=Vector((0,0,1)).rotation_difference(Vector((.9,-.42,0))); qq=(R.to_quaternion()@dq).slerp(Matrix.Rotation(.5*math.exp(-5*q)*sin(18*q),4,'Z').to_quaternion()@deita,h.sm(.80,1,u)); cl=(sum((Vector(b) for b in va[0].bound_box),Vector())/8); pos.z+=.05*abs(sin(14*q))*math.exp(-7*q) if u>=1 else 0
            for o in va: o.matrix_world=T(pos)@qq.to_matrix().to_4x4()@S(1+.35*h.sm(0,.15,u))@T(-cl)
    return [atuar(h,O,J,'desarma'),g,apaga(O,J,h,h.BATE+.15,h.BATE+.6,perto_=ALVO[0],raio=.75)]
def petrificus_totalus(O,J,h):
    "bracos e pernas se colam, o corpo endurece e tomba como uma tabua"
    return [atuar(h,O,J,'petrificus'),apaga(O,J,h,h.BATE+.35,h.BATE+.95,perto_=(.3,.8,1.1),raio=1.)]
def impedimenta(O,J,h):
    "vem correndo e, ao ser atingido, o passo se arrasta em camera lenta"
    g=outro(h); M=J[g.name]
    def f(t): u=min(1,t/h.BATE)*.74+.26*min(1,max(0,t-h.BATE)/(h.FIM-h.BATE)); g.matrix_world=T(.16*(1-u),1.35*(1-u),0)@M
    return [f]
def rictusempra(O,J,h):
    g=outro(h); M=J[g.name]; pn=[o for o in O if o.data and o.type in('MESH','CURVE') and h.t_(o)=='coisa' and (ctr(o,J)-Vector((.36,1.0,1.1))).length<.55]; cs=[ctr(o,J) for o in pn]
    def f(t):
        r=solta(h,t)*h.sm(h.BATE,h.BATE+.3,t); pass
        for k,(o,c) in enumerate(zip(pn,cs)): i=k//2; o.hide_render=t<h.BATE-.1; o.matrix_world=T(.02*sin(t*11+i)*r,.012*sin(t*9+i*2)*r,.02*sin(t*12+i*3)*r)@em(c,E(.35*sin(t*12+i)*r,.3*sin(t*10+i)*r,0))@J[o.name]
    return [f]
def corda_cresce(O,J,h,z=None):
    cs=[o for o in O if o.type=='CURVE' and h.t_(o)=='coisa' and len(o.data.splines) and len(o.data.splines[0].points)>90]
    def f(t):
        u=h.sm(h.VOA,h.BATE+1.0,t)
        for o in cs: o.hide_render=u<.01; o.data.bevel_factor_start=1-max(.01,u) if 0 else 0; o.data.bevel_factor_end=max(.01,u)
    return f
def incarcerous(O,J,h):
    "as cordas se enrolam e vao junto com o corpo enquanto ele tenta se soltar"
    a=ator(outro(h)); g=outro(h); M=J[g.name]; cs=[o for o in O if o.type=='CURVE' and h.t_(o)=='coisa' and len(o.data.splines) and len(o.data.splines[0].points)>90]; R0=a.raiz(a.ref).inverted()
    def f(t):
        D=M@a.raiz(max(t,a.ref))@R0@M.inverted()@em((.36,1.05,0),S(.87,.87,1))
        for o in cs: o.matrix_world=D@J[o.name]
    return [corda_cresce(O,J,h),f]
def finita(O,J,h):
    cs=[o for o in O if o.type=='CURVE' and h.t_(o)=='coisa' and len(o.data.splines) and len(o.data.splines[0].points)>60]
    def f(t):
        u=h.sm(h.BATE,h.FIM,t)
        for k,o in enumerate(cs): i=k//3; v=h.sm(h.BATE+.15*i,h.FIM-.2,t); o.matrix_world=T(0,.05*(1-v),.04*(1-v)-.55*v**2*(1 if i%2 else .55))@J[o.name]; o.data.bevel_factor_start=.45*v; o.data.bevel_factor_end=1-.45*v; o.hide_render=v>.96
    return [f,apaga(O,J,h,h.BATE+.9,h.BATE+2.)]
def confundus(O,J,h):
    g=outro(h); M=J[g.name]; cam=bpy.context.scene.camera
    def f(t): r=solta(h,t); q=h.sm(h.BATE,h.BATE+.6,t); cam.matrix_world=cam.matrix_world@Matrix.Rotation(.035*sin(t*2.1)*q*r+.07*(1-q),4,'Z')
    return [f]
def imperio(O,J,h):
    "a vontade some: o corpo obedece, se ajoelha e se curva para quem lancou"
    f=atuar(h,O,J,'imperio'); return [f,segue(O,J,h,f,ALVO[0],'cabeca',.6)]
def obliviate(O,J,h): return imperio(O,J,h) if 0 else []
def finite_incantatem(O,J,h):
    "os livros pairavam enfeiticados; o efeito acaba e todos caem empilhados sobre a mesa"
    F=[]; mesa_=.62
    for k,(x,z,xf,cam,at) in enumerate(((.10,1.62,.17,1,.42),(.52,1.42,.47,1,.30),(.90,1.70,.77,1,.52),(.34,1.02,.16,0,.05),(.82,1.00,.78,0,.14))):
        obs=perto(O,J,h,(x,1.18,z),.24,.6); P=[J[o.name]@Vector(b) for o in obs for b in o.bound_box]; c=sum(P,Vector())/len(P); q=giro(J[obs[0].name],1); zb=min((em(c,q)@p).z for p in P); dz=zb-(mesa_+.0675*cam+.001); tl=math.sqrt(dz/4.2)
        def f(t,obs=obs,c=c,k=k,xf=xf,at=at,dz=dz,tl=tl):
            a=max(0,t-h.BATE-at); d=min(dz,4.2*a*a); u=d/dz; b=1-u; r=max(0,a-tl); pulo=.035*abs(sin(r*9))*math.exp(-r*6) if u>=1 else 0
            por(obs,J,T(.02*sin(t*1.6+k)*b+(xf-c.x)*u,(1.22-c.y)*u,.03*sin(t*2+k*2)*b-d+pulo)@em(c,E(.10*sin(t*1.7+k)*b,.12*sin(t*1.3+k)*b,0)@giro(J[obs[0].name],u)))
        F.append(f)
    return F+[apaga(O,J,h,h.BATE+.8,h.BATE+1.8)]
def giro(M,u):
    "gira o objeto ate ficar deitado, mantendo para onde ele aponta"
    R=M.to_3x3().normalized(); n=R@Vector((0,0,1)); n=n if n.z>=0 else -n; q=n.rotation_difference(Vector((0,0,1))); return Matrix.Identity(4).to_quaternion().slerp(q,u).to_matrix().to_4x4()
def episkey(O,J,h): return [apaga(O,J,h,h.BATE+.9,h.BATE+1.9)]      # curou: a luz some e a mao mexe
def arresto_momentum(O,J,h):
    "cai depressa, a almofada de luz segura a queda e o corpo pousa de leve"
    g=outro(h); M=J[g.name]; zb=.95
    def alt(t): a=h.BATE-.10; z=zb+1.75*(1-(t/a)**2)+.02 if t<a else zb*math.exp(-(t-a)*3.4*1.0)*1.0+0; return z
    v0=2*1.75/(h.BATE-.10)
    def f(t):
        a=h.BATE-.10
        if t<a: z=.62+2.1*(1-(t/a)**2)
        else: q=t-a; z=.62*0+ (.30+.32*math.exp(-q*6.5)*1.0)-4.2/a*0*q; z=z-.25*h.sm(1.3,2.7,q)+.015*sin(t*2)*solta(h,t)
        g.matrix_world=T(0,0,z)@M
    return [f,apaga(O,J,h,h.BATE+.5,h.BATE+2.3)]
def homenum_revelio(O,J,h):
    "a sala parece vazia; a onda passa e as pessoas escondidas aparecem, uma depois da outra"
    G=[(outro(h,i),h.BATE+.15+.45*k) for k,i in enumerate((1,0,2)) if i<len([o for o in h.gente if not o.name.startswith('conj')])]; D=[(g,J[g.name],a) for g,a in G]
    def f(t):
        for g,M,a in D: u=h.sm(a,a+.7,t); g.hide_render=u<.03; c=M.translation; g.matrix_world=T(0,0,.10*(1-u))@em((c.x,c.y,0),S(.90+.10*u,.90+.10*u,.94+.06*u))@M
    return [f,apaga(O,J,h,h.BATE+.5,h.BATE+1.5,('voo',))]
def repello_muggletum(O,J,h):
    "dois curiosos chegam andando, sentem algo estranho, param sem entender e vao embora"
    F=[dome(O,J,h)]
    for i in(0,1):
        g=outro(h,i); M=J[g.name]; d=.12*i
        def f(t,g=g,M=M,d=d,i=i):
            l=M.translation+Vector((.16,-.5,0)); w=.70*(min(t,1.2)-1.2); gi=h.sm(2.05+d,2.75+d,t); v_=.95*max(0,t-2.55-d); rc=-.25+.15*i; fr=Matrix.Rotation(rc,4,'Z')@Vector((0,-1,0)); rs=pi+.35-.5*i; vo=Matrix.Rotation(rs,4,'Z')@Vector((0,-1,0)); g.matrix_world=T(l+fr*w+vo*v_)@Matrix.Rotation(rc+(rs-rc)*gi,4,'Z')
        F.append(f)
    return F
ALVO=[(.42,1.3,1.35)]
_C={}
def ator(g):
    "le o movimento gravado da pessoa (corpo, cabelo, roupa e mao) no tempo do filme"
    import numpy as np, os
    if _C.get('k')!=(g.name,id(g.instance_collection)):
        if 'todos' not in _C: _C['todos']={}
    D=_C.setdefault('todos',{}); ch=(g['perf'],g.instance_collection.name)
    if ch in D: return D[ch]
    z=np.load(os.path.join(os.path.dirname(os.path.abspath(__file__)),'gg',f'{g["perf"]}.npz')); fps=float(z['_fps']); esc=5/16384; L=lambda k:np.cumsum(z[k].astype('i4'),axis=0).astype('f4')*esc
    S=[(o.data,L(o['at'])) for o in g.instance_collection.objects if o.get('at') in z]; tr=next(a for o,a in S if o.name.startswith('tunica')) if any(o.name.startswith('tunica') for o,_ in S) else L('tunica'); go=L('gola')
    for o,A in S:       # o cinto fica por cima do pano da cintura
        if o.name.startswith('faixa'): m=A.mean(1,keepdims=True); A[:,:,:2]=m[:,:,:2]+(A[:,:,:2]-m[:,:,:2])*1.09
    ma,ra=z['_mao'],z['_raiz']
    def pega(a,t,fps=fps): x=max(0,min(len(a)-1.001,t*fps)); i=int(x); u=x-i; return a[i]*(1-u)+a[i+1]*u
    def f(t):
        for me,a in S: me.vertices.foreach_set('co',pega(a,t).astype('f4').ravel()); me.update()
    def orto(M): M=Matrix([list(map(float,l)) for l in M]); return Matrix.Translation(M.translation)@M.to_quaternion().to_matrix().to_4x4()
    f.ref=float(z['_ref'])/24; f.pe=(lambda t:g.matrix_world@Vector(pega(z['_pe'],t,24).tolist())) if '_pe' in z else None; f.mao=lambda t:orto(pega(ma,t,24)); f.raiz=lambda t:orto(pega(ra,t,24)); f.peito=lambda t:g.matrix_world@Vector(pega(tr,t).mean(0).tolist()); f.cabeca=lambda t:g.matrix_world@Vector((pega(go,t).mean(0)).tolist()); D[ch]=f; return f
def atuar(h,O,J,nome): return ator(next(o for o in h.gente if o.get('perf')=='at_'+nome))
def segue(O,J,h,f,c,onde='peito',raio=.5):
    "raios, clarao e luz continuam presos no corpo enquanto ele se mexe"
    c=Vector(c); pos=getattr(f,onde); tip=h.tip; vo=[o for o in O if h.t_(o)=='voo']; pr=[o for o in O if h.t_(o) in('nuvem','luz','brasa') and ((J[o.name].translation if J[o.name].translation.length>.01 else ctr(o,J))-c).length<raio]; d0=[None]
    def g(t):
        if d0[0] is None: d0[0]=pos(h.BATE)
        d=(pos(t)-d0[0])*h.sm(h.BATE-.3,h.BATE,t) if t<h.BATE else pos(t)-d0[0]; a=(c-tip); b=(c+d-tip); R=T(tip)@a.rotation_difference(b).to_matrix().to_4x4()@Matrix.Scale(b.length/a.length,4)@T(-tip)
        for o in vo: o.matrix_world=R@o.matrix_world
        for o in pr: o.matrix_world=T(d)@o.matrix_world
    return g
def apaga(O,J,h,a,b,tags=('voo','nuvem','brasa'),perto_=None,raio=9):
    "depois do golpe o feitico some; fica so o que ele causou"
    ob=[o for o in O if h.t_(o) in tags and (perto_ is None or (ctr(o,J)-Vector(perto_)).length<raio)]; lu=[o for o in O if o.type=='LIGHT' and h.t_(o)=='luz' and (perto_ is None or (J[o.name].translation-Vector(perto_)).length<raio)]
    def f(t):
        u=h.sm(a,b,t)
        if u<=0: return
        for o in ob:
            o.hide_render=o.hide_render or u>.97; c=o.matrix_world@(sum((Vector(q) for q in o.bound_box),Vector())/8) if o.type!='EMPTY' else o.matrix_world.translation; o.matrix_world=em(c,S(max(.03,1-u)))@o.matrix_world
        for o in lu: o.data.energy*=1-u
    return f
def avada_kedavra(O,J,h):
    "o raio verde acerta o peito, a vida some na hora e o corpo cai"
    return [atuar(h,O,J,'avada'),raios(O,J,h),apaga(O,J,h,h.BATE+.22,h.BATE+.75,perto_=(.3,.8,1.35),raio=.9)]
def raios(O,J,h):
    "descargas que mudam de forma o tempo todo"
    cs=[o for o in O if o.type=='CURVE' and h.t_(o)=='voo']; rr=random.Random(4)
    def f(t):
        for k,o in enumerate(cs):
            if t>h.BATE: p=o.data.splines[0].points[0].co; c=Vector(p[:3]); d=(Vector(o.data.splines[0].points[-1].co[:3])-c); a=(int(t*12)*(k%5+1)*1.7)%(2*pi)*solta(h,t); o.matrix_world=T(c)@Matrix.Rotation(a,4,d.normalized() if d.length>1e-4 else Vector((0,0,1)))@T(-c)@J[o.name]; o.hide_render=solta(h,t)>.1 and (int(t*12)*7+k*3)%5==0
    return f
def crucio(O,J,h):
    "a dor: o corpo arqueia, cai de joelhos e se contorce enquanto o feitico dura"
    f=atuar(h,O,J,'crucio'); return [f,raios(O,J,h),segue(O,J,h,f,ALVO[0])]
# ---- quebrar, explodir, cortar
def bombarda(O,J,h):
    b=[o for o in O if h.t_(o)=='coisa' and o.type=='MESH' and (ctr(o,J)-Vector((.42,2.16,1.25))).length<1.9]; bu=[o for o in b if max(o.dimensions)>1.0 and max(o.dimensions)<2]; pe=[o for o in b if max(o.dimensions)<.6]
    def f(t): vis(bu,t>=h.BATE)
    return [f,explode(pe,J,h,(.42,2.15,1.25),.45,6,lim=(-1.6,2.1,2.05)),apaga(O,J,h,h.BATE+.5,h.BATE+2.0,('voo','nuvem','luz','brasa'))]
def bombarda_maxima(O,J,h):
    b=[o for o in O if h.t_(o)=='coisa' and o.type=='MESH' and (ctr(o,J)-Vector((.44,3.2,1.35))).length<3.2]; bu=[o for o in b if 1.6<max(o.dimensions)<3.2 and min(o.dimensions)<.7 and ctr(o,J).y>3.2]; pe=[o for o in b if max(o.dimensions)<.7]
    def f(t): vis(bu,t>=h.BATE)
    ja=[o for o in O if h.t_(o)=='amb' and o.type in('MESH','CURVE') and abs(ctr(o,J).x-.44)<.75 and ctr(o,J).y>2.7 and max(o.dimensions)<3.2 and ctr(o,J).z>.5 and not any(m and m.node_tree and any(n.type=='PRINCIPLED_VOLUME' for n in m.node_tree.nodes) for m in o.data.materials)]
    def g(t): vis(ja,t<h.BATE)
    return [f,g,desce_fogo(O,h,.50),explode(pe,J,h,(.44,3.3,1.35),.35,6,lim=(-1.9,2.2,3.3)),apaga(O,J,h,h.BATE+.7,h.BATE+2.6,('voo','nuvem','brasa'))]
def desce_fogo(O,h,dz):
    fo=[o for o in O if h.t_(o)=='fogo']
    def f(t):
        for o in fo: o.matrix_world=T(0,0,-dz)@o.matrix_world
    return f
def confringo(O,J,h):
    "o barril esta no chao, explode em chamas; as tabuas voam, caem e continuam queimando"
    import lib; c=Vector((.42,1.25,.46)); ta=[o for o in perto(O,J,h,(.42,1.25,.75),1.5,.9) if min(o.dimensions)<.12 and o.type=='MESH']; rr=random.Random(2); D=[]; ar=ta[26:]
    for i,o in enumerate(ta[:26]):
        a=i*2*pi/26; M=J[o.name]; b=[Vector(q) for q in o.bound_box]; L=max(q.z for q in b)-min(q.z for q in b); M0=T(c.x+.30*cos(a),c.y+.30*sin(a),c.z)@E(0,0,a+pi/2)@S(1,1,.90/L); p=ctr(o,J); D.append((o,M0,voa_cai(o,M,M0.translation,Vector((c.x+(p.x-c.x)*rr.uniform(.5,1.5)+rr.uniform(-.25,.25),c.y+(p.y-c.y)*rr.uniform(.5,1.4)+rr.uniform(-.3,.1),p.z+.15)),h.BATE,[rr.uniform(-7,7) for _ in range(3)],rr.uniform(.3,.5),7.)))
    for o,z,k in zip(ar,(.24,.70),(1,-1)): M0=T(c.x,c.y,z); D.append((o,M0,voa_cai(o,J[o.name],M0.translation,Vector((c.x+.55*k,c.y-.25,z+.5)),h.BATE,(2.*k,3.,0),.45,7.)))
    mt=ta[0].data.materials[0]; tp_=lib.lathe([(0,.0),(.295,.0),(.295,.02),(0,.02)],mt,(c.x,c.y,.86),48)
    def f(t):
        tp_.hide_render=t>=h.BATE
        for o,M0,k in D: M=k(t); o.matrix_world=M0 if M is None else M
    return [f,desce_fogo(O,h,.43)]
def expulso(O,J,h):
    "a pilha de livros e lancada para todos os lados; os livros caem com o peso e as folhas descem planando"
    c=Vector((.42,1.35,1.15)); obs=[o for o in O if h.t_(o) in('coisa','folha') and o.type in('MESH','CURVE') and (ctr(o,J)-c).length<1.1 and max(o.dimensions)<.5]; base=Vector((.42,1.40,.80)); rr=random.Random(4); D=[]; piso=lambda p:.70 if abs(p.x-.42)<.42 and abs(p.y-1.45)<.30 else 0.
    gs={}
    for o in obs: gs.setdefault(o.get('grupo') or o.name,[]).append(o)
    for k,(q,G) in enumerate(gs.items()):
        r=max(G,key=lambda o:max(o.dimensions)); p=ctr(r,J); fo=h.t_(r)=='folha'; M0=T(base+(p-c)*.22+Vector((0,0,.10))-p); D.append((G,r,M0,voa_cai(r,J[r.name],M0@p,p,h.BATE,[rr.uniform(-2,2) if fo else rr.uniform(-6,6) for _ in range(3)],rr.uniform(.32,.5),1.6 if fo else 7.,piso)))
    def f(t):
        for G,r,M0,k in D:
            M=k(t); X=M0 if M is None else M@J[r.name].inverted()
            for o in G: o.matrix_world=X@J[o.name]
    return [f,apaga(O,J,h,h.BATE+.5,h.BATE+1.7,('voo','nuvem','luz'))]
def reducto(O,J,h):
    import lib; ma=next(o for o in perto(O,J,h,(.44,1.15,1.05),.4,1.2) if any(m.type=='SOLIDIFY' for m in o.modifiers)).data.materials[0]; pr=[(0,0),(.10,0),(.12,.03),(.07,.07),(.06,.11),(.15,.26),(.20,.42),(.185,.56),(.10,.68),(.085,.74),(.13,.82)]; import cenas2; it=lib.lathe(cenas2.suave(pr),ma,(.44,1.15,.70),96); qb=[o for o in O if any(m.type=='SOLIDIFY' for m in o.modifiers) and h.t_(o)=='coisa']; pe=[o for o in perto(O,J,h,(.2,1.0,1.35),1.2,.2)]
    gd=[o for o in qb if ctr(o,J).z>1.02 and o not in pe]; piso=lambda p:.705 if abs(p.x-.44)<.17 and abs(p.y-1.15)<.17 else 0.
    def f(t): it.hide_render=t>=h.BATE; vis([o for o in qb if o not in gd and o not in pe],t>=h.BATE)
    return [f,explode(pe+gd,J,h,(.40,1.10,1.28),.30,6,piso=piso),apaga(O,J,h,h.BATE+.4,h.BATE+1.5,('voo','nuvem','luz'))]
def sectumsempra(O,J,h):
    "cinco cortes rapidos, um atras do outro; a pessoa cai de joelhos e tomba"
    co=sorted([o for o in O if o.get('corte')],key=lambda o:o['corte'])
    def g(t):
        for k,o in enumerate(co): a=h.BATE-.06+.10*k; u=(t-a)/.16; o.hide_render=not(0<u<1.5); o.data.bevel_factor_end=max(.02,min(1,u)); o.data.bevel_factor_start=max(0,min(.97,u-.5))
    return [atuar(h,O,J,'sectum'),g,apaga(O,J,h,h.BATE+.40,h.BATE+.9,perto_=(.3,.7,1.35),raio=.85)]
def diffindo(O,J,h):
    "o pano inteiro e cortado de um lado ao outro; a parte de baixo se solta, cai e se amontoa no chao"
    a_=[o for o in O if h.t_(o)=='coisa' and o.type in('MESH','CURVE') and ctr(o,J).z<1.35 and ctr(o,J).y>1.2 and ctr(o,J).y<1.7 and -.4<ctr(o,J).x<1.3 and max(o.dimensions)<1.6]
    import numpy as np; G=max((o for o in a_ if o.type=='MESH'),key=lambda o:max(o.dimensions)); n=len(G.data.vertices); V=np.empty(n*3,'f4'); G.data.vertices.foreach_get('co',V); V=V.reshape(-1,3); mi=np.array(J[G.name].to_3x3()); tr=np.array(J[G.name].translation); W=V@mi.T+tr; iv=np.linalg.inv(mi); fr=[o for o in a_ if o is not G]; fi=[o for o in O if o.type=='CURVE' and o not in a_ and max(o.dimensions)<.09 and 1.1<ctr(o,J).y<1.6 and 1.15<ctr(o,J).z<1.75 and h.t_(o)=='coisa']
    # antes do corte o pano e um so: a parte de baixo continua exatamente na linha da de cima
    ix=np.arange(n); u=(ix%61)/60; v=np.clip((ix//61)/50,0,1); tp=W[:61]; zc=(tp[:,2]+.16+.10*np.arange(61)/60+.03*np.sin(np.arange(61)/60*5))[ix%61]; I=np.stack([-.18+1.24*u,1.45-.045*np.sin(u*pi*7-v*.6)*.5-.10*(1-.5*v),zc-(zc-.45)*v],1); print('pano',n,len(fi)); top=W[:,2].max(); alt=top-W[:,2].min()
    def f(t):
        w=1-h.sm(h.BATE,h.BATE+.25,t); X=W*(1-w)+I*w; q=max(0,t-h.BATE-.18)
        # o lado cortado primeiro cai primeiro: o pano tomba um pouco antes de soltar de vez
        lado=(X[:,0]+.18)/1.24; d=np.clip(q-.22*lado,0,None); X[:,2]-=2.6*d*d; X[:,1]-=.05*np.sin(lado*7+t*5)*np.clip(d*3,0,1)*(1-np.clip(d-.5,0,1)); z=X[:,2]; ab=np.clip(.05-z,0,None); ht=np.clip((W[:,2]-(top-alt))/alt,0,1)
        # o que encosta no chao dobra em pregas, uma sobre a outra
        k=ab>0; X[k,2]=.02+.10*ht[k]*np.abs(np.sin(ab[k]*9+lado[k]*5))+.05*ht[k]; X[k,1]-=(.16*np.sin(ab[k]*8+lado[k]*3)+.14*(1-np.exp(-ab[k]*3))); X[k,0]+=.05*np.sin(ab[k]*6)
        G.data.vertices.foreach_set('co',((X-tr)@iv.T).astype('f4').ravel()); G.data.update(); vis(fr,False); vis(fi,t>h.BATE+.05)
    return [f,apaga(O,J,h,h.BATE+.6,h.BATE+1.5)]
# ---- objetos que mudam
def alohomora(O,J,h):
    d=[o for o in perto(O,J,h,(.25,1.35,1.2),1.5,2.6) if ctr(o,J).y>.8 and ctr(o,J).y<1.95 and ctr(o,J).x<1.05 and max(o.dimensions)<2.5]
    def f(t): w=1-h.sm(h.BATE+.9,h.FIM-.3,t); por(d,J,em((-.20,1.15,0),E(0,0,-.79*w)))
    c=Vector((.22,.10,1.30)); k=perto(O,J,h,c,.35,.5); ar=[o for o in k if o.type=='CURVE' and h.t_(o)=='coisa']; cima=Vector((.02,-.10,.99)).normalized(); pd=Vector((.47,1.10,1.28))-c
    def g(t):      # o cadeado esta na porta; o arco salta, ele se solta e cai no chao, e so entao a porta abre
        u=1-h.mola(h.BATE,.35,t); q=max(0,t-h.BATE-.55); H=1.30-.10; d=min(H,3.4*q*q); r=max(0,q-math.sqrt(H/3.4)); v=d/H; por(k,J,T(pd+Vector((0,-.25*v,-d+.07*abs(sin(r*9))*math.exp(-5*r))))@em(c,E(-1.35*v,.10*sin(t*31)*math.exp(-((t-h.BATE)/.25)**2),.25)))
        for o in ar: o.matrix_world=o.matrix_world@J[o.name].inverted()@Matrix.Translation(Vector((-.045,0,0))+cima*(-.092*max(-.05,u)-.01))@J[o.name]
    alvo=pd+c; d0=c-h.tip; d1=alvo-h.tip; X=T(h.tip)@d0.rotation_difference(d1).to_matrix().to_4x4()@S(d1.length/d0.length)@T(-h.tip); at=[o for o in O if h.t_(o) in('voo','brasa','luz','nuvem') and o not in k and (ctr(o,J) if o.type!='LIGHT' else J[o.name].translation-Vector()).y<.9 and ((ctr(o,J) if o.type!='LIGHT' else J[o.name].translation)-h.tip).length>.10]
    def z(t):      # o clarao vai ate o cadeado
        for o in at: o.matrix_world=X@o.matrix_world if o.type!='LIGHT' else T(pd*((J[o.name].translation-c).length<.4))@o.matrix_world
    return [f,g,z,apaga(O,J,h,h.BATE+.7,h.BATE+1.5)]
def aguamenti(O,J,h):
    cu=[o for o in O if o.type=='CURVE' and h.t_(o)=='coisa' and len(o.data.splines[0].points)==61]; ag=cu[0].data.materials[0]; go=[o for o in O if o.type=='MESH' and h.t_(o)=='coisa' and o.data.materials and o.data.materials[0]==ag]; nv=[o for o in go if max(o.dimensions)>.3]; go=[o for o in go if o not in nv]; D=[(o,ctr(o,J)) for o in go]
    def f(t):
        u=h.sm(h.VOA,h.BATE+.15,t); r=solta(h,t)
        for k,o in enumerate(cu): o.hide_render=u<.02; o.data.bevel_factor_end=max(.02,u); o.matrix_world=T(.006*sin(t*14+k)*r,0,.006*sin(t*11+k*2)*r)@J[o.name]
        for k,(o,p) in enumerate(D): q=((t*1.9+k*.37)%.5); o.hide_render=t<h.BATE-.1; o.matrix_world=T(.05*(q-.25)*r,.02*sin(k)*(q-.25)*r,(.25*(q-.25)-1.8*(q*q-.0625))*.35*r)@J[o.name]
        for o in nv: o.matrix_world=T(0,0,-.16*(1-h.sm(h.BATE,h.FIM-.3,t))+.004*sin(t*9)*r)@J[o.name]
    return [f]
def reparo(O,J,h):
    "os cacos voltam um a um, encaixam, e o vaso fica inteiro, sem nenhuma rachadura"
    import bpy
    ca=[o for o in O if o.data and o.data.name.startswith('caco')]; c=Vector((.42,.92,.78)); rr=random.Random(8); D=[(o,Vector((.42+rr.uniform(-.34,.34),.92+rr.uniform(-.18,.18),.80)),Euler([rr.uniform(-1,1)*.35,rr.uniform(-1,1)*.35,rr.uniform(-3,3)]).to_quaternion()) for o in ca]
    mt=ca[0].data.materials[0]; inteiro=next(o for o in bpy.data.objects if o.type=='MESH' and not o.data.name.startswith('caco') and mt in list(o.data.materials)); FE=h.BATE+.035*len(ca)+1.1; luz=[(o,o.data.energy) for o in O if o.type=='LIGHT' and h.t_(o)=='luz']
    def f(t):
        for k,(o,p,q) in enumerate(D):
            cen=sum((Vector(b) for b in o.bound_box),Vector())/8; M0=J[o.name]; fi=T(c)@Matrix.Scale(1.35,4); a=h.BATE+.035*k; u=h.sm(a,a+1.1,t); pos=p.lerp(fi@cen,u)+Vector((.10*sin(k)*4*u*(1-u),0,.34*4*u*(1-u)*.6)); qq=q.slerp(Matrix.Identity(3).to_quaternion(),u); o.matrix_world=T(pos)@qq.to_matrix().to_4x4()@Matrix.Scale(1.35,4)@T(-cen)
        ok=t>=FE; vis(ca,not ok); inteiro.hide_render=not ok; inteiro.hide_viewport=False; inteiro.matrix_world=T(c)@Matrix.Scale(1.35,4)
        k=math.exp(-((t-FE)/.16)**2)
        for l,e in luz: l.data.energy=e*.55*(h.sm(h.BATE,h.BATE+.4,t)+2.2*k)
    return [f,apaga(O,J,h,FE+.1,FE+.9,('voo','nuvem','luz','brasa'))]
def engorgio(O,J,h):
    "uma so abobora que incha ate ficar enorme"
    M=[o for o in O if o.type in('MESH','CURVE') and h.t_(o)=='coisa' and ctr(o,J).z>.655]; gr=[o for o in M if (ctr(o,J)-Vector((.66,1.18,1.1))).length<.45]; pq=[o for o in M if o not in gr and max(o.dimensions)<.35]; c=(.66,1.18,.635)
    def f(t): vis(pq,False); u=h.mola(h.BATE,1.3,t); s=.20+.80*max(0,u); por(gr,J,em(c,S(s*(1+.05*sin(t*16)*math.exp(-((t-h.BATE-.5)/.5)**2)),s*(1+.05*sin(t*16)*math.exp(-((t-h.BATE-.5)/.5)**2)),s)))
    return [f]
def reducio(O,J,h):
    C=[(Vector((.76,1.28,.90)),.30),(Vector((.34,1.0,.765)),.155),(Vector((.08,.84,.684)),.068)]; de=lambda o:min(range(3),key=lambda k:(ctr(o,J)-C[k][0]).length/C[k][1]); M=[o for o in O if o.type in('MESH','CURVE') and h.t_(o)=='coisa' and ctr(o,J).z>.635 and .62<ctr(o,J).y<1.6 and max(o.dimensions)<.62]; gr=[o for o in M if de(o)==0 and (ctr(o,J)-C[0][0]).length<.45]; ou=[o for o in M if de(o)>0 and (ctr(o,J)-C[de(o)][0]).length<2*C[de(o)][1]]; nv=[o for o in O if h.t_(o)=='nuvem' and (ctr(o,J)-C[1][0]).length<.12]; c=C[0][0]; d=C[2][0]
    def f(t): vis(ou+nv,False); u=h.sm(h.BATE,h.BATE+1.9,t); k=1-.773*u+.03*sin(t*26)*u*(1-u)*4; por(gr,J,T(.32-c.x,1.02-c.y,(.62+.28*k)-c.z)@em(c,S(k)))
    return [f,apaga(O,J,h,h.BATE+1.5,h.BATE+2.4,('voo','nuvem'))]
def cistem_aperio(O,J,h):
    "bau trancado: estremece, a tampa salta e a luz de dentro aparece"
    b=perto(O,J,h,(.44,1.15,.75),.75,1.0); b=[o for o in b if ctr(o,J).z>.30]; M0=T(.44,1.15,.62)@E(0,0,.32)@Matrix.Scale(.56,4); hg=M0@Vector((0,.43,-.07)); ta=max([o for o in b if max(o.dimensions)>.7],key=lambda o:ctr(o,J).z); ei=(M0.to_3x3()@Vector((1,0,0))).normalized(); M=J[ta.name]
    def f(t):
        q=math.exp(-((t-h.BATE)/.35)**2); G=T(0,0,.03*q*abs(sin(t*22)))@em((.44,1.15,.32),E(.03*sin(t*31)*q,.03*sin(t*27)*q,0)); por(b,J,G); u=h.mola(h.BATE+.1,1.1,t); ta.matrix_world=G@em(hg,Matrix.Rotation(.95*(1-u),4,ei))@M
    return [f]
def dissendium(O,J,h):
    "a estatua da bruxa de um olho so estremece, gira e abre a passagem"
    b=[o for o in O if h.t_(o)=='coisa' and o.type=='MESH' and not o.get('estatua') and abs(ctr(o,J).x-1.30)<.12 and 1.6<ctr(o,J).y<2.1][0]; es=[o for o in O if o.get('estatua')]; M=J[b.name]; Mi=M.inverted()
    def f(t):
        u=h.sm(h.BATE+.1,h.FIM-.5,t); M0=T(.46,2.3-.03,1.12); X=Matrix.LocRotScale(M0.translation.lerp(M.translation,u)+Vector((.010*sin(t*30)*4*u*(1-u),-.12*4*u*(1-u),0)),M0.to_quaternion().slerp(M.to_quaternion(),u),M.to_scale()); b.matrix_world=X
        for o in es: o.matrix_world=X@Mi@J[o.name]
    return [f]
def revelio(O,J,h):
    dx,fy=.38,2.6; pe=[o for o in O if h.t_(o)=='coisa' and o.type=='MESH' and max(o.dimensions)<.40 and 1.3<ctr(o,J).y<2.44 and not(abs(ctr(o,J).x-dx)<.5 and ctr(o,J).y>2.45)]; rr=random.Random(6); D=[]
    gr=[o for o in pe if max(o.dimensions)>.12]; n=len(gr); co=7; li=max(1,math.ceil(n/co))
    for i,o in enumerate(gr): b=[Vector(q) for q in o.bound_box]; lx=(max(q.x for q in b)-min(q.x for q in b)); D.append((o,ctr(o,J),Vector((dx-.78+1.56*((i%co)+.5*((i//co)%2))/(co-.5),fy-.24,.05+2.55*(i//co)/li)),Vector((1.56/(co-.5)*.965/lx,1,2.55/li*.92/.105))))
    mi=[o for o in pe if o not in gr]
    def f(t):
        for k,(o,p,q,e0) in enumerate(D):
            a=h.BATE+.35*(1-q.z/2.6)+.12*abs(sin(k)); u=h.sm(a,a+1.2,t); M=J[o.name]; r=Matrix.Identity(3).to_quaternion().slerp(M.to_quaternion(),u); o.matrix_world=T(q.lerp(M.translation,u)+Vector((0,-.25*4*u*(1-u),0)))@r.to_matrix().to_4x4()@Matrix.Diagonal((*(Vector(e0).lerp(M.to_scale(),min(1,u*2.5))),1))
    import lib; pa=lib.box((dx,fy-.12,1.32),(1.66,.10,2.66),gr[0].data.materials[0])
    def g(t): pa.hide_render=t>h.BATE+.05
    vo=[o for o in O if o.type=='MESH' and h.t_(o)!='tip' and o.data.materials and o.data.materials[0].node_tree and any(x.type=='PRINCIPLED_VOLUME' for x in o.data.materials[0].node_tree.nodes) and .3<max(o.dimensions)<2.5 and ctr(o,J).x>0]
    def n(t):      # a nevoa do feitico so nasce quando ele toca a parede, e se desfaz
        u=h.sm(h.BATE-.05,h.BATE+.35,t)*(1-h.sm(h.BATE+.9,h.BATE+2.,t))
        for o in vo: o.hide_render=u<.03; o.matrix_world=em(ctr(o,J),S(max(.03,u)))@J[o.name]
    return [f,g,n,explode(mi,J,h,(dx,fy-.2,1.4),.3,5,lim=(-1.6,2.1,2.4))]
def glacius(O,J,h):
    "o gelo sobe pela haste, toma a mesa e por fim branqueia a flor inteira"
    c=Vector((.40,.84,.86)); cr=[o for o in perto(O,J,h,c+Vector((0,0,.1)),.62,.5)]; ge=[o for o in cr if o.data.materials and o.data.materials[0].name.startswith('gelo')]; gd=[o for o in O if o.type=='MESH' and h.t_(o)=='coisa' and o not in ge and o.data.materials and o.data.materials[0].name.startswith('gelo')]
    import bmesh
    for o in gd:      # a geada fica so em cima do tampo
        b=bmesh.new(); b.from_mesh(o.data); bmesh.ops.delete(b,geom=[v for v in b.verts if (J[o.name]@v.co).z<.858],context='VERTS'); b.to_mesh(o.data); b.free()
    fl={o.data.materials[0] for o in cr if o not in ge and o.data.materials and ctr(o,J).z>c.z+.02}; C=[]
    for m in fl:
        for n in m.node_tree.nodes:
            if n.type=='BSDF_PRINCIPLED' and not n.inputs['Base Color'].is_linked: C.append((n.inputs,Vector(n.inputs['Base Color'].default_value[:3]),n.inputs['Roughness'].default_value))
    def f(t):
        for o in ge: M=J[o.name]; b=M.translation; d=(ctr(o,J)-c).length; a=h.BATE+d*1.6; u=h.mola(a,.8,t); o.hide_render=u<.02; o.matrix_world=em(b if max(o.dimensions)<.3 and b.length>.1 else c,S(max(.02,u)))@M
        u=h.sm(h.BATE,h.BATE+1.4,t); vis(gd,u>.02)
        for o in gd: o.matrix_world=em(c,S(max(.02,u),max(.02,u),1))@J[o.name]
        g=.78*h.sm(h.BATE+.7,h.BATE+2.0,t)
        for I,k,r in C: I['Base Color'].default_value=(*k.lerp(Vector((.70,.84,.95)),g),1)
    return [f]
def immobulus(O,J,h):
    "o jarro cai girando e para no ar, com a agua congelada no tempo"
    c=Vector((.45,1.0,1.35)); obs=perto(O,J,h,c,.75,.8)
    def f(t): w=1-h.sm(h.BATE-.55,h.BATE,t); q=h.sm(h.BATE-.55,h.BATE-.2,t); por(obs,J,T(.12*w,0,.75*w**1.5)@em(c,E(-.5*w,1.0*w,0)@S(.5+.5*(1-w))))
    fo=[o for o in O if h.t_(o)=='folha']; G={}
    def g(t):       # tudo o que voava para no ar, sem nenhum balanco
        for o in fo:
            if t<h.BATE: G[o.name]=o.matrix_world.copy()
            elif o.name in G: o.matrix_world=G[o.name]
    return [f,g]
def depulso(O,J,h):
    "o caixote e arremessado para longe, bate na parede do fundo e cai no chao"
    c=Vector((.48,1.45,.95)); obs=perto(O,J,h,c,.6,1.1); a0=Vector((.36,.75,.33)); import bpy
    def f(t):
        q=t-h.BATE; T1=.60; y=a0.y; z=a0.z; x=a0.x; g=0
        if q>0:
            a=min(q,T1); y=a0.y+(2.62-a0.y)*a/T1; x=a0.x+.22*a/T1; z=a0.z+2.9*a-4.2*a*a/1.; g=-1.9*a/T1
            if q>T1: r=q-T1; zt=a0.z+2.9*T1-4.2*T1*T1; y=max(2.34,2.62-.55*r); z=zt-3.5*r*r; rl=math.sqrt((zt-a0.z)/3.5) if zt>a0.z else 0; z=max(a0.z,z); u=min(1,r/max(.05,rl)); g=-1.9-(pi-1.9)*u; z=max(z,a0.z+.11*abs(sin(2*g)))+.05*abs(sin(max(0,r-rl)*9))*math.exp(-5*max(0,r-rl))
        por(obs,J,T(x,y,z)@Matrix.Rotation(g,4,'X')@Matrix.Rotation(.22,4,'Z')@E(.35,.30,.45).inverted()@T(-c)); cam=bpy.context.scene.camera; cam.data.dof.focus_distance+=.9*(y-1.45)
    return [f,apaga(O,J,h,h.BATE+.35,h.BATE+1.2)]
def descendo(O,J,h):
    "o bau flutuava no alto; o feitico o puxa para baixo ate assentar no chao"
    c=Vector((.45,1.15,.95)); obs=perto(O,J,h,c,.6,1.1); R=E(-.05,-.10,0); zm=min((T(0,0,c.z)@R@T(-c)@J[o.name]@Vector(b)).z for o in obs for b in o.bound_box); dz=-zm
    def f(t):
        q=max(0,t-h.BATE); H=1.20-dz; d=min(H,1.25*q*q); ql=math.sqrt(H/1.25); r=max(0,q-ql); w=1-d/H; pulo=.05*abs(sin(r*9))*math.exp(-5*r); por(obs,J,T(0,0,dz+H-d+pulo+(.02*sin(t*2.1) if q<=0 else 0))@T(c)@E(.10*w*sin(t*1.7),.08*w*sin(t*1.3),.3*w)@R@T(-c))
    return [f,apaga(O,J,h,h.BATE+1.0,h.BATE+1.9,('voo','nuvem'),(.4,1.0,1.55),.8)]
# ---- luzes, cupulas e sinais no ceu
def nox(O,J,h):
    "a varinha comeca acesa e a luz se apaga num sopro"
    import lib; c=h.tip if h.tip and h.tip.z>.5 else Vector((.1,0,1.5)); l=lib.point(tuple(c),(.80,.90,1),16,.03); b=lib.b_(.012,lib.emit((.9,.96,1),90),tuple(c),2) if hasattr(lib,'b_') else None; fu=[o for o in O if h.t_(o)=='nuvem']
    def f(t): u=1-h.sm(h.BATE-.15,h.BATE+.12,t); q=u*(1+.08*sin(t*11)); l.data.energy=16*q; l.hide_render=u<.01; l.location=h.ponta(t); 
    def g(t):
        if b: b.hide_render=t>h.BATE-.02; b.matrix_world=T(h.ponta(t))@T(-(sum((Vector(q) for q in b.bound_box),Vector())/8))
    return [f,g]
def lumos_maxima(O,J,h):
    b=[o for o in O if h.t_(o)=='coisa' and o.type=='MESH' and .1<max(o.dimensions)<.2 and (ctr(o,J)-Vector((.18,.95,1.95))).length<.1]; c=Vector((.18,.95,1.95))
    def f(t): u=h.sm(h.VOA,h.BATE+.1,t); por(b,J,T((h.tip-c)*(1-u))@em(c,S(.15+.85*u))); vis(b,t>h.VOA)
    return [f]
def lumos_solem(O,J,h):
    v=[o for o in O if o.type=='CURVE' and h.t_(o)=='coisa' and ctr(o,J).y>2.5]; c=(.55,3.35,1.6); fe=[o for o in O if o.type=='MESH' and h.t_(o)=='coisa' and o.data.materials and o.data.materials[0].name.startswith('vol')]; M={o.name:[(q,q.inputs[1].default_value) for q in o.data.materials[0].node_tree.nodes if q.type=='MATH' and q.operation=='MULTIPLY' and any(l.to_node.type=='PRINCIPLED_VOLUME' for l in q.outputs[0].links) and not q.inputs[1].is_linked] for o in fe}
    def f(t):
        u=h.sm(h.BATE+.05,h.BATE+1.7,t)      # os tentaculos fecham o caminho; a luz do sol os queima e eles fogem para as beiradas
        for k,o in enumerate(v):
            d=ctr(o,J)-Vector(c); d.y=0; d=d.normalized(); o.matrix_world=T(-d*(1.05*(1-u)))@T(.05*sin(t*3+k)*solta(h,t),0,.05*cos(t*2.6+k)*solta(h,t))@em(ctr(o,J),E(0,(.35*sin(t*1.7+k)+.5*sin(k*2.3))*(1-u),0)@S(1.1-.1*u,1,1.1-.1*u))@J[o.name]
        g=h.sm(h.VOA,h.BATE,t)
        for o in fe:
            o.hide_render=g<.01; o.matrix_world=J[o.name]@S(1,1,max(.02,g))
            for q,x in M[o.name]: q.inputs[1].default_value=x*g
    return [f]
def dome(O,J,h):
    d=[o for o in O if o.type=='MESH' and h.t_(o)=='coisa' and not J[o.name]==None and o.data.materials and o.data.materials[0] and o.data.materials[0].name.startswith('escudo')]; d=[o for o in d if not o.hide_render]
    def f(t):
        u=h.sm(h.BATE-.1,h.BATE+1.1,t)
        for o in d: o.hide_render=u<.02; c=J[o.name].translation; o.matrix_world=em(c,S(.25+.75*u,.25+.75*u,max(.02,u)))@Matrix.Identity(4)@J[o.name]
    return f
def protego_totalum(O,J,h):
    "a protecao nasce no alto, onde o feitico bate, e escorre ate o chao em volta da barraca; a lanterna ja estava acesa"
    import numpy as np
    d=[o for o in O if o.type=='MESH' and h.t_(o)=='coisa' and o.data.materials and o.data.materials[0] and o.data.materials[0].name.startswith('escudo')]; D=[]
    for o in d:
        V=np.empty(len(o.data.vertices)*3,'f4'); o.data.vertices.foreach_get('co',V); V=V.reshape(-1,3); E_=np.abs(V).max(0); N=V/E_; r=np.maximum(np.linalg.norm(N,axis=1),1e-6); D.append((o,E_,r,np.arccos(np.clip(N[:,2]/r,-1,1)),np.arctan2(N[:,1],N[:,0])))
    fo=[o for o in O if h.t_(o)=='fogo']; lu=[(o,o.data.energy) for o in O if o.type=='LIGHT' and (J[o.name].translation-Vector((-.35,3.4,.37))).length<.4]
    def f(t):
        u=h.sm(h.BATE-.05,h.BATE+1.5,t)
        for o,E_,r,th,fi in D:
            a=th*max(.02,u); o.hide_render=u<.02; o.data.vertices.foreach_set('co',(np.stack([np.sin(a)*np.cos(fi),np.sin(a)*np.sin(fi),np.cos(a)],1)*r[:,None]*E_).astype('f4').ravel()); o.data.update(); o.matrix_world=J[o.name]
        for k,o in enumerate(fo): o.hide_render=False; o.matrix_world=J[o.name]@S(1,1,1+.06*sin(t*7+k))
        for o,e in lu: o.data.energy=e*(1+.08*sin(t*9)+.05*sin(t*23))
    return [f,apaga(O,J,h,h.BATE+.5,h.BATE+1.4,('voo','brasa'),(.3,2.4,2.1),1.9)]
def muffliato(O,J,h): return [dome(O,J,h)]
def salvio_hexia(O,J,h): return [dome(O,J,h)]
def protego(O,J,h):
    d=[o for o in O if o.type=='MESH' and h.t_(o)=='coisa' and o.data.materials and o.data.materials[0] and o.data.materials[0].name.startswith('escudo')]; c=Vector((.28,.28,1.32))
    def f(t): u=h.mola(h.VOA-.1,.45,t); vis(d,u>.03); por(d,J,em(c,S(max(.05,u)*(1+.05*math.exp(-((t-h.BATE)/.12)**2)))))
    return [f]
def expecto_patronum(O,J,h):
    "o animal salta da ponta da varinha ainda pequeno, corre uma volta inteira no ar, sempre virado para onde vai, e para diante de quem o chamou"
    import patrono; b,c,(obs,M1)=patrono.ATUAL; c=Vector(c); ALTO=.22
    def cam(u):
        "volta completa: sai da varinha para a direita, passa ao fundo e chega de frente para a direita"
        a=2*pi*u; k=1-h.sm(0,.45,u); p=c+Vector((.50*sin(a),.95*(1-cos(a)),ALTO*sin(u*pi)**2)); return p+(h.tip-c)*k
    def f(t):
        x=max(0,min(1,(t-h.VOA)/2.45)); u=.6*x*(1.75-.75*x)+.4*h.sm(0,1,x) if x<1 else 1; r=solta(h,t); vis(list(obs.values()),x>.012); _,M=patrono.cria(b,tuple(c),t*2.2*r+h.FIM*2.2*(1-r),t*(9 if b in('cavalo','lebre','raposa','terrier','doninha','javali') else 5.5),r,obs)
        d=cam(min(1,u+.004))-cam(max(0,u-.004)); w=h.sm(1,.86,u) if u>.86 else 1.; rz=math.atan2(d.y,d.x); rz=rz if u<.5 or rz<0 else rz-2*pi; rz=rz if u>.5 else rz; lado=.30*sin(pi*min(1,u))*w; s_=.04+.96*h.sm(0,.92,u)**.9
        p=cam(u)+Vector((0,0,.03*sin(t*4)*r*(1 if u<1 else .5))); G=T(p-c)@em(c,E(0,0,rz)@E(-lado,-math.atan2(d.z,max(.01,math.hypot(d.x,d.y)))*.7*w,0)@S(s_))
        for o in obs.values(): o.matrix_world=G@o.matrix_world
    return [f]
def morsmorde(O,J,h):
    m=next(x for x in bpy.data.materials if x.name.startswith('cv')); n=[q for q in m.node_tree.nodes if q.type=='MATH' and abs(q.inputs[1].default_value-3.2)<.01 and not q.inputs[1].is_linked][0]; sn=[o for o in O if o.type=='CURVE' and o.data.materials and o.data.materials[0]==m]; cv=[o for o in O if o.type=='MESH' and h.t_(o)=='coisa' and ctr(o,J).y>4.5]; c=Vector((.78,6.8,5.95)); cab=[o for o in O if o.get('cab')]; sn=[o for o in sn if not o.get('cab')]
    def f(t):
        u=h.sm(h.BATE+.1,h.BATE+1.3,t); n.inputs[1].default_value=3.2*u*(1+.10*sin(t*7)*solta(h,t)); vis(cv,u>.03); por(cv,J,em(c,S(.45+.55*u)@E(.04*sin(t*1.6)*solta(h,t),0,.06*sin(t*1.2)*solta(h,t)))); q=h.sm(h.BATE+.8,h.BATE+2.1,t)
        for o in sn: o.hide_render=q<.02; o.data.bevel_factor_end=max(.02,q)
        vis(cab,q>.97)
    return [f]
def periculum(O,J,h):
    o_=Vector((.35,5.0,5.2)); fa=[o for o in O if h.t_(o)=='coisa' and o.type in('CURVE','MESH') and (ctr(o,J)-o_).length<2.6 and max(o.dimensions)<1.8 and ctr(o,J).z>2.6]
    def f(t):
        u=1-math.exp(-2.4*max(0,t-h.BATE-.15)); vis(fa,t>h.BATE+.15); q=max(0,t-2.0); por(fa,J,T(0,0,.35*(1-u)-.16*q*q)@em(o_,S(max(.03,u)*(1+.06*q),max(.03,u)*(1+.06*q),max(.03,u))))
        for k,o in enumerate(fa):      # as faiscas caem e se apagam de dentro para fora, cada uma no seu tempo
            if o.type=='CURVE': o.data.bevel_factor_start=.92*h.sm(1.9+.5*((k*7)%10)/10,4.2+.5*((k*7)%10)/10,t)
    return [f]
def partis_temporus(O,J,h):
    "a muralha de fogo se abre para os dois lados e ele atravessa"
    fo=[o for o in O if h.t_(o)=='fogo']; D=[(o,o.get('x0',J[o.name].translation.x)) for o in fo]; g=outro(h); M=J[g.name]; br=[(n.inputs[1],n.inputs[1].default_value) for m in {m for o in fo if o.type=='MESH' for m in o.data.materials} for n in m.node_tree.nodes if n.type=='MATH' and n.operation=='MULTIPLY' and not n.inputs[1].is_linked and abs(n.inputs[1].default_value-24)<.5]
    def f(t):
        w=1-h.sm(h.BATE,h.BATE+1.4,t)
        for s_,v in br: s_.default_value=v*(1-.72*w)
        for o,x in D: o.hide_render=False; mm=J[o.name].copy(); mm.translation.x=.42+(x-.42)*(1-.82*w); k=1+.05*sin(t*6+x*3); o.matrix_world=mm@S(1+1.1*w,1+.3*w,k)
        u=max(0,min(1,(t-1.85)/2.2)); g.matrix_world=T(0,1.35*(1-u),0)@M; g.hide_render=False
    return [f,apaga(O,J,h,h.BATE+.5,h.BATE+1.3,('voo','nuvem'),(.42,1.9,1.3),1.3)]
def serpensortia(O,J,h):
    "a serpente sai viva da ponta da varinha, cai no chao, corre, enrola-se e ergue a cabeca; o corpo segue sempre o caminho da cabeca"
    import numpy as np
    s=next(o for o in O if o.data and o.data.name.startswith('se') and o.type=='MESH' and len(o.data.vertices)>5000); hd=Vector((.40,1.08,1.27)); pe=[o for o in perto(O,J,h,hd,.20,.2) if o!=s]; c0=Vector((.55,1.6,0))
    nv=28; V=np.empty(len(s.data.vertices)*3,'f4'); s.data.vertices.foreach_get('co',V); V=V.reshape(-1,nv,3).astype(float); C=V.mean(1); n=len(C); D=V-C[:,None]
    def reta(Q): g=np.gradient(Q,axis=0); return g/np.maximum(np.linalg.norm(g,axis=1),1e-9)[:,None]
    tc=reta(C); sc=np.r_[0,np.cumsum(np.linalg.norm(np.diff(C,axis=0),axis=1))]; L=sc[-1]; fi=[o for o in O if h.t_(o)=='voo']; A0=h.VOA+.06; AF=A0+2.35
    uni=lambda Q:Q/np.maximum(np.linalg.norm(Q,axis=-1),1e-9)[...,None]; ref=np.where((np.arange(n)/(n-1)>.62)[:,None],(0,-.25,1),(0,0,1)); lc=uni(np.cross(tc,ref)); uc=np.cross(lc,tc); K_=np.stack([(D*lc[:,None]).sum(2),(D*uc[:,None]).sum(2),(D*tc[:,None]).sum(2)],2)
    at=s.data.attributes.new('pele','FLOAT_VECTOR','POINT'); at.data.foreach_set('vector',V.reshape(-1).astype('f4'))      # as escamas ficam presas na pele
    for m in s.data.materials:
        nt=m.node_tree; no=nt.nodes.new('ShaderNodeAttribute'); no.attribute_name='pele'
        for l in [l for l in nt.links if l.from_node.type=='TEX_COORD']: nt.links.new(no.outputs['Vector'],l.to_socket)
    def f(t):
        for o in fi: o.hide_render=True      # quem sai da varinha e a propria serpente
        u=max(0,min(1,(t-A0)/(AF-A0))); vis([s]+pe,u>0); z0=np.array(h.ponta(min(t,AF))); w=np.linspace(0,1,90)[:,None]; p1=z0+np.array((.45,.75,.28)); p2=C[0]-tc[0]*.42+np.array((0,0,.02))
        B=(1-w)**3*z0+3*(1-w)**2*w*p1+3*(1-w)*w*w*p2+w**3*C[0]; P=np.r_[B[:-1],C]; sp=np.r_[0,np.cumsum(np.linalg.norm(np.diff(P,axis=0),axis=1))]; a=sp[len(B)-1]
        x=(a+L)*(u*(1.62-.62*u) if u<1 else 1); e=sc-(L-min(x,a+L)); q=np.maximum(e,0); X=np.stack([np.interp(q,sp,P[:,k]) for k in range(3)],1)
        vivo=q>a*.9; X[:,0]+=.022*np.sin(q*9-t*7)*vivo*(1-u)*np.clip((q-a*.9)/.3,0,1)      # ondula enquanto corre no chao
        tp=np.stack([np.interp(q,sp,reta(P)[:,k]) for k in range(3)],1); tp/=np.maximum(np.linalg.norm(tp,axis=1),1e-9)[:,None]; r=np.clip(e/.22,0,1); r=r*r*(3-2*r) if u<1 else np.ones(n)
        # no ar o corpo vai torcendo aos poucos ate cair de barriga para baixo
        tb=reta(P)[:len(B)]; la=[uni(np.cross(tb[0],(0,0,1.)))]
        for g_ in tb[1:]: la.append(uni(la[-1]-g_*la[-1].dot(g_)))
        la=np.array(la); fim=uni(lc[0]-tb[-1]*lc[0].dot(tb[-1])); gi=math.atan2(np.cross(la[-1],fim).dot(tb[-1]),la[-1].dot(fim)); an=(gi*(sp[:len(B)]/a))[:,None]; la=la*np.cos(an)+np.cross(tb,la)*np.sin(an)
        lp=np.r_[la[:-1],lc]; l_=np.stack([np.interp(q,sp,lp[:,k]) for k in range(3)],1); l_=uni(l_-tp*(l_*tp).sum(1)[:,None]); u_=np.cross(l_,tp); R=K_[:,:,:1]*l_[:,None]+K_[:,:,1:2]*u_[:,None]+K_[:,:,2:]*tp[:,None]
        s.data.vertices.foreach_set('co',(X[:,None]+R*r[:,None,None]).astype('f4').ravel()); s.data.update()
        b=h.sm(AF-.5,AF+.5,t); g=T(c0)@E(.035*sin(t*2.3)*b,.05*sin(t*1.9)*b,.07*sin(t*1.4)*b)@T(-c0); s.matrix_world=g@J[s.name]
        i=n-6; z=(Matrix((l_[i],u_[i],tp[i])).transposed()@Matrix((lc[i],uc[i],tc[i]))).to_4x4(); m=max(.02,float(r[i])); por(pe,J,g@T(Vector(X[i]))@z@S(m,m,m)@T(-Vector(C[i])))
    return [f]
def arania_exumai(O,J,h):
    "as aranhas avancam; o clarao arremessa a maior de costas, com as patas se encolhendo, e as outras fogem"
    import numpy as np; A=[]
    def perna(er):
        R_=[]
        for s_ in(-1,1):
            for k in range(4):
                an=-1.05+k*.66; ux,uy=cos(an),sin(an); up=er if k==0 else 0; y=-.13+.065*k; R_.append((s_,k,Vector((s_*ux,uy,0)),[Vector((s_*.10,y,0)),Vector((s_*(.10+.16*ux),y+.16*uy,.10+up*.25)),Vector((s_*(.10+.36*ux),y+.36*uy,.26+up*.55)),Vector((s_*(.10+.58*ux),y+.58*uy,.06+up*.95)),Vector((s_*(.10+.68*ux),y+.70*uy,-.20+up*1.15))]))
        return R_
    for g in sorted({o.get('grupo') for o in O if str(o.get('grupo','')).startswith('aranha')}):
        ob=[o for o in O if o.get('grupo')==g]; pl=next(o for o in ob if o.data.name.startswith('pelos')); B=J[pl.name]; Bi=B.inverted(); pr=perna(.62 if g=='aranha0.66' else 0.); D=[]
        for o in ob:
            i=-1
            if o.type=='CURVE':
                q=Bi@J[o.name]@Vector(o.data.splines[0].points[0].co[:3]); d=[(min((q-j).length for j in L[3]),n) for n,L in enumerate(pr)]; m=min(d); i=m[1] if m[0]<.004 else -1
            D.append((o,i))
        n=len(pl.data.vertices); V=np.empty(n*3,'f4'); pl.data.vertices.foreach_get('co',V); A.append((g,D,pl,B,Bi,pr,V.reshape(-1,3).copy(),n-2550*8))
    def f(t):
        q=max(0,t-h.BATE)
        for g,D,pl,B,Bi,pr,V,n0 in A:
            big=g=='aranha0.66'; c=B.translation
            if big:
                w=1-h.sm(0,h.BATE,t); tl=.95; a=min(q,tl); y=1.05*w+2.15*(1-math.exp(-2.3*q)); z=-.04*w+(3.0*a-4.0*a*a if q>0 else 0); z=max(z,-.66) if q>.3 else z; u=h.sm(0,.85,q); X=T(0,y,z)@em(c,Matrix.Rotation(-(pi-.34)*u+.10*w+.05*sin(t*11)*(q>0)*math.exp(-q),4,'X')@E(0,.07*sin(t*13)*u*math.exp(-.6*q),0)); passo=(1-u)*(w>.02 or 1); cur=.15*(q>0)+.75*h.sm(.45,1.9,q); tre=.16*u*math.exp(-.45*q); vel=9 if q<=0 else 17
            else:
                fo=h.sm(.15,2.2,q); X=T((-.5 if c.x<.3 else .5)*fo,-.55*h.sm(0,h.BATE,t)+.55+2.6*fo*fo,0)@em(c,E(0,0,(0 if g!='aranha-0.1' else 0)+2.6*h.sm(.0,.8,q)*(1 if c.x<.3 else -1))); passo=1; cur=0; tre=0; vel=8 if q<=0 else 19
            L=[]
            for k,(s_,i,dr,P_) in enumerate(pr):
                ph=pi*((i+(s_>0))%2); an=.20*sin(t*vel+ph)*passo; up=.17*max(0,cos(t*vel+ph))*passo; ax=Vector((-dr.y,dr.x,0)); r=cur*(1+.15*sin(k*2.3))+tre*sin(t*23+k*1.7)
                L.append(em(P_[0],Matrix.Rotation(an*s_,4,'Z')@Matrix.Rotation(r-up,4,ax)))
            for o,i in D: o.matrix_world=X@(B@L[i]@Bi@J[o.name] if i>=0 else J[o.name])
            W=V.copy()
            for k in range(8): m=np.array(L[k]); i0=n0+2550*k; W[i0:i0+2550]=V[i0:i0+2550]@m[:3,:3].T+m[:3,3]
            pl.data.vertices.foreach_set('co',W.astype('f4').ravel()); pl.data.update()
    return [f,apaga(O,J,h,h.BATE+.35,h.BATE+1.1)]
def oppugno(O,J,h):
    "o bando sai da varinha e mergulha em cima de quem foi apontado"
    ps=[]; obs=[o for o in O if h.t_(o)=='coisa' and o.type in('MESH','CURVE') and ctr(o,J).z>1.0 and max(o.dimensions)<.6 and ctr(o,J).y<1.9]; gru={}
    for o in obs: gru.setdefault(tuple(round(x,3) for x in J[o.name].to_scale())+tuple(round(x,2) for x in J[o.name].to_euler()),[]).append(o)
    G=[v for v in gru.values() if len(v)>20]; C=[sum((ctr(o,J) for o in v),Vector())/len(v) for v in G]; g=outro(h); M=J[g.name]
    def f(t):
        for k,(v,c) in enumerate(zip(G,C)):
            a=h.VOA+.07*k; u=h.sm(a,a+1.1,t); r=solta(h,t); vis(v,u>.02); p=h.tip.lerp(c,u)+Vector((.16*sin(k*2.1)*sin(u*pi)+.05*sin(t*4+k)*r*u,.05*cos(t*3+k)*r*u,.14*sin(k)*sin(u*pi)+.06*sin(t*5+k*1.3)*r*u)); por(v,J,T(p-c)@em(c,E(.25*sin(t*13+k)*r,.35*sin(t*16+k*2)*r,0)@S(.15+.85*min(1,u*1.6))))
        pass
    return [f]
def oculus_reparo(O,J,h):
    "oculos quebrados sobre a mesa: os cacos se levantam, voltam um por um, as trincas somem e as lentes ficam inteiras"
    hm=.98; c=Vector((.36,.74,hm+.062*2.1+.010)); pl=[o for o in O if o.get('lente')]; tr={o['trinca']:o for o in O if o.get('trinca')}; nv=[o for o in O if o.get('lente_nova')]; arm=[o for o in perto(O,J,h,c+Vector((0,.15,0)),.52,.9) if o not in pl and o not in nv and not o.get('trinca') and o.data.materials and o.data.materials[0]==next(q for q in O if q.type in('MESH','CURVE') and q.data.materials and (ctr(q,J)-c).length<.06 and q.type=='CURVE' and not q.get('trinca')).data.materials[0]]; rr=random.Random(5); D=[]
    for k,o in enumerate(pl):
        q=list(o['inteiro']); I=J[o.name]@Matrix([q[n*4:n*4+4] for n in range(4)]); l,r,s_=I.decompose()
        if k%2: l0=l+Vector((rr.uniform(-.006,.006),rr.uniform(-.010,.004),rr.uniform(-.006,.006))); r0=Euler([rr.uniform(-.14,.14) for _ in range(3)]).to_quaternion()@r
        else: l0=Vector((l.x+rr.uniform(-.13,.13),c.y-rr.uniform(.06,.24),hm+.004)); r0=Euler((0,0,rr.uniform(-3,3))).to_quaternion()
        D.append((o,l,r,s_,l0,r0,tr.get(o.name),h.BATE+.03*k))
    fim=max(a for *_,a in D)+.95
    def f(t):
        b=math.exp(-((t-h.BATE-.1)/.22)**2); G=T(0,0,.035*b)@em(c,E(.05*b*sin(t*25),0,.04*b*sin(t*19))); por(arm,J,G); ok=t>fim; vis(nv,ok); por(nv,J,G)
        for k,(o,l,r,s_,l0,r0,tc,a) in enumerate(D):
            u=h.sm(a,a+.9,t); M=G@Matrix.LocRotScale(l0.lerp(l,u)+Vector((.02*sin(k),-.05,.16))*4*u*(1-u)*(1 if k%2==0 else .25),r0.slerp(r,u),s_*(1+.03*u)); o.matrix_world=M; o.hide_render=ok
            if tc: tc.matrix_world=M; w=h.sm(fim-.35,fim,t); tc.data.bevel_depth=.00035*(1-w)+1e-5; tc.hide_render=w>.98
    return [f,apaga(O,J,h,h.BATE+.9,h.BATE+1.7)]
