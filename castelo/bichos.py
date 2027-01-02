"""os onze animais do Patrono: anatomia feita a mao por cadeias de osso e musculo, unidas por distancia suave.
x para a frente, z para cima, y para os lados (y>0 = lado esquerdo). Altura em metros mais ou menos reais, depois normalizada."""
import numpy as np, math; from math import sin,cos,pi
def cone(P,a,b,ra,rb,sy=1.):
    "distancia a um tronco de cone de pontas redondas"
    q=P.copy(); a=np.array(a,float); b=np.array(b,float)
    if sy!=1.: c=(a+b)/2; q[...,1]=(q[...,1]-c[1])/sy+c[1]
    d=b-a; L=max(1e-9,d@d); t=np.clip(((q-a)@d)/L,0,1); return (np.linalg.norm(q-a-t[...,None]*d,axis=-1)-(ra+(rb-ra)*t))*min(1,sy)
def smin(a,b,k): h=np.clip(.5+.5*(b-a)/k,0,1); return b*(1-h)+a*h-k*h*(1-h)
FASE=[None,0.]   # fase do passo (radianos) e forca do movimento
def passo(ps,salto):
    f,k=FASE
    if f is None or k==0: return ps
    am=34 if salto else 17; de=(0,.5,pi,pi+.5) if salto else (0,pi,pi*1.25,pi*.25); return tuple(p*(1-k)+k*am*sin(f+d) for p,d in zip(ps,de))
class Bicho:
    def __init__(s,k=.05): s.p=[]; s.k=k; s.olhos=[]; s.crina=[]; s.pena=[]; s.r=[]; s.foc=None
    def c(s,pts,k=None,sy=1.,espelha=False):
        "cadeia (x,y,z,r)"
        for a,b in zip(pts,pts[1:]):
            s.p.append((a[:3],b[:3],a[3],b[3],sy,k or s.k))
            if espelha: f=lambda p:(p[0],-p[1],p[2]); s.p.append((f(a),f(b),a[3],b[3],sy,k or s.k))
        return s
    def malha(s,res=150):
        from skimage import measure
        A=np.array([list(a)+[r] for a,_,r,_,_,_ in s.p]+[list(b)+[r] for _,b,_,r,_,_ in s.p]); lo=(A[:,:3]-A[:,3:]*1.25).min(0)-.04; hi=(A[:,:3]+A[:,3:]*1.25).max(0)+.04; h=(hi-lo).max()/res; n=np.ceil((hi-lo)/h).astype(int)+1; G=np.stack(np.meshgrid(*[lo[i]+h*np.arange(n[i]) for i in range(3)],indexing='ij'),-1); F=np.full(G.shape[:3],9.)
        for a,b,ra,rb,sy,k in s.p:
            m=max(ra,rb)*max(1,sy)+4*k+.02; i0=np.maximum(0,((np.minimum(a,b)-m-lo)/h).astype(int)); i1=np.minimum(n,((np.maximum(a,b)+m-lo)/h).astype(int)+2); sl=tuple(slice(x,y) for x,y in zip(i0,i1)); F[sl]=smin(F[sl],cone(G[sl],a,b,ra,rb,sy),k)
        for pts,w,am,pl in s.r:
            w=max(w,1.15*h); Q=np.array(pts,float); m=w*2.6+.01; lo_,hi_=Q.min(0)-m,Q.max(0)+m
            if pl: lo_[1],hi_[1]=lo[1],hi[1]
            i0=np.maximum(0,((lo_-lo)/h).astype(int)); i1=np.minimum(n,((hi_-lo)/h).astype(int)+2); sl=tuple(slice(x,y) for x,y in zip(i0,i1)); X=G[sl].copy(); Y=Q.copy()
            if pl: X[...,1]=0; Y[:,1]=0
            D=np.full(X.shape[:3],9.)
            for a,b_ in zip(Y,Y[1:] if len(Y)>1 else Y): D=np.minimum(D,cone(X,a,b_,0,0))
            F[sl]+=am*np.exp(-(D/w)**2)
        V,T_,N,_=measure.marching_cubes(F,0.); V=V*h+lo
        from scipy.sparse import coo_matrix; from scipy.sparse.csgraph import connected_components as cc       # so o corpo: nada de pontinhos soltos
        _,lb=cc(coo_matrix((np.ones(len(T_)*2),(np.r_[T_[:,0],T_[:,1]],np.r_[T_[:,1],T_[:,2]])),(len(V),len(V))),False); ok=np.bincount(lb)[lb]>len(V)*.004; nv=np.cumsum(ok)-1; T_=nv[T_[ok[T_[:,0]]]]; V,N=V[ok],N[ok]; return s.musculos(V,N),T_,N
