"""Atuacao: a pessoa se mexe osso por osso e a roupa cai como tecido. uso: atua.py nomes...
Guarda gg/at_<nome>.blend (a pessoa) e gg/at_<nome>.npz (o movimento, 24 posicoes por segundo)."""
import sys; NOMES=sys.argv[1:]; sys.argv=['x']
import gente as P, numpy as np, bpy, math, re, random, time
from mathutils import Matrix,Vector,Euler,Quaternion
FPS=24; import os; TESTE=bool(os.environ.get('TESTE'))
def ossos(v,pose_,expr=None,forca=1.,extra={},mira={},punho=None):
    B=P.b(v); sk,_=P.esqueleto(); J={k:B[i].mean(0) for k,i in sk['joints'].items()}; R=P.bvh(pose_); G={}; Bn=sk['bones']; fx=P.expressao(expr,forca) if expr else {}
    for n in P.ordem(Bn):
        h=Vector(J[Bn[n]['head']]); r=R.get(n,Matrix.Identity(3)).copy()
        if n in fx: r=fx[n]@r
        if n in extra: r=Euler([math.radians(a) for a in extra[n]],'XYZ').to_matrix()@r
        M=Matrix.Translation(h)@r.to_4x4()@Matrix.Translation(-h); p=Bn[n]['parent']; G[n]=(G[p]@M) if p else M
        if n in mira:
            fim={'upperarm01':'lowerarm01','lowerarm01':'wrist','wrist':'finger3-1'}.get(n[:-2]); k_=Vector(J[fim+n[-2:]+'____head']) if fim else Vector(J[Bn[n]['tail']]); a=G[n]@h; d=(G[n]@k_)-a; Q=d.rotation_difference(Vector(mira[n])).to_matrix().to_4x4(); G[n]=Matrix.Translation(a)@Q@Matrix.Translation(-a)@G[n]
        m_=re.match(r'finger([1-5])-([123])\.([LR])',n)
        if m_ and punho and m_[3] in punho:      # a mao fecha de verdade em volta da varinha
            sd=m_[3]; w_=Vector(J[f'wrist.{sd}____head']); pn=(Vector(J[f'finger2-1.{sd}____head'])-w_).cross(Vector(J[f'finger5-1.{sd}____head'])-w_).normalized()*(1 if sd=='L' else -1); df=(Vector(J[Bn[n]['tail']])-h).normalized(); ax=df.cross(pn); gr=punho[sd]*(.45 if m_[1]=='1' else 1)*(1 if m_[2]!='1' else .85); G[n]=G[p]@Matrix.Translation(h)@Matrix.Rotation(math.radians(gr),4,ax)@Matrix.Translation(-h)@M
    L={n:((G[Bn[n]['parent']].inverted()@G[n]) if Bn[n]['parent'] else G[n]).to_3x3().to_quaternion() for n in Bn}
    return L,J,Bn
def monta(L,J,Bn,treme=None):
    G={}
    for n in P.ordem(Bn):
        h=Vector(J[Bn[n]['head']]); q=L[n]
        if treme and n in treme: q=treme[n]@q
        M=Matrix.Translation(h)@q.to_matrix().to_4x4()@Matrix.Translation(-h); p=Bn[n]['parent']; G[n]=(G[p]@M) if p else M
    return G
sm=lambda u:max(0,min(1,u))**2*(3-2*max(0,min(1,u)))
LAG=(('finger',.09),('wrist',.07),('lowerarm',.035),('head',.05),('neck',.03),('spine04',.0),('spine02',.02))      # a mao chega depois do braco, a cabeca depois do tronco
def atraso(n): return next((v for k,v in LAG if n.startswith(k)),0.)
def vivo(t,a,k=0.,mao=1.):
    "respiracao e o pequeno balanco que todo corpo tem, mesmo parado"
    if a<=0: return {}
    q=lambda x,y,z:Euler([math.radians(v*a) for v in(x,y,z)]).to_quaternion(); s_=lambda f,p:math.sin(t*f+p+k)
    return {'spine02':q(1.5*s_(1.9,0),.7*s_(.9,1),1.1*s_(.8,2)),'spine04':q(.5*s_(1.9,.4),.7*s_(.7,2),0),'neck01':q(1.1*s_(1.2,1),.9*s_(.9,3),1.8*s_(.75,.5)),'head':q(1.0*s_(1.5,2),.8*s_(1.1,.3),1.5*s_(.95,4)),'upperarm01.L':q(1.8*s_(1.9,.6),0,1.5*s_(.9,1.2)),'lowerarm01.L':q(2.6*s_(1.3,2.1),0,0),'upperarm01.R':q(1.8*mao*s_(1.9,.5),0,1.5*mao*s_(.85,2.2)),'lowerarm01.R':q(2.6*mao*s_(1.2,1.1),0,0)}
