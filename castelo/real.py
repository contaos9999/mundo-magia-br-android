"""Cenas realistas dos feiticos: pessoas de verdade, varinha na mao, luz, fumaca e fogo em volume."""
import sys,os; import gente as P; from feit import *; import feit as F
Eu=__import__('mathutils').Euler
def vol(dens,cor=(1,1,1),emi=None,forca=0,esc=3,det=6,corte=(.45,.75),forma='esfera',z0=None,ani=0,dist=1.2):
    """material de volume com ruido: fumaca (so espalha) ou luz/fogo (emite)"""
    m=bpy.data.materials.new('vol'); m.use_nodes=True; t=m.node_tree; n=t.nodes; n.clear(); L=t.links; o=n.new('ShaderNodeOutputMaterial'); tc=n.new('ShaderNodeTexCoord'); no=n.new('ShaderNodeTexNoise'); no.inputs['Scale'].default_value=esc; no.inputs['Detail'].default_value=det; no.inputs['Distortion'].default_value=dist
    mp=n.new('ShaderNodeMapping'); mp.inputs['Location'].default_value=(R.uniform(-9,9),R.uniform(-9,9),R.uniform(-9,9)); L.new(tc.outputs['Object'],mp.inputs[0]); L.new(mp.outputs[0],no.inputs['Vector']); r=n.new('ShaderNodeMapRange'); r.inputs[1].default_value=corte[0]; r.inputs[2].default_value=corte[1]; L.new(no.outputs[0],r.inputs[0])
    if forma=='esfera': g=n.new('ShaderNodeTexGradient'); g.gradient_type='SPHERICAL'; L.new(tc.outputs['Object'],g.inputs[0]); borda=g.outputs[1]
    elif forma=='livre': g=n.new('ShaderNodeValue'); g.outputs[0].default_value=1; borda=g.outputs[0]   # fio solto em qualquer lugar da sala
    else:            # tubo: some longe do eixo z e nas pontas
        sp=n.new('ShaderNodeSeparateXYZ'); L.new(tc.outputs['Object'],sp.inputs[0]); a=n.new('ShaderNodeVectorMath'); a.operation='MULTIPLY'; a.inputs[1].default_value=(1,1,0); L.new(tc.outputs['Object'],a.inputs[0]); b=n.new('ShaderNodeVectorMath'); b.operation='LENGTH'; L.new(a.outputs[0],b.inputs[0]); c=n.new('ShaderNodeMapRange'); c.inputs[3].default_value=1; c.inputs[4].default_value=0; L.new(b.outputs['Value'],c.inputs[0]); borda=c.outputs[0]
    pw=n.new('ShaderNodeMath'); pw.operation='POWER'; pw.inputs[1].default_value=1.6; L.new(borda,pw.inputs[0]); mu=n.new('ShaderNodeMath'); mu.operation='MULTIPLY'; L.new(r.outputs[0],mu.inputs[0]); L.new(pw.outputs[0],mu.inputs[1]); d=n.new('ShaderNodeMath'); d.operation='MULTIPLY'; d.inputs[1].default_value=dens; L.new(mu.outputs[0],d.inputs[0])
    v=n.new('ShaderNodeVolumePrincipled'); v.inputs['Color'].default_value=(*cor,1); v.inputs['Anisotropy'].default_value=ani; L.new(d.outputs[0],v.inputs['Density'])
    if emi:
        e=n.new('ShaderNodeMath'); e.operation='MULTIPLY'; e.inputs[1].default_value=forca; L.new(mu.outputs[0],e.inputs[0]); L.new(e.outputs[0],v.inputs['Emission Strength'])
        q=n.new('ShaderNodeValToRGB'); q.color_ramp.elements[0].color=(*emi[0],1); q.color_ramp.elements[1].color=(*emi[1],1); q.color_ramp.elements[1].position=.7; L.new(mu.outputs[0],q.inputs[0]); L.new(q.outputs[0],v.inputs['Emission Color'])
    L.new(v.outputs[0],o.inputs['Volume']); return m
def nuvem(c,r,m,rot=(0,0,0)):
    o=K.ball(1,m,(0,0,0),3); o.matrix_world=Matrix.Translation(c)@Eu(rot).to_matrix().to_4x4()@Matrix.Diagonal((*((r,)*3 if not hasattr(r,'__len__') else r),1)); return o
