"""da vida a cada cena de feitico: a mesma cena 3D, com luz, fumaca, fogo, pessoas e objetos em movimento.
uso: filme.py <pct> <spp> <threads> <out> <quadros> [de ate passo] nomes...   (5 s; o ultimo quadro e a figura do cartao)"""
import sys,time,types; import real,cenas_base,cenas2,cenas3,cenas,feit; from cenas import *; import lib as L_
MODS=(real,cenas_base,cenas2,cenas3,cenas); pilha=[]; DADOS={}
def marca(nome,tag):
    for m in MODS:
        f=getattr(m,nome,None)
        if f is None or getattr(f,'_orig',None): continue
        def g(*a,_f=f,**k):
            s0=set(bpy.context.scene.objects); r=_f(*a,**k); novos=[o for o in bpy.context.scene.objects if o not in s0]
            for o in novos:
                if tag=='amb' or 'tag' not in o: o['tag']=tag
            if nome=='brasas':
                d=Vector(a[6] if len(a)>6 else k.get('dirv',(0,0,0))); 
                for o in novos: DADOS[o.name]=d
            if nome=='pedras':
                for o in novos: DADOS[o.name]=Vector(a[0])
            return r
        g._orig=f; setattr(m,nome,g)
def prepara():
    try: import cenas3; cenas3.FILMANDO=True
    except ImportError: pass
    for n_,t_ in(('varinha_real','tip'),('rajada','voo'),('jato','voo'),('fiapo','voo'),('raio_','voo'),('labareda','fogo'),('brasas','brasa'),('nuvem','nuvem'),('point','luz'),('salao','amb'),('floresta','amb'),('luzes','amb'),('quadro','amb'),('filme','amb'),('mesa','amb'),('vela','amb'),('decor','amb'),('area','amb'),('fog','amb'),('pedras','pedra'),('folha','folha')): marca(n_,t_)
    gente_viva()
ATORES={('stupefy','conj'):'conjd',('expecto_patronum','conj'):'conjp',('ascendio','subindo'):'salta',('salvio_hexia','subindo'):'alto',('morsmorde','subindo'):'alto',('periculum','subindo'):'alto',('protego','rival'):'rival',('incarcerous','amarrado'):'preso',('finita','amarrado'):'solto',('episkey','rindo'):'cura',('rictusempra','rindo'):'cocega',('impedimenta','correndo'):'corre',('partis_temporus','correndo'):'anda',('repello_muggletum','atordoado'):'vaia',('repello_muggletum','correndo'):'vaib',('homenum_revelio','atordoado'):'esca',('homenum_revelio','rindo'):'escb',('homenum_revelio','correndo'):'escc',('muffliato','atordoado'):'conva',('muffliato','rindo'):'convb',('obliviate','petrificado'):'esquece',('oppugno','atordoado'):'bicado',('confundus','atordoado'):'tonto',('levicorpus','empurrado'):'pendura',('arresto_momentum','empurrado'):'queda',('nox','conja'):'frente',('lumos','conja'):'frente'}
LUGAR={'salta':lambda M:M,'queda':lambda M:Matrix.Translation((.66,1.95,0))@Matrix.Rotation(-.75,4,'Z')@Matrix.Translation((0,-.9,0)),'pendura':lambda M:Matrix.Translation((.44,1.35,0))@Matrix.Rotation(-.30,4,'Z')}
def gente_viva():
    "cada pessoa da cena entra com o movimento gravado no lugar da pose parada"
    f0=P.traz
    if getattr(f0,'_viva',0): return
    def g(nome,loc=(0,0,0),rz=0,s=1.,M=None):
        n=CENA[0]; a=nome[3:] if nome.startswith('at_') else ATORES.get((n,nome)) or (nome if nome in('conj','conja') else None)
        if a is None: return f0(nome,loc,rz,s,M)
        if M is not None: l=M.translation; M=LUGAR.get(a,lambda M:Matrix.Translation((l.x,l.y,0))@Matrix.Rotation(M.to_euler().z,4,'Z'))(M)
        elif a in LUGAR: M=LUGAR[a](None)
        k=len(P.VISTOS); J=f0('at_'+a,loc,rz,s,M); o=next(o for o in reversed(list(bpy.context.scene.objects)) if o.type=='EMPTY' and o.instance_collection and o.name.startswith('at_'+a)); o['perf']='at_'+a
        if nome.startswith('conj'): P.VISTOS[k]=(P.VISTOS[k][0],P.VISTOS[k][1],True)
        if not nome.startswith('at_'): o.name=nome
        return J
    g._viva=1; P.traz=g
    for m in MODS:       # a varinha fica presa na mao de quem entrou por ultimo
        v=getattr(m,'varinha_real',None)
        if v is None or getattr(v,'_mao',0): continue
        def w(*a,_v=v,**k):
            s0=set(bpy.context.scene.objects); r=_v(*a,**k); q=[o for o in bpy.context.scene.objects if o.get('perf')]
            if q:
                for o in set(bpy.context.scene.objects)-s0: o['mao']=q[-1].name if not q[-1].name.startswith('conj') or len(q)==1 else q[-1].name
            return r
        w._mao=1; m.varinha_real=w