def grava(nome,corpo,chaves,dur,tremor=None,quadros0=16,rig=1.,ref=1.2,passo=2,vida=lambda t:1.,mao=1.,semente=0.,moc=None,peso=None):
    """chaves: [(t, dict(mira,expr,extra), raiz=(rx,ry,rz,dx,dy,ar), suave)] ; t em segundos desde o inicio"""
    T0=time.time(); bpy.ops.wm.read_factory_settings(use_empty=True); REC=[]; d0=P.deforma; m0=P.malha; ap=P._aplica; sim=P.simula
    ult=[None,False,None]; CORPO=[None]
    def df(v,W,N,G):
        ult[0]=(np.array(v),np.array(W))
        if CORPO[0] is None: CORPO[0]=ult[0]
        if ult[1]: ult[2]=ult[0]; ult[1]=False
        return d0(v,W,N,G)
    def ml(n,co,F,*a,**k):
        o=m0(n,co,F,*a,**k); u=ult[0]; us=np.array(list(o['us']))
        if n=='corpo': u=CORPO[0]
        if u is not None and n not in('tunica','saia','faixa','gola') : REC.append((o,u[0],u[1],us))
        ult[0]=None; ult[1]=(n=='tunica'); return o
    alta={}
    def apl(o):       # a tunica ganha malha fina; guarda como refazer a malha fina a partir da grossa
        alta[o.name]=(ult[2],o.data.copy()); ap(o)
    P.deforma,P.malha,P._aplica,P.simula=df,ml,apl,lambda *a,**k:None
    k0=dict(corpo); k0.update(chaves[0][1]); e,G0,Jp=P.pessoa(**k0); P.deforma,P.malha,P._aplica,P.simula=d0,m0,ap,sim
    v=P.corpo(corpo.get('sexo','male'),corpo.get('idade','young'),corpo.get('etnia','caucasian'),'averagemuscle','averageweight',{}); N,_=P.pesos(len(v))
    obs=[o for o in bpy.context.scene.objects if o.type=='MESH']
    for o in obs: o.parent=None; o.matrix_world=Matrix.Identity(4)
    bpy.data.objects.remove(e); ob={o.name.split('.')[0]:o for o in obs}; top,sai,fai,gol=(ob[k] for k in('tunica','saia','faixa','gola'))
    KL=[]
    for t,d,r,*s in chaves:
        kk={k:d[k] for k in('mira','expr','extra','forca') if k in d}; kk['punho']=d.get('punho',corpo.get('punho')); kk['pose_']=d.get('pose_',corpo.get('pose_','standing02')); L,J,Bn=ossos(v,**kk); KL.append((t,L,r,s[0] if s else sm))
    ORD=list(P.ordem(Bn))
    def estado(t):
        def onde(t):
            t=max(t,KL[0][0]); i=max(k for k in range(len(KL)) if KL[k][0]<=t+1e-6)
            return (i,i,0) if i==len(KL)-1 else (i,i+1,KL[i+1][3]((t-KL[i][0])/(KL[i+1][0]-KL[i][0])))
        L={}; W={d:onde(t-d) for d in {atraso(n) for n in KL[0][1]}}
        for n in KL[0][1]: a,b,u=W[atraso(n)]; L[n]=KL[a][1][n].slerp(KL[b][1][n],u)
        a,b,u=onde(t); R_=tuple(x+(y-x)*u for x,y in zip(KL[a][2],KL[b][2]))
        if moc: L,R_=moc.estado(t,L,J,Bn,ORD,peso)
        for n,q in vivo(t,vida(t),semente,mao).items(): L[n]=q@L[n]
        return L,R_
    nf=int(dur*FPS)+1; fr=min(nf-1,int(ref*FPS)); MAO=[]; RA=[]; PE=[]; rest={}; corp=ob['corpo']; rigid={fai.name:('spine05',G0['spine05'].inverted()),sai.name:('spine05',G0['spine05'].inverted()),gol.name:('neck01',G0['neck01'].inverted())}
    base={o.name:np.array([x.co[:] for x in o.data.vertices]) for o in obs}; seq={o.name:[] for o in obs}; baixa=alta[top.name]; top.data=baixa[1]; top.modifiers.clear(); nz=random.Random(3); fa={}
    z=P.npz('3dobjs/base.npz'); g_=P.grupos(z); ft=z['fvert'][z['group']==g_.index('helper-tights')]; rb=P.b(v); W0=P.pesos(len(v))[1]; us_=sorted({int(i) for f in ft for i in f}); cv=m0('colide',rb*.1,ft); REC.append((cv,rb[us_],W0[us_],None)); base[cv.name]=rb[us_]; seq[cv.name]=[]
    iB=[i for i,n in enumerate(N) if any(k in n for k in('arm','wrist','finger','metacarpal','hand'))]; pb=W0[:,iB].sum(1) if getattr(W0,'ndim',0)==2 and W0.shape[1]==len(N) else None; assert pb is not None,(type(W0),getattr(W0,'shape',None),len(N))
    ft=np.array([f for f in ft if min(pb[i] for i in f)>.6]); usb=sorted({int(i) for f in ft for i in f}); bpy.data.objects.remove(cv); REC.pop(); cv=m0('colide',rb*.1,ft); REC.append((cv,rb[usb],W0[usb],None)); base[cv.name]=rb[usb]; seq[cv.name]=[]; ft=z['fvert'][z['group']==g_.index('helper-tights')]; ft2=np.array([f for f in ft if max(pb[i] for i in f)<.25]); us2=sorted({int(i) for f in ft2 for i in f}); cv2=m0('colide2',rb*.1,ft2); REC.append((cv2,rb[us2],W0[us2],None)); base[cv2.name]=rb[us2]; seq[cv2.name]=[]      # a saia nao se prende nas maos
    for f in range(nf):
        t=f/FPS; L,r=estado(t); G=monta(L,J,Bn,tremor(t) if tremor else None); X=Matrix.Translation((r[3],r[4],0))@Matrix.Rotation(r[2],4,'Z')@Matrix.Rotation(r[1],4,'Y')@Matrix.Rotation(r[0],4,'X'); Q={}
        def apx(c): A=np.array(X); return c@A[:3,:3].T+A[:3,3]
        for o,vv,W,us in REC: c=d0(vv,W,N,G)*.1; Q[o.name]=apx(c if us is None else c[us])
        for n,(b_,inv) in rigid.items(): A=np.array(G[b_]@inv); c=base[n]*10; Q[n]=apx((c@A[:3,:3].T+A[:3,3])*.1)
        c=d0(*baixa[0],N,G)*.1; Q[top.name]=apx(c)
        if f==fr: PT={n:np.array(X@((G[n]@Vector(J[Bn[n]['head']]))*.1)) for n in Bn}
        zm=min(Q[o.name][:,2].min() for o,*_ in REC)+.0
        if f==fr: PT={n:(p-np.array((0,0,zm-r[5]-.004))).tolist() for n,p in PT.items()}
        for n in Q: Q[n]=Q[n]-np.array((0,0,zm-r[5]-.004)); seq[n].append(Q[n])
        Z_=Matrix.Translation((0,0,-(zm-r[5]-.004))); E_=Matrix.Scale(.1,4); MAO.append(np.array(Z_@X@E_@G['wrist.R']@E_.inverted())); RA.append(np.array(Z_@X)); PE.append(np.array(Z_@X@((G['foot.R']@Vector(J[Bn['foot.R']['head']]))*.1)))
    print(nome,'ossos',round(time.time()-T0),flush=True)
    if TESTE:
        for o,vv,W,us in REC:
            if o in(cv,cv2): continue
            b_=base[o.name]; q=seq[o.name][0]; d=q-b_; d=d-np.median(d,0); m=np.abs(d).max(1); print('dif',o.name,len(b_),round(float(m.max()),3),int((m>.02).sum()))
        d=seq[top.name][0]-np.array([x.co[:] for x in top.data.vertices]); print('tunica',np.abs(d-np.median(d,0)).max())
        for n in N:
            if n not in G0: continue
            A=np.array(G0[n]); B_=np.array(monta(KL[0][1],J,Bn)[n])
            if np.abs(A-B_).max()>.02: print('osso',n,np.abs(A-B_).max().round(3)); break
        return
    pano=[top,sai]; cols=[cv,cv2]
    s=bpy.context.scene; s.render.fps=FPS; s.frame_start=1; s.frame_end=nf+quadros0
    for o in pano+cols:
        o.modifiers.clear(); o.data.vertices.foreach_set('co',seq[o.name][0].astype('f4').ravel()); o.shape_key_add(name='b',from_mix=False)
        for f in range(1,nf): k=o.shape_key_add(name=f'k{f}',from_mix=False); k.data.foreach_set('co',seq[o.name][f].astype('f4').ravel())
        K_=o.data.shape_keys; K_.use_relative=False; f0=K_.key_blocks[0].frame; f1=K_.key_blocks[-1].frame; [setattr(b,'interpolation','KEY_LINEAR') for b in K_.key_blocks]; dr=K_.driver_add('eval_time').driver; dr.expression=f'{f0}+max(0,min(1,(frame-1-{quadros0})/{nf-1}))*{f1-f0}'
    bW=baixa[0][1][:,iB].sum(1); fW=baixa[0][1][:,[i for i,n in enumerate(N) if any(k in n for k in('lowerarm','wrist','finger','metacarpal'))]].sum(1); g_p=top.vertex_groups['pin']      # so as mangas ficam soltas; o tronco acompanha o corpo
    for i in range(len(bW)):
        g_p.add([i],float(max(0,min(1,.95-1.1*fW[i]))),'REPLACE')
    for o in cols: o.modifiers.new('c','COLLISION'); o.collision.thickness_outer=.008; o.collision.cloth_friction=14
    bpy.ops.mesh.primitive_plane_add(size=12); pl=bpy.context.object; pl.modifiers.new('c','COLLISION'); pl.collision.thickness_outer=.004; pl.collision.cloth_friction=30
    cs=bpy.data.collections.new('so_pernas'); s.collection.children.link(cs); cs.objects.link(cv2); cs.objects.link(pl); ct=bpy.data.collections.new('corpo_todo'); s.collection.children.link(ct); ct.objects.link(cv); ct.objects.link(pl)
    for o in pano:
        m=o.modifiers.new('cloth','CLOTH'); m.collision_settings.collection=cs if o is sai else ct; k=m.settings; k.quality=6; k.mass=.35; k.air_damping=1.5; k.tension_stiffness=18; k.compression_stiffness=18; k.shear_stiffness=8; k.bending_stiffness=.6; k.vertex_group_mass='pin'; k.pin_stiffness=1; m.collision_settings.distance_min=.006; m.collision_settings.collision_quality=2; m.collision_settings.use_self_collision=False; m.point_cache.frame_end=nf+quadros0
    for f in range(1,nf+quadros0+1):
        s.frame_set(f)
        if f%10==2: print(nome,'quadro',f,round(time.time()-T0),flush=True)
        if f<=quadros0: continue
        dg=bpy.context.evaluated_depsgraph_get()
        for o in pano: me=o.evaluated_get(dg).data; q=np.empty(len(me.vertices)*3,'f4'); me.vertices.foreach_get('co',q); seq[o.name][f-quadros0-1]=q.reshape(-1,3)
    print(nome,'tecido',round(time.time()-T0),flush=True); S={}
    for o in obs:
        if 'suit' in o.name: o.data.materials.clear(); o.data.materials.append(top.data.materials[0])      # por baixo, a mesma cor da tunica
        o.modifiers.clear()
        if o.data.shape_keys: o.shape_key_clear()
        A=np.array(seq[o.name]); o.data.vertices.foreach_set('co',A[0].astype('f4').ravel()); o.data.update()
        if o in(corp,top,sai,gol): P._suaviza(o,2 if o is top else 1)
        o['at']=o.name; B_=np.round(A[::passo]/5*16384).astype('i4'); S[o.name]=np.concatenate([B_[:1],np.diff(B_,axis=0)]).astype('i2')
    bpy.data.objects.remove(pl); bpy.data.objects.remove(cv); bpy.data.objects.remove(cv2); np.savez_compressed(f'gg/at_{nome}.npz',_fps=FPS/passo,_ref=fr,_mao=np.array(MAO),_raiz=np.array(RA),_pe=np.array(PE),**S)
    c=bpy.data.collections.new('g_at_'+nome); [c.objects.link(o) for o in obs]; bpy.data.libraries.write(f'gg/at_{nome}.blend',{c},fake_user=True,compress=True)
    import json; json.dump({'dur':dur,'pts':PT},open(f'gg/at_{nome}.json','w')); print(nome,'ok',nf,round(time.time()-T0),flush=True)