def _musc(s,V,N):
    "os feixes de musculo correm ao longo de cada osso e aparecem como relevo suave"
    D=np.full(len(V),9.); am=np.zeros(len(V))
    for q,(a,b,ra,rb,sy,k) in enumerate(s.p):
        d=cone(V,a,b,ra,rb,sy); a,b=np.array(a),np.array(b); L=max(1e-6,np.linalg.norm(b-a)); e=(b-a)/L; w=V-a; u=np.clip((w@e)/L,0,1); rr=ra+(rb-ra)*u; x=w-(w@e)[:,None]*e; an=np.arctan2(x[:,1],x[:,2]+x[:,0]*.5); m=d<D; f=np.sin(an*4+u*2.2+q)*np.sin(np.pi*np.clip(u*1.1,0,1))+.5*np.sin(an*9+u*5+q*2); am[m]=(rr*.045*f)[m]; D=np.minimum(D,d)
    n=N/np.maximum(1e-9,np.linalg.norm(N,axis=1))[:,None]; c=V.mean(0); sg=1. if ((V-c)*n).sum()>0 else -1.; return V+n*sg*am[:,None]
Bicho.musculos=_musc
def pernas(B,fx,hx,h,w,r,ps,tipo='casco',ang=1.):
    """quatro pernas. ps = passos (graus) diant-esq, diant-dir, tras-esq, tras-dir; h altura do ombro"""
    ps=passo(ps,max(map(abs,ps))>25)
    for (x,s,a,tr) in((fx,1,ps[0],0),(fx,-1,ps[1],0),(hx,1,ps[2],1),(hx,-1,ps[3],1)):
        def R(pts,ang_,dob):      # gira a perna no ombro e dobra o joelho
            o=[]; A=math.radians(ang_); 
            for i,(dx,dz,rr) in enumerate(pts):
                xx,zz=dx,dz
                if i>=2: px,pz=pts[1][0],pts[1][1]; c,se=cos(dob*.6),sin(dob*.6); xx,zz=px+(dx-px)*c-(dz-pz)*se,pz+(dx-px)*se+(dz-pz)*c
                if i>=3:
                    q=pts[2]; qx,qz=q[0],q[1]; c,se=cos(dob*.6),sin(dob*.6); qx,qz=pts[1][0]+(q[0]-pts[1][0])*c-(q[1]-pts[1][1])*se,pts[1][1]+(q[0]-pts[1][0])*se+(q[1]-pts[1][1])*c; c,se=cos(dob),sin(dob); xx,zz=qx+(xx-qx)*c-(zz-qz)*se,qz+(xx-qx)*se+(zz-qz)*c
                o.append((x+xx*cos(A)-zz*sin(A)*-1*-1,s*w*(1-.10*min(i,3)),h+xx*sin(A)+zz*cos(A),rr))
            return o
        if not tr:
            L=h; P_=[(.02*L,-.02*L,r*1.9),(-.07*L,-.36*L,r*1.25),(.0,-.64*L,r*.70),(.0,-.88*L,r*.47),(.030*L,-.935*L,r*.50)]
            if tipo=='pata': P_[-2:]=[(-.01*L,-.92*L,r*.62),(.07*L,-.965*L,r*.70)]
            P_=R(P_,a,-max(0,a)*.016*ang if a>0 else 0)
            B.c(P_[:3],k=r*1.2); B.c(P_[2:],k=r*.5); q=P_[2]; B.c([(q[0]+r*.18,q[1],q[2]+r*.5,r*.66),(q[0]+r*.16,q[1],q[2]-r*.4,r*.60)],k=r*.35); pe(B,P_[3][:3],P_[4][:3],r,s,tipo,L)
        else:
            L=h; P_=[(-.02*L,-.02*L,r*2.5),(.10*L,-.36*L,r*1.75),(-.13*L,-.58*L,r*.74),(-.08*L,-.88*L,r*.49),(-.04*L,-.935*L,r*.52)]
            if tipo=='pata': P_[-2:]=[(-.10*L,-.92*L,r*.68),(.02*L,-.965*L,r*.74)]
            P_=R(P_,a,max(0,-a)*.010*ang*-1)
            B.c(P_[:3],k=r*1.5); B.c(P_[2:],k=r*.5); q=P_[2]; B.c([(q[0]-r*.55,q[1],q[2]+r*.75,r*.42),(q[0]-r*.25,q[1],q[2]-r*.6,r*.46)],k=r*.35); pe(B,P_[3][:3],P_[4][:3],r,s,tipo,L)
