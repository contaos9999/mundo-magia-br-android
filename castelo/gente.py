"""Pessoas realistas: malha, pele, cabelo e poses do MakeHuman, com roupa simulada como tecido.
Tudo em espaco do Blender (x direita, y fundo, z cima), em decimetros ate o fim."""
import bpy,json,os,re,math
import numpy as np
from mathutils import Matrix,Vector,Euler
D='/tmp/mmb/mh/deb/usr/share/makehuman/data/'
_c={}
def npz(p):
    if p not in _c: _c[p]=np.load(D+p) if p=='targets.npz' else {k:v for k,v in np.load(D+p).items()}
    return _c[p]
def grupos(z): s=b''.join(z['fgstr']).decode(); i=list(z['fgidx'])+[len(s)]; return [s[a:b] for a,b in zip(i,i[1:])]
def alvo(v,nome,w):
    T=npz('targets.npz'); k='targets/'+nome
    i,w0=T[k+'.index'],T[k+'.vector']
    v[i.astype(int)]+=w0.astype(float)*(1e-3 if w0.dtype.kind=='i' else 1)*w
def esqueleto():
    if 'sk' not in _c: _c['sk']=json.load(open(D+'rigs/default.mhskel')); _c['w']=json.load(open(D+'rigs/default_weights.mhw'))['weights']
    return _c['sk'],_c['w']
def b(v): return np.stack([v[...,0],-v[...,2],v[...,1]],-1)
def bvh(nome):
    R={}; P=[]; ch=[]; cur=None
    L=open(D+f'poses/{nome}.bvh').read().split('\n'); i=0
    for i,l in enumerate(L):
        t=l.split()
        if not t: continue
        if t[0] in('ROOT','JOINT'): cur=t[1]
        elif t[0]=='CHANNELS': ch+=[(cur,c) for c in t[2:]]
        elif t[0]=='Frame': break
    q=next(l for l in L[i:] if l.strip() and re.match(r'^[-\d]',l.strip())); val=list(map(float,q.split()))
    for (j,c),x in zip(ch,val):
        if c.endswith('rotation'): R[j]=R.get(j,Matrix.Identity(3))@Matrix.Rotation(math.radians(x),3,c[0])
    return R
def ordem(B):
    o=[]; 
    def f(n):
        if n in o: return
        p=B[n]['parent']; 
        if p: f(p)
        o.append(n)
    for n in B: f(n)
    return o
def pose(v,nome,extra):
    sk,_=esqueleto(); B=sk['bones']; J={k:v[i].mean(0) for k,i in sk['joints'].items()}; R=bvh(nome) if nome else {}; G={}
    for n in ordem(B):
        h=Vector(J[B[n]['head']]); r=R.get(n,Matrix.Identity(3)).copy()
        if n in extra: r=Euler([math.radians(a) for a in extra[n]],'XYZ').to_matrix()@r
        M=Matrix.Translation(h)@r.to_4x4()@Matrix.Translation(-h); p=B[n]['parent']; G[n]=(G[p]@M) if p else M
    return G
def pesos(n):
    _,w=esqueleto(); k=('W',n)
    if k not in _c:
        N=list(w); W=np.zeros((n,len(N)))
        for j,q in enumerate(N):
            for i,x in w[q]: W[i,j]=x
        s=W.sum(1,keepdims=True); s[s==0]=1; _c[k]=(N,W/s)
    return _c[k]
def deforma(v,W,N,G):
    M=np.stack([np.array(G[n]) for n in N]); H=np.c_[v,np.ones(len(v))]; T=np.einsum('ij,jkl->ikl',W,M); o=np.einsum('ikl,il->ik',T,H)[:,:3]; z=W.sum(1)<.01; o[z]=v[z]; return o
