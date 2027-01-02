# monta.sh pasta nome saida.mp4 : 12 quadros por segundo viram 24 com movimento interpolado; no impacto valem os quadros intermediarios renderizados; o ultimo quadro fica um instante
set -e; d=$1/$2; w=$(mktemp -d -p .); n=$(ls $d/???.png | wc -l)
ffmpeg -y -loglevel error -framerate 12 -start_number 0 -i $d/%03d.png -vf "minterpolate=fps=24:mi_mode=mci:mc_mode=aobmc:me_mode=bidir:vsbmc=1:scd=fdiff:scd_threshold=4" $w/%04d.png
python3 - $d $w $n <<'P'
import sys,os,glob,shutil; import numpy as np; from PIL import Image
d,w,n=sys.argv[1],sys.argv[2],int(sys.argv[3]); L=lambda p:np.asarray(Image.open(p).convert('L').resize((90,112)),float); S=sorted(glob.glob(w+'/*.png'))
# alinhamento: em que posicao o quadro original k reaparece
ref=[L(f'{d}/{k:03d}.png') for k in range(8,20)]; off=min(range(-4,5),key=lambda o:sum(abs(L(S[2*k+o])-r).mean() for k,r in zip(range(8,20),ref))); q=w+'/f'; os.mkdir(q); j=0
for k in range(n):
    shutil.copy(f'{d}/{k:03d}.png',f'{q}/{j:04d}.png'); j+=1
    if k<n-1:
        h=f'{d}/{k:03d}h.png'; i=2*k+1+off; shutil.copy(h if os.path.exists(h) else S[i] if 0<=i<len(S) else f'{d}/{k:03d}.png',f'{q}/{j:04d}.png'); j+=1
print('deslocamento',off,'quadros',j)
P
ffmpeg -y -loglevel error -framerate 24 -i $w/f/%04d.png -vf "tpad=stop_mode=clone:stop_duration=0.5,format=yuv420p" -c:v libx264 -profile:v high -preset veryslow -crf ${CRF:-25} -movflags +faststart -an $3
[[ $w == ./tmp.* ]] && rm -r "$w"; ls -la $3