def pe(B,A,C,r,s,tipo,L):
    "casco fendido, casco inteiro ou pata com quatro dedos e almofada"
    A,C=np.array(A),np.array(C); d=C-A; d=d/np.linalg.norm(d)
    if tipo in('casco','inteiro'):
        e=d*.55+np.array([.45,0,-.6]); e/=np.linalg.norm(e); t=.060*L
        for o in((-1,1) if tipo=='casco' else (0,)):
            q=C+np.array([0,o*r*.34,0])-e*r*.1; w=.40 if o else .74; B.c([(*q,r*w),(*(q+e*t*.55),r*w*1.18),(*(q+e*t),r*w*1.22)],k=r*.08)
        if tipo=='casco': [B.c([(*(A+np.array([-r*.45,o*r*.30,-r*.25])),r*.17),(*(A+np.array([-r*.62,o*r*.34,-r*.65])),r*.10)],k=r*.12) for o in(-1,1)]
    else:
        e=d*.5+np.array([.8,0,-.25]); e/=np.linalg.norm(e)
        for j,y in enumerate((-1.05,-.36,.36,1.05)): f=1.25 if j in(1,2) else .95; q=C+np.array([0,y*r*.50,0]); B.c([(*(q-e*r*.3),r*.34),(*(q+e*r*.55*f+np.array([0,0,r*.10])),r*.36),(*(q+e*r*1.05*f-np.array([0,0,r*.10])),r*.27)],k=r*.13)
def rosto(B,x,z,rr,orb=1.,boca=1.,nariz=True):
    "x,z,rr = ponta do focinho. Abre a boca e as narinas, afunda as orbitas e marca sobrancelha e bochecha"
    ex,ey,ez=B.olhos[0]; d=np.array([x-ex,0,z-ez]); L=np.linalg.norm(d); d/=L; up=np.array([-d[2],0,d[0]]); T=np.array([x,0,z]); E_=np.array([ex,ey,ez]); B.foc=(E_,L)
    if boca: p=[T+d*rr*.95-up*rr*.25,T+d*rr*.3-up*rr*.42,T-d*L*.35-up*rr*.50,T-d*L*.62-up*rr*.62]; B.r.append((p,rr*.13,rr*.30*boca,True))
    for s in(1,-1):
        S=np.array([1,s,1]); e=E_*S; lat=np.array([0,s,0])
        if nariz: B.r.append(([T+d*rr*.72+up*rr*.30+lat*rr*.45,T+d*rr*.40+up*rr*.42+lat*rr*.72],rr*.20,rr*.42,False))
        B.r.append(([e-d*L*.03,e+d*L*.05],L*.10*orb,L*.050*orb,False)); B.r.append(([e+up*L*.14-d*L*.12,e+up*L*.13+d*L*.10],L*.07,-L*.038*orb,False)); B.r.append(([e-d*L*.25-up*L*.42+lat*L*.04],L*.24,-L*.045,False)); B.r.append(([e+d*L*.35-up*L*.10,T-d*rr*1.6+up*rr*.1+lat*rr*.7],L*.07,L*.018,False))