def proxy(pasta,nome,vm):
    """encaixa roupa, cabelo ou olho no corpo; devolve posicoes, pesos e malha"""
    z=npz(f'{pasta}/{nome}/{nome}.npz'); S=[1,1,1]; ref=[]; on=False; dele=[]; md=None
    for l in open(D+f'{pasta}/{nome}/{nome}.mhclo'):
        t=l.split()
        if not t or t[0]=='#': continue
        if t[0] in('x_scale','y_scale','z_scale'): a=int(t[1]); c=int(t[2]); k='xyz'.index(t[0][0]); S[k]=abs(vm[a,k]-vm[c,k])/float(t[3])
        elif t[0]=='verts': on=True
        elif t[0]=='delete_verts': on=False; md='d'
        elif md=='d' and re.match(r'^\d',t[0]):
            i=0
            while i<len(t):
                if i+2<len(t) and t[i+1]=='-': dele+=list(range(int(t[i]),int(t[i+2])+1)); i+=3
                else: dele.append(int(t[i])); i+=1
        elif on and re.match(r'^-?\d',t[0]):
            if len(t)==1: ref.append((int(t[0]),0,0,1,0,0,0,0,0))
            else: ref.append(tuple(map(float,t[:9])))
    r=np.array(ref); I=r[:,:3].astype(int); w=r[:,3:6]; d=r[:,6:9]*np.array(S); p=(vm[I]*w[...,None]).sum(1)+d
    return z,p,I,w,dele
def malha(nome,co,F,uv=None,fuv=None,mat=None,liso=True):
    F=[list(dict.fromkeys(f)) for f in F.tolist()] if hasattr(F,'tolist') else F
    me=bpy.data.meshes.new(nome); us=sorted({i for f in F for i in f}); mp={o:i for i,o in enumerate(us)}; me.from_pydata(co[us].tolist(),[],[[mp[i] for i in f] for f in F])
    if uv is not None:
        l=me.uv_layers.new(); k=0; d=np.zeros((sum(map(len,F)),2))
        for f,fu in zip(F,fuv.tolist()):
            for q in range(len(f)): d[k]=uv[fu[q]]; k+=1
        l.data.foreach_set('uv',d.ravel())
    o=bpy.data.objects.new(nome,me); bpy.context.scene.collection.objects.link(o)
    if mat: me.materials.append(mat)
    if liso: me.polygons.foreach_set('use_smooth',[True]*len(me.polygons))
    o['us']=us; return o
def img(p):
    return bpy.data.images.load(p,check_existing=True)
def mpele(p,tom=(1,1,1)):
    m=bpy.data.materials.new('pele'); m.use_nodes=True; t=m.node_tree; n=t.nodes; L=t.links; q=n['Principled BSDF']; i=n.new('ShaderNodeTexImage'); i.image=img(p); mu=n.new('ShaderNodeMixRGB'); mu.blend_type='MULTIPLY'; mu.inputs[0].default_value=1; mu.inputs[2].default_value=(*tom,1); L.new(i.outputs[0],mu.inputs[1]); L.new(mu.outputs[0],q.inputs['Base Color'])
    q.inputs['Subsurface Weight'].default_value=.14; q.inputs['Subsurface Radius'].default_value=(1,.48,.30); q.inputs['Subsurface Scale'].default_value=.02; q.inputs['Roughness'].default_value=.46; q.inputs['Specular IOR Level'].default_value=.42
    no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=900; no.inputs['Detail'].default_value=3; tc=n.new('ShaderNodeTexCoord'); L.new(tc.outputs['UV'],no.inputs['Vector']); bw=n.new('ShaderNodeRGBToBW'); L.new(i.outputs[0],bw.inputs[0]); ad=n.new('ShaderNodeMath'); ad.operation='MULTIPLY_ADD'; ad.inputs[1].default_value=.25; L.new(no.outputs[0],ad.inputs[0]); L.new(bw.outputs[0],ad.inputs[2]); bp=n.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=.22; bp.inputs['Distance'].default_value=.006; L.new(ad.outputs[0],bp.inputs['Height']); L.new(bp.outputs[0],q.inputs['Normal']); return m
def malfa(p,cor=None,rough=.45,nome='fio'):
    m=bpy.data.materials.new(nome); m.use_nodes=True; t=m.node_tree; n=t.nodes; L=t.links; q=n['Principled BSDF']; i=n.new('ShaderNodeTexImage'); i.image=img(p)
    if cor:
        bw=n.new('ShaderNodeRGBToBW'); L.new(i.outputs[0],bw.inputs[0]); r=n.new('ShaderNodeValToRGB'); r.color_ramp.elements[0].color=(*[c*.25 for c in cor],1); r.color_ramp.elements[1].color=(*[min(1,c*2.2) for c in cor],1); r.color_ramp.elements[1].position=.6; L.new(bw.outputs[0],r.inputs[0]); L.new(r.outputs[0],q.inputs['Base Color'])
    else: L.new(i.outputs[0],q.inputs['Base Color'])
    L.new(i.outputs[1],q.inputs['Alpha']); q.inputs['Roughness'].default_value=rough; q.inputs['Specular IOR Level'].default_value=.35; return m