# ------- direcoes: bracos, pernas
def br(rs,ri,ls,li): return {'upperarm01.R':rs,'lowerarm01.R':ri,'upperarm01.L':ls,'lowerarm01.L':li}
def pe(rs,ri,ls,li): return {'upperleg01.R':rs,'lowerleg01.R':ri,'upperleg01.L':ls,'lowerleg01.L':li}
RETO=pe((-.05,0,-1),(-.02,0,-1),(.05,0,-1),(.02,0,-1)); PI=math.pi
cai=lambda u:max(0,min(1,u))**2.1          # queda que acelera
mola=lambda u:1-math.exp(-4*max(0,u))*math.cos(5*max(0,u))
HOMEM=dict(pele='young_lightskinned_male_diffuse',cabelo='short02',corcab=(.16,.09,.04),pose_='standing02')
LARGADO=br((-.85,.12,-.52),(-.75,.14,-.66),(.80,.14,.25),(.72,.12,.69)); PSOL=pe((-.16,-.10,-1),(-.10,.06,-1),(.20,-.30,-.95),(.02,.34,-.92))
A={}
# Avada: o raio verde bate no peito, a forca some na hora e o corpo cai sem vida
MED=br((-.25,-.75,-.55),(.05,-.90,.35),(.28,-.70,-.60),(-.05,-.92,.30))
A['avada']=(dict(HOMEM,manto_=(.055,.022,.05),corcab=(.10,.055,.03),cabelo='short02'),[
 (0,dict(mira=dict(MED,**RETO),expr='fear01'),(0,0,0,0,0,0)),
 (.55,dict(mira=dict(br((-.60,-.45,.45),(-.40,-.60,.65),(.62,-.45,.40),(.42,-.55,.70)),**pe((-.07,-.12,-1),(-.03,.16,-1),(.07,-.18,-1),(.03,.24,-1))),expr='surprise01',extra={'neck01':(-16,0,0),'spine02':(-10,0,0)}),(-.14,0,0,0,.05,0),lambda u:sm(u)),
 (.95,dict(mira=dict(br((-.70,-.20,-.10),(-.55,-.50,.20),(.72,-.25,0),(.60,-.45,.35)),**pe((-.12,-.55,-.82),(-.04,.45,-.90),(.14,-.70,-.70),(.05,.50,-.86))),expr='sleep01',extra={'neck01':(-22,6,0),'spine02':(-8,0,0)}),(-.62,.03,0,0,.16,0),cai),
 (1.32,dict(mira=dict(LARGADO,**PSOL),expr='sleep01',extra={'neck01':(-4,0,24),'head':(0,0,14)}),(-PI/2,0,0,0,.22,0),cai),
 (1.44,dict(mira=dict(LARGADO,**PSOL),expr='sleep01',extra={'neck01':(8,0,28),'head':(0,0,18)}),(-PI/2+.05,0,0,0,.22,.0),sm),
 (1.62,dict(mira=dict(LARGADO,**PSOL),expr='sleep01',extra={'neck01':(-4,0,34),'head':(0,0,22)}),(-PI/2,0,0,0,.22,0),sm)],3.3,None)
# Crucio: arqueia de dor, cai de joelhos, dobra e se contorce no chao
JOE=pe((-.20,-.18,-1),(-.14,.98,-.14),(.20,-.10,-1),(.14,.98,-.14)); dor='effort03'
def tremD(t):
    a=max(0,min(1,(t-.15)/.2)); q=lambda f,k,g:Euler((math.radians(g)*a*math.sin(t*f+k),math.radians(g*.7)*a*math.sin(t*f*.83+k*2),math.radians(g*.8)*a*math.sin(t*f*1.13+k*3))).to_quaternion()
    return {'spine04':q(11,0,3.5),'spine02':q(14,1,3.5),'neck01':q(17,2,5),'head':q(13,4,6),'upperarm01.R':q(19,1,4),'upperarm01.L':q(18,5,4),'lowerarm01.R':q(23,2,5),'lowerarm01.L':q(21,3,5)}
A['crucio']=(dict(HOMEM,manto_=(.035,.045,.075),cabelo='short04',corcab=(.05,.03,.02)),[
 (0,dict(mira=dict(MED,**RETO),expr='fear02'),(0,0,0,0,0,0)),
 (.50,dict(mira=dict(br((-.75,.25,-.55),(-.55,-.35,.40),(.75,.25,-.55),(.55,-.35,.40)),**pe((-.07,.04,-1),(-.02,.14,-1),(.07,.04,-1),(.02,.14,-1))),expr=dor,forca=1.3,extra={'neck01':(-30,0,0),'spine02':(-16,0,0),'spine04':(-10,0,0)}),(-.06,0,0,0,.04,0),sm),
 (1.05,dict(mira=dict(br((-.70,.05,-.55),(-.10,-.70,.50),(.70,.05,-.55),(.10,-.70,.50)),**JOE),expr=dor,forca=1.3,extra={'neck01':(-26,8,0),'spine02':(-14,0,0),'spine04':(-8,0,0)}),(0,0,0,0,.04,0),cai),
 (1.75,dict(mira=dict(br((-.30,-.45,-.80),(.75,-.60,-.05),(.30,-.45,-.80),(-.75,-.60,.05)),**JOE),expr='cry01',forca=1.3,extra={'neck01':(20,0,10),'spine02':(24,0,6),'spine04':(22,0,0)}),(.10,0,0,0,.02,0),sm),
 (2.40,dict(mira=dict(br((-.60,-.20,-.55),(-.20,-.80,.55),(.55,-.25,-.60),(.15,-.85,.50)),**JOE),expr=dor,forca=1.3,extra={'neck01':(-28,-12,0),'spine02':(-14,0,-8),'spine04':(-6,0,0)}),(0,.05,0,0,.04,0),sm),
 (3.20,dict(mira=dict(br((-.35,-.50,-.70),(.65,-.70,.10),(.35,-.50,-.70),(-.65,-.70,.20)),**JOE),expr=dor,forca=1.3,extra={'neck01':(-6,0,12),'spine02':(10,0,4),'spine04':(14,0,0)}),(.05,0,0,0,.02,0),sm)],3.3,tremD)
LADO=br((-.16,.02,-1),(.03,-.04,-1),(.16,.02,-1),(-.03,-.04,-1)); JUNTO=pe((.03,0,-1),(0,0,-1),(-.03,0,-1),(0,0,-1))
# Petrificus: bracos e pernas se colam de uma vez e o corpo, duro como uma tabua, tomba para tras
rig=dict(mira=dict(LADO,**JUNTO),expr='fear03',extra={'neck01':(-3,0,0)})
A['petrificus']=(dict(HOMEM,manto_=(.05,.045,.075),cabelo='short04',corcab=(.05,.03,.02)),[
 (0,dict(mira=dict(MED,**RETO),expr='fear01'),(0,0,0,0,0,0)),(.16,rig,(0,0,0,0,0,0),sm),(.55,rig,(-.05,0,0,0,0,0),sm),
 (1.45,rig,(-PI/2,0,0,0,0,0),lambda u:max(0,min(1,u))**2.8),(1.55,rig,(-PI/2+.07,0,0,0,0,0),sm),(1.67,rig,(-PI/2,0,0,0,0,0),sm)],3.3,None)
# Estupefaca: o jato vermelho joga a pessoa para tras e ela fica desacordada
VOA_=br((-.55,-.80,.10),(-.25,-.92,.28),(.60,-.75,.05),(.30,-.92,.20))
A['stupefy']=(dict(HOMEM,manto_=(.025,.05,.035),corcab=(.30,.20,.09)),[
 (0,dict(mira=dict(MED,**RETO),expr='anger01'),(0,0,0,0,0,0)),
 (.18,dict(mira=dict(VOA_,**pe((-.10,-.35,-.93),(-.04,-.05,-1),(.12,-.50,-.86),(.05,-.02,-1))),expr='surprise02',extra={'neck01':(18,0,0),'spine02':(14,0,0)}),(-.30,0,0,0,.25,.12),sm),
 (.55,dict(mira=dict(br((-.80,-.45,.30),(-.60,-.55,.55),(.82,-.40,.35),(.62,-.50,.60)),**pe((-.14,-.75,-.64),(-.05,-.25,-.96),(.16,-.60,-.78),(.06,-.10,-1))),expr='surprise02',extra={'neck01':(-10,0,0)}),(-1.15,.04,0,.03,.75,.16),sm),
 (.78,dict(mira=dict(LARGADO,**PSOL),expr='sleep01',extra={'neck01':(10,0,16)}),(-PI/2,0,.05,.04,1.00,0),cai),
 (.92,dict(mira=dict(LARGADO,**PSOL),expr='sleep01',extra={'neck01':(-2,0,24),'head':(0,0,14)}),(-PI/2+.08,0,.06,.04,1.10,0),sm),
 (1.12,dict(mira=dict(LARGADO,**PSOL),expr='sleep01',extra={'neck01':(-4,0,32),'head':(0,0,20)}),(-PI/2,0,.07,.04,1.14,0),sm)],3.3,None)
