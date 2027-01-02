"""o Patrono: um animal inteiro feito de luz e nevoa. Corpo translucido com contorno aceso, pelo de verdade que se
desmancha no ar atras dele e poeira de luz. Nada de arame: cada fio e fino e quase transparente, sao milhares deles."""
import bpy,math,numpy as np,random; from math import sin,cos,pi; from mathutils import Matrix,Vector,Euler,noise
import bichos
ALT=dict(lontra=(1.05,-40,.0),cervo=(1.42,-40,-.02),terrier=(.96,-40,-.02),lebre=(.98,-28,.0),raposa=(1.04,-28,.02),gato=(1.06,-46,.0),fenix=(.94,-56,.03),corca=(1.22,-42,-.02),cavalo=(1.20,-34,.0),cabra=(1.06,-38,-.02),cisne=(1.00,-32,.0),lince=(1.04,-38,.0),doninha=(1.00,-30,.0),javali=(1.02,-36,-.02))
def _no(t,tipo,op=None,**k):
    n=t.nodes.new('ShaderNode'+tipo)
    if op: n.operation=op
    for a,b in k.items(): n.inputs[int(a[1:])].default_value=b
    return n
def mat_corpo():
    """pele de luz: recebe a luz da lua como um corpo de verdade (volume, musculos, sombras), tem brilho proprio mais forte onde
    ha mais carne e desaparece em nevoa nas pontas; nada de contorno riscado"""
    m=bpy.data.materials.new('pat'); m.use_nodes=True; t=m.node_tree; n=t.nodes; L=t.links.new; n.clear(); o=n.new('ShaderNodeOutputMaterial'); p=n.new('ShaderNodeBsdfPrincipled'); tr=n.new('ShaderNodeBsdfTransparent'); mix=n.new('ShaderNodeMixShader'); tc=n.new('ShaderNodeTexCoord')
    no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=7; no.inputs['Detail'].default_value=9; no.inputs['Distortion'].default_value=1.1; L(tc.outputs['Object'],no.inputs['Vector']); fi=n.new('ShaderNodeTexNoise'); fi.inputs['Scale'].default_value=34; fi.inputs['Detail'].default_value=6; L(tc.outputs['Object'],fi.inputs['Vector'])
    bu=n.new('ShaderNodeBump'); bu.inputs['Strength'].default_value=.8; bu.inputs['Distance'].default_value=.03; so=_no(t,'Math','MULTIPLY_ADD',_1=.35); L(fi.outputs[0],so.inputs[0]); L(no.outputs[0],so.inputs[2]); L(so.outputs[0],bu.inputs['Height']); L(bu.outputs[0],p.inputs['Normal'])
    p.inputs['Base Color'].default_value=(.30,.47,.74,1); p.inputs['Roughness'].default_value=.62; p.inputs['Sheen Weight'].default_value=.35; p.inputs['Sheen Roughness'].default_value=.4; p.inputs['Sheen Tint'].default_value=(.7,.87,1,1)
    cr=n.new('ShaderNodeValToRGB'); cr.color_ramp.elements[0].position=.36; cr.color_ramp.elements[0].color=(.02,.10,.34,1); cr.color_ramp.elements[1].position=.70; cr.color_ramp.elements[1].color=(.45,.72,1,1); L(no.outputs[0],cr.inputs[0]); L(cr.outputs[0],p.inputs['Emission Color']); p.inputs['Emission Strength'].default_value=.22
    lw=_no(t,'LayerWeight',_0=.30); a=n.new('ShaderNodeMapRange'); a.inputs[3].default_value=.93; a.inputs[4].default_value=.35; L(lw.outputs['Facing'],a.inputs[0]); L(a.outputs[0],mix.inputs[0]); L(tr.outputs[0],mix.inputs[1]); L(p.outputs[0],mix.inputs[2]); L(mix.outputs[0],o.inputs[0]); return m