def tecido(cor,esc=60,rough=.85,sheen=.35,brilho=0):
    """la ou veludo: trama fina, variacao de cor e pelinho na borda"""
    m=bpy.data.materials.new('la'); m.use_nodes=True; t=m.node_tree; n=t.nodes; L=t.links; q=n['Principled BSDF']; tc=n.new('ShaderNodeTexCoord'); no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=3; no.inputs['Detail'].default_value=8; L.new(tc.outputs['Object'],no.inputs['Vector']); r=n.new('ShaderNodeValToRGB'); r.color_ramp.elements[0].color=(*[c*.55 for c in cor],1); r.color_ramp.elements[1].color=(*[c*1.25 for c in cor],1); r.color_ramp.elements[0].position=.3; r.color_ramp.elements[1].position=.7; L.new(no.outputs[0],r.inputs[0]); L.new(r.outputs[0],q.inputs['Base Color'])
    f=n.new('ShaderNodeTexNoise'); f.inputs['Scale'].default_value=esc*6; f.inputs['Detail'].default_value=2; L.new(tc.outputs['Object'],f.inputs['Vector']); bp=n.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=.35; bp.inputs['Distance'].default_value=.01; L.new(f.outputs[0],bp.inputs['Height']); L.new(bp.outputs[0],q.inputs['Normal']); q.inputs['Roughness'].default_value=rough; q.inputs['Sheen Weight'].default_value=sheen; q.inputs['Sheen Roughness'].default_value=.4; q.inputs['Metallic'].default_value=brilho; return m
def corpo(sexo='male',idade='young',etnia='caucasian',musc='averagemuscle',peso='averageweight',mods={}):
    v=npz('3dobjs/base.npz')['coord'].astype(float).copy(); mix=lambda x:x if isinstance(x,dict) else {x:1}
    for s,a in mix(sexo).items():
        for i,c in mix(idade).items():
            for e,d in mix(etnia).items(): alvo(v,f'macrodetails/{e}-{s}-{i}',a*c*d)
            alvo(v,f'macrodetails/universal-{s}-{i}-{musc}-{peso}',a*c)
    for k,x in mods.items(): alvo(v,k,x)
    return v
def expressao(nome,forca=1.):
    """soma as unidades do rosto (sobrancelha, palpebra, boca) pela receita da expressao"""
    if 'face' not in _c:
        L=open(D+'poseunits/face-poseunits.bvh').read().split('\n'); ch=[]; cur=None; i=0
        for i,l in enumerate(L):
            t=l.split()
            if t and t[0] in('ROOT','JOINT'): cur=t[1]
            elif t and t[0]=='CHANNELS': ch+=[(cur,c) for c in t[2:]]
            elif t and t[0]=='Frame': break
        F=[]
        for l in L[i+1:]:
            if not l.strip(): continue
            R={}
            for (j,c),x in zip(ch,map(float,l.split())):
                if c.endswith('rotation'): R[j]=R.get(j,Matrix.Identity(3))@Matrix.Rotation(math.radians(x),3,c[0])
            F.append({j:r.to_quaternion() for j,r in R.items()})
        _c['face']=dict(zip(json.load(open(D+'poseunits/face-poseunits.json'))['framemapping'],F))
    u=json.load(open(D+f'expressions/{nome}.mhpose'))['unit_poses'] if isinstance(nome,str) else nome; from mathutils import Quaternion; R={}
    for k,w in u.items():
        for j,q in _c['face'][k].items():
            if q.angle>1e-3: R[j]=Quaternion().slerp(q,min(1,w*forca))@R.get(j,Quaternion())
    return {j:q.to_matrix() for j,q in R.items()}
def _suaviza(o,n):
    m=o.modifiers.new('s','SUBSURF'); m.levels=n; m.render_levels=n
