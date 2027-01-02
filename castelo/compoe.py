"compoe.py bicho pasta_fundo pasta_mate pasta_cams saida N FIM parte/total [quadros]: junta a floresta e o Patrono de luz"
import sys,json,glob,os; import numpy as np; from PIL import Image; import nevoa
b,F,Mt,Cs,S,N,FIM,pt=sys.argv[1:9]; N=int(N); FIM=float(FIM); i,tot=map(int,pt.split('/')); Q={}; 
for f in glob.glob(Cs+'/*.json'): d=json.load(open(f)); Q.update(d['q'])
K=[int(x) for x in sys.argv[9].split(',')] if len(sys.argv)>9 else list(range(N)); K=[k for k in K if os.path.exists(f'{F}/{k:03d}.png')]; lote=K[len(K)*i//tot:len(K)*(i+1)//tot]; os.makedirs(S,exist_ok=True)
T=lambda k:k/(N-1)*FIM; ts=np.array(sorted(float(t) for t in Q)); tp=np.array([Q['%.4f'%t]['tip'] for t in ts]); ponta=lambda t:np.array([np.interp(t,ts,tp[:,c]) for c in range(3)],'f4')
import tam; c,alt,gi=tam.de(b); NV=nevoa.Nevoa(b,c,ponta,gi,alt,n=int(os.environ.get('GRAOS','420000')))
for k in lote:
    t=T(k); im=np.asarray(Image.open(f'{F}/{k:03d}.png').convert('RGB')); H,W=im.shape[:2]; q=Q['%.4f'%t]; m=np.asarray(Image.open(f'{Mt}/{k:03d}.png').convert('RGBA'))[...,3]/255.
    L=NV.quadro(t,(np.array(q['M']),d['lente']/d['sensor']*max(W,H),W/2-d['sx']*max(W,H),H/2+d['sy']*max(W,H)),W,H); assert np.isfinite(L).all() and L.min()>=0,k; Image.fromarray(nevoa.junta(im,L,m)).save(f'{S}/{k:03d}.png'); print(k,len(NV.NX),flush=True)