sm=lambda a,b,t:(lambda u:u*u*(3-2*u))(max(0,min(1,(t-a)/(b-a))))
def mola(a,d,t,x=.12): "chega com um pequeno exagero e assenta"; u=max(0,t-a)/d; return 0 if u<=0 else 1-math.exp(-4.2*u)*cos(u*5.2)*(1) if u<3 else 1
import os as _os; TIP0,VOA,BATE,FIM=.35,.80,1.20,float(_os.environ.get('FIM','4.2'))
def cede(t,fica): 'depois do impacto o clarao cede e deixa ver o que aconteceu'; return fica+(1-fica)*math.exp(-max(0,t-BATE-.25)/.45)
def monta(n):
    "constroi a cena e devolve a lista de movimentos f(t)"
    sc=bpy.context.scene; O_=list(sc.objects); MV=[]; J0={o.name:o.matrix_world.copy() for o in O_}; bpy.context.view_layer.update(); J0={o.name:o.matrix_world.copy() for o in O_}; rr=random.Random(5); cam=sc.camera; tip=next((p for q,p,_ in P.VISTOS if q=='ponta da varinha'),None); tip=Vector(tip) if tip else Vector((0,0,1.5))
    def nos(o):
        m=o.data.materials[0] if getattr(o.data,'materials',None) and len(o.data.materials) else None; return m.node_tree if m and m.node_tree else None
    def volume(o,ganho,sobe):
        t_=nos(o); mp=[q for q in t_.nodes if q.type=='MAPPING']; ms=[(q,tuple(q.inputs['Location'].default_value)) for q in mp]; pv=[q for q in t_.nodes if q.type=='PRINCIPLED_VOLUME']; es=[]
        for q in t_.nodes:       # multiplica densidade e emissao sem mexer no desenho
            if q.type=='MATH' and q.operation=='MULTIPLY' and any(l.to_node.type=='PRINCIPLED_VOLUME' for l in q.outputs[0].links) and not q.inputs[1].is_linked: es.append((q,q.inputs[1].default_value))
        def f(t):
            g=ganho(t)
            for q,v in ms: q.inputs['Location'].default_value=(v[0]+sobe[0]*t,v[1]+sobe[1]*t,v[2]+sobe[2]*t)
            for q,v in es: q.inputs[1].default_value=v*g
            o.hide_render=g<.004
        MV.append(f)
    import acoes; acoes._C.clear(); MA=[o for o in O_ if 'mao' in o]
    if n=='nox':      # a brasa e o fio de fumaca saem da ponta, entao vao com a mao
        for o in O_:
            if 'mao' not in o and o.type!='CAMERA' and o.type!='EMPTY' and o.get('tag','coisa')!='amb' and MA and ((J0[o.name].translation-tip).length<.08 or o.type=='MESH' and (J0[o.name]@(sum((Vector(b) for b in o.bound_box),Vector())/8)-tip).length<.6): o['mao']=MA[0]['mao']; MA.append(o)
    MA=MA; VI=[o for o in O_ if o.type=='EMPTY' and o.get('perf')]; AT={o.name:acoes.ator(o) for o in VI}
    def zera(t):
        for o in O_:
            if o.type!='CAMERA': o.matrix_world=J0[o.name]
    MV.append(zera); MV+=[AT[o.name] for o in VI]
    osc=lambda t,k:1+.10*sin(t*9.1+k)+.07*sin(t*17.3+k*2.1)
    for i,o in enumerate(O_):
        tg=o.get('tag','coisa'); M0=J0[o.name]; lu=o.type=='LIGHT'; vo=o.type=='MESH' and nos(o) and any(q.type=='PRINCIPLED_VOLUME' for q in nos(o).nodes); k=i*.7
        if tg=='amb':
            if lu and o.data.type=='POINT': e0=o.data.energy; MV.append(lambda t,o=o,e0=e0,k=k:setattr(o.data,'energy',e0*osc(t,k)))
            elif vo: volume(o,lambda t,k=k:osc(t,k),(0,0,-1.1) if max(o.dimensions)<.6 else (.03,.02,-.02))
        elif tg=='tip':
            G=lambda t,k=k:sm(TIP0,TIP0+.35,t)*(1+.9*math.exp(-((t-VOA)/.13)**2))*osc(t,k)
            if lu: e0=o.data.energy; MV.append(lambda t,o=o,e0=e0,G=G:setattr(o.data,'energy',e0*G(t)))
            elif vo: volume(o,G,(0,0,-.9))
            elif o.dimensions.length<.03 or o.name in DADOS: MV.append(lambda t,o=o:setattr(o,'hide_render',t<TIP0+.1))
        elif tg=='brasa' and o.name in DADOS:
            d=DADOS[o.name]; sp=o.data.splines[0]; c0=Vector(sp.points[0].co[:3]); vida=rr.uniform(.7,1.5); ini=rr.uniform(0,vida); v=(d.normalized() if d.length else Vector((0,0,.4)))*rr.uniform(.10,.35)+Vector([rr.gauss(0,.06) for _ in range(3)]); t0=BATE-.15 if (c0-tip).length>.12 else TIP0+.1
            def f(t,o=o,c0=c0,vida=vida,ini=ini,v=v,t0=t0,M0=M0):
                u=((t+ini)%vida)/vida; fim=sm(FIM-.5,FIM,t); s_=sin(pi*u)**.5*(1-fim)+fim; o.hide_render=t<t0 or s_<.05; des=(v*(u-.5)*vida+Vector((0,0,-.10*(u*vida)**2)))*(1-fim); o.matrix_world=M0@Matrix.Translation(c0+des)@Matrix.Scale(max(s_,.05),4)@Matrix.Translation(-c0)
            MV.append(f)
        elif tg=='voo':
            if lu:
                e0=o.data.energy; a=min(1,(o.location-tip).length/1.8); MV.append(lambda t,o=o,e0=e0,a=a,k=k:setattr(o.data,'energy',e0*osc(t,k)*sm(VOA+a*.45,VOA+a*.45+.12,t)*cede(t,.45)*(1+1.2*math.exp(-((t-BATE)/.16)**2))))
            elif vo:
                volume(o,lambda t,k=k:osc(t,k)*sm(VOA,VOA+.1,t)*cede(t,.30)*(1+1.3*math.exp(-((t-BATE)/.18)**2)),(0,0,-1.5))
                MV.append(lambda t,o=o,M0=M0:setattr(o,'matrix_world',M0@Matrix.Diagonal((1,1,max(.02,sm(VOA,BATE,t)),1))))
            elif o.type=='CURVE':
                RR=[[p.radius for p in sp.points] for sp in o.data.splines]
                def f(t,o=o,RR=RR):      # a frente do raio avanca afinada e desfeita, nunca cortada reta
                    u=sm(VOA,BATE+.25,t); o.hide_render=u<.02; o.data.bevel_factor_end=max(.02,min(1,u*1.02))
                    for sp,r0 in zip(o.data.splines,RR):
                        n=len(r0)
                        if n>=12:
                            for j,p in enumerate(sp.points): p.radius=r0[j]*max(.02,min(1,(u*1.35*(n-1)-j)/(.35*(n-1))))**.8
                MV.append(f)
            else: MV.append(lambda t,o=o:setattr(o,'hide_render',t<VOA+.1))
        elif tg=='pedra' and o.name in DADOS:
            c=sum((Vector(b) for b in o.bound_box),Vector())/8; fi=M0@c; c0=DADOS[o.name]; c0=c0.lerp(fi,.12)
            import acoes; vc=acoes.voa_cai(o,M0,c0,fi,BATE,(3+k%5,4+k%7,k%3),.30+.02*(i%9),7.)
            def f(t,o=o,vc=vc):
                M=vc(t); o.hide_render=M is None
                if M is not None: o.matrix_world=M
            MV.append(f)
        elif tg=='folha':
            c=M0.translation.copy() if M0.translation.length>.01 else M0@(sum((Vector(b) for b in o.bound_box),Vector())/8); MV.append(lambda t,o=o,M0=M0,c=c,k=k:setattr(o,'matrix_world',Matrix.Translation(c+Vector((.03*sin(t*1.4+k),0,.04*sin(t*1.9+k*2)))*(1-sm(FIM-.5,FIM,t)))@Eu((.15*sin(t*2+k)*(1-sm(FIM-.5,FIM,t)),.2*sin(t*1.6+k)*(1-sm(FIM-.5,FIM,t)),0)).to_matrix().to_4x4()@Matrix.Translation(-c)@M0))
        elif tg=='fogo':
            t_=nos(o); ms=[(q,tuple(q.inputs['Location'].default_value)) for q in t_.nodes if q.type=='MAPPING']; zc=M0.translation.z
            def f(t,o=o,ms=ms,M0=M0,k=k):
                h=max(.02,mola(BATE,.7,t))*(1+.05*sin(t*6+k)); o.hide_render=t<BATE; o.matrix_world=M0@Matrix.Diagonal((min(1,.4+.6*h),min(1,.4+.6*h),h,1))
                for q,v in ms: q.inputs['Location'].default_value=(v[0],v[1],v[2]-1.5*t)
            MV.append(f)
        elif tg in('nuvem','luz'):
            a=BATE-.1+.15*rr.random()
            if lu: e0=o.data.energy; MV.append(lambda t,o=o,e0=e0,a=a,k=k:setattr(o.data,'energy',e0*osc(t,k)*sm(a,a+.3,t)*(1+1.4*math.exp(-((t-BATE-.05)/.15)**2))))
            elif vo:
                volume(o,lambda t,a=a,k=k:sm(a,a+.55,t)*(1+.5*math.exp(-((t-BATE-.1)/.25)**2)),(.05,.03,-.22)); MV.append(lambda t,o=o,M0=M0,a=a:setattr(o,'matrix_world',M0@Matrix.Scale(.55+.45*sm(a,a+1.6,t),4)))
    gente_=[o for o in O_ if o.type=='EMPTY' and o.instance_collection]
    for i,o in enumerate(gente_):
        if o.get('perf'): continue
        M0=J0[o.name]; c=o.name.startswith('conj')
        def f(t,o=o,M0=M0,c=c,i=i):
            r=1-sm(FIM-.5,FIM,t); a=.006*sin(t*2.1+i)*r; b=(-.035*math.exp(-((t-VOA)/.16)**2)+.020*math.exp(-((t-VOA-.35)/.25)**2)) if c else 0; o.matrix_world=M0@Eu((a+b,0,.008*sin(t*1.3+i*2)*r)).to_matrix().to_4x4()@Matrix.Diagonal((1,1,1+.0015*sin(t*2.4+i)*r,1))
        MV.append(f)
    H0={n:a.mao(a.ref).inverted() for n,a in AT.items()}
    def maos(t):
        D={n:J0[n]@AT[n].mao(t)@H0[n]@J0[n].inverted() for n in {o['mao'] for o in MA}}
        for o in MA: o.matrix_world=D[o['mao']]@o.matrix_world
    MV.append(maos)
    C0=J0[cam.name]; f0=cam.data.dof.focus_distance
    def fc(t):       # a camera chega devagar; no impacto, um tremor curto
        u=1-sm(0,FIM,t); q=math.exp(-max(0,t-BATE)/.22)*(t>BATE); cam.matrix_world=Matrix.Translation((.10*u,-.20*u,.03*u))@C0@Eu((.004*q*sin(t*61),.004*q*sin(t*47),0)).to_matrix().to_4x4(); cam.data.dof.focus_distance=f0+.18*u
    MV.append(fc); import acoes; ac=getattr(acoes,n,None)
    if ac: MV+=ac(O_,J0,types.SimpleNamespace(sm=sm,mola=mola,TIP0=TIP0,VOA=VOA,BATE=BATE,FIM=FIM,gente=gente_,tip=tip,t_=lambda o:o.get('tag','coisa'),ponta=lambda t:(lambda q:J0[q]@AT[q].mao(t)@H0[q]@J0[q].inverted()@tip)(MA[0]['mao']) if MA else tip))
    return MV