def orelha(B,x,y,z,dx,dy,dz,r,fina=.35): B.c([(x,y,z,r*.55),(x+dx*.5,y+dy*.5,z+dz*.5,r),(x+dx,y+dy,z+dz,r*.12)],k=.012,sy=fina,espelha=True)
def cervideo(galhada):
    B=Bicho(.07); m=1.0 if galhada else .90
    B.c([(-.48,0,1.02,.165),(-.25,0,1.02,.185),(.05,0,.98,.205),(.32,0,1.0,.190)],k=.10,sy=.86); B.c([(.30,0,.84,.12),(.42,0,1.0,.13)],k=.1)     # tronco e peito
    B.c([(.34,0,1.10,.135),(.50,0,1.32,.095),(.60,0,1.52,.078),(.66,0,1.60,.075)],k=.07,sy=.85)                              # pescoco
    B.c([(.66,0,1.62,.080),(.76,0,1.585,.062),(.90,0,1.525,.040),(.955,0,1.50,.034)],k=.03,sy=.85); B.c([(.70,.035,1.62,.030),(.72,.055,1.625,.018)],k=.02,espelha=True)
    orelha(B,.62,.055,1.66,-.05,.15,.06,.042,.5); pernas(B,.30,-.44,1.0,.105,.052,(14,-12,-16,12)); B.c([(-.62,0,1.10,.045),(-.70,0,1.02,.035),(-.71,0,.96,.012)],k=.03)
    B.olhos=[(.725,.060,1.628)]
    if galhada:       # dois troncos curvos com pontas, abertos para os lados
        C=[(.645,.035,1.67),(.60,.13,1.80),(.56,.27,1.93),(.57,.36,2.08),(.64,.38,2.24),(.72,.34,2.36)]; R_=[.024,.022,.020,.018,.014,.005]; B.c([(*p,r) for p,r in zip(C,R_)],k=.008,espelha=True)
        for i,(dx,dy,dz) in((0,(.17,.05,.14)),(1,(.18,.02,.16)),(2,(.14,.06,.20)),(3,(.04,.14,.18)),(4,(-.05,.12,.14))): a=C[i]; i==0 and None; B.c([(*a,.016),(a[0]+dx*.6,a[1]+dy*.5,a[2]+dz*.4,.013),(a[0]+dx,a[1]+dy,a[2]+dz,.003)],k=.008,espelha=True)
        B.c([(.36,0,1.02,.13),(.47,0,1.18,.105)],k=.08)
    if not galhada:
        B=Bicho(.06); B.c([(-.48,0,1.00,.150),(-.25,0,1.02,.160),(.05,0,.98,.175),(.30,0,1.0,.155)],k=.10,sy=.80); B.c([(.28,0,.88,.10),(.38,0,1.02,.105)],k=.08)
        B.c([(.32,0,1.08,.110),(.43,0,1.24,.070),(.50,0,1.38,.058),(.54,0,1.45,.060)],k=.06,sy=.85); B.c([(.54,0,1.47,.072),(.62,0,1.445,.060),(.74,0,1.395,.036),(.785,0,1.375,.030)],k=.03,sy=.9)
        orelha(B,.51,.050,1.52,-.05,.15,.13,.046,.5); pernas(B,.28,-.44,1.0,.085,.045,(16,-14,-18,14)); B.c([(-.60,0,1.06,.040),(-.67,0,.99,.034),(-.68,0,.92,.010)],k=.03); B.olhos=[(.605,.053,1.475)]; B.crina=[((-.62,0,1.05),(-.67,0,.96),.14,90)]
    return B
