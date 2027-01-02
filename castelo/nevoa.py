"""o Patrono nasce da luz: fitas saem da varinha, giram, se adensam e viram o animal, que respira, olha em volta e solta
nevoa o tempo todo. Centenas de milhares de particulas somadas como luz; nada de modelo pronto que cresce.
uso como biblioteca: N=Nevoa('cervo',centro,ponta,rot); img=N.quadro(t,cam)  ->  luz linear (H,W,3)"""
import numpy as np, math, bichos; from scipy.ndimage import gaussian_filter
pi=math.pi
def sm(a,b,t): u=np.clip((t-a)/(b-a),0,1); return u*u*(3-2*u)
class Curl:
    "vento turbulento sem fontes: ondas transversais em varias escalas, que mudam devagar"
    def __init__(s,seed,esc=(1.3,2.9,6.2),n=7):
        r=np.random.default_rng(seed); K=[];A=[];W=[];F=[]
        for e in esc:
            for _ in range(n):
                k=r.normal(size=3); k/=np.linalg.norm(k); a=np.cross(k,r.normal(size=3)); a/=np.linalg.norm(a); K.append(k*e*2*pi*r.uniform(.7,1.3)); A.append(a*(esc[0]/e)**.55/n**.5); W.append(r.uniform(.5,1.6)*(e/esc[0])**.5); F.append(r.uniform(0,2*pi))
        s.K,s.A,s.W,s.F=(np.array(x,'f4') for x in(K,A,W,F))
    def __call__(s,X,t): return np.sin(X.astype('f4')@s.K.T+(s.W*t+s.F)).astype('f4')@s.A*1.5
def rot(eixo,a):
    "rotacao por ponto: a e um vetor de angulos"
    c,s=np.cos(a),np.sin(a); return c,s