def jato(a,b,r,cor,forca=40,esc=(2.2,2.2,.8),fuma=0):
    """feitico em voo: nucleo de luz que se desfaz em fiapos"""
    a,b=Vector(a),Vector(b); v=b-a; l=v.length; q=v.to_track_quat('Z','Y').to_matrix().to_4x4()
    for rr,f,ct in((r,forca,(.44,.72)),(r*.45,forca*1.6,(.42,.70))):
        m=vol(fuma,(1,1,1),(tuple(x*.9 for x in cor),tuple(min(1,x*.6+.45) for x in cor)),f,3.4,7,ct,'tubo',dist=2.2); o=lathe([(0,0),(1,0),(1,1),(0,1)],m,(0,0,0),24,False); o.matrix_world=Matrix.Translation(a)@q@Matrix.Diagonal((rr,rr,l,1))
        for nd in m.node_tree.nodes:
            if nd.type=='MAPPING': nd.inputs['Scale'].default_value=(.8,.8,l/r*.10)
    for k in range(6): p=a.lerp(b,(k+.5)/6); point(tuple(p),cor,l*9,r*.6)
def brasas(c,rr,n,cor,forca=40,r=(.0015,.006),dirv=(0,0,0),risco=.0):
    """centelhas minusculas e fora de foco, com rastro curto de movimento"""
    m=emit(cor,forca)
    for _ in range(n):
        p=Vector((c[0]+R.gauss(0,rr[0]),c[1]+R.gauss(0,rr[1]),c[2]+R.gauss(0,rr[2]))); s_=R.uniform(*r)*.5*(1 if R.random()<.9 else 1.6)
        if 1: d=(Vector(dirv)+Vector((R.gauss(0,.3),R.gauss(0,.3),R.gauss(0,.3)))).normalized()*max(risco,.025)*R.uniform(.3,1); o=tube([tuple(p),tuple(p+d)],s_*.55,m); o.data.splines[0].points[-1].radius=.15
        else: b_(s_,m,tuple(p),1)
def varinha_real(a,b,cor=None,w=30):
    P.VISTOS.append(("ponta da varinha",Vector(b),False))
    """madeira torneada, gasta pelo uso; a magia e so luz na ponta"""
    a,b=Vector(a),Vector(b); v=b-a; l=v.length; wo=pbr((.16,.075,.03),.38,0,'wood',9,.5); pr=[(0,0),(.011,.002),(.0125,.02),(.009,.035),(.0125,.05),(.0135,.09),(.0115,.13),(.0135,.15),(.010,.165),(.0085,.18),(.0065,l*.7),(.0035,l),(0,l+.001)]
    o=lathe(pr,wo,(0,0,0),28); o.matrix_world=Matrix.Translation(a)@v.to_track_quat('Z','Y').to_matrix().to_4x4()
    if cor: nuvem(tuple(b),.06,vol(0,(1,1,1),(cor,tuple(min(1,x*.5+.5) for x in cor)),45,3.2,6,(.40,.72),dist=2.)); b_(.005,emit(tuple(min(1,x*.4+.6) for x in cor),120),tuple(b),2); point(tuple(b),cor,w,.02); brasas(tuple(b),(.02,.02,.02),14,cor,40,(.0006,.002),tuple(v.normalized()),.03)
def conjura(nome='conj',loc=(-.55,-1.15,0),rz=pi,cor=None,w=30,l=.34,sobe=.42):
    """o bruxo de costas, em primeiro plano; devolve a ponta da varinha"""
    J=P.traz(nome,loc,rz); m=J('wrist.R'); d=(J('finger3-1.R')-m).normalized(); palma=(J('finger3-2.R')+J('finger1-3.R'))/2; d=(d+Vector((.30,0,sobe))).normalized(); a=palma-d*.055; b=a+d*l; varinha_real(a,b,cor,w); return b