def cavalo():
    B=Bicho(.09); A=math.radians(16)
    B.c([(-.62,0,1.28,.25),(-.30,0,1.26,.255),(.10,0,1.22,.265),(.42,0,1.27,.24)],k=.13,sy=.84); B.c([(.45,0,1.12,.17),(.60,0,1.30,.17)],k=.12)
    B.c([(.45,0,1.42,.19),(.68,0,1.68,.145),(.84,0,1.92,.115),(.90,0,2.02,.105)],k=.09,sy=.72)
    B.c([(.90,0,2.04,.105),(1.02,0,1.97,.095),(1.20,0,1.80,.062),(1.30,0,1.70,.055),(1.33,0,1.66,.046)],k=.04,sy=.80); B.c([(.98,.055,1.90,.055),(1.03,.055,1.86,.040)],k=.03,espelha=True); orelha(B,.88,.045,2.10,.03,.03,.13,.030,.6)
    pernas(B,.44,-.58,1.24,.13,.068,(52,34,-34,-24),'inteiro',ang=1.15); B.olhos=[(1.045,.082,1.955)]; B.crina=[((.90,0,2.12),(.50,0,1.56),.42,260),((.94,0,2.12),(1.02,0,2.05),.16,30),((-.86,0,1.38),(-.84,0,1.30),.85,260)]; B.gira=A; return B
def cabra():
    B=Bicho(.06); B.c([(-.40,0,.72,.155),(-.15,0,.70,.185),(.12,0,.69,.195),(.32,0,.73,.160)],k=.09,sy=.9); B.c([(.34,0,.80,.12),(.46,0,.95,.085),(.52,0,1.03,.075)],k=.06)
    B.c([(.53,0,1.06,.078),(.62,0,1.02,.062),(.74,0,.945,.044),(.77,0,.925,.038)],k=.03,sy=.85); orelha(B,.52,.06,1.07,-.05,.14,-.03,.036,.5); pernas(B,.30,-.38,.70,.095,.046,(10,-10,-10,12)); B.c([(-.52,0,.80,.035),(-.57,0,.88,.025),(-.60,0,.92,.008)],k=.02)
    B.c([(.52,.030,1.12,.026),(.47,.055,1.22,.024),(.37,.09,1.29,.020),(.26,.13,1.27,.013),(.20,.17,1.20,.003)],k=.01,espelha=True); B.crina=[((.72,0,.90),(.66,0,.94),.17,70),((.2,0,.52),(-.3,0,.56),.13,160)]; B.olhos=[(.60,.057,1.055)]; return B
def cachorro():       # terrier de pernas firmes e rabo erguido
    B=Bicho(.05); B.c([(-.21,0,.405,.088),(-.06,0,.400,.094),(.08,0,.390,.112),(.19,0,.41,.102)],k=.05,sy=.84); B.c([(.22,0,.46,.095),(.31,0,.56,.075),(.34,0,.62,.072)],k=.05)
    B.c([(.35,0,.645,.080),(.42,0,.625,.062),(.49,0,.605,.050),(.515,0,.603,.046)],k=.022,sy=.92); B.c([(.545,0,.625,.019),(.558,0,.625,.015)],k=.008); B.c([(.33,.050,.69,.026),(.345,.085,.715,.024),(.385,.095,.665,.006)],k=.012,sy=.6,espelha=True)
    pernas(B,.17,-.20,.385,.062,.030,(18,-14,-18,14),'pata'); B.c([(-.29,0,.455,.028),(-.35,0,.48,.026),(-.42,0,.56,.024),(-.42,0,.66,.015),(-.39,0,.70,.005)],k=.02); B.crina=[((.52,0,.58),(.44,0,.57),.10,160)]; B.olhos=[(.425,.045,.665)]; return B
