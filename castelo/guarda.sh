# leva o resultado para o ramo de saida; varios filmes gravam ao mesmo tempo, entao tenta de novo se outro chegou antes
set -e; c=${1/:/_}; u="https://x-access-token:${TOKEN}@github.com/${GITHUB_REPOSITORY}.git"; r=producao/filmes-3d-saida; w=$(mktemp -d); cd $w; git init -q; git config user.name "github-actions[bot]"; git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
for k in $(seq 1 25); do
 if git fetch -q --depth 1 "$u" $r 2>/dev/null; then git checkout -q -B s FETCH_HEAD; else git checkout -q --orphan s; fi
 mkdir -p $c; cp "$OLDPWD"/saida/$c/* $c/; git add $c; git commit -qm "Filme: $c" || true
 git push -q "$u" s:$r 2>/dev/null && { echo guardado; exit 0; }; sleep $((RANDOM%8+2))
done; echo "nao consegui guardar"; exit 1