def mat_pena():
    "pena de luz: barbas finas em diagonal, raque clara e ponta que se desfaz"
    m=mat_corpo(); m.name='pat_pena'; t=m.node_tree; n=t.nodes; L=t.links.new; p=n['Principled BSDF']; u=n.new('ShaderNodeUVMap'); u.uv_map='uv'; se=n.new('ShaderNodeSeparateXYZ'); L(u.outputs[0],se.inputs[0]); x=_no(t,'Math','SUBTRACT',_1=.5); L(se.outputs[0],x.inputs[0]); ab=_no(t,'Math','ABSOLUTE'); L(x.outputs[0],ab.inputs[0])
    f=_no(t,'Math','MULTIPLY_ADD',_1=-26.); L(ab.outputs[0],f.inputs[0]); g=_no(t,'Math','MULTIPLY',_1=62.); L(se.outputs[1],g.inputs[0]); L(g.outputs[0],f.inputs[2]); w=_no(t,'Math','SINE'); k=_no(t,'Math','MULTIPLY',_1=5.); L(f.outputs[0],k.inputs[0]); L(k.outputs[0],w.inputs[0]); co=n.new('ShaderNodeMapRange'); co.inputs[1].default_value=-1; co.inputs[3].default_value=.35; co.inputs[4].default_value=1; L(w.outputs[0],co.inputs[0])
    ra=n.new('ShaderNodeMapRange'); ra.inputs[1].default_value=.03; ra.inputs[2].default_value=.07; ra.inputs[3].default_value=1.; ra.inputs[4].default_value=0; L(ab.outputs[0],ra.inputs[0]); so=_no(t,'Math','MAXIMUM'); L(co.outputs[0],so.inputs[0]); L(ra.outputs[0],so.inputs[1]); cr=n.new('ShaderNodeValToRGB'); cr.color_ramp.elements[0].color=(.06,.14,.34,1); cr.color_ramp.elements[1].color=(.80,.92,1,1); L(so.outputs[0],cr.inputs[0]); L(cr.outputs[0],p.inputs['Base Color'])
    bu=next(q for q in n if q.type=='BUMP'); L(so.outputs[0],bu.inputs['Height']); bu.inputs['Distance'].default_value=.004
    mx=next(q for q in n if q.type=='MIX_SHADER'); al=n.new('ShaderNodeMapRange'); al.inputs[1].default_value=.72; al.inputs[2].default_value=1.; al.inputs[3].default_value=.95; al.inputs[4].default_value=.30; L(se.outputs[1],al.inputs[0]); fi=_no(t,'Math','MULTIPLY'); L(al.outputs[0],fi.inputs[0]); c2=n.new('ShaderNodeMapRange'); c2.inputs[1].default_value=.35; c2.inputs[2].default_value=.60; c2.inputs[3].default_value=.55; L(so.outputs[0],c2.inputs[0]); L(c2.outputs[0],fi.inputs[1]); L(fi.outputs[0],mx.inputs[0]); return m
def mat_pelo(al=.55,f=.5,cor=(.50,.68,.92)):
    "fio de pelo de verdade: reflete e deixa passar a luz, com um pouco de brilho proprio, sumindo na ponta"
    m=bpy.data.materials.new('pat_pelo'); m.use_nodes=True; t=m.node_tree; n=t.nodes; L=t.links.new; n.clear(); o=n.new('ShaderNodeOutputMaterial'); d=n.new('ShaderNodeBsdfDiffuse'); d.inputs[0].default_value=(*cor,1); tl=n.new('ShaderNodeBsdfTranslucent'); tl.inputs[0].default_value=(*cor,1); m1=_no(t,'MixShader',_0=.45); L(d.outputs[0],m1.inputs[1]); L(tl.outputs[0],m1.inputs[2]); e=n.new('ShaderNodeEmission'); e.inputs[0].default_value=(.34,.62,1,1); e.inputs[1].default_value=f; ad=n.new('ShaderNodeAddShader'); L(m1.outputs[0],ad.inputs[0]); L(e.outputs[0],ad.inputs[1]); mix=n.new('ShaderNodeMixShader'); tr=n.new('ShaderNodeBsdfTransparent'); hi=n.new('ShaderNodeHairInfo')
    i=n.new('ShaderNodeMapRange'); i.inputs[1].default_value=.35; i.inputs[3].default_value=al; i.inputs[4].default_value=0; L(hi.outputs['Intercept'],i.inputs[0]); rr=n.new('ShaderNodeMapRange'); rr.inputs[3].default_value=.45; L(hi.outputs['Random'],rr.inputs[0]); k=n.new('ShaderNodeMath'); k.operation='MULTIPLY'; L(i.outputs[0],k.inputs[0]); L(rr.outputs[0],k.inputs[1]); L(k.outputs[0],mix.inputs[0]); co=n.new('ShaderNodeValToRGB'); co.color_ramp.elements[0].color=(.16,.28,.52,1); co.color_ramp.elements[1].color=(.93,.98,1,1); tx=n.new('ShaderNodeTexCoord'); nz=n.new('ShaderNodeTexNoise'); nz.inputs['Scale'].default_value=5; nz.inputs['Detail'].default_value=5; L(tx.outputs['Object'],nz.inputs['Vector']); sm=_no(t,'Math','MULTIPLY_ADD',_1=.75); L(hi.outputs['Random'],sm.inputs[0]); s2=_no(t,'Math','MULTIPLY_ADD',_1=1.3,_2=-.52); L(nz.outputs[0],s2.inputs[0]); L(s2.outputs[0],sm.inputs[2]); L(sm.outputs[0],co.inputs[0]); L(co.outputs[0],d.inputs[0]); L(co.outputs[0],tl.inputs[0]); L(tr.outputs[0],mix.inputs[1]); L(ad.outputs[0],mix.inputs[2]); L(mix.outputs[0],o.inputs[0]); return m