def raposa():
    B=Bicho(.045); B.c([(-.30,0,.42,.085),(-.10,0,.44,.088),(.08,0,.42,.102),(.20,0,.43,.092)],k=.055,sy=.85); B.c([(.21,0,.47,.078),(.30,0,.53,.064),(.345,0,.57,.062)],k=.04)
    B.c([(.35,0,.585,.066),(.41,0,.575,.048),(.50,0,.545,.024),(.545,0,.53,.015)],k=.02,sy=.95); B.c([(.37,.035,.56,.036),(.35,.05,.545,.02)],k=.02,espelha=True); orelha(B,.325,.040,.63,-.01,.025,.105,.032,.7)
    pernas(B,.18,-.28,.40,.06,.026,(58,44,-50,-38),'pata',1.1); B.c([(-.38,0,.45,.035),(-.50,0,.49,.060),(-.64,0,.50,.070),(-.78,0,.46,.050),(-.88,0,.42,.010)],k=.03); B.crina=[((-.45,0,.49),(-.82,0,.45),.14,420)]; B.olhos=[(.418,.036,.598)]; return B
def gato():
    B=Bicho(.035); B.c([(-.22,0,.285,.066),(-.05,0,.290,.066),(.09,0,.280,.072),(.17,0,.295,.062)],k=.05,sy=.82); B.c([(.17,0,.315,.054),(.235,0,.365,.046)],k=.035)
    B.c([(.262,0,.400,.052),(.290,0,.396,.048)],k=.015,sy=1.08); B.c([(.292,.026,.378,.026),(.318,.013,.372,.019)],k=.014,espelha=True); B.c([(.318,0,.394,.017),(.336,0,.382,.013)],k=.014); B.c([(.312,0,.358,.015),(.322,0,.358,.011)],k=.010)
    for s in(1,-1): B.c([(.258,.036*s,.440,.020),(.256,.041*s,.462,.013),(.254,.045*s,.486,.003)],k=.010,sy=1.)
    pernas(B,.14,-.19,.275,.040,.018,(24,-20,-22,16),'pata',.8); B.c([(-.27,0,.32,.019),(-.35,0,.38,.016),(-.40,0,.48,.015),(-.38,0,.58,.014),(-.32,0,.63,.013),(-.28,0,.62,.007)],k=.015); B.olhos=[(.318,.027,.404)]; B.bigode=(.330,.016,.376); return B
def lebre():
    B=Bicho(.045); B.c([(-.24,0,.31,.105),(-.10,0,.335,.100),(.06,0,.31,.088),(.16,0,.31,.072)],k=.055,sy=.88); B.c([(.17,0,.34,.056),(.235,0,.39,.050)],k=.035)
    B.c([(.255,0,.415,.056),(.30,0,.405,.044),(.345,0,.390,.027)],k=.02,sy=.9); B.c([(.235,.022,.46,.014),(.19,.042,.53,.023),(.125,.062,.60,.020),(.09,.070,.635,.004)],k=.01,sy=.55,espelha=True)
    for s,d in((1,0),(-1,-.05)): B.c([(.13,.045*s,.27,.038),(.22+d,.045*s,.21,.022),(.33+d,.04*s,.20,.014),(.37+d,.04*s,.195,.014)],k=.02); B.c([(-.24,.065*s,.30,.080),(-.20,.07*s,.20,.045),(-.36+d,.07*s,.17,.026),(-.52+d,.065*s,.11,.018),(-.56+d,.065*s,.095,.014)],k=.03)
    B.c([(-.34,0,.36,.034),(-.38,0,.395,.030)],k=.02); B.olhos=[(.292,.040,.425)]; return B