CENA=['']
def decor(y):
    "cada feitico num canto diferente do castelo: vitral, tapecaria, nicho de velas ou estante de pocoes"
    n=CENA[0]; 
    if n in('accio','alohomora','ascendio','lumos','nox','revelio','bombarda','') : return
    k=dict(aguamenti=2,confringo=0,depulso=1,descendo=3,expelliarmus=1,expulso=3,flipendo=0,glacius=0,immobulus=3,impedimenta=2,incarcerous=2,incendio=1,lumos_maxima=2,petrificus_totalus=0,protego=1,reducto=1,reparo=3,rictusempra=2,stupefy=1,wingardium_leviosa=0).get(n,0); st=pbr((.25,.22,.21),.82,0,'rock',4,.6); wo=pbr((.16,.075,.03),.5,0,'wood',2.,.6); au=pbr((.62,.40,.13),.34,1,'rock',20,.3); y-=.16
    if k==0:       # vitral alto com o luar entrando
        window((.55,y-.02,1.05),1.25,2.3,0,emit((.16,.28,.72),.55,.8),st,2,.12); ch_=pbr((.03,.03,.035),.5,.8); [tube([(.55-.60,y-.05,1.10+q*.20+d_*0),(.55+.60,y-.05,1.10+q*.20+d_*.72)],.006,ch_) for q in range(-3,9) for d_ in(-1,1)]; area((.55,y-.25,2.3),(.3,.6,.4),(.45,.62,1),34,.9)
    elif k==1:     # tapecaria de veludo com barra dourada
        for x,c in((-.15,(.20,.02,.03)),(1.25,(.03,.05,.20))):
            nx,nz=26,44; V=[(x+(i/nx-.5)*.86,y-.05-.045*sin(i/nx*pi*6+j*.05)*(.4+j/nz),2.75-j/nz*(1.75-.28*abs(i/nx-.5)*2)) for j in range(nz+1) for i in range(nx+1)]; me=bpy.data.meshes.new('t'); me.from_pydata(V,[],[(j*(nx+1)+i,j*(nx+1)+i+1,(j+1)*(nx+1)+i+1,(j+1)*(nx+1)+i) for j in range(nz) for i in range(nx)]); add(me,pbr(c,.95,0,'cloth',30,.5,tuple(v*.5 for v in c)),smooth=True)
            for e in(0,nx): tube([V[j*(nx+1)+e] for j in range(nz+1)],.012,au)
            tube([V[nz*(nx+1)+i] for i in range(nx+1)],.014,au); tube([(x-.52,y-.05,2.78),(x+.52,y-.05,2.78)],.020,au)
    elif k==2:     # arcos de pedra com velas acesas no peitoril
        for x in(-.25,1.15):
            plate([(x+a,1.25+b) for a,b in arch(1.02,1.35)],[[(x+a,1.25+b) for a,b in arch(.80,1.2)]],.16,st,(0,y,0)); box((x,y-.10,1.20),(1.10,.34,.09),st,bev=.012)
            for q in range(5): h=R.uniform(.07,.20); cx=x-.30+q*.15; cyl((cx,y-.14,1.245),(cx,y-.14,1.245+h),.020,pbr((.85,.76,.60),.6)); lathe([(.001,0),(.011,.014),(.007,.034),(.001,.062)],emit((1,.50,.16),24),(cx,y-.14,1.245+h),10)
            point((x,y-.32,1.55),(1,.56,.24),7,.05)
    else:          # prateleira com frascos de pocao
        for z in(1.35,1.85):
            box((.55,y-.10,z),(1.75,.24,.045),wo,bev=.006)
            for q in range(10):
                c=R.choice(((.10,.45,.20),(.45,.10,.08),(.12,.20,.55),(.50,.32,.05),(.32,.10,.45))); r=R.uniform(.040,.062); h=R.uniform(.13,.24); gl=pbr(c,.12,0,'rock',3,.02); gl.node_tree.nodes['Principled BSDF'].inputs['Transmission Weight'].default_value=.55; lathe([(0,0),(r,0),(r*1.05,h*.15),(r,h*.5),(r*.35,h*.72),(r*.33,h*.95),(r*.45,h),(0,h)],gl,(-.22+q*.172,y-.10,z+.024),24); cyl((-.22+q*.172,y-.10,z+.02+h),(-.22+q*.172,y-.10,z+.05+h),r*.34,wo)