def _aplica(o):
    dg=bpy.context.evaluated_depsgraph_get(); me=bpy.data.meshes.new_from_object(o.evaluated_get(dg)); o.modifiers.clear(); o.data=me
def _grupo(o,nome,idx,w):
    g=o.vertex_groups.new(name=nome)
    for i,x in zip(idx,w):
        if x>0: g.add([int(i)],float(x),'REPLACE')
def manto(v,N,W,G,cor,abre=.55,manga=1.0,quadros=34,sub=1,col=None):
    """tunica: tronco e mangas do corpo, saia longa ate o tornozelo; solta como tecido de verdade"""
    z=npz('3dobjs/base.npz'); g=grupos(z); gi={n:i for i,n in enumerate(g)}; B=b(v); ft=z['fvert'][z['group']==gi['helper-tights']]; fs=z['fvert'][z['group']==gi['helper-skirt']]
    sk,_=esqueleto(); J=lambda n:B[sk['joints'][n]].mean(0); cint=J('spine04____head')[2]; pesc=J('neck01____head')[2]
    nr=np.zeros_like(B)
    for F in(ft,fs):
        a=np.cross(B[F[:,1]]-B[F[:,0]],B[F[:,3]]-B[F[:,0]])
        for k in range(4): np.add.at(nr,F[:,k],a)
    nr/=np.linalg.norm(nr,axis=1,keepdims=True)+1e-9; C=B+nr*.16
    for s in('L','R'):
        om,pu=J(f'upperarm01.{s}____head'),J(f'wrist.{s}____head'); e=pu-om; c=np.linalg.norm(e); e/=c; t=((C-om)@e)/c; eixo=om+(t*c)[:,None]*e; lado=(C[:,0]*np.sign(om[0])>abs(om[0])*.9); k=np.clip((t-.25)/.75,0,1)
        f=1+manga*(.35*k+1.05*k**2); q=eixo+(C-eixo)*f[:,None]; q[:,2]-=manga*.55*k**2.2*(C[:,2]<eixo[:,2]); C=np.where((lado&(t>0))[:,None],q,C)
    ks=np.clip((cint+.3-C[:,2])/7,0,1); ss=np.zeros(len(C),bool); ss[np.unique(fs)]=True; C[ss,0]*=(1+abre*ks[ss]); C[ss,1]=C[ss,1]*(1+abre*.9*ks[ss]); C[ss,2]+=.0; C[ss,:2]*=1.05
    topo=[f for f in ft if (B[f][:,2]>cint-2.2).all() and (np.abs(B[f][:,0])<abs(J('wrist.L____head')[0])+.10).all() and (B[f][:,2]<pesc+.12).all()]; top=malha('tunica',C,np.array(topo)); O=[]
    us=np.array(list(top['us'])); co=deforma(C[us],W[us],N,G)*.1; top.data.vertices.foreach_set('co',co.ravel()); w=np.clip((C[us][:,2]-(pesc-1.4))/.8,0,1); _grupo(top,'pin',range(len(us)),w)
    # saia: aneis que abracam o corpo ja na pose, abrindo ate o tornozelo, com pregas
    X=np.array(G['spine05']); tq=C[np.unique(fs)][:,2].max()-.1; q=np.array(G['spine05']@Vector((0,0,tq))); P=deforma(B[:13380],W[:13380],N,G); mao=sum(W[:13380][:,k] for k,n in enumerate(N) if re.match('finger|wrist|metacarpal|lowerarm|upperarm|shoulder|clavicle',n))<.3; P=P[mao]; z0=q[2]; z1=P[:,2].min()+.35; K=44; M=128; V=[]; cx=cy=rx=ry=None; A=np.linspace(0,2*np.pi,M,endpoint=False); ph=np.random.RandomState(4).uniform(0,6.3,3)
    for k in range(K):
        t=k/(K-1); h=z0+(z1-z0)*t; a=P[np.abs(P[:,2]-h)<.35]; 
        if len(a)>6:
            m0=(a[:,:2].max(0)+a[:,:2].min(0))/2; r=(a[:,:2].max(0)-a[:,:2].min(0))/2*1.06+.07+.19*min(1,t/.14)+.75*t*abre/.55
            if cx is None: cx,cy=m0; rx,ry=r
            cx+=(m0[0]-cx)*.25; cy+=(m0[1]-cy)*.25; rx=max(rx+.012,r[0]); ry=max(ry+.02,r[1],rx*.66)
        on=.03+.16*t; f=1+on*(.5*np.sin(11*A+ph[0])+.3*np.sin(17*A+ph[1])+.25*np.sin(6*A+ph[2])); V.append(np.stack([cx+rx*f*np.cos(A),cy+ry*f*np.sin(A),np.full(M,h)],1))
    V=np.concatenate(V); F_=np.array([[k*M+j,(k+1)*M+j,(k+1)*M+(j+1)%M,k*M+(j+1)%M] for k in range(K-1) for j in range(M)]); sai=malha('saia',V*.1,F_); _grupo(sai,'pin',range(M*3),[1]*M+[.9]*M+[.5]*M)
    for o in(top,sai): o.data.materials.append(cor); o.data.update(); O.append(o)
    _suaviza(top,sub); _aplica(top)
    c0=V[:M]; m0=c0.mean(0); V2=np.concatenate([np.c_[m0[:2]+(c0[:,:2]-m0[:2])*k+0,c0[:,2]-.10+h] for h,k in((-.26,.99),(-.24,1.035),(.24,1.035),(.26,.99))]); F2=np.array([[i*M+j,i*M+(j+1)%M,(i+1)*M+(j+1)%M,(i+1)*M+j] for i in range(3) for j in range(M)])
    from lib import pbr; f=malha('faixa',V2*.1,F2,mat=pbr((.10,.045,.02),.42,0,'cloth',14,.3)); O.append(f)
    nk=np.array(G['neck01']@Vector(J('neck01____head'))); rs=np.random.RandomState(2); g1,g2=96,22; GV=[]
    for i in range(g1):
        a=2*np.pi*i/g1; cA,sA=np.cos(a),np.sin(a); R0=(.86+.10*np.sin(3*a+1),.80); r=.24+.05*np.sin(5*a+2)+.03*np.sin(9*a)
        for j in range(g2): u=2*np.pi*j/g2; rr=r*(1+.10*np.sin(3*u+4*a)+.06*np.sin(7*u-3*a)); GV.append((nk[0]+cA*(R0[0]+rr*np.cos(u)*1.15),nk[1]+.10+sA*(R0[1]+rr*np.cos(u)*1.15),nk[2]-.16-.34*max(0,-sA)+.16*max(0,sA)+rr*np.sin(u)*.9))
    GF=np.array([[i*g2+j,((i+1)%g1)*g2+j,((i+1)%g1)*g2+(j+1)%g2,i*g2+(j+1)%g2] for i in range(g1) for j in range(g2)]); gl=malha('gola',np.array(GV)*.1,GF,mat=cor); _suaviza(gl,1); O.append(gl); return O