# Flipendo: o empurrao arranca do chao, a pessoa da uma cambalhota para tras e cai de brucos
BRU=br((-.70,-.10,.55),(-.25,-.14,.95),(.72,-.10,.50),(.30,-.14,.92))
A['flipendo']=(dict(HOMEM,pele='young_darkskinned_male_diffuse',etnia='african',cabelo='afro01',corcab=(.03,.02,.015),manto_=(.05,.05,.10)),[
 (0,dict(mira=dict(MED,**RETO),expr='surprise01'),(0,0,0,0,0,0)),
 (.20,dict(mira=dict(VOA_,**pe((-.10,-.55,-.83),(-.04,-.20,-.98),(.12,-.65,-.75),(.05,-.15,-.98))),expr='surprise02',extra={'spine02':(16,0,0)}),(-.45,0,0,0,.20,.35),sm),
 (.50,dict(mira=dict(VOA_,**pe((-.12,-.95,-.25),(-.05,-.40,-.91),(.14,-.98,-.15),(.06,-.30,-.95))),expr='surprise02',extra={'spine02':(22,0,0),'neck01':(14,0,0)}),(-2.3,0,0,0,.55,.62),lambda u:u),
 (.80,dict(mira=dict(br((-.70,-.50,.45),(-.35,-.55,.75),(.72,-.50,.45),(.35,-.55,.75)),**pe((-.10,-.40,-.91),(-.04,.10,-1),(.12,-.30,-.95),(.05,.15,-.98))),expr='surprise02'),(-4.1,0,0,0,.95,.30),lambda u:u),
 (.98,dict(mira=dict(BRU,**pe((-.14,.02,-1),(-.10,.06,-1),(.18,-.02,-1),(.14,.10,-1))),expr='effort01',extra={'neck01':(-10,0,20)}),(-1.5*PI,0,0,0,1.15,0),cai),
 (1.12,dict(mira=dict(BRU,**pe((-.14,.10,-1),(-.10,.25,-.96),(.18,.08,-1),(.14,.22,-.97))),expr='effort01',extra={'neck01':(-16,0,24)}),(-1.5*PI-.05,0,0,0,1.24,0),sm),
 (1.35,dict(mira=dict(BRU,**pe((-.14,.02,-1),(-.10,.06,-1),(.18,-.02,-1),(.14,.05,-1))),expr='effort01',extra={'neck01':(-4,0,34)}),(-1.5*PI,0,0,0,1.27,0),sm)],3.3,None)
# Imperio: o rosto esvazia, o corpo endireita como puxado por fios, e a pessoa se ajoelha e se curva para quem lancou
vaz=None; JO1=pe((-.14,-.10,-1),(-.10,.98,-.18),(.16,-.97,-.20),(.10,-.02,-1))
A['imperio']=(dict(HOMEM,manto_=(.05,.045,.075),cabelo='short02',corcab=(.09,.05,.025)),[
 (0,dict(mira=dict(MED,**RETO),expr='threaten01'),(0,0,0,0,0,0)),
 (.35,dict(mira=dict(br((-.30,-.10,-.95),(-.05,-.20,-.98),(.30,-.10,-.95),(.05,-.20,-.98)),**RETO),expr='stunned01',extra={'neck01':(-14,0,0),'spine02':(-6,0,0)}),(-.03,0,0,0,0,0),sm),
 (1.00,dict(mira=dict(br((-.95,-.10,.20),(-.10,-.15,-1),(.95,-.10,.20),(.10,-.15,-1)),**RETO),expr='stunned01',forca=.5,extra={'neck01':(4,0,0)}),(0,0,0,0,0,0),sm),
 (1.35,dict(mira=dict(br((-.95,-.10,.20),(-.10,-.15,-1),(.95,-.10,.20),(.10,-.15,-1)),**RETO),expr='stunned01',forca=.5,extra={'neck01':(4,0,6)}),(0,0,0,0,0,0),sm),
 (2.15,dict(mira=dict(br((-.35,-.30,-.90),(.35,-.90,-.20),(.30,-.35,-.90),(.05,-.60,-.80)),**JO1),expr='stunned01',forca=.5,extra={'neck01':(6,0,0),'spine02':(4,0,0)}),(.04,0,0,0,0,0),sm),
 (2.75,dict(mira=dict(br((-.35,-.30,-.90),(.60,-.78,-.10),(.30,-.35,-.90),(.05,-.60,-.80)),**JO1),expr='stunned01',forca=.5,extra={'neck01':(22,0,0),'spine02':(16,0,0),'spine04':(8,0,0)}),(.10,0,0,0,0,0),sm)],3.3,None)
# Sectumsempra: os cortes de luz atravessam, a pessoa leva as maos ao peito, cai de joelhos e tomba
PEITO=br((-.35,-.35,-.87),(.70,-.62,.34),(.35,-.35,-.87),(-.70,-.62,.30))
DEIT=br((.05,-.62,-.78),(.52,-.84,.10),(-.06,-.80,-.60),(-.60,-.78,.18))
A['sectum']=(dict(HOMEM,manto_=(.045,.05,.055),cabelo='short01',corcab=(.20,.13,.06)),[
 (0,dict(mira=dict(MED,**RETO),expr='anger01'),(0,0,0,0,0,0)),
 (.16,dict(mira=dict(br((-.80,-.30,.10),(-.60,-.60,.45),(.80,-.30,-.10),(.60,-.60,.35)),**RETO),expr='effort02',extra={'spine02':(-12,0,14),'neck01':(-14,0,0)}),(-.10,0,.15,0,.06,0),sm),
 (.60,dict(mira=dict(PEITO,**pe((-.10,-.30,-.95),(-.05,.35,-.93),(.10,-.15,-.98),(.05,.30,-.95))),expr='effort03',extra={'spine02':(16,0,0),'neck01':(10,0,0)}),(.04,0,.08,0,.14,0),sm),
 (1.10,dict(mira=dict(PEITO,**JOE),expr='effort03',extra={'spine02':(14,0,0),'neck01':(4,0,0)}),(.04,0,0,0,.16,0),cai),
 (1.55,dict(mira=dict(PEITO,**JOE),expr='sad01',extra={'spine02':(20,0,0),'neck01':(18,0,0)}),(.06,.06,0,0,.16,0),sm),
 (2.10,dict(mira=dict(DEIT,**pe((-.02,-.50,-.86),(-.02,.92,-.38),(-.06,-.30,-.95),(-.02,.90,-.42))),expr='sleep01',extra={'spine02':(10,0,0),'neck01':(10,0,0)}),(.0,1.52,0,.05,.18,0),cai),
 (2.34,dict(mira=dict(DEIT,**pe((-.02,-.56,-.82),(-.02,.86,-.50),(-.06,-.34,-.94),(-.02,.84,-.54))),expr='sleep01',extra={'spine02':(12,0,0),'neck01':(12,0,0)}),(.0,1.60,0,.05,.18,0),sm)],3.3,None)
MIRA={'upperarm01.R':(-.30,-.95,-.18),'lowerarm01.R':(.06,-1,.08),'wrist.R':(.02,-1,.04),'upperarm01.L':(.30,-.05,-.95),'lowerarm01.L':(.10,-.35,-.93)}
# Expelliarmus: a varinha e arrancada da mao, o braco vai junto e a pessoa recua sem nada
SOLTA={'upperarm01.R':(-.80,.15,.58),'lowerarm01.R':(-.50,.10,.86),'wrist.R':(-.35,.05,.93),'upperarm01.L':(.72,-.35,-.60),'lowerarm01.L':(.55,-.80,-.10)}
A['desarma']=(dict(HOMEM,manto_=(.05,.018,.02),cabelo='short02',corcab=(.07,.04,.02),punho={'R':62}),[
 (0,dict(mira=dict(MIRA,**RETO),expr='anger01'),(0,0,0,0,0,0)),
 (.14,dict(mira=dict(SOLTA,**RETO),expr='surprise01',extra={'spine02':(-8,0,-10),'neck01':(-8,0,0)}),(-.08,0,-.12,0,.05,0),sm),
 (.45,dict(mira=dict(SOLTA,**pe((-.08,.42,-.90),(-.03,.60,-.80),(.07,-.18,-.98),(.03,.02,-1))),expr='surprise01',extra={'spine02':(-4,0,-8)}),(-.12,0,-.15,0,.26,0),sm),
 (.80,dict(mira=dict(br((-.55,-.30,-.40),(-.35,-.90,.25),(.60,-.35,-.70),(.35,-.90,.05)),**pe((-.09,.20,-.98),(-.04,.30,-.95),(.08,-.12,-.99),(.03,.06,-1))),expr='surprise01',extra={'neck01':(4,0,10)}),(-.02,0,-.05,0,.36,0),sm),
 (1.5,dict(mira=dict(br((-.30,-.40,-.86),(.10,-.96,.25),(.35,-.20,-.92),(.15,-.60,-.78)),**pe((-.08,.08,-1),(-.03,.14,-1),(.07,-.06,-1),(.03,.05,-1))),expr='fear01',extra={'neck01':(14,0,10)}),(0,0,0,0,.36,0),sm)],3.3,None)
# ------- tempo do filme inteiro: 0 s comeco, .80 golpe de varinha, 1.20 o feitico acerta, 4.2 s fim
CALMO=br((-.24,-.16,-.95),(-.02,-.42,-.90),(.24,-.16,-.95),(.02,-.42,-.90)); lin=lambda u:max(0,min(1,u))
def desde0(k,calmo=CALMO,t1=.62):
    "antes do golpe a pessoa esta viva: parada, percebe a varinha e se poe em guarda"
    d0=k[0][1]; c=dict(d0); c['mira']=dict(d0['mira'],**calmo); c['expr']='attention01'; return [(0,c,(0,0,0,0,0,0)),(.18,c,(0,0,0,0,0,0),sm),(t1,d0,(-.03,0,0,0,.02,0),sm),(1.18,d0,(0,0,0,0,0,0),sm)]+[(t+1.2,d,r_,*e) for t,d,r_,*e in k[1:]]
def EX(n):
    try: P.expressao(n,1.); return True
    except Exception: return False
