"""Movimento de gente de verdade: gravacoes de atores da base da Carnegie Mellon (mocap.cs.cmu.edu, uso livre, inclusive comercial;
conversao BVH de B. Hahne) passadas osso a osso para as pessoas do filme."""
import numpy as np, os; from mathutils import Matrix,Vector,Quaternion; from moc_bvh import le,fk
A_=os.path.join(os.path.dirname(os.path.abspath(__file__)),'moc'); C=np.array([[1,0,0],[0,0,-1],[0,1,0]],float); sm=lambda u:max(0,min(1,u))**2*(3-2*max(0,min(1,u)))
MAPA={'root':'Hips','pelvis.L':'Hips','pelvis.R':'Hips','spine05':'LowerBack','spine04':'LowerBack','spine03':'Spine','spine02':'Spine','spine01':'Spine1','neck01':'Neck','neck02':'Neck1','neck03':'Neck1','head':'Head'}
for a,b in(('L','Left'),('R','Right')): MAPA.update({f'clavicle.{a}':b+'Shoulder',f'shoulder01.{a}':b+'Shoulder',f'upperarm01.{a}':b+'Arm',f'upperarm02.{a}':b+'Arm',f'lowerarm01.{a}':b+'ForeArm',f'lowerarm02.{a}':b+'ForeArm',f'wrist.{a}':b+'Hand',f'upperleg01.{a}':b+'UpLeg',f'upperleg02.{a}':b+'UpLeg',f'lowerleg01.{a}':b+'Leg',f'lowerleg02.{a}':b+'Leg',f'foot.{a}':b+'Foot'})
SEG={'upperarm':('lowerarm01','Arm','ForeArm'),'lowerarm':('wrist','ForeArm','Hand'),'upperleg':('lowerleg01','UpLeg','Leg'),'lowerleg':('foot','Leg','Foot')}
_c={}
class Clipe:
    def __init__(s,nome,espelho=False,yaw=0.):
        J,D,ft=le(f'{A_}/{nome}.bvh'); D=D[1:]; p=max(1,round(1/48/ft)); D=D[::p]; s.ft=ft*p; R,P=fk(J,D); R=C@R@C.T; P=P@C.T; s.i={q['n']:k for k,q in enumerate(J)}; s.o={q['n']:C@q['o'] for q in J}
        if espelho:
            E=np.diag([-1.,1,1]); R=E@R@E; P=P*np.array([-1,1,1]); tr=lambda n:n.replace('Left','#').replace('Right','Left').replace('#','Right') if 'Left' in n or 'Right' in n else ('R'+n[1:] if n[0]=='L' and n[1:] in('HipJoint','Thumb') else 'L'+n[1:] if n[0]=='R' and n[1:] in('HipJoint','Thumb') else n); s.i={tr(n):k for n,k in s.i.items()}; s.o={tr(n):E@v for n,v in s.o.items()}
        c,q=np.cos(yaw),np.sin(yaw); Y=np.array([[c,-q,0],[q,c,0],[0,0,1]]); R=Y@R; P=P@Y.T; s.R=R; h=P[:,s.i['Hips']]; chao=np.percentile(P[:,:,2].min(1),8); s.alto=np.percentile(h[:,2]-chao,90); s.h=h; s.ar=np.maximum(0,P[:,:,2].min(1)-chao-.35); s.Q={n:[Matrix(R[k,i].tolist()).to_quaternion() for k in range(len(R))] for n,i in s.i.items() if n in MAPA.values()}
    def em(s,t): x=max(0,min(len(s.h)-1.001,t/s.ft)); i=int(x); return i,x-i
    def rot(s,n,t): i,u=s.em(t); return s.Q[n][i].slerp(s.Q[n][i+1],u)
    def lug(s,t): i,u=s.em(t); return s.h[i]*(1-u)+s.h[i+1]*u, s.ar[i]*(1-u)+s.ar[i+1]*u
def clipe(*a):
    if a not in _c: _c[a]=Clipe(*a)
    return _c[a]