def simula(O,col,quadros=34,rig=6):
    s=bpy.context.scene; s.frame_start=1; s.frame_end=quadros; s.gravity=(0,0,-9.81)
    for o in col: m=o.modifiers.new('c','COLLISION'); o.collision.thickness_outer=.006; o.collision.cloth_friction=12
    for o in O:
        m=o.modifiers.new('cloth','CLOTH'); k=m.settings; k.quality=5; k.mass=.35; k.tension_stiffness=18; k.compression_stiffness=18; k.shear_stiffness=8; k.bending_stiffness=.6; k.vertex_group_mass='pin'; k.pin_stiffness=1; m.collision_settings.distance_min=.006; m.collision_settings.use_self_collision=False; m.point_cache.frame_end=quadros
    for f in range(1,quadros+1): s.frame_set(f)
    for o in O: _aplica(o)
    for o in col: o.modifiers.clear()
def pessoa(sexo='male',idade='young',etnia='caucasian',pele='young_lightskinned_male_diffuse',cabelo='short02',corcab=(.10,.055,.03),olhos='brown_eye',sobr='eyebrow001',pose_='standing02',expr=None,extra={},roupa=None,manto_=(.03,.03,.035),mods={},tom=(1,1,1),musc='averagemuscle',peso='averageweight',quadros=34,forca=1.,sapato='shoes04',mira={},punho=None,chapeu=None,forro=None):
    """devolve um objeto vazio (pes no chao, olhando para -y, metros) com tudo pendurado"""
    z=npz('3dobjs/base.npz'); g=grupos(z); v=corpo(sexo,idade,etnia,musc,peso,mods); B=b(v); ex=dict(extra); G=None; fx=expressao(expr,forca) if expr else {}
    sk,_=esqueleto(); J={k:B[i].mean(0) for k,i in sk['joints'].items()}; R=bvh(pose_) if pose_ else {}; G={}; Bn=sk['bones']
    for n in ordem(Bn):
        h=Vector(J[Bn[n]['head']]); r=R.get(n,Matrix.Identity(3)).copy()
        if n in fx: r=fx[n]@r if 1 else r
        if n in ex: r=Euler([math.radians(a) for a in ex[n]],'XYZ').to_matrix()@r
        M=Matrix.Translation(h)@r.to_4x4()@Matrix.Translation(-h); p=Bn[n]['parent']; G[n]=(G[p]@M) if p else M
        if n in mira:           # aponta o osso para uma direcao do mundo
            fim={'upperarm01':'lowerarm01','lowerarm01':'wrist','wrist':'finger3-1'}.get(n[:-2]); k_=Vector(J[fim+n[-2:]+'____head']) if fim else Vector(J[Bn[n]['tail']]); a=G[n]@h; d=(G[n]@k_)-a; Q=d.rotation_difference(Vector(mira[n])).to_matrix().to_4x4(); G[n]=Matrix.Translation(a)@Q@Matrix.Translation(-a)@G[n]
        m_=re.match(r'finger([1-5])-([123])\.([LR])',n)
        if m_ and punho and m_[3] in punho:   # fecha a mao em volta da varinha
            sd=m_[3]; w_=Vector(J[f'wrist.{sd}____head']); pn=(Vector(J[f'finger2-1.{sd}____head'])-w_).cross(Vector(J[f'finger5-1.{sd}____head'])-w_).normalized()*(1 if sd=='L' else -1); df=(Vector(J[Bn[n]['tail']])-h).normalized(); ax=df.cross(pn); gr=(6 if m_[1] in punho.get('solto','') else punho[sd])*(.45 if m_[1]=='1' else 1)*(1 if m_[2]!='1' else .85); L_=Matrix.Translation(h)@Matrix.Rotation(math.radians(gr),4,ax)@Matrix.Translation(-h); G[n]=G[p]@L_@M
    N,W=pesos(len(v)); P=deforma(B,W,N,G); esc=set(); objs=[]
    def px(pasta,nome,mat,sub=0,nm=None):
        q,co,I,w,dele=proxy(pasta,nome,v); Wp=(W[I]*w[...,None]).sum(1); Wp=np.clip(Wp,0,None); Wp/=Wp.sum(1,keepdims=True)+1e-9; o=malha(nm or nome,deforma(b(co),Wp,N,G)*.1,q['fvert'],q['texco'],q['fuvs'],mat)
        if sub: _suaviza(o,sub)
        objs.append(o); return o,dele
    rp=[]
    for r in(roupa if roupa is not None else ['male_worksuit01' if sexo=='male' else 'female_sportsuit01'])+([sapato] if sapato else []): o,d=px('clothes',r,malfa(D+f'clothes/{r}/{r}_diffuse.png' if os.path.exists(D+f'clothes/{r}/{r}_diffuse.png') else next(D+f'clothes/{r}/'+f for f in os.listdir(D+f'clothes/{r}') if 'diff' in f or f.endswith('.png')),None,.8),0); esc|=set(d); rp.append(o)
    F=z['fvert'][z['group']==0]; U=z['fuvs'][z['group']==0]; k=[i for i,f in enumerate(F.tolist()) if not all(x in esc for x in f)]; c=malha('corpo',P*.1,F[k],z['texco'],U[k],mpele(D+f'skins/textures/{pele}.png',tom)); objs.append(c)
    ol=malfa(D+f'eyes/materials/{olhos}.png',None,.06,'olho'); ol.node_tree.nodes['Principled BSDF'].inputs['Specular IOR Level'].default_value=.7; px('eyes','high-poly',ol); px('eyebrows',sobr,malfa(D+f'eyebrows/{sobr}/{sobr}.png',corcab,.6)); px('eyelashes','eyelashes01',malfa(D+'eyelashes/eyelashes01/eyelashes01.png',(.02,.015,.01),.6)); px('teeth','teeth_base',malfa(D+'teeth/materials/teeth.png' if os.path.exists(D+'teeth/materials/teeth.png') else next(D+'teeth/'+a+'/'+f for a in('materials','teeth_base') for f in os.listdir(D+'teeth/'+a) if f.endswith('.png')),None,.2))
    if cabelo: f=next(x for x in os.listdir(D+f'hair/{cabelo}') if x.endswith('diffuse.png')); px('hair',cabelo,malfa(D+f'hair/{cabelo}/{f}',corcab,.42))
    if manto_:
        if chapeu:
            hb=Vector(J['head____head']); tp=B[:13380]; tp=tp[np.linalg.norm(tp[:,:2]-np.array([hb.x,hb.y]),axis=1)<1.3]; zt=tp[:,2].max(); cb=tp[np.abs(tp[:,2]-(zt-.60))<.18]; cx,cy=(cb[:,0].max()+cb[:,0].min())/2,(cb[:,1].max()+cb[:,1].min())/2; r0=(cb[:,1].max()-cb[:,1].min())/2+.14; VV=[];n1=64;K1=40
            for k in range(K1):
                t=k/(K1-1)
                if t<.25: u=t/.25; r=r0*(2.05-1.05*u); h=-.10+.16*(1-u)**2
                else: u=(t-.25)/.75; r=r0*(1-u)**.85*(1-.10*math.sin(u*9)*(1-u))+.01; h=3.9*u
                ox=.55*max(0,u-.45)**1.5 if t>=.25 else 0; oy=1.9*max(0,u-.35)**1.6 if t>=.25 else 0
                for j in range(n1): a=2*math.pi*j/n1; w_=(.10*math.sin(2*a+1)+.05*math.sin(5*a)) if t<.25 else .05*math.sin(3*a+h*3); rr=r*(1+.05*math.sin(4*a+7*t)*(t>=.25)); VV.append((cx+ox+rr*math.cos(a),cy+oy+rr*1.10*math.sin(a),zt-.42+h+(w_*(1-t/.25) if t<.25 else w_*.3)-(.30*max(0,u-.55)**1.3 if t>=.25 else 0)))
            FF=np.array([[i_*n1+j,i_*n1+(j+1)%n1,(i_+1)*n1+(j+1)%n1,(i_+1)*n1+j] for i_ in range(K1-1) for j in range(n1)]); Wh=np.zeros((len(VV),len(N))); Wh[:,N.index('head')]=1; ch=malha('chapeu',deforma(np.array(VV),Wh,N,G)*.1,FF,mat=tecido(chapeu,40)); _suaviza(ch,1); so_=ch.modifiers.new('s','SOLIDIFY'); so_.thickness=.004; objs.append(ch)
        m=manto_ if not isinstance(manto_,tuple) else tecido(manto_); T=manto(v,N,W,G,m); simula(T[:2],[c]+rp,quadros); [_suaviza(o,1) for o in T[:2]]; objs+=T
    _suaviza(c,1); zmin=min((c.matrix_world@x.co).z for x in c.data.vertices) if not rp else min(x.co.z for o in rp+[c] for x in o.data.vertices)
    e=bpy.data.objects.new('pessoa',None); bpy.context.scene.collection.objects.link(e); e.location=(0,0,zmin); bpy.context.view_layer.update()
    for o in objs: o.parent=e; o.matrix_parent_inverse=e.matrix_world.inverted()
    e.location=(0,0,0); ms=[G['wrist.R'],G['wrist.L']]; e['mao']=[*(Vector(J['wrist.R____tail'] if 'wrist.R____tail' in J else J['wrist.R____head']))]; e['zmin']=zmin
    def pt(n): return (G[n]@Vector(J[Bn[n]['head']]))*.1-Vector((0,0,zmin))
    e['pts']={n:tuple(pt(n)) for n in Bn}; return e,G,J
