from lib import *
def materials():
    return dict(stone=pbr((.30,.27,.24),.85,0,'brick',1.6,.8),roof=pbr((.055,.075,.11),.55,0,'slate',1.3,.7),glass=emit((1,.50,.14),7,1.3),gold=pbr((.9,.6,.2),.25,1),rock=pbr((.13,.125,.12),.95,0,'rock',.7,1.,(.03,.032,.035)),tree=pbr((.018,.034,.022),.95),wood=pbr((.16,.08,.035),.6,0,'wood',1.))
def castle(M,z=0):
    s,r,g,au=M['stone'],M['roof'],M['glass'],M['gold']
    # great hall to the right, keep in the middle, wings to the left
    hall(8.5,-1,z,6,13,7,5,s,r,g,5,4.4)
    hall(-1,4,z,7,9,9,5.5,s,r,g,4,3.4)
    hall(-8.5,2,z,5.2,9,6,4,s,r,g,3,2.6)
    hall(3.5,8,z+2,6,8,12,6,s,r,g,3,3,rotz=.0)
    tower(1.2,9,z,2.8,27,11,s,r,g,au,rows=6,ang=(-.7,0,.7))
    tower(-5,4.5,z,1.7,19,8,s,r,g,au,rows=5,ang=(-.5,.5))
    tower(-12,0,z-1,2.1,12,7,s,r,g,au,rows=3,ang=(-.5,.5))
    tower(4.6,-1,z,1.35,14.5,7,s,r,g,au,rows=4)
    tower(12.4,5,z,1.9,18,8.5,s,r,g,au,rows=4,ang=(-.5,.5))
    tower(-8.4,8,z,1.3,20,7,s,r,g,au,rows=4)
    tower(7,12,z,1.4,24,8,s,r,g,au,rows=5)
    tower(14.6,-7,z-1,1.5,9,5.5,s,r,g,au,rows=2)
    # entrance
    plate(arch(4.6,6.6),[arch(2.9,4.6)],1.8,s,(-.2,-2.6,z)); plate(arch(2.9,4.6),[],.1,emit((1,.45,.12),3,.8),(-.2,-1.9,z))
    for x in(-2.7,2.3): tower(x,-2.8,z,.75,8.2,3.8,s,r,g,au,rows=2,cren=False)
    # curtain wall
    for (a,b) in(((-12,-1.5),(-3,-5)),((14,-8),(3,-5.4))):
        v=Vector((b[0]-a[0],b[1]-a[1],0));L=v.length;an=math.atan2(v.y,v.x);c=((a[0]+b[0])/2,(a[1]+b[1])/2)
        box((c[0],c[1],z+.9),(L,.8,3.8),s,(0,0,an))
        n=int(L/.95)
        for i in range(n): t=(i+.5)/n; box((a[0]+v.x*t,a[1]+v.y*t,z+3.1),(.5,.8,.7),s,(0,0,an))
def lantern(x,y,z,M,e=60,s=1.):
    ir=pbr((.02,.02,.022),.45,.8)
    lathe([(.16*s,0),(.16*s,.1*s),(.05*s,.18*s),(.045*s,2.2*s),(.12*s,2.3*s),(.2*s,2.36*s)],ir,(x,y,z),12)
    lathe([(.13*s,0),(.19*s,.42*s)],emit((1,.52,.16),16),(x,y,z+2.38*s),6,False)
    for i in range(6):
        a=math.pi/3*i; tube([(x+.135*s*math.cos(a),y+.135*s*math.sin(a),z+2.36*s),(x+.2*s*math.cos(a),y+.2*s*math.sin(a),z+2.82*s)],.012*s,ir)
    lathe([(.26*s,0),(.12*s,.16*s),(.03*s,.24*s),(.05*s,.3*s),(.001,.4*s)],ir,(x,y,z+2.8*s),6,False)
    if e: point((x,y-.35*s,z+2.6*s),(1,.55,.22),e,.12)