def salao(tocha=True,fundo=3.2):
    """corredor de pedra a noite, tocha quente de um lado e luar do outro"""
    world((.03,.04,.09),.25); st=pbr((.19,.17,.17),.88,0,'brick',1.7,.9); ch=pbr((.11,.10,.12),.32,0,'floor',1.0,.45,(.045,.045,.06)); ar=pbr((.25,.22,.21),.82,0,'rock',4,.6)
    box((0,fundo,2),(9,.3,4.4),st); box((-2.3,0,2),(.3,9,4.4),st); box((2.5,0,2),(.3,9,4.4),st); box((0,0,-.05),(9,10,.1),ch)
    for x in(-1.55,1.75): lathe([(.24,0),(.24,.10),(.18,.16),(.165,2.5),(.25,2.68),(.25,2.8)],ar,(x,fundo-.28,0),32)
    if tocha:
        for x,y in((-1.55,fundo-.55),(1.75,fundo-.55)): lathe([(.02,-.30),(.03,-.05),(.055,.0),(.06,.03),(.04,.03)],pbr((.05,.045,.045),.45,.9),(x,y,1.75),20); nuvem((x,y,1.92),(.075,.075,.17),vol(0,(1,1,1),((1,.16,.01),(1,.62,.18)),90,2.2,5,(.30,.62),dist=1.6)); point((x,y-.05,1.95),(1,.52,.20),26,.06)
    fog(.020,(0,0,1.5),(9,9,4),(.75,.82,1),.45)
    decor(fundo)
def filme(alvo=(0,0,1.15),de=(.25,-3.3,1.55),lente=50,foco=None,f=2.0):
    camera(de,alvo,lente,dof=foco or (Vector(alvo)-Vector(de)).length,f=f)
    s=bpy.context.scene; s.view_settings.look='AgX - High Contrast' if True else 'None'
def quadro(alvo,zc=1.22,lente=52,y=-2.55,f=2.8):
    "por cima do ombro do bruxo, foco em quem recebe o feitico"
    de=Vector((.16,y,1.58)); filme((.10,alvo[1]*.3,zc),tuple(de),lente,(Vector(alvo)-de).length,f); area((-1.5,-1.9,2.3),(-.45,-.75,1.35),(1,.72,.45),16,.5); area((.9,-1.5,2.5),(-.3,-.75,1.45),(.45,.62,1),16,.4)
BR=(-.29,-.62,0)
def brilho_lente(p,forca=.35):
    """clarao da lente nas luzes fortes, feito na imagem final"""
    from PIL import Image,ImageFilter,ImageChops
    i=Image.open(p).convert('RGB'); w=i.width; h=i.point(lambda v:max(0,v-150)*2.0); o=i
    for r,k in((w*.012,.5),(w*.04,.35),(w*.11,.28)): b=h.filter(ImageFilter.GaussianBlur(r)).point(lambda v,k=k:v*k*forca/.35); o=ImageChops.screen(o,b)
    o.save(p)

def confere(nome,arq):
    """luz e enquadramento: rosto, varinha e alvo dentro do quadro, nada estourado nem apagado"""
    from bpy_extras.object_utils import world_to_camera_view as w; import numpy as np; from PIL import Image
    c=bpy.context.scene; av=[]
    for n,p,costas in P.VISTOS:
        u=w(c,c.camera,p); m=.02 if costas else .07
        if not(m<u.x<1-m and m<u.y<1-m): av.append(f'{n} fora do quadro ({u.x:.2f},{u.y:.2f})')
    a=np.asarray(Image.open(arq).convert('L')).astype(float); cl=(a>250).mean()*100; es=(a<10).mean()*100; me=a.mean(); h,l=a.shape; ce=a[int(h*.2):int(h*.8),int(l*.2):int(l*.95)].mean()
    if cl>3.5: av.append(f'luz estourada em {cl:.0f}%')
    if es>35: av.append(f'escuro demais em {es:.0f}%')
    if me<32: av.append(f'imagem apagada (media {me:.0f})')
    if me>135: av.append(f'imagem lavada (media {me:.0f})')
    print('CONFERE',nome,f'media {me:.0f} centro {ce:.0f} estouro {cl:.1f}% preto {es:.0f}%','; '.join(av) or 'ok',flush=True); P.VISTOS.clear()