def fios(nome,P,R_,mat,ob=None):
    "P: (n,k,3) pontos dos fios, R_: (n,k) raios"
    n,k=P.shape[:2]; d=bpy.data.hair_curves.new(nome); d.add_curves([k]*n); d.position_data.foreach_set('vector',P.reshape(-1).astype(np.float32)); a=d.attributes.get('radius') or d.attributes.new('radius','FLOAT','POINT'); a.data.foreach_set('value',R_.reshape(-1).astype(np.float32)); d.materials.append(mat)
    if ob: v=ob.data; ob.data=d; bpy.data.hair_curves.remove(v); return ob
    ob=bpy.data.objects.new(nome,d); bpy.context.scene.collection.objects.link(ob); return ob
def _dist(B,X):
    D=np.full(len(X),9.)
    for a,b,ra,rb,sy,k in B.p: D=bichos.smin(D,bichos.cone(X,a,b,ra,rb,sy),k)
    return D
def _ruido(X,s,t=0.): 
    "campo suave de vento"
    x,y,z=X[...,0]*s,X[...,1]*s,X[...,2]*s; return np.stack([np.sin(y*2.1+z*1.3+t)+.5*np.sin(z*4.7-x*2+t*1.7),np.sin(x*1.9+z*2.3-t*.8)+.5*np.sin(y*5.1+x*3.1+t),np.sin(x*2.4+y*1.7+t*1.2)+.5*np.sin(x*5.3+y*2.2-t*1.5)],-1)/1.5