def salva(nome,**k):
    "guarda a pessoa pronta num .blend, para usar em varias cenas"
    bpy.ops.wm.read_factory_settings(use_empty=True); e,G,J=pessoa(**k); pts=dict(e['pts']); c=bpy.data.collections.new('g_'+nome)
    for o in list(bpy.context.scene.collection.objects): c.objects.link(o)
    json.dump({k_:list(v_) for k_,v_ in pts.items()},open(f'gg/{nome}.json','w')); bpy.data.libraries.write(f'gg/{nome}.blend',{c},fake_user=True)
VISTOS=[]      # pontos que precisam aparecer no quadro: (nome, posicao)
def fios(m,q):
    "fio por fio: mechas finas e relevo alongado por cima da textura do cabelo"
    if m.get('fios'): return
    m['fios']=1; t=m.node_tree; n=t.nodes; L=t.links; tc=n.new('ShaderNodeTexCoord'); ms=[]
    for ex,ey,de in((170,3.5,3),(38,1.6,2)):
        mp=n.new('ShaderNodeMapping'); mp.inputs['Scale'].default_value=(ex,ey,1); L.new(tc.outputs['UV'],mp.inputs[0]); no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=1; no.inputs['Detail'].default_value=de; L.new(mp.outputs[0],no.inputs['Vector']); ms.append(no.outputs[0])
    ad=n.new('ShaderNodeMath'); ad.operation='MULTIPLY'; L.new(ms[0],ad.inputs[0]); L.new(ms[1],ad.inputs[1]); r=n.new('ShaderNodeMapRange'); r.inputs[1].default_value=.14; r.inputs[2].default_value=.38; r.inputs[3].default_value=.30; r.inputs[4].default_value=1.55; L.new(ad.outputs[0],r.inputs[0])
    c=q.inputs['Base Color']; mx=n.new('ShaderNodeVectorMath'); mx.operation='SCALE'
    if c.is_linked: L.new(c.links[0].from_socket,mx.inputs[0])
    else: mx.inputs[0].default_value=tuple(c.default_value)[:3]
    L.new(r.outputs[0],mx.inputs['Scale']); L.new(mx.outputs[0],c); bp=n.new('ShaderNodeBump'); bp.inputs['Strength'].default_value=.55; bp.inputs['Distance'].default_value=.003; L.new(ad.outputs[0],bp.inputs['Height']); L.new(bp.outputs[0],q.inputs['Normal']); q.inputs['Roughness'].default_value=.55; q.inputs['Specular IOR Level'].default_value=.22
