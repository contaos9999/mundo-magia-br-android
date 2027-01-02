# parte.sh <feitico> <i> <total> : desenha uma parte dos quadros, todos de verdade, 24 por segundo
set -e; q=$1; i=$2; T=$3; t=$(nproc); N=101; mkdir -p cams mate
if [[ $q == patrono_* ]]; then N=150; export FIM=6.2 CAMS=cams MATE=mate; export PATRONO=$([ $q = patrono_grande ] && echo cervo || echo gato); f=expecto_patronum; else f=$q; fi
k=$(seq -s, $i $T $((N-1))); python -W ignore filme.py 90 10 $t qd $N $k $f; mkdir -p parte/$q; cp -r qd/$f parte/$q/quadros; [ -n "$MATE" ] && cp -r cams mate parte/$q/ || true; python -c "import glob,sys;n=len(glob.glob('parte/$q/quadros/*.png'));print(n);sys.exit(n!=len(range($i,$N,$T)))"
