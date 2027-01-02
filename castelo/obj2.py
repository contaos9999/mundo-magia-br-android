import sys,json; import objetos as O; from objetos import *; from hallkit import wand, candle, gente_real
def char(n,x,y,z,rz,s):
    r_=gente_real(n)
    if r_: return r_(K.at(x,y,z,rz,s))
    with bpy.data.libraries.load(f'd_{n}.blend') as(f,t): t.collections=[n]
    c=bpy.data.collections[n]; e=bpy.data.objects.new(n,None); e.instance_type='COLLECTION'; e.instance_collection=c; M=K.at(x,y,z,rz,s); e.matrix_world=M; bpy.context.scene.collection.objects.link(e)
    return {k:M@Vector(v) for k,v in json.loads(c['hands']).items()}
def wandp():
    def f():
        lathe([(0,-1),(.085,-.99),(.095,-.84),(.065,-.74),(.09,-.58),(.06,-.48),(.055,-.3),(.024,.72),(0,.73)],O.DK,seg=24); [lathe([(.075,z),(.095,z+.02),(.075,z+.05)],O.GO) for z in(-.76,-.50)]
        for k in range(3): K.swirl((0,0,-.30+k*.12),.058,.054,.12,1.5,(1,.6,.2),1.2,.006,k)
    rot(f,0,.75,0,(0,0,0),1.02); star(.25,O.E(s=7),(.52,-.06,.58),.08); K.sparks(24,(.45,-.1,.5),(.22,.1,.22),(1,.66,.25),8,(.01,.026)); point((.5,-.5,.5),(1,.6,.25),8,.1)
def casebox():
    box((0,0,-.35),(1.6,.72,.62),O.WD,bev=.03); rot(lambda:box((0,-.36,0),(1.6,.72,.10),O.WD,bev=.03),-1.15,0,0,(0,.36,-.02)); box((0,-.02,-.03),(1.45,.58,.05),pbr((.22,.02,.05),.95,0,'cloth',14))
    for x in(-.62,.62): box((x,0,-.35),(.10,.76,.66),O.GO,bev=.015)
    rot(lambda:lathe([(0,-.55),(.045,-.54),(.05,-.40),(.035,-.3),(.018,.55),(0,.56)],O.DK),0,pi/2,0,(0,-.12,.06)); star(.14,O.E(s=6),(.58,-.15,.14),.05); pl(rr(.24,.26,.04),.06,O.GO,(0,-.38,-.30)); K.sparks(18,(.2,-.1,.35),(.4,.1,.2),(1,.66,.25),8,(.01,.024)); star(.16,O.GO,(0,.02,.52),.03)
def other():
    pl(rr(.95,1.5,.14),.22,pbr((.13,.15,.22),.35,.3)); pl(rr(.76,1.0,.06),.02,pbr((.01,.02,.05),.1),(0,-.12,.14)); b_(.10,O.E((.3,.6,1),5),(0,-.13,.14),sc=(1,.4,1)); [ring(r,.018,O.E((.3,.6,1),3),(0,-.135,.14)) for r in(.2,.30)]; b_(.06,O.GO,(0,-.12,-.56),sc=(1,.5,1))
def luz():
    b_(.34,O.E((1,.60,.18),7,5),(0,0,0),4)
    for i in range(12): a=i*pi/6; L=.92 if i%2==0 else .70; q=tube([(.44*cos(a),0,.44*sin(a)),(L*cos(a),0,L*sin(a))],.045,O.E(s=6)); q.data.splines[0].points[1].radius=.15
    K.sparks(20,(0,-.2,0),(.5,.1,.5),(1,.7,.3),8,(.01,.024))
def escudo(): shield(); K.shell((0,0,0),.98,(.35,.65,1),3)
def flores():
    for x,z,c,s in((0,.38,(.9,.16,.38),1.05),(-.48,-.34,(1,.56,.10),.95),(.48,-.34,(.42,.22,.9),.95)):
        for r,n,w in((.26,8,.17),(.14,6,.11)):
            for i in range(n): a=2*pi*i/n+r*9; b_(w*s,pbr(c,.5),(x+r*s*cos(a),-(.26-r)*.7,z+r*s*sin(a)),3,sc=(1,.35,1))
        b_(.11*s,O.E(s=4),(x,-.12,z),sc=(1,.6,1)); [b_(.18,O.GR,(x+.34*s*cos(a),.08,z+.34*s*sin(a)),3,sc=(1,.2,.5)) for a in(-.6,2.6)]
def mao(m=1):
    h=char('aprendiz',.22,0,-2.12,.30,2.1); t=wand(h['R'],(-.45,-.55,1),O.WD,.85); star(.13,O.E(s=7),tuple(t),.04); K.sparks(20,tuple(t),(.13,.06,.13),(1,.66,.25),8,(.008,.02)); point(tuple(t+Vector((0,-.25,0))),(1,.6,.25),10,.08)
