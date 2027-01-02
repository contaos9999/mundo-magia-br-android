# junta.sh <feitico|patrono:bicho> : reune os quadros das maquinas, poe o Patrono de luz e monta o filme a 24 quadros de verdade
set -e; n=$1; o=saida/novo_${n/:/_}; mkdir -p q/f q/mate q/cams "$o"; i=0
for d in baixado/*/; do for s in "$d"*/; do cp "$s"quadros/*.png q/f/; if [ -d "$s"mate ]; then cp "$s"mate/*.png q/mate/; for c in "$s"cams/*.json; do i=$((i+1)); cp "$c" q/cams/$i.json; done; fi; done; done
N=$(ls q/f | wc -l); f=q/f
if [[ $n == patrono:* ]]; then [ "$N" = 150 ]; T=$(nproc); P=(); for k in $(seq 0 $((T-1))); do OMP_NUM_THREADS=1 GRAOS=800000 python -W ignore compoe.py "${n#*:}" q/f q/mate q/cams q/c 150 6.2 $k/$T & P+=($!); done; for p in "${P[@]}"; do wait "$p"; done; f=q/c; else [ "$N" = 101 ]; fi
[ "$(ls $f | wc -l)" = "$N" ]
ffmpeg -y -loglevel error -framerate 24 -i $f/%03d.png -vf "tpad=stop_mode=clone:stop_duration=0.4,format=yuv420p" -c:v libx264 -profile:v high -preset veryslow -crf 21 -movflags +faststart -an "$o/filme.mp4"
ffmpeg -y -loglevel error -i "$o/filme.mp4" -vf "fps=5,scale=300:-1,tile=8x4" -frames:v 1 "$o/tira.jpg"; ls -la "$o"