def pelo(B,n,comp,t=0.,seed=1,subir=.35,grosso=1.,deita=.30,solto=1.):
    "fios presos ao corpo sempre nos mesmos lugares, penteados para tras"
    r=np.random.default_rng(seed); A=np.array([max(1e-4,np.linalg.norm(np.subtract(b,a)))*(ra+rb)*max(.35,sy) for a,b,ra,rb,sy,_ in B.p]); i=r.choice(len(A),n,p=A/A.sum()); u=r.random(n); an=r.random(n)*2*pi; cm=r.random(n); P0=np.zeros((n,3)); N=np.zeros((n,3)); T_=np.zeros((n,3)); rl=np.zeros(n)
    for k,(a,b,ra,rb,sy,_) in enumerate(B.p):
        s=i==k
        if not s.any(): continue
        a,b=np.array(a),np.array(b); d=(b-a)/max(1e-6,np.linalg.norm(b-a)); e1=np.cross(d,[0,1,0]); e1=e1/max(1e-6,np.linalg.norm(e1)) if np.linalg.norm(e1)>1e-3 else np.array([1.,0,0]); e2=np.cross(d,e1); q=np.cos(an[s])[:,None]*e1+np.sin(an[s])[:,None]*e2; q[:,1]*=sy; rr=ra+(rb-ra)*u[s]; P0[s]=a+(b-a)*u[s][:,None]+q*rr[:,None]; N[s]=q/np.linalg.norm(q,axis=1)[:,None]; rl[s]=rr; 
        T_[s]=d if d[0]*-1+d[2]*-.6>0 else -d
    F=_dist(B,P0); v=F>-np.maximum(.012,rl*.85); P0=P0.copy()
    for _ in range(5): P0[v]-=N[v]*F[v][:,None]; F[v]=_dist(B,P0[v])
    v&=F>-.01; P0,N,T_,rl,cm=P0[v],N[v],T_[v],rl[v],cm[v]; n=len(P0); L=comp*(.35+.9*cm**2)*np.clip(rl/.10,.22,1.25); K_=7
    if getattr(B,'foc',None) is not None and solto<.5: E_,Lc=B.foc; q=np.linalg.norm((P0-E_*np.array([1,0,1]))*np.array([1,.5,1]),axis=1)/Lc; L=L*np.clip((q-.55)/1.2,.16 if comp<.2 else .3,1)
    K_=7; P=np.zeros((n,K_,3)); P[:,0]=P0+N*.002; x=P0.copy(); dr=T_*1.0+N*deita
    for k in range(1,K_):
        w=k/(K_-1); dr=dr*.80+(np.array([-1.,0,.10*subir])*(.10+.9*w)*solto+_ruido(x,2.3,t)*.45*w*max(.3,solto))*.55; dr/=np.linalg.norm(dr,axis=1)[:,None]; x=x+dr*(L/(K_-1))[:,None]; P[:,k]=x
    R_=(.0016*grosso*(.5+cm))[:,None]*np.linspace(1,.25,K_)[None]; return P,R_
def crina(B,t=0.,seed=4):
    PP=[]; r=np.random.default_rng(seed)
    for a,b,L,n in B.crina:
        a,b=np.array(a),np.array(b); u=r.random(n); c=r.random(n); x=a+(b-a)*u[:,None]+r.normal(0,.012,(n,3)); dr=np.tile(np.array([-.35,0,.55 if a[2]>1.9 and L<.3 else .30]),(n,1))+r.normal(0,.22,(n,3)); P=np.zeros((n,9,3)); P[:,0]=x
        if L<.20: dr+=np.array([.3,0,-1.1])
        for k in range(1,9): w=k/8; dr=dr*.82+(np.array([-1.,0,-.18] if L>=.20 else [-.15,0,-1.])*.55+_ruido(x,1.9,t)*.42*w)*.5; dr/=np.linalg.norm(dr,axis=1)[:,None]; x=x+dr*(L*(.45+.65*c)/8)[:,None]; P[:,k]=x
        PP.append(P)
    return PP
def pena(V,F,o,d,n,L,w,cur=.15):
    "uma pena larga, com ponta arredondada e levemente curvada"
    o,d,n=Vector(o),Vector(d).normalized(),Vector(n).normalized(); s=d.cross(n).normalized(); i=len(V); K_=9
    for k in range(K_): u=k/(K_-1); g=w*(.35+1.1*u)*(1-u**5)**.6 if u<1 else 0; c=o+d*L*u-n*cur*L*u*u; V+= [c-s*g,c+n*w*.10,c+s*g]
    for k in range(K_-1): a=i+k*3; F+=[(a,a+1,a+4,a+3),(a+1,a+2,a+5,a+4)]