def mate(p):
    "recorte de quem esta na frente (bruxo e varinha), para o Patrono passar por tras dele"
    import os; d=os.environ.get('MATE')
    if not d: return
    s=bpy.context.scene; O=list(s.objects); v=[o.hide_render for o in O]; c=s.cycles; g=(s.render.film_transparent,c.samples,c.use_denoising)
    for o in O:
        if not(o.name.startswith('conj') or o.get('mao') and o.type=='MESH' and max(o.dimensions)>.2 or o.type=='CAMERA'): o.hide_render=True
    s.render.film_transparent=True; c.samples=6; c.use_denoising=False; s.render.filepath=os.path.join(os.path.abspath(d),os.path.basename(p)); bpy.ops.render.render(write_still=True)
    for o,h in zip(O,v): o.hide_render=h
    s.render.film_transparent,c.samples,c.use_denoising=g
if __name__=='__main__':
    pct,spp,th,out,N=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),sys.argv[4],int(sys.argv[5]); so=[int(x) for x in sys.argv[6].split(',')] if sys.argv[6]!='todos' else None; import os; prepara(); passo=1 if so is None else 2
    for n in sys.argv[7:]:
        try:
            s=reset(640,800,pct,spp); s.render.threads=th; s.cycles.volume_biased=True; s.cycles.volume_step_rate=4.0; s.cycles.volume_max_steps=28; s.render.use_persistent_data=True; s.cycles.seed=3; K._au.clear(); L_._tree.clear() if hasattr(L_,'_tree') else None; O._e.clear(); O.mats(); CENA[0]=n; R.seed(len(n)*7+ord(n[0])); DADOS.clear(); P.VISTOS.clear(); a=time.time(); cenas.U[n].__globals__[cenas.U[n].__name__](); print('montou',n,round(time.time()-a,1)); [setattr(l_,'visible_glossy',False) for l_ in s.objects if l_.type=='LIGHT' and n in('protego','salvio_hexia','muffliato','protego_totalum','repello_muggletum')]; MV=monta(n); os.makedirs(f'{out}/{n}',exist_ok=True)
            for k in so or sorted([*range(N),*(j+.5 for j in range(3,32))]):   # no impacto, quadros de verdade a 24 por segundo
                p=f'{out}/{n}/{int(k):03d}{"h" if k%1 else ""}.png'
                if os.path.exists(p): continue
                a=time.time(); [f(k/(N-1)*FIM) for f in MV]; render(p); brilho_lente(p); mate(p); print(n,k,round(time.time()-a,1),flush=True)
        except Exception as e: import traceback; traceback.print_exc(); print('ERRO',n,repr(e),flush=True)
