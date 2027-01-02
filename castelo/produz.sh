# produz.sh <feitico|patrono:bicho> : foto final, 59+9 quadros e o filme
set -e; n=$1; c=${n/:/_}; t=$(nproc); mkdir -p saida/$c
if [[ $n == patrono:* ]]; then export PATRONO=${n#*:}; q=expecto_patronum; sf=22; sv=12; else q=$n; sf=16; sv=6; fi
python -W ignore cenas.py 100 $sf $t fin $q; cp fin/$q.png saida/$c/foto.png
python -W ignore filme.py 75 $sv $t fl 50 todos $q; ls fl/$q/*.png | wc -l; bash monta.sh fl $q saida/$c/filme.mp4
python - $q saida/$c/tira.jpg <<'P'
import sys,glob; from PIL import Image
F=sorted(f for f in glob.glob(f'fl/{sys.argv[1]}/???.png')); O=Image.new('RGB',(2400,600))
for k,i in enumerate((0,10,14,18,26,len(F)-1)): a=Image.open(F[i]).convert('RGB').resize((400,500)); O.paste(a,(k*400,0))
O.save(sys.argv[2],quality=88)
P