def asas(nome,f=0.):
    "asas: braco dobrado e tres fileiras de penas abertas em leque"
    V=[];F=[]; cis=nome=='cisne'; ab=sin(f)*(.16 if cis else .42)
    for s in(1,-1):
        if cis: O=[Vector((.18,.13*s,.28)),Vector((.08,.24*s,.46+ab*.2)),Vector((-.10,.28*s,.58+ab*.3)),Vector((-.24,.26*s,.60+ab*.3))]; esc=.62
        else: O=[Vector((.10,.07*s,.08)),Vector((.10,.28*s,.20+.24*ab)),Vector((.16,.58*s,.24+.55*ab)),Vector((.08,.84*s,.28+.75*ab))]; esc=1.
        def em(u): x=u*3; k=min(2,int(x)); return O[k].lerp(O[k+1],x-k)
        for lin,(m,La,w) in enumerate(((20,.46,.044),(17,.28,.040),(15,.16,.034))):
            for j in range(m):
                u=(j+.5)/m; p=em(u); 
                if cis: d=Vector((-1,.10*s+.10*s*u,-.28+.55*u)); nn=Vector((0,s,.5))
                else: a=u**1.6; d=Vector((-1+.75*a,s*(.12+1.05*a),-.22+.62*a+.3*ab*a)); nn=Vector((-.1,-.2*s,1))
                pena(V,F,p+Vector((0,0,.006*lin)),d,nn,La*esc*(.62+.55*sin(pi*(.15+.75*u)))*(1+.25*u),w*esc*1.15,.14)
        for j in range(3): 
            for k in range(8): a=O[j].lerp(O[j+1],k/8); pena(V,F,a+Vector((.015,0,0)),(-1,.25*s,.1),(0,.3*s,1),.10*esc+.02,.020,.2)
    if cis:
        for j in range(9): pena(V,F,(-.36,(j-4)*.02,.25),(-1,(j-4)*.07,.30),(0,0,1),.20,.024,.1)
    else:
        for j in range(11): q=(j-5)/5; pena(V,F,(-.22,q*.04,0),(-1,q*.34+.08*sin(f*.5+j),-.10-.10*abs(q)),(0,0,1),.72-.20*abs(q),.046,.22+.08*sin(f*.7+j))
        for j in range(5): pena(V,F,(.35,0,.325),(-1,(j-2)*.12,.75-.10*j),(0,1,.1),.11,.009,.3)
    return V,F