def foto():
    h=char('foto',-.15,0,-2.05,.55,2.1); c=(h['R']+h['L'])/2; d=Vector((sin(.55),-cos(.55),0))
    rot(lambda:(pl(rr(.80,.44,.06),.05,pbr((.03,.04,.07),.3)),pl(rr(.74,.38,.04),.01,O.E((.3,.55,1),3),(0,.03,0))),.1,0,.55,tuple(c+d*.10+Vector((0,0,.08)))); K.sparks(18,tuple(c+d*.5),(.25,.2,.25),(1,.66,.25),8,(.008,.02)); point(tuple(c+Vector((0,-.1,.1))),(.5,.7,1),5,.06)
def pupil():
    h=char('foto',0,0,-.93,.30,1.16); c=(h['R']+h['L'])/2; d=Vector((sin(.30),-cos(.30),0))
    rot(lambda:(pl(rr(.44,.245,.04),.03,pbr((.03,.04,.07),.3)),pl(rr(.41,.215,.025),.01,O.E((.3,.55,1),3),(0,.02,0))),.1,0,.30,tuple(c+d*.08+Vector((0,0,.06)))); K.sparks(16,tuple(c+d*.4),(.2,.15,.2),(1,.66,.25),8,(.008,.018)); point(tuple(c+Vector((0,-.1,.1))),(.5,.7,1),4,.06)
def pstar(on=True): star(.95,pbr((1,.66,.18),.2,.9) if on else pbr((.10,.14,.26),.5,.5),d=.30); 
def gema():
    b=bmesh.new(); bmesh.ops.create_icosphere(b,subdivisions=1,radius=.9); [setattr(v,'co',Vector((v.co.x,v.co.y,v.co.z*1.08))) for v in b.verts]; me=bpy.data.meshes.new('g'); b.to_mesh(me); b.free(); o=add(me,pbr((1,1,1),.16,.45)); o.rotation_euler=(.3,.2,.4)
def ampulheta():
    # mesma curva que o aplicativo usa para empilhar as pedras: largura 1, altura 1/.56
    H=1/.56; top=H/2-H*.085; deep=H*.83
    def half(y): f=min(1,abs(y))*.92; return .05+.33*sin(f*f*(3-2*f)*pi/2)
    g=bpy.data.materials.new('vid'); g.use_nodes=True; t=g.node_tree; t.nodes.clear(); o=t.nodes.new('ShaderNodeOutputMaterial'); mx=t.nodes.new('ShaderNodeMixShader'); tr=t.nodes.new('ShaderNodeBsdfTransparent'); gl=t.nodes.new('ShaderNodeBsdfGlossy'); gl.inputs['Roughness'].default_value=.04; lw=t.nodes.new('ShaderNodeLayerWeight'); lw.inputs[0].default_value=.22; t.links.new(lw.outputs['Facing'],mx.inputs[0]); t.links.new(tr.outputs[0],mx.inputs[1]); t.links.new(gl.outputs[0],mx.inputs[2]); t.links.new(mx.outputs[0],o.inputs[0])
    lathe([(half(y)+.006,top-deep*(y+1)/2) for y in [i/40*2-1 for i in range(41)]],g,seg=72)
    for s in(-1,1): z=s*(H/2-.075); lathe([(0,z-.05),(.43,z-.05)]+[(.43+.05*sin(a*pi/12),z-.05*cos(a*pi/12)) for a in range(1,12)]+[(.43,z+.05),(.36,z+.055),(.30,z+.065),(0,z+.065)],O.GO,seg=96); ring(.385,.016,O.GO,(0,0,z-s*.062),ax='z')
    for i,a in enumerate((pi*.06,pi*.94,pi*1.5 if 0 else pi*.42,pi*.58)):
        if i>1: continue
        lathe([(.022,-H/2+.12),(.034,-H*.34),(.018,-H*.2),(.036,0),(.018,H*.2),(.034,H*.34),(.022,H/2-.12)],O.GO,(.425*cos(a)*1.0,.425*sin(a),0),18)
U=dict(d_wand=wandp,d_box=casebox,d_other=other,e_light=luz,e_shield=escudo,e_flowers=flores,wand_hand=mao,hold_phone=foto,pupil=pupil,star_gold=pstar,star_dim=lambda:pstar(False),gem=gema,hourglass_frame=ampulheta)
if __name__=='__main__':
    px,spp,th,out=int(sys.argv[1]),int(sys.argv[2]),int(sys.argv[3]),sys.argv[4]
    for n in sys.argv[5:] or list(U):
        try:
            s=reset(px,px if n!='hourglass_frame' else round(px/.56),100,spp); s.render.film_transparent=True; s.render.threads=th; K._au.clear(); O._e.clear(); O.mats(); R.seed(5); world((.16,.17,.26),1.0)
            U[n](); area((-3,-4,4),(0,0,0),(1,.80,.55),330,2.2); area((4,-2,1.2),(0,0,0),(.35,.5,1),150,2.5); area((1.5,3.5,3),(0,0,.1),(.65,.75,1),420,1.6); area((0,-6,.3),(0,0,0),(1,.95,.9),60,3)
            if n=='hourglass_frame': c=camera((0,-7.6,0),(0,0,0),100); c.data.type='ORTHO'; c.data.ortho_scale=1/.56
            else: camera((0,-7.6,1.35),(0,0,.0),102)
            s.render.image_settings.color_mode='RGBA'; render(f'{out}/{n}.png')
        except Exception as e: import traceback; traceback.print_exc(); print('ERRO',n,repr(e))