def lontra():       # corpo comprido e sinuoso, nadando no ar
    B=Bicho(.04); S_=[(-.44,.02,.26,.060),(-.30,.03,.31,.082),(-.12,.02,.37,.092),(.06,-.01,.38,.090),(.20,-.02,.37,.078),(.31,-.01,.40,.064),(.39,0,.45,.056)]; B.c(S_,k=.05,sy=.95); B.c([(.415,0,.475,.064),(.47,0,.470,.050),(.515,0,.458,.037)],k=.02,sy=1.10); B.c([(.545,0,.470,.014),(.552,0,.469,.011)],k=.006); B.c([(.385,.056,.505,.014),(.376,.063,.518,.012)],k=.008,espelha=True)
    for s in(1,-1): B.c([(.24,.05*s,.31,.036),(.31,.10*s,.23,.024),(.40,.11*s,.20,.018),(.43,.115*s,.20,.021)],k=.02); B.c([(-.32,.06*s,.27,.044),(-.37,.11*s,.18,.028),(-.49,.12*s,.15,.019),(-.54,.125*s,.145,.024)],k=.025)
    B.c([(-.46,.02,.25,.055),(-.62,0,.20,.042),(-.80,-.03,.19,.027),(-.96,-.03,.23,.014),(-1.04,-.02,.27,.004)],k=.03); B.olhos=[(.472,.040,.503)]; B.bigode=(.525,.026,.447); return B
def fenix():
    B=Bicho(.045); B.c([(-.24,0,.0,.060),(-.10,0,.02,.105),(.08,0,.06,.115),(.20,0,.12,.085)],k=.06); B.c([(.22,0,.15,.068),(.31,0,.23,.048),(.35,0,.28,.048)],k=.04); B.c([(.37,0,.295,.050),(.41,0,.285,.030)],k=.02); B.c([(.42,0,.288,.018),(.47,0,.275,.012),(.495,0,.250,.003)],k=.008,sy=.7); B.c([(-.02,.04,-.08,.030),(-.14,.05,-.15,.014),(-.22,.05,-.17,.010)],k=.02,espelha=True); B.olhos=[(.395,.036,.308)]; B.ave=True; return B
def cisne():
    B=Bicho(.06); B.c([(-.34,0,.20,.075),(-.18,0,.18,.155),(.04,0,.17,.175),(.22,0,.20,.125)],k=.08,sy=.95); B.c([(.28,0,.25,.085),(.38,0,.36,.052),(.40,0,.50,.040),(.34,0,.64,.036),(.31,0,.76,.035),(.35,0,.85,.037),(.41,0,.875,.042)],k=.03); B.c([(.42,0,.875,.044),(.465,0,.865,.030)],k=.02,sy=.9); B.c([(.475,0,.866,.019),(.55,0,.835,.016),(.58,0,.825,.009)],k=.008,sy=1.2); B.c([(-.36,0,.24,.06),(-.48,0,.30,.02)],k=.04); B.olhos=[(.445,.033,.885)]; B.ave=True; B.cisne=True; return B
def lince():       # patas grossas, costeletas, orelhas com pincel e rabo curto
    B=Bicho(.05); B.c([(-.34,0,.52,.125),(-.10,0,.49,.125),(.14,0,.48,.138),(.27,0,.50,.122)],k=.07,sy=.86); B.c([(.27,0,.53,.105),(.38,0,.60,.088)],k=.05)
    B.c([(.42,0,.635,.098),(.46,0,.630,.090)],k=.03,sy=1.05); B.c([(.515,0,.600,.050),(.545,0,.597,.038)],k=.025,sy=1.15); B.c([(.43,.075,.585,.030),(.41,.105,.52,.006)],k=.02,espelha=True)
    orelha(B,.40,.058,.71,-.01,.030,.105,.036,.8); B.c([(.392,.086,.800,.008),(.380,.100,.862,.002)],k=.006,espelha=True)
    pernas(B,.22,-.32,.49,.078,.046,(22,-18,-22,16),'pata',.8); B.c([(-.44,0,.58,.034),(-.52,0,.60,.030),(-.55,0,.58,.018)],k=.02); B.olhos=[(.535,.046,.652)]; B.bigode=(.545,.032,.600); B.crina=[((.43,.10,.57),(.42,.10,.55),.15,60),((.43,-.10,.57),(.42,-.10,.55),.15,60)]; return B