PELO=dict(cervo=.34,corca=.32,cavalo=.24,cabra=.85,javali=.80,lince=.85,raposa=.95,lontra=.34,gato=.70,terrier=.62,lebre=.75,doninha=.60,fenix=.55,cisne=.45)
def cria(nome,pos,t=0.,fase=None,forca=0.,obs=None,res=250,denso=1.):
    """monta (ou refaz, para o filme) o animal e devolve os objetos. pos = centro do animal na cena"""
    bichos.FASE[:]=[fase,forca]; B=bichos.TODOS[nome](); bichos.FASE[:]=[None,0.]; tam,gi,dz=ALT[nome]; V,T_,N=B.malha(res); g=getattr(B,'gira',0)
    av=asas(nome,(fase or 0.)*forca+(1-forca)*.5) if getattr(B,'ave',False) else None
    if not hasattr(cria,'c') or cria.c[0]!=nome:
        W=np.concatenate([V]+([np.array([tuple(v) for v in av[0]])] if av else [])); cria.c=(nome,(W.min(0)+W.max(0))/2,tam/max(W.max(0)[0]-W.min(0)[0],(W.max(0)[2]-W.min(0)[2])*1.12))
    _,cen,es=cria.c; M=Matrix.Translation(Vector(pos)+Vector((0,0,dz)))@Matrix.Rotation(math.radians(gi),4,'Z')@Matrix.Rotation(-g,4,'Y')@Matrix.Scale(es,4)@Matrix.Translation(-Vector(cen)); q=.35/es if es<1 else .35
    me=bpy.data.meshes.new('pat'); me.from_pydata(V.tolist(),[],T_[:,::-1].tolist()); me.shade_smooth(); 
    H=1/es; area=sum((np.linalg.norm(np.subtract(b,a))+ra)*(ra+rb) for a,b,ra,rb,_,_ in B.p)*es*es; denso*=min(1.15,max(.22,area/.62)); cria.area=round(area,2); P,R_=pelo(B,int(95000*denso),.085*H*PELO[nome],t,grosso=.60*H,deita=.42,solto=.10); C=crina(B,t)
    P2,R2=pelo(B,int(5200*denso),.42*H,t,seed=9,subir=1.2,grosso=.42*H)
    dados=[('corpo',me),('pelo',(P,R_)),('veu',(P2,R2))]+([('crina',(np.concatenate(C),np.concatenate([np.full(c.shape[:2],.0017*H)*np.linspace(1,.3,9)[None] for c in C])))] if C else [])
    if av: mp=bpy.data.meshes.new('patp'); mp.from_pydata([tuple(v) for v in av[0]],[],av[1]); mp.shade_smooth(); uv=mp.uv_layers.new(name='uv'); ix=np.empty(len(mp.loops),np.int32); mp.loops.foreach_get('vertex_index',ix); ix=ix%27; uv.data.foreach_set('uv',np.stack([(ix%3)/2,(ix//3)/8],-1).astype(np.float32).ravel()); dados.append(('penas',mp))
    if getattr(B,'bigode',None):
        x,y,z=B.bigode; w=[]; r=random.Random(3)
        for s in(1,-1):
            for k in range(7): d=Vector((.15-.06*k*.3,s*(.75+.1*k),.22*(k-3)*.35)).normalized(); w.append([tuple(Vector((x,y*s,z+.003*(k-3)))+d*.11*u-Vector((0,0,.02*u*u))) for u in np.linspace(0,1,7)])
        w=np.array(w); dados.append(('bigode',(w,np.full(w.shape[:2],.0011*H)*np.linspace(1,.3,7)[None])))
    if obs is None:
        mc=mat_corpo(); mp_=mat_pelo(1.,.13); mv=mat_pelo(.20,.9); mb=mat_pelo(.9,.8); obs={}
        for k,d in dados:
            if isinstance(d,tuple): obs[k]=fios('pat_'+k,*d,{'veu':mv,'bigode':mb}.get(k,mp_))
            else: o=bpy.data.objects.new('pat_'+k,d); bpy.context.scene.collection.objects.link(o); d.materials.append(mat_pena() if k=='penas' else mc); obs[k]=o
        olho=bpy.data.materials.new('pat_olho'); olho.use_nodes=True; nn=olho.node_tree.nodes; nn.clear(); oo=nn.new('ShaderNodeOutputMaterial'); ee=nn.new('ShaderNodeEmission'); ee.inputs[0].default_value=(.75,.92,1,1); ee.inputs[1].default_value=1.1; olho.node_tree.links.new(ee.outputs[0],oo.inputs[0])
        for i,(x,y,z) in enumerate(B.olhos):
            for s in(1,-1):
                bpy.ops.mesh.primitive_uv_sphere_add(radius=.011*max(.9,.55*H if nome not in('cavalo','cervo','corca','cabra') else 1.15),location=(0,0,0)); o=bpy.context.object; o.name=f'pat_olho{i}{s}'; o.data.materials.append(olho); o.data.shade_smooth(); obs[o.name]=o; o['c']=(x,y*s,z)
    else:
        for k,d in dados:
            if isinstance(d,tuple): fios('pat_'+k,*d,obs[k].data.materials[0],obs[k])
            else: v=obs[k].data; d.materials.append(v.materials[0]); obs[k].data=d; bpy.data.meshes.remove(v)
    for k,o in obs.items(): o.matrix_world=M@Matrix.Translation(Vector(o['c'])) if 'c' in o else M
    return obs,M
if __name__=='__main__':
    import sys; from real import *; import real
    nomes=sys.argv[1:] or list(bichos.TODOS)
    for n in nomes:
        s=reset(600,600,100,24); s.render.threads=2
        if hasattr(cria,'c'): del cria.c
        cria(n,(0,0,0)); c=bpy.data.cameras.new('c'); c.lens=50; o=bpy.data.objects.new('c',c); o.matrix_world=Matrix.Translation((0,-2.6,.25))@Matrix.Rotation(pi/2-.09,4,'X'); s.collection.objects.link(o); s.camera=o; world((.02,.04,.10),.5); area((1.6,-1.2,2.2),(0,0,0),(.62,.80,1),34,.28); area((-1.6,1.4,1.6),(0,0,0),(.45,.68,1),110,.45); area((1.2,1.6,-.2),(0,0,0),(.25,.5,1),10,.6); s.render.filepath=f'/tmp/mmb/castelo/pa/{n}.png'; s.render.film_transparent=False; bpy.ops.render.render(write_still=True); print('ok',n,cria.area,flush=True)