class Moc:
    """partes: [(t_filme, clipe, [(t_filme,t_clipe),...], opcoes)]; cada parte entra com transicao de `fade` segundos.
    passo: quanto do deslocamento do ator vale; extra(t)->(dx,dy,ar) somado"""
    def __init__(s,partes,fade=.3,passo=1.,extra=None,quadril=.93): s.p=[(t0,clipe(n,*(o or ())),k) for t0,n,k,o in partes]; s.fade,s.passo,s.extra,s.quadril=fade,passo,extra,quadril; s.A=None
    def tc(s,k,t): K=s.p[k][2]; return float(np.interp(t,[a for a,_ in K],[b for _,b in K]))
    def prep(s,J,Bn):
        "cada osso do nosso corpo parado, alinhado com o do ator parado"
        s.A={}; o=s.p[0][1].o
        for n in MAPA:
            A=Quaternion()
            for pre,(fim,a,b) in SEG.items():
                if n.startswith(pre):
                    sd=n[-2:]; L='Left' if sd=='.L' else 'Right'; i=Vector(J[Bn[pre+'01'+sd]['head']]); f=Vector(J[fim+sd+'____head']); A=(f-i).rotation_difference(Vector(o[L+b]))
                if n.startswith('wrist'): sd=n[-2:]; L='Left' if sd=='.L' else 'Right'; A=(Vector(J['finger3-1'+sd+'____head'])-Vector(J['wrist'+sd+'____head'])).rotation_difference(Vector(o[L+'Hand']))
            s.A[n]=A
    def mistura(s,t):
        k=max(i for i in range(len(s.p)) if i==0 or s.p[i][0]<=t); return (k,k,1.) if k==0 or t>s.p[k][0]+s.fade else (k-1,k,sm((t-s.p[k][0])/s.fade))
    def estado(s,t,L,J,Bn,ordem,peso=None):
        "L = pose desenhada (rosto, dedos e o que o peso pedir); devolve rotacoes locais e raiz"
        if s.A is None: s.prep(J,Bn)
        a,b,u=s.mistura(t); G={}; S={}; GK={}
        for n in ordem:
            p=Bn[n]['parent']; GK[n]=(GK[p]@L[n]) if p else L[n]
            if n in MAPA:
                q=s.p[b][1].rot(MAPA[n],s.tc(b,t))
                if a!=b: q=s.p[a][1].rot(MAPA[n],s.tc(a,t)).slerp(q,u)
                g=q@s.A[n]; l=(G[p].inverted()@g) if p else g; w=peso(n,t) if peso else 0.
                if w>0: l=l.slerp(L[n] if getattr(peso,'local',0) or not p else G[p].inverted()@GK[n],w)
            else: l=L[n]
            S[n]=l; G[n]=(G[p]@l) if p else l
        x=y=ar=0.
        def rel(k): h,z=s.p[k][1].lug(s.tc(k,t)); h0,_=s.p[k][1].lug(s.tc(k,s.p[k][0])); e=s.quadril/s.p[k][1].alto; return (h-h0)*e,z*e
        d=np.zeros(3)
        for k in range(b):       # o que as partes anteriores ja andaram
            e=s.quadril/s.p[k][1].alto; f=min(t,s.p[k+1][0]+s.fade); h1,_=s.p[k][1].lug(s.tc(k,f)); h0,_=s.p[k][1].lug(s.tc(k,s.p[k][0])); d+=(h1-h0)*e
        r,ar=rel(b); d+=r; z=s.extra(t) if s.extra else (0,0,0); return S,(0,0,0,d[0]*s.passo+z[0],d[1]*s.passo+z[1],ar+z[2])

def solto_(a,d):
    def f(n,t): return .9*sm((t-a)/d) if 'arm' in n or n.startswith('wrist') else 0.
    f.local=1; return f
bracoR=lambda a,d:(lambda n,t: sm((t-a)/d) if n in('upperarm01.R','upperarm02.R','lowerarm01.R','lowerarm02.R','wrist.R') else .8*sm((t-.45)/.45) if n=='head' or n.startswith('neck') else 0.)      # depois do golpe o braco fica apontado; o olhar segue o alvo
ATUA={  # nome: (movimento, peso da pose desenhada)
 'conj':lambda:(Moc([(0,'113_24',[(0,1.75),(.30,2.35),(.55,2.74),(.80,3.04),(1.25,3.5),(2.2,4.15),(4.3,4.75)],None)],passo=.45),bracoR(.84,.24)),
 'stupefy':lambda:(Moc([(0,'79_73',[(0,.6),(1.3,2.3)],None),(1.0,'90_18',[(1.0,.38),(1.2,.58),(3.87,3.25)],None)],fade=.22,extra=lambda t:(.05*sm((t-1.2)/.6),.50*sm((t-1.16)/.62),.10*float(np.sin(np.pi*max(0,min(1,(t-1.2)/.52))))),),solto_(1.72,.42))}
ATUA['conja']=ATUA['conj']
ATUA['conjp']=lambda:(Moc([(0,'113_24',[(0,1.75),(.30,2.35),(.55,2.74),(.80,3.04),(1.25,3.5),(2.2,4.15),(4.3,4.75),(6.6,5.1)],None)],passo=.45),bracoR(.84,.24))
_desce=lambda n,t: bracoR(.84,.24)(n,t)*(1-(sm((t-2.15)/.85) if 'arm' in n or n.startswith('wrist') else 0.))
ATUA['conjd']=lambda:(Moc([(0,'113_24',[(0,1.75),(.30,2.35),(.55,2.74),(.80,3.04),(1.25,3.24),(2.1,3.34),(3.0,4.1),(3.6,4.45),(4.3,4.62)],None)],passo=.45),_desce)