OP={}
for n_,ate in(('avada',1.9),('crucio',9),('petrificus',1.15),('stupefy',1.9),('flipendo',2.1),('imperio',9),('sectum',9),('desarma',9)):
    c_,k_,d_,t_=A[n_]; A[n_]=(c_,k_,d_,t_); OP[n_]=dict(vida=lambda t,ate=ate:sm((ate-t)/.3) if ate<9 else 1.)
def nova(n,c,k,tr=None,**o): A[n]=(c,k,4.25,tr); OP[n]=dict(novo=1,**o)
PUN={'R':62}; BRX=lambda *a,w=None:dict(br(*a),**({'wrist.R':w} if w else {})); E0=(0,0,0,0,0,0)
H_=dict(pele='young_lightskinned_male_diffuse')
# ---- quem conjura: ergue a varinha, da o golpe e sustenta o feitico
def conjurador(perna=None):
    L0=br((-.28,-.40,-.87),(-.05,-.92,-.25),(.22,-.10,-.97),(.04,-.40,-.91)); L1=br((-.66,-.35,.28),(-.34,-.34,.88),(.34,-.45,-.82),(.05,-.85,-.45)); L2=br((-.32,-.95,-.10),(.10,-1,-.10),(.30,.10,-.95),(.12,-.35,-.93)); F_=br((-.30,-.95,-.18),(.10,-1,.10),(.26,-.04,-.97),(.06,-.42,-.90)); R_=br((-.30,-.93,-.12),(.08,-1,.20),(.26,-.04,-.97),(.06,-.42,-.90))
    a=pe((-.06,.04,-1),(-.02,.06,-1),(.06,-.02,-1),(.02,.05,-1)); b=pe((-.07,-.22,-.97),(-.02,.10,-1),(.07,.18,-.98),(.02,.24,-.97)); x=lambda m,w,l,ex,**k:dict(mira=dict(m,**l,**{'wrist.R':w}),expr=ex,**k)
    return [(0,x(L0,(.05,-.95,-.20),a,'determination01'),E0),(.10,x(L0,(.05,-.95,-.20),a,'determination01'),E0,sm),(.50,x(L1,(-.20,-.20,.96),a,'determination01',extra={'spine02':(-5,0,-12),'neck01':(2,0,8)}),(-.03,0,-.05,0,.03,0),sm),(.79,x(L2,(.05,-1,-.14),b,'determination02',extra={'spine02':(7,0,8),'neck01':(-4,0,-5)}),(.05,0,.02,0,-.05,0),lambda u:sm(u)**1.35),(1.05,x(F_,(.05,-1,.02),b,'determination02',extra={'spine02':(3,0,3)}),(.02,0,0,0,-.04,0),sm),(1.28,x(R_,(.03,-1,.12),b,'determination02',extra={'spine02':(-1,0,2)}),(.0,0,0,0,-.03,0),sm),(1.60,x(F_,(.05,-1,.02),b,'determination02'),(.01,0,0,0,-.035,0),sm),(4.3,x(F_,(.05,-1,.02),b,'determination02'),(0,0,0,0,-.03,0),sm)]
nova('conj',dict(H_,pose_='standing02',cabelo='short04',corcab=(.06,.035,.02),manto_=(.022,.020,.026),punho=PUN),conjurador(),ref=1.6,passo=1,mao=.25)
nova('conja',dict(sexo='female',pele='young_lightskinned_female_diffuse',cabelo='long01',corcab=(.20,.07,.025),pose_='standing04',manto_=(.022,.020,.030),punho=PUN),conjurador(),ref=1.6,passo=1,mao=.25,semente=2.)
# varinha erguida para o alto
def alto():
    L0=br((-.28,-.40,-.87),(-.05,-.92,-.25),(.30,-.10,-.95),(.05,-.30,-.95)); L1=br((-.45,-.70,-.50),(-.10,-.80,.35),(.50,-.20,-.80),(.25,-.45,-.80)); F_=br((-.25,-.20,.95),(0,-.15,1),(.70,-.15,-.60),(.65,-.35,-.40)); x=lambda m,w,ex,**k:dict(mira=dict(m,**RETO,**{'wrist.R':w}),expr=ex,**k)
    return [(0,x(L0,(.05,-.95,-.20),'determination01'),E0),(.12,x(L0,(.05,-.95,-.20),'determination01'),E0,sm),(.45,x(L1,(0,-.5,.85),'determination01',extra={'spine02':(5,0,0)}),(.03,0,0,0,0,0),sm),(.80,x(F_,(0,-.05,1),'determination02',extra={'spine02':(-8,0,0),'neck01':(-16,0,0)}),(-.04,0,0,0,0,0),sm),(1.25,x(F_,(0,.02,1),'determination02',extra={'spine02':(-10,0,0),'neck01':(-20,0,0)}),(-.05,0,0,0,0,0),sm),(4.3,x(F_,(0,-.05,1),'surprise01',forca=.5,extra={'spine02':(-7,0,0),'neck01':(-20,0,0)}),(-.03,0,0,0,0,0),sm)]
SUB=dict(H_,cabelo='short04',corcab=(.06,.035,.02),pose_='standing02',manto_=(.022,.020,.026),punho=PUN); nova('alto',SUB,alto(),ref=1.6,passo=1,mao=.3,semente=1.)
# salta: agacha, toma impulso e sobe com as pernas soltas no ar
def sobe_():
    F_=br((-.25,-.20,.95),(0,-.15,1),(.70,-.15,-.60),(.65,-.35,-.40)); AG=pe((-.16,-.72,-.68),(-.08,.55,-.83),(.16,-.72,-.68),(.08,.55,-.83)); x=lambda m,l,ex,**k:dict(mira=dict(m,**l,**{'wrist.R':(0,-.05,1)}),expr=ex,**k); L0=br((-.35,-.75,-.20),(-.05,-.75,.65),(.30,-.10,-.95),(.05,-.30,-.95)); AR=lambda a,b_:pe((-.08,-.10+a,-1),(-.04,.25+a*.5,-.95),(.08,-.10-a,-1),(.04,.35-b_*.5,-.92))
    return [(0,x(L0,RETO,'determination01'),E0),(.15,x(L0,RETO,'determination01'),E0,sm),(.78,x(br((-.30,-.55,.60),(0,-.45,.9),(.55,.45,-.70),(.40,.20,-.85)),AG,'determination02',extra={'spine02':(20,0,0),'neck01':(-22,0,0)}),(.12,0,0,0,0,0),sm),(1.12,x(F_,pe((-.06,.02,-1),(-.03,.06,-1),(.06,.02,-1),(.03,.06,-1)),'surprise01',extra={'neck01':(-18,0,0)}),(-.04,0,0,0,0,0),lambda u:sm(u)**1.5),(1.7,x(F_,AR(.18,.1),'surprise01',extra={'neck01':(-16,0,0)}),(-.06,.05,0,0,0,0),sm),(2.5,x(F_,AR(-.20,.3),'laugh01',forca=.5,extra={'neck01':(-8,0,6)}),(.03,-.05,.06,0,0,0),sm),(3.3,x(F_,AR(.16,-.1),'laugh01',forca=.5,extra={'neck01':(-4,0,8)}),(-.02,.04,.10,0,0,0),sm),(4.3,x(F_,AR(-.12,.2),'laugh01',forca=.5),(.02,-.02,.08,0,0,0),sm)]
nova('salta',SUB,sobe_(),ref=1.6,passo=1,mao=.3)
# retrato com a varinha na frente do rosto: respira e da um toque de pulso
CJ=A['conja'][0]; FR=lambda w,z=.10,**k:dict(mira={'upperarm01.R':(-.30,-.95,-.18),'lowerarm01.R':(.10,-1,z),'wrist.R':w},**k)
nova('frente',CJ,[(0,FR((.05,-1,.02),expr='attention01'),E0),(.62,FR((.05,-.96,.28),.16,expr='attention01'),E0,sm),(.85,FR((.05,-1,-.16),.05,expr='determination01',extra={'neck01':(4,0,0)}),E0,sm),(1.15,FR((.05,-1,.02),expr='determination01'),E0,sm),(2.0,FR((.05,-1,.02),expr='attention01',extra={'neck01':(6,0,-4)}),E0,sm),(4.3,FR((.05,-1,.02),expr='smile01',extra={'neck01':(2,0,3)}),E0,sm)],ref=2.6,passo=1,mao=.3)
# rival: dispara contra a protecao e recua quando o raio volta
RV=dict(sexo='female',pele='young_darkskinned_female_diffuse',etnia='african',cabelo='braid01',corcab=(.025,.017,.014),pose_='standing04',manto_=(.055,.02,.05),punho=PUN)
def rival_():
    k=conjurador(); b=k[3][1]; f=k[4][1]; rc=dict(mira=dict(br((-.55,-.70,.10),(-.20,-.80,.60),(.55,-.35,-.70),(.35,-.80,-.20)),**pe((-.08,.30,-.95),(-.03,.40,-.92),(.08,-.20,-.98),(.03,.05,-1)),**{'wrist.R':(-.15,-.70,.70)}),expr='surprise01',extra={'spine02':(-10,0,-6)}); fn=dict(mira=dict(f['mira']),expr='anger01')
    return [k[0],k[1],k[2],(.79,dict(b,expr='anger01'),*k[3][2:]),(1.18,fn,k[4][2],sm),(1.48,rc,(-.10,0,-.10,0,.16,0),sm),(2.3,dict(rc,mira=dict(rc['mira'],**br((-.45,-.75,-.10),(-.10,-.95,.35),(.45,-.35,-.80),(.25,-.80,-.35)))),(-.04,0,-.05,0,.18,0),sm),(3.1,fn,(.01,0,0,0,.12,0),sm),(4.3,dict(fn,expr='surprise01'),(0,0,0,0,.12,0),sm)]