def traz(nome,loc=(0,0,0),rz=0,s=1.,M=None):
    "coloca a pessoa na cena; devolve a funcao que da a posicao de cada junta no mundo"
    with bpy.data.libraries.load(f'/tmp/mmb/castelo/gg/{nome}.blend') as (a,b_): b_.collections=['g_'+nome]
    e=bpy.data.objects.new(nome,None); e.instance_type='COLLECTION'; e.instance_collection=b_.collections[0]; M=M or Matrix.Translation(loc)@Matrix.Rotation(rz,4,'Z')@Matrix.Scale(s,4); 
    for o in b_.collections[0].objects:        # fosco: cabelo e couro sem brilho de plastico
        for k_ in getattr(o.data,'materials',[]) or []:
            if k_ and k_.name.startswith('fio'): q_=k_.node_tree.nodes['Principled BSDF']; q_.inputs['Roughness'].default_value=.72; q_.inputs['Specular IOR Level'].default_value=.12; fios(k_,q_)
        for k_ in getattr(o.data,'materials',[]) or []:   # pele: menos vermelho nas sombras
            z_=k_.node_tree.nodes.get('Principled BSDF') if k_ and k_.node_tree else None
            if z_ and z_.inputs['Subsurface Weight'].default_value>.1: z_.inputs['Subsurface Weight'].default_value=.12; z_.inputs['Subsurface Radius'].default_value=(1,.55,.38)
        if o.name.startswith('pessoa'): o.location=(0,0,-o.get('zmin',0)) if 0 else o.location
    e.matrix_world=M; bpy.context.scene.collection.objects.link(e); pts=json.load(open(f'/tmp/mmb/castelo/gg/{nome}.json')); pts=pts.get('pts',pts); VISTOS.append((nome+' rosto',M@Vector(pts['head']),nome.startswith('conj'))); return lambda n:M@Vector(pts[n])