def doninha():       # corpo fino e comprido, arqueado no salto, pescoco longo e cabeca pequena
    B=Bicho(.03); B.c([(-.32,0,.17,.050),(-.20,0,.235,.058),(-.05,0,.245,.056),(.10,0,.200,.054),(.20,0,.190,.050)],k=.035,sy=.92); B.c([(.20,0,.20,.046),(.30,0,.265,.038),(.355,0,.315,.036)],k=.025)
    B.c([(.375,0,.330,.040),(.415,0,.322,.029),(.465,0,.308,.014)],k=.014,sy=1.0); B.c([(.355,.030,.360,.016),(.348,.038,.376,.010)],k=.008,espelha=True)
    pernas(B,.17,-.30,.185,.036,.019,(40,26,-34,-20),'pata',.9); B.c([(-.36,0,.17,.026),(-.46,0,.20,.024),(-.56,0,.26,.022),(-.64,0,.29,.007)],k=.02); B.olhos=[(.415,.026,.336)]; B.bigode=(.452,.011,.306); return B
def javali():       # ombros altos, cernelha de cerdas, focinho comprido e presas
    B=Bicho(.07); B.c([(-.42,0,.60,.185),(-.15,0,.64,.215),(.12,0,.68,.235),(.30,0,.66,.205)],k=.10,sy=.80); B.c([(.34,0,.66,.185),(.48,0,.62,.145)],k=.08,sy=.86)
    B.c([(.50,0,.64,.150),(.62,0,.60,.110),(.74,0,.555,.074),(.80,0,.535,.068)],k=.045,sy=.88); B.c([(.815,0,.535,.070),(.835,0,.532,.066)],k=.006); orelha(B,.50,.085,.76,-.03,.05,.17,.052,.5); B.c([(.72,.060,.505,.032),(.765,.115,.53,.028),(.77,.135,.61,.021),(.745,.135,.68,.005)],k=.008,espelha=True)
    pernas(B,.30,-.40,.62,.105,.046,(20,-16,-20,16),'casco',.8); B.c([(-.58,0,.68,.020),(-.66,0,.62,.014),(-.68,0,.54,.006)],k=.02); B.crina=[((.44,0,.80),(.05,0,.90),.20,420),((.05,0,.90),(-.35,0,.80),.20,260)]; B.olhos=[(.625,.088,.655)]; return B
FOC=dict(cervo=(.955,1.50,.034),corca=(.785,1.375,.030),cavalo=(1.33,1.66,.046),cabra=(.77,.925,.038),terrier=(.515,.603,.046),raposa=(.545,.53,.017),gato=(.336,.380,.014),lebre=(.345,.390,.027),lontra=(.515,.458,.037),lince=(.545,.597,.038),doninha=(.465,.308,.015),javali=(.835,.532,.066))
def com_rosto(n,f):
    def g():
        B=f()
        if n in FOC: rosto(B,*FOC[n])
        return B
    return g
TODOS=dict(lontra=lontra,cervo=lambda:cervideo(True),terrier=cachorro,lebre=lebre,raposa=raposa,gato=gato,fenix=fenix,corca=lambda:cervideo(False),cavalo=cavalo,cabra=cabra,cisne=cisne,lince=lince,doninha=doninha,javali=javali)
TODOS={n:com_rosto(n,f) for n,f in TODOS.items()}
if __name__=='__main__':
    import time
    for n,f in TODOS.items(): a=time.time(); V,T_,N=f().malha(130); print(n,V.shape,V.min(0).round(2),V.max(0).round(2),round(time.time()-a,1))