class Corpo:
    "a malha do animal presa aos proprios ossos; respira, vira a cabeca e muda o peso sem arrastar as patas"
    def __init__(s,nome,res=230,n=420000,seed=3):
        s.nome=nome; bichos.FASE[:]=[None,0.]; s.B=B=bichos.TODOS[nome](); V,T,N=B.malha(res); s.V=V.astype('f4'); s.T=T
        if getattr(B,'ave',False):
            import patrono; s.asa=patrono; a=patrono.asas(nome,.5); s.nV=len(V); s.Ta=np.array([t for q in a[1] for t in((q[0],q[1],q[2]),(q[0],q[2],q[3]))]); s.V=np.concatenate([s.V,np.array([tuple(v) for v in a[0]],'f4')]); s.T=np.concatenate([T,s.Ta+len(V)])
        V=s.V; s.lo,s.hi=V.min(0),V.max(0); r=np.random.default_rng(seed)
        a=np.linalg.norm(np.cross(V[s.T[:,1]]-V[s.T[:,0]],V[s.T[:,2]]-V[s.T[:,0]]),axis=1); i=r.choice(len(s.T),n,p=a/a.sum()); u,v=r.random((2,n)); q=u+v>1; u[q],v[q]=1-u[q],1-v[q]; s.it=s.T[i]; s.bc=np.stack([1-u-v,u,v],-1).astype('f4'); s.P0=s.pega(V)
        o=np.array(B.olhos[0]); s.olho=o; s.pes=s.lo[2]; s.H=s.hi[2]-s.lo[2]
        # pescoco: eixo que vai da cernelha a cabeca
        s.cab=np.array([o[0]-.02*s.H,0,o[2]],'f4'); frente=max((p[0][0] for p in B.p if abs(p[0][1])<.001 and p[2]>.5*max(q[2] for q in B.p)),default=0); s.ombro=np.array([min(frente,o[0]-.12*s.H),0,o[2]-.42*(o[2]-s.lo[2]) if o[2]>.6*s.hi[2] else o[2]-.25*s.H],'f4')
        d=s.cab-s.ombro; s.Ln=np.linalg.norm(d); s.dn=d/s.Ln
    def pega(s,V): return (V[s.it]*s.bc[...,None]).sum(1)
    def pose(s,t,vida=1.):
        "vida 0..1: quanto o animal ja acordou"
        V=s.V.copy()
        if getattr(s.B,'ave',False):
            bat=.5+1.5*np.sin(t*4.4)*vida if s.nome=='fenix' else .5+.35*np.sin(t*1.7)*vida; V[s.nV:]=np.array([tuple(v) for v in s.asa.asas(s.nome,float(bat))[0]],'f4')
        x,y,z=V.T; H=s.H
        # pescoco e cabeca: abaixa, ergue e olha para os lados; a cabeca continua o gesto do pescoco
        w=np.clip(((V-s.ombro)@s.dn)/s.Ln,0,1.6); fr=sm(s.ombro[0]-.10*H,s.ombro[0]+.10*H,x); w=np.clip(w,0,1)*fr; 
        baixa=(.42*(1-sm(.0,1.25,t))+.05*np.sin(t*1.3+.6)-.05*sm(1.3,2.0,t)*(1-sm(2.6,3.6,t)))*vida; vira=(-.80*(sm(.9,1.9,t)-sm(2.9,4.1,t)*.55)+.05*np.sin(t*.9))*vida
        for eixo,piv,ang in(('y',s.ombro,baixa*.75*w),('z',s.ombro,vira*.55*w),('y',s.cab,(-baixa*.35)*sm(.72,1.,w)),('z',s.cab,vira*.55*sm(.72,1.,w))):
            c,q=np.cos(ang),np.sin(ang); D=V-piv
            if eixo=='y': V=np.stack([D[:,0]*c+D[:,2]*q,D[:,1],-D[:,0]*q+D[:,2]*c],-1)+piv
            else: V=np.stack([D[:,0]*c-D[:,1]*q,D[:,0]*q+D[:,1]*c,D[:,2]],-1)+piv
        # tronco: respira e troca o peso de lado, com as patas firmes no chao
        al=sm(s.pes+.08*H,s.pes+.50*H,V[:,2]); V[:,1]+=(.014*np.sin(t*1.5)+.008*np.sin(t*.7+1))*H*al*vida; V[:,0]+=.010*np.sin(t*1.1+.5)*H*al*vida; V[:,2]+=.006*np.sin(t*2.6)*H*al*vida
        tr=np.exp(-((x-.02)/(.22*H))**2)*al; V[:,1]*=1+.035*np.sin(t*2.6)*tr*vida
        # cauda e quadril soltos
        cd=sm(-.30*H,-.80*H if s.lo[0]>-.9*H else s.lo[0],x); V[:,1]+=.06*H*cd*np.sin(t*2.3-3*cd)*vida
        return V.astype('f4')
