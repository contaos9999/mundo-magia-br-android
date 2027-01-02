import numpy as np
def le(f):
    L=open(f).read().split('\n'); J=[];pil=[];i=0
    while not L[i].strip().startswith('MOTION'):
        w=L[i].split()
        if w and w[0] in('ROOT','JOINT'): J.append(dict(n=w[1],p=pil[-1] if pil else -1,ch=[])); cur=len(J)-1
        elif w and w[0]=='End': J.append(dict(n=J[pil[-1]]['n']+'_fim',p=pil[-1],ch=[])); cur=len(J)-1
        elif w and w[0]=='{': pil.append(cur)
        elif w and w[0]=='}': pil.pop()
        elif w and w[0]=='OFFSET': J[pil[-1]]['o']=np.array(list(map(float,w[1:4])))
        elif w and w[0]=='CHANNELS': J[pil[-1]]['ch']=w[2:]
        i+=1
    nf=int(L[i+1].split()[1]); ft=float(L[i+2].split()[2]); D=np.array([list(map(float,x.split())) for x in L[i+3:i+3+nf] if x.strip()]); return J,D,ft
def rot(e,a):
    a=np.radians(a); c,s=np.cos(a),np.sin(a); z=np.zeros_like(c); o=np.ones_like(c)
    M={'X':[o,z,z,z,c,-s,z,s,c],'Y':[c,z,s,z,o,z,-s,z,c],'Z':[c,-s,z,s,c,z,z,z,o]}[e]; return np.stack(M,-1).reshape(a.shape+(3,3))
def fk(J,D):
    "rotacoes globais (T,J,3,3) e posicoes, y para cima"
    T=len(D); R=np.zeros((T,len(J),3,3)); P=np.zeros((T,len(J),3)); k=0
    for j,q in enumerate(J):
        l=np.tile(np.eye(3),(T,1,1)); t=np.tile(q['o'],(T,1)).astype(float)
        for c in q['ch']:
            v=D[:,k]; k+=1
            if c.endswith('position'): t[:,'XYZ'.index(c[0])]=v
            else: l=l@rot(c[0],v)
        if q['p']<0: R[:,j]=l; P[:,j]=t
        else: p=q['p']; R[:,j]=R[:,p]@l; P[:,j]=P[:,p]+(R[:,p]@t[...,None])[...,0]
    return R,P