nova('rival',RV,rival_(),ref=1.15,mao=.5)
# ---- caminhar e correr
def ciclo(ini,n,dt,corre=0,lado=0,k=None,rz=0,am=1.):
    O=[]; mi=lambda d:{a[:-1]+('L' if a[-1]=='R' else 'R'):(-v[0],v[1],v[2]) for a,v in d.items()}
    if corre: C=pe((-.05,-.75,-.66),(-.02,-.15,-.98),(.05,.35,-.93),(.02,.85,-.50)); M=pe((-.05,.05,-1),(-.02,.30,-.95),(.05,-.45,-.90),(.02,.75,-.65)); BC=br((-.25,.75,-.60),(-.10,-.55,-.80),(.22,-.60,-.75),(-.05,-.70,.70)); BM=br((-.28,.10,-.95),(-.05,-.90,-.15),(.28,.10,-.95),(.05,-.90,-.15))
    else: C=pe((-.05,-.42*am,-.90),(-.02,-.28*am,-.95),(.05,.30*am,-.95),(.02,.60*am,-.80)); M=pe((-.05,.0,-1),(-.02,.04,-1),(.05,-.26*am,-.96),(.02,.52*am,-.85)); BC=br((-.20,.32,-.92),(-.08,.05,-1),(.18,-.32,-.93),(.05,-.66,-.75)); BM=br((-.20,.0,-.97),(-.05,-.30,-.95),(.20,.0,-.97),(.05,-.30,-.95))
    for i in range(2*n):
        a=dict(C,**BC) if i%2==0 else dict(M,**BM)
        if ((i//2)+lado)%2: a=mi(a)
        s_=1 if ((i//2)+lado)%2 else -1; O.append((ini+i*dt/2,dict(k or {},mira=a,extra=dict((k or {}).get('extra',{}),spine02=(8 if corre else 2,0,(6 if corre else 3)*s_*(i%2==0)))),(.10 if corre else .02,0,rz,0,0,(.045 if corre else .012)*(i%2)),lin))
    return O
COR=dict(pele='young_darkskinned_male_diffuse',etnia='african',cabelo='short01',corcab=(.03,.02,.015),pose_='standing02',manto_=(.05,.05,.10))
ATO=dict(H_,cabelo='short02',corcab=(.30,.20,.09),pose_='standing02',manto_=(.025,.05,.035)); RIN=dict(sexo='female',pele='young_lightskinned_female_diffuse',cabelo='ponytail01',corcab=(.22,.13,.05),pose_='standing04',manto_=(.05,.03,.02)); AMA=dict(pele='middleage_lightskinned_male_diffuse',idade={'young':.5,'old':.5},cabelo='short01',corcab=(.16,.12,.09),pose_='standing02',manto_=(.07,.022,.022)); PET=dict(H_,cabelo='short04',corcab=(.05,.03,.02),pose_='standing02',manto_=(.05,.045,.075)); EMP=dict(pele='young_darkskinned_male_diffuse',etnia='african',cabelo='afro01',corcab=(.03,.02,.015),pose_='standing02',manto_=(.05,.05,.10))
# Impedimenta: vem correndo e, atingido, o mesmo passo se arrasta como em camera lenta
c_=ciclo(0,4,.32,1,0,dict(expr='anger01')); l_=ciclo(1.28,3,1.9,1,0,dict(expr='effort01')); nova('corre',COR,c_+l_[:4],ref=1.2)
# atravessa o fogo que se abriu
nova('anda',COR,[(0,dict(mira=dict(br((-.30,-.60,-.70),(.10,-.75,.65),(.30,-.60,-.70),(-.10,-.75,.65)),**RETO),expr='fear01'),E0),(1.2,dict(mira=dict(br((-.35,-.70,-.50),(.10,-.55,.85),(.35,-.70,-.50),(-.10,-.55,.85)),**RETO),expr='fear01'),(-.05,0,0,0,0,0),sm),(1.6,dict(mira=dict(CALMO,**RETO),expr='surprise01'),E0,sm)]+ciclo(1.85,4,.56,0,0,dict(expr='smile01'))+[(4.25,dict(mira=dict(CALMO,**RETO),expr='smile01'),E0,sm)],ref=1.2)
# Repello: chega andando, para, leva a mao a cabeca sem entender e vai embora
def vaivem(l,d): return ciclo(0,2,.60,0,l,dict(expr='attention01'))+[(1.25+d,dict(mira=dict(CALMO,**RETO),expr='surprise01'),E0,sm),(1.65+d,dict(mira=dict(br((-.50,-.60,-.15),(.45,-.25,.90),(.24,-.10,-.95),(.02,-.35,-.93)),**RETO),expr='sceptical01',extra={'neck01':(8,8,10)}),(-.03,0,0,0,0,0),sm),(2.05+d,dict(mira=dict(br((-.50,-.60,-.15),(.45,-.25,.90),(.24,-.10,-.95),(.02,-.35,-.93)),**RETO),expr='sceptical01',extra={'neck01':(4,-6,-12)}),E0,sm)]+ciclo(2.45+d,3,.58,0,l,dict(expr='attention01'))+[(4.3+d,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0,sm)]
nova('vaia',ATO,vaivem(0,0)); nova('vaib',COR,vaivem(1,.12),semente=3.)
# Rictusempra: cocegas; ri, se encolhe, abraca a barriga, sapateia
def coce():
    ab=lambda a=0:br((-.40,-.30+a,-.86),(.78,-.60,-.10+a),(.40,-.30,-.86),(-.78,-.60,.05-a)); O=[(0,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0),(.20,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0,sm),(.65,dict(mira=dict(MED,**RETO),expr='anger01'),(-.03,0,0,0,0,0),sm),(1.18,dict(mira=dict(MED,**RETO),expr='anger01'),E0,sm)]
    P1=pe((-.10,-.35,-.93),(-.03,.45,-.89),(.12,.0,-1),(.04,.05,-1)); P2=pe((-.12,.02,-1),(-.04,.08,-1),(.10,-.45,-.89),(.03,.55,-.83))
    for i in range(8): s_=1 if i%2 else -1; O.append((1.42+.37*i,dict(mira=dict(ab(.12*s_) if i!=4 else br((-.70,-.55,.10),(-.05,-.80,.60),(.40,-.30,-.86),(-.78,-.60,.05)),**(P1 if i%2 else P2)),expr='laugh02' if i%3 else 'laugh01',forca=1.2,extra={'spine02':(16+10*(i%3),0,11*s_),'spine04':(8,5*s_,0),'neck01':(-22+12*(i%2)*2,9*s_,10*s_)}),(.05*(i%3)-.04,.05*s_,.14*s_,.03*s_,.03,0),sm))
    return O
treC=lambda t:{n:Euler((math.radians(g*math.sin(t*f)*sm((t-1.2)/.3)),0,math.radians(g*.7*math.sin(t*f*.9+1)*sm((t-1.2)/.3)))).to_quaternion() for n,f,g in(('spine04',23,2),('spine02',25,2.2),('neck01',22,2),('head',26,2.5))}
nova('cocega',RIN,coce(),treC)
# Incarcerous: as cordas prendem os bracos; tenta se soltar
def preso():
    P_=br((-.16,.02,-1),(.06,-.10,-1),(.16,.02,-1),(-.06,-.10,-1)); J1=pe((-.05,-.18,-.98),(-.02,.25,-.97),(.05,.02,-1),(.02,.05,-1)); J2=pe((-.05,.02,-1),(-.02,.05,-1),(.05,-.20,-.98),(.02,.28,-.96)); O=[(0,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0),(.2,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0,sm),(.62,dict(mira=dict(MED,**RETO),expr='fear01'),(-.03,0,0,0,0,0),sm),(1.10,dict(mira=dict(MED,**RETO),expr='fear01'),E0,sm),(1.34,dict(mira=dict(P_,**RETO),expr='surprise02',extra={'neck01':(-10,0,0)}),(-.03,0,0,0,0,0),sm)]
    for i in range(6): s_=1 if i%2 else -1; O.append((1.72+.46*i,dict(mira=dict(P_,**(J1 if i%2 else J2)),expr='effort02' if i<4 else 'anger01',forca=1.1,extra={'neck01':(10-16*(i%2),8*s_,16*s_),'spine01':(0,0,5*s_)}),(.03*s_,.055*s_,.10*s_,0,0,0),sm))
    return O
nova('preso',AMA,preso(),ref=1.45)
# Finita: as cordas caem; olha para as maos livres e respira aliviado
def solto():
    P_=br((-.16,.02,-1),(.06,-.10,-1),(.16,.02,-1),(-.06,-.10,-1)); return [(0,dict(mira=dict(P_,**RETO),expr='fear01'),E0),(.45,dict(mira=dict(P_,**RETO),expr='effort02',extra={'neck01':(6,0,14),'spine02':(4,0,6)}),(.02,.04,.08,0,0,0),sm),(.95,dict(mira=dict(P_,**RETO),expr='effort02',extra={'neck01':(-4,0,-10),'spine02':(4,0,-6)}),(.02,-.04,-.08,0,0,0),sm),(1.35,dict(mira=dict(P_,**RETO),expr='surprise01',extra={'neck01':(18,0,0)}),E0,sm),(1.95,dict(mira=dict(br((-.34,.05,-.94),(-.14,-.30,-.94),(.34,.05,-.94),(.14,-.30,-.94)),**RETO),expr='surprise01',extra={'neck01':(22,0,0)}),E0,sm),(2.75,dict(mira=dict(br((-.34,-.45,-.83),(.05,-.90,.42),(.34,-.45,-.83),(-.05,-.90,.42)),**RETO),expr='surprise01',extra={'neck01':(20,0,0)}),E0,sm),(3.35,dict(mira=dict(br((-.34,-.42,-.84),(.02,-.95,.30),(.34,-.42,-.84),(-.02,-.95,.30)),**RETO),expr='smile01',extra={'neck01':(12,0,4),'spine02':(-4,0,0)}),(-.02,0,0,0,0,0),sm),(4.25,dict(mira=dict(br((-.28,-.25,-.93),(-.02,-.80,-.55),(.28,-.25,-.93),(.02,-.80,-.55)),**RETO),expr='smile02',extra={'neck01':(-2,0,0)}),E0,sm)]
nova('solto',AMA,solto(),ref=1.2)
# Episkey: segura a mao machucada, a luz fecha o ferimento, abre e mexe a mao, sorri
def cura():
    D_=br((-.35,-.35,-.86),(.62,-.78,.12),(.35,-.35,-.86),(-.62,-.78,.0)); O_=br((-.34,-.50,-.80),(.10,-.85,.55),(.34,-.35,-.86),(-.45,-.85,-.10)); return [(0,dict(mira=dict(D_,**RETO),expr='sad01',extra={'spine02':(14,0,0),'neck01':(12,0,8)}),(.02,0,0,0,0,0)),(.55,dict(mira=dict(D_,**RETO),expr='cry01',extra={'spine02':(17,0,4),'neck01':(8,0,-4)}),(.03,.02,0,0,0,0),sm),(1.15,dict(mira=dict(D_,**RETO),expr='sad01',extra={'spine02':(13,0,0),'neck01':(14,0,4)}),(.02,0,0,0,0,0),sm),(1.9,dict(mira=dict(D_,**RETO),expr='surprise01',forca=.7,extra={'spine02':(6,0,0),'neck01':(14,0,4)}),E0,sm),(2.6,dict(mira=dict(O_,**RETO,**{'wrist.R':(.10,-.60,.80)}),expr='surprise01',extra={'neck01':(8,0,10)}),E0,sm),(3.0,dict(mira=dict(O_,**RETO,**{'wrist.R':(.45,-.50,.75)}),expr='smile01',extra={'neck01':(8,4,10)}),E0,sm),(3.4,dict(mira=dict(O_,**RETO,**{'wrist.R':(-.20,-.60,.80)}),expr='smile02',extra={'neck01':(4,-2,6)}),E0,sm),(4.25,dict(mira=dict(O_,**RETO,**{'wrist.R':(.10,-.60,.80)}),expr='smile02',extra={'neck01':(-2,0,2),'spine02':(-3,0,0)}),(-.02,0,0,0,0,0),sm)]
nova('cura',RIN,cura())
# Obliviate: fala alarmado, a lembranca sai, o rosto esvazia e olha em volta sem saber onde esta
def esq():
    F1=br((-.34,-.55,-.70),(.05,-.90,.42),(.30,-.30,-.90),(-.05,-.75,-.30)); F2=br((-.50,-.55,-.55),(-.30,-.80,.50),(.45,-.45,-.75),(.25,-.85,.25)); return [(0,dict(mira=dict(F1,**RETO),expr='anger01'),E0),(.35,dict(mira=dict(F2,**RETO),expr='fear01',extra={'neck01':(-4,0,6)}),(.02,0,.04,0,0,0),sm),(.72,dict(mira=dict(F1,**RETO),expr='anger01',extra={'neck01':(4,0,-4)}),(.03,0,-.03,0,0,0),sm),(1.15,dict(mira=dict(MED,**RETO),expr='surprise01'),(-.02,0,0,0,0,0),sm),(1.75,dict(mira=dict(CALMO,**RETO),expr='sleep01',forca=.7,extra={'neck01':(-8,0,0)}),(-.03,0,0,0,0,0),sm),(2.5,dict(mira=dict(CALMO,**RETO),expr='stunned01',forca=.6,extra={'neck01':(4,9,0)}),E0,sm),(3.1,dict(mira=dict(CALMO,**RETO),expr='stunned01',forca=.6,extra={'neck01':(0,4,24),'spine02':(0,0,6)}),(0,0,.05,0,0,0),sm),(3.75,dict(mira=dict(CALMO,**RETO),expr='sceptical01',extra={'neck01':(0,-4,-20),'spine02':(0,0,-6)}),(0,0,-.05,0,0,0),sm),(4.25,dict(mira=dict(CALMO,**RETO),expr='attention01',extra={'neck01':(0,5,0)}),E0,sm)]
nova('esquece',PET,esq())
# Oppugno: cobre o rosto, se abaixa e espanta os passaros
def bica():
    C1=br((-.45,-.70,.25),(.60,-.35,.72),(.45,-.70,.25),(-.60,-.35,.72)); C2=br((-.80,-.35,.45),(-.25,-.50,.85),(.45,-.70,.25),(-.60,-.35,.72)); C3=br((-.45,-.70,.25),(.60,-.35,.72),(.80,-.35,.45),(.25,-.50,.85)); FL=pe((-.10,-.35,-.93),(-.04,.45,-.89),(.12,-.10,-.99),(.04,.30,-.95)); G_=[(0,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0),(.5,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0,sm),(.95,dict(mira=dict(MED,**RETO),expr='surprise01',extra={'neck01':(-6,0,0)}),(-.05,0,0,0,.04,0),sm),(1.25,dict(mira=dict(C1,**RETO),expr='surprise02',extra={'neck01':(10,0,0),'spine02':(6,0,0)}),(-.05,0,0,0,.08,0),sm)]
    for i,(c,l) in enumerate(((C2,FL),(C1,RETO),(C3,FL),(C1,FL),(C2,RETO),(C3,FL))): s_=1 if i%2 else -1; G_.append((1.68+.47*i,dict(mira=dict(c,**l),expr='fear02',extra={'neck01':(18,0,12*s_),'spine02':(16,0,14*s_),'spine04':(8,0,0)}),(.03,.03*s_,.14*s_,.03*s_,.10,0),sm))
    return G_
nova('bicado',ATO,bica())
# Confundus: perde o rumo, cambaleia, leva a mao a cabeca
def tonto():
    K1=br((-.80,-.25,-.50),(-.60,-.65,.10),(.70,-.20,-.65),(.55,-.55,-.30)); K2=br((-.50,-.60,-.05),(.50,-.25,.85),(.75,-.25,-.55),(.55,-.60,.10)); A1=pe((-.22,-.15,-.97),(-.10,.20,-.97),(.06,.10,-1),(.02,.16,-.98)); A2=pe((-.06,.12,-1),(-.02,.20,-.98),(.24,-.20,-.96),(.10,.22,-.97)); G_=[(0,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0),(.2,dict(mira=dict(CALMO,**RETO),expr='attention01'),E0,sm),(.62,dict(mira=dict(MED,**RETO),expr='anger01'),(-.03,0,0,0,0,0),sm),(1.18,dict(mira=dict(MED,**RETO),expr='anger01'),E0,sm)]
    for i,(c,l) in enumerate(((K1,A1),(K1,A2),(K2,A1),(K2,A2),(K1,A1))): s_=1 if i%2 else -1; G_.append((1.62+.62*i,dict(mira=dict(c,**l),expr='stunned01',extra={'neck01':(8*(i%2),14*s_,14*s_),'spine02':(4,7*s_,8*s_)}),(.05*(-1)**(i//2),.11*s_,.10*s_,-.07*s_,.02,0),sm))
    return G_
nova('tonto',ATO,tonto())
# Muffliato: conversam; o zumbido tapa os ouvidos e ninguem entende mais nada
def conv(l):
    a=br((-.34,-.45,-.80),(.0,-.95,.25),(.28,-.20,-.93),(.0,-.60,-.75)); b=br((-.50,-.45,-.70),(-.30,-.90,.15),(.45,-.35,-.80),(.25,-.90,.10)); z=br((-.72,-.45,-.10),(.48,.02,.88),(.72,-.45,-.10),(-.48,.02,.88)); z2=br((-.72,-.45,-.10),(.48,.02,.88),(.45,-.35,-.80),(.10,-.90,.15)); d=.25*l; X=lambda m,ex,n=(0,0,0),**k:dict(mira=dict(m,**RETO),expr=ex,extra={'neck01':n},**k)
    return [(0,X(a if l else CALMO,'laugh01' if l else 'smile01'),E0),(.42,X(b if l else CALMO,'smile02',(4,0,4)),(.02,0,.03,0,0,0),sm),(.85,X(CALMO if l else a,'smile01' if l else 'laugh01',(-3,0,-3)),E0,sm),(1.25,X(CALMO if l else b,'smile01',(0,0,0)),E0,sm),(1.70+d*.5,X(z,'surprise01',(6,0,0)),(-.02,0,0,0,0,0),sm),(2.25+d,X(z,'sceptical01',(8,8,14)),(.02,.02,0,0,0,0),sm),(2.75+d,X(z,'sceptical01',(6,-8,-14)),(.02,-.02,0,0,0,0),sm),(3.35+d,X(z2,'surprise01',(4,6,0)),E0,sm),(4.25,X(z2,'sceptical01',(0,-6,6)),E0,sm)]
nova('conva',ATO,conv(1)); nova('convb',RIN,conv(0),semente=2.)
# Homenum: escondidos, quietos; quando a luz os mostra, se assustam e olham em volta
def esconde(t,m):
    E_=pe((-.12,-.50,-.85),(-.05,.45,-.90),(.12,-.50,-.85),(.05,.45,-.90)); q=br((-.30,-.60,-.60),(.35,-.70,.60),(.30,-.60,-.60),(-.35,-.70,.60)); return [(0,dict(mira=dict(q,**E_),expr='fear01',extra={'spine02':(14,0,0)}),E0),(t,dict(mira=dict(q,**E_),expr='fear01',extra={'spine02':(14,0,0),'neck01':(0,0,12*m)}),E0,sm),(t+.42,dict(mira=dict(br((-.70,-.50,.05),(-.35,-.55,.80),(.70,-.50,.05),(.35,-.55,.80)),**RETO),expr='surprise02',extra={'neck01':(-8,0,0),'spine02':(-6,0,0)}),(-.08,0,0,0,.06,0),sm),(t+1.15,dict(mira=dict(br((-.50,-.55,-.50),(-.15,-.85,.35),(.50,-.55,-.50),(.15,-.85,.35)),**RETO),expr='surprise01',extra={'neck01':(0,0,26*m),'spine02':(0,0,8*m)}),(0,0,.10*m,0,.06,0),sm),(t+1.95,dict(mira=dict(br((-.34,-.40,-.85),(-.05,-.90,-.25),(.34,-.40,-.85),(.05,-.90,-.25)),**RETO),expr='fear01',extra={'neck01':(4,0,-18*m)}),(0,0,-.06*m,0,.06,0),sm),(4.6,dict(mira=dict(CALMO,**RETO),expr='fear01'),(0,0,0,0,.06,0),sm)]
nova('esca',ATO,esconde(2.0,1),ref=4.2); nova('escb',RIN,esconde(1.45,-1),ref=4.2,semente=1.); nova('escc',COR,esconde(2.35,1),ref=4.2,semente=4.)
# Levicorpus: um puxao no tornozelo vira a pessoa de cabeca para baixo; debate os bracos e fica pendurada
def pend():
    SU=pe((-.06,-.10,-1),(-.02,.04,-1),(.10,-.30,-.95),(.04,.40,-.92)); SU2=pe((-.06,-.02,-1),(-.02,.04,-1),(.12,-.75,-.65),(.05,.55,-.83)); SU3=pe((-.06,-.06,-1),(-.02,.04,-1),(.14,-.55,-.82),(.05,.25,-.97)); B1=br((-.80,-.40,.40),(-.55,-.55,.65),(.80,-.30,.45),(.55,-.50,.70)); B2=br((-.55,-.20,.82),(-.35,-.50,.80),(.75,-.35,.55),(.20,-.45,.88)); B3=br((-.45,-.10,.90),(-.10,-.30,.95),(.45,-.10,.90),(.10,-.30,.95)); X=lambda m,ex,n=(0,0,0),s2=(0,0,0),**k:dict(mira=m,expr=ex,extra={'neck01':n,'spine02':s2},**k); h=.62
    return [(0,X(dict(CALMO,**RETO),'attention01'),E0),(.2,X(dict(CALMO,**RETO),'attention01'),E0,sm),(.62,X(dict(MED,**RETO),'anger01'),(-.03,0,0,0,0,0),sm),(1.18,X(dict(MED,**RETO),'anger01'),E0,sm),(1.42,X(dict(B1,**SU),'surprise02',(-10,0,0)),(.05,.95,0,-.10,0,.22),sm),(1.75,X(dict(B2,**SU2),'surprise02',(10,0,0),(10,0,0)),(0,2.45,0,-.03,0,h-.05),lin),(2.05,X(dict(B2,**SU2),'surprise02',(14,0,8),(14,0,0)),(-.05,PI+.20,.15,0,0,h+.06),sm),(2.50,X(dict(B1,**SU3),'fear02',(-12,0,-8),(-6,0,10)),(.05,PI-.15,-.10,0,0,h),sm),(2.95,X(dict(B2,**SU2),'fear02',(14,0,8),(14,0,-10)),(-.04,PI+.10,.18,0,0,h+.02),sm),(3.45,X(dict(B3,**SU3),'effort01',(-6,0,-4),(0,0,4)),(.03,PI-.07,.05,0,0,h),sm),(4.25,X(dict(B3,**SU3),'effort01',(0,0,4)),(0,PI+.03,.12,0,0,h+.01),sm)]
nova('pendura',EMP,pend())
# Arresto Momentum: cai se debatendo; o ar segura, os bracos descem devagar e o corpo pousa
def queda():
    h=.05; P1=pe((-.14,-.60,-.78),(-.05,.40,-.91),(.14,.10,-.99),(.05,.45,-.89)); P2=pe((-.14,.10,-.99),(-.05,.45,-.89),(.14,-.60,-.78),(.05,.40,-.91)); P3=pe((-.14,-.20,-.97),(-.05,.25,-.97),(.14,-.28,-.95),(.05,.30,-.95)); B1=br((-.80,-.55,.10),(-.50,-.80,.30),(.75,-.60,.20),(.55,-.70,.45)); B2=br((-.75,-.30,.60),(-.45,-.65,.60),(.85,-.50,-.10),(.60,-.75,.20)); B3=br((-.80,-.60,.0),(-.60,-.75,.15),(.80,-.60,.0),(.60,-.75,.15)); B4=br((-.85,-.05,-.40),(-.70,-.15,-.50),(.85,-.05,-.40),(.70,-.15,-.50)); X=lambda m,ex,n=(0,0,0),s2=(0,0,0):dict(mira=m,expr=ex,extra={'neck01':n,'spine02':s2}); r_=-1.42
    return [(0,X(dict(B1,**P1),'surprise02',(10,0,10)),(r_,.10,0,0,0,h)),(.30,X(dict(B2,**P2),'surprise02',(14,0,-10),(8,0,6)),(r_+.10,-.10,0,0,0,h),sm),(.60,X(dict(B1,**P1),'surprise02',(10,0,10),(8,0,-6)),(r_,.10,0,0,0,h),sm),(.92,X(dict(B2,**P2),'surprise02',(14,0,-8),(10,0,6)),(r_+.08,-.06,0,0,0,h),sm),(1.35,X(dict(B3,**P3),'surprise01',(22,0,0),(16,0,0)),(r_+.06,0,0,0,0,h),sm),(2.1,X(dict(B3,**P3),'surprise01',(8,0,6),(2,0,0)),(r_-.06,.04,0,0,0,h),sm),(2.9,X(dict(B4,**pe((-.12,-.05,-1),(-.05,.12,-.99),(.12,-.12,-.99),(.05,.16,-.98))),'attention01',(4,0,14)),(-PI/2+.04,0,0,0,0,h),sm),(3.7,X(dict(B4,**pe((-.12,-.02,-1),(-.05,.05,-1),(.12,-.05,-1),(.05,.08,-1))),'smile01',(6,0,26)),(-PI/2,0,0,0,0,h),sm)]
nova('queda',EMP,queda())
nova('conjp',dict(A['conj'][0]),conjurador(),ref=1.6,passo=1,mao=.25); A['conjp']=(*A['conjp'][:2],6.6,None)
# quem derruba alguem nao fica de estatua: confere o corpo caido e so entao baixa a varinha
def confere():
    k=conjurador(); f=k[6][1]; ol=lambda p,y=0:dict(f,extra={'neck01':(p,0,y),'head':(p*.5,0,y*.5)})
    return [*k[:6],(1.60,ol(4),k[6][2],sm),(2.1,ol(15,-3),k[6][2],sm),(3.1,ol(17,-5),k[6][2],sm),(4.3,dict(ol(12,-2),expr='attention01'),k[6][2],sm)]
nova('conjd',dict(A['conj'][0]),confere(),ref=1.6,passo=1,mao=.25)
def toca(n):
    c,k,d,tr=A[n]; o=dict(OP.get(n,{}))
    import moc as M_
    if n in M_.ATUA: m_,p_=M_.ATUA[n](); o.update(moc=m_,peso=p_)
    if o.pop('novo',0): grava(n,c,k,d,tr,**o)
    else: t2=(lambda t:tr(t-1.2) if t>1.2 else None) if tr else None; grava(n,c,desde0(k),4.25,t2,**o)
if __name__=='__main__':
    for n in NOMES: toca(n)