class Nevoa:
    T0,NASCE,FORMA=.80,1.65,2.95
    def __init__(s,nome,centro,ponta,giro=-40.,alt=1.45,n=420000,seed=7):
        r=np.random.default_rng(seed); s.C=Corpo(nome,n=n); C=s.C; L=max(C.hi[0]-C.lo[0],(C.hi[2]-C.lo[2])*1.12); s.e=alt/L; s.cm=(C.lo+C.hi)/2; a=math.radians(giro); s.R=np.array([[math.cos(a),-math.sin(a),0],[math.sin(a),math.cos(a),0],[0,0,1]],'f4'); s.c=np.array(centro,'f4'); s.p=np.array(ponta,'f4') if not callable(ponta) else None; s.pf=ponta if callable(ponta) else (lambda t:s.p); n=len(C.it); s.n=n
        s.v1=Curl(seed,(.9,2.1,4.6)); s.v2=Curl(seed+1,(1.2,2.8,6.5)); s.vt=Curl(seed+2,(3.,8.,19.),8)
        # a que fita cada grao pertence e em que altura dela vem
        s.nf=5; s.f=r.integers(0,s.nf,n); s.s=r.random(n)**1.0; g=r.normal(size=(n,2)).astype('f4'); s.g=g; s.q=r.random(n).astype('f4')
        s.ang=r.uniform(0,2*pi,s.nf); s.tlt=r.uniform(-.62,.62,(s.nf,2)); s.vel=r.uniform(.85,1.15,s.nf); s.r0=r.uniform(.24,.42,s.nf)*alt/1.45
        W=s.mundo(C.P0); m=s.v1(W*.9,2.)[:,0]; d=np.linalg.norm((W-s.c)/np.array([.55,.55,.62])/alt*1.45,axis=1)
        s.tc=(s.NASCE+.10+.34*np.clip(d,0,1.5)+.16*m+.10*r.normal(size=n)).clip(s.NASCE-.15,s.FORMA-.55).astype('f4'); s.dur=r.uniform(.45,.85,n).astype('f4')
        # pelo de luz: manchas e fiapos presos ao corpo
        X=C.P0*s.e; k=s.vt(X*np.array([.55,1,1],'f4'),0.); s.fio=(1/(1+(k[:,0]*3.2)**2)+.8/(1+(k[:,1]*4.)**2)).astype('f4'); s.man=(.5+.5*np.sin(s.v2(X*1.6,0.)[:,2]*2.6)).astype('f4'); s.pe=(r.random(n)**4*.022+np.abs(r.normal(0,.0016,n))).astype('f4')*alt/1.45
        # nevoa que se solta
        s.ne=90; s.emi=r.integers(0,n,s.ne); s.NX=np.zeros((0,3),'f4'); s.Nn=np.zeros(0,'f4'); s.Nv=np.zeros(0,'f4'); s.Nb=np.zeros(0,'f4'); s.r=r; s.tn=None; s.alt=alt
    def mundo(s,X): return ((X-s.cm)*s.e)@s.R.T+s.c
    def corpo(s,t):
        V=s.C.pose(max(0,t-s.FORMA+.45),float(sm(s.NASCE+.5,s.FORMA+.3,t))); W=s.mundo(V).astype('f4'); return W
    def normal(s,W): a,b,c=(W[s.C.it[:,i]] for i in range(3)); N=np.cross(b-a,c-a); return N/(np.linalg.norm(N,axis=1,keepdims=True)+1e-9)
    def fita(s,t):
        "onde cada grao estaria se continuasse girando na sua fita"
        tau=(t-s.T0)-.50*s.s; viaja=sm(0,.52,tau)[:,None].astype('f4'); f=s.f; w=s.ang[f]+s.vel[f]*(5.2*np.maximum(0,tau)-.55*np.maximum(0,tau)**2)+.5*s.s; rr=s.r0[f]*(1-.30*sm(.5,1.7,tau))*(1+.10*np.sin(3*w+s.ang[f]))
        u,v=np.cos(w)*rr,np.sin(w)*rr; a,b=s.tlt[f,0],s.tlt[f,1]; O=np.stack([u,v*np.sin(a)+.10*np.sin(w*.5+b),v*np.cos(a)+u*np.sin(b)*.6],-1)
        tc=w*.7+s.ang[f]+t*1.1; la=(.060*s.g[:,0]*(.15+.85*np.sin(tc*.5+s.s*2)**2)); O*=(1+la/np.maximum(rr,.05))[:,None]; O[:,2]+=.055*s.g[:,0]*np.cos(tc)
        p=s.pf(t); e=s.pf(s.T0+.1); d=(s.c-p); i=p+d*viaja+np.stack([.10*np.sin(tau*6+s.ang[f]),.05*np.cos(tau*5+s.ang[f]),.12*np.sin(pi*viaja[:,0])*np.cos(s.ang[f])],-1)*viaja*(1-viaja)*2.2; X=(i+O*sm(.12,1.,viaja)).astype('f4')+.004*s.g[:,:1]*np.array([.3,.3,1],'f4')
        vis=sm(0,.04,tau)*(.25+.75*viaja[:,0]); X+=s.v1(X*.9,t*.9)*.050*viaja; X+=s.v2(X*1.5,t*1.2)*.010*viaja; return X,vis
    def graos(s,t):
        "posicao, brilho e quanto ja virou animal"
        w=sm(0,1,(t-s.tc)/s.dur).astype('f4'); W=s.corpo(t) if t>s.NASCE-.3 else None
        if W is None: X,v=s.fita(t); return X,v*.9,w,None
        S=s.C.pega(W); N=s.normal(W); tr=-s.R[:,0]*1.; co=(tr*.8+N*.42+np.array([0,0,-.15],'f4')).astype('f4'); S=S+co*s.pe[:,None]*(1+.5*np.sin(t*3+S[:,2:3]*9)); S=S+s.v2(S*1.5,t*.9)*(.0035+.010*(s.q[:,None]**6))
        if t<s.FORMA+.8:
            F,v=s.fita(t); e=(w*(1-w)*4)[:,None]; X=F*(1-w[:,None])+S*w[:,None]; X=X+s.v1(X*1.3,t)*.075*e+s.v2(X*2.,t)*.025*e; br=v*(1-w)*.9+w
        else: X=S; br=np.ones(s.n,'f4')
        return X,br,w,N
    def nevoa(s,t,dt=1/48):
        "a nevoa nasce em pontos do corpo que passeiam devagar; cada um deixa um fio que o vento enrola"
        if s.tn is None: s.tn=s.NASCE-.1; s.lar=s.r.uniform(.25,1.,s.ne)**2*.034; s.Rr=s.r.random((3,))
        while s.tn+dt<=t+1e-6:       # passo fixo: cada maquina que desenha um pedaco do filme chega a mesma nevoa
            d=dt; s.tn+=d; X=s.NX
            if len(X): v=s.v1(X*1.5,s.tn*.6)*.19+s.v2(X*2.2,s.tn*.9)*.13; v[:,2]+=.050; X+=v*d; s.Nv-=d/s.Nn; k=s.Nv>0; s.NX,s.Nn,s.Nv,s.Nb=X[k],s.Nn[k],s.Nv[k],s.Nb[k]
            if s.tn>s.NASCE:
                W=s.corpo(s.tn); m=int(360*(.4+.6*sm(s.NASCE,s.FORMA,s.tn))*d/dt); e=np.repeat(s.emi,m//4); g=s.C.it[e]; P=(W[g]*s.C.bc[e][...,None]).sum(1); u=s.r.random((len(P),1)); a=P+s.r.normal(0,1,P.shape)*np.repeat(s.lar,m//4)[:,None]
                s.NX=np.concatenate([s.NX,a.astype('f4')]); s.Nn=np.concatenate([s.Nn,(s.r.uniform(.5,1.7,len(a))).astype('f4')]); s.Nv=np.concatenate([s.Nv,np.ones(len(a),'f4')]); s.Nb=np.concatenate([s.Nb,np.repeat(s.r.uniform(.5,1.2,s.ne) if not hasattr(s,'be') else s.be,m//4).astype('f4')])
                if s.r.random()<d*3: s.emi[s.r.integers(0,s.ne,14)]=s.r.integers(0,s.n,14)
        return s.NX,np.maximum(0,np.sin(pi*np.clip(s.Nv,0,1)**.8))*s.Nb
    def quadro(s,t,cam,W=480,H=600,ss=2,blur=3,obt=.5/24):
        """cam=(M 4x4 mundo->camera, foco em pixels para largura W, cx, cy). devolve luz (H,W,3)"""
        w_,h_=W*ss,H*ss; M,f,cx,cy=cam
        def poe(A,X,b):
            q=X@M[:3,:3].T.astype('f4')+M[:3,3].astype('f4'); z=-q[:,2]; ok=z>.1; q,b,z=q[ok],b[ok],z[ok]; x=(cx+f*q[:,0]/z)*ss-.5; y=(cy-f*q[:,1]/z)*ss-.5; i,j=np.floor(x).astype(int),np.floor(y).astype(int); ok=(i>=0)&(j>=0)&(i<w_-1)&(j<h_-1); i,j,x,y,b=i[ok],j[ok],x[ok],y[ok],b[ok]; u,v=x-i,y-j
            for a,c,k in((0,0,(1-u)*(1-v)),(1,0,u*(1-v)),(0,1,(1-u)*v),(1,1,u*v)): A+=np.bincount((j+c)*w_+i+a,b*k,w_*h_)
        if t<s.T0: return np.zeros((H,W,3))
        A=np.zeros(w_*h_); G=np.zeros(w_*h_); D=np.zeros(w_*h_); c=-(M[:3,:3].T@M[:3,3]); K=420000/s.n
        for k in range(blur):
            tt=t+obt*((k+.5)/blur-.5); X,b,w,N=s.graos(tt)
            if N is not None:
                vd=c-X; vd/=np.linalg.norm(vd,axis=1,keepdims=True); fr=1-np.abs((N*vd).sum(1)); luz=(.16+.55*s.fio*(.35+.65*s.man)+1.5*fr**3)*(.55+.45*s.man); pul=.85+.15*np.sin(tt*2.2+X[:,0]*5+X[:,2]*4); b2=b*w*luz*pul; poe(A,X,(b2*K/blur).astype('f4')); poe(G,X,(b*(1-w)*K/blur*.62).astype('f4'))
            else: poe(G,X,(b*K/blur*.62).astype('f4'))
        X,b=s.nevoa(t); 
        if len(X): poe(D,X,b.astype('f4')*.75)
        R=lambda a:a.reshape(h_,w_); A=gaussian_filter(R(A),.55*ss/2); G=gaussian_filter(R(G),.9*ss/2); D=gaussian_filter(R(D),.9*ss/2); r=lambda a:a.reshape(H,ss,W,ss).mean((1,3))
        A,G,D=r(A),r(G),r(D); esc=(f/W/1.5)**-2*0+1.; A,G,D=A*.20,G*.15,D*.085
        T=A+G+D; halo=.20*gaussian_filter(T,3)+.16*gaussian_filter(T,10)+.13*gaussian_filter(T,34)
        I=np.maximum(0,T+halo); q=1-np.exp(-I*1.05); cor=np.stack([.05*I+.62*q**2.4,.30*I+.62*q**1.7,.80*I+.45*q],-1); return cor
def junta(fundo,luz,mate=None):
    "soma luz ao fundo sem estourar; mate = o que esta na frente"
    if mate is not None: luz=luz*(1-mate[...,None])
    b=(np.asarray(fundo,float)/255)**2.2; x=b+luz*.85; x=x/(1+np.maximum(0,x-.55)*.62)**1.; return (np.clip(x,0,1)**(1/2.2)*255+.5).astype('u1')
def camera(de,para,lente,W=480,H=600,sensor=36.):
    de,para=np.array(de,float),np.array(para,float); z=de-para; z/=np.linalg.norm(z); x=np.cross([0,0,1.],z); x/=np.linalg.norm(x); y=np.cross(z,x); R=np.stack([x,y,z]); M=np.eye(4); M[:3,:3]=R; M[:3,3]=-R@de; return M,lente/sensor*max(W,H),W/2,H/2
if __name__=='__main__':
    import sys,time; from PIL import Image
    n=sys.argv[1]; T=[float(x) for x in sys.argv[2].split(',')]; N=Nevoa(n,(.45,1.0,1.25),(-.1,-.1,1.55)); cam=camera((.16,-2.55,1.5),(.35,1,1.25),48); F=[]; bg=np.zeros((600,480,3))+[6,13,28]
    for t in T: a=time.time(); im=junta(bg,N.quadro(t,cam)); F.append(im); print(t,round(time.time()-a,1),len(N.NX),flush=True)
    c=6; L=-(-len(F)//c); O=Image.new('RGB',(480*c,600*L)); [O.paste(Image.fromarray(f),(480*(i%c),600*(i//c))) for i,f in enumerate(F)]; O.save(sys.argv[3])
