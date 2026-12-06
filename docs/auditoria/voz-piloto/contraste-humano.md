# Fase 02 | Contraste acústico com gravações humanas

Retomada em `e73f11951eb0cbc5a2941532450dcd7c244e5ee3`, na branch `feat/mmbr-fase-02-acustica`. O [checkpoint anterior](https://github.com/contaos9999/mundo-magia-br-android/issues/2#issuecomment-7448357275) documentou uma colisão em que a voz sintética Jeff fez “Nox” e “nós” produzirem a mesma sequência fonética. Esta rodada acrescenta avaliação com fala humana externa e limiares congelados.

## Corpus e protocolo

Foram baixadas 11 gravações do Wikimedia Commons e Lingua Libre com indicação CC0 ou CC BY-SA 4.0. O [manifesto](contraste-humano-manifesto.json) registra autores, licenças, revisões, URL de origem, SHA-1 do Commons e SHA-256 antes e depois da normalização PCM. A consulta às palavras do feitiço e aos exemplos de nomes personalizados localizou oito negativas humanas de “nós”/“noz”, duas leituras de “duro” para controle lexical e uma locução humana de [“Nox” em inglês americano](https://commons.wikimedia.org/w/index.php?oldid=1229147763). A única negativa explicitamente identificada como pt-BR é a [gravação de “nós”](https://commons.wikimedia.org/w/index.php?oldid=1138778608). Uma negativa está documentada como pt-PT. Nas outras seis, a variante portuguesa não está identificada. As duas leituras de “duro” são controles de uma palavra comum que também integra o catálogo. Nenhuma gravação de Nox ou dos nomes personalizados atendeu ao requisito positivo pt-BR nesta coleta.

O ensaio validou o SHA-256 do modelo Wav2Vec2 fonético INT8, os arquivos de voz e os 171 exemplos sintéticos do experimento anterior. Os exemplos foram recuperados como referências, com igualdade de SHA-256 do PCM e comprimento fonético esperado. Nenhum teste anterior de desempenho foi reexecutado. A avaliação recebeu as gravações humanas uma vez, usando o limiar do CTC inicial e as regras por comando do piloto ampliado. Sockets, conexões e envios permaneceram bloqueados por seccomp durante a inferência Linux. O [recibo](contraste-humano-recibo.json) contém em cada caso os fonemas emitidos, os dois primeiros candidatos e as decisões congeladas.

## Resultados

| Classe de amostra | Casos | Resultado do CTC inicial | Resultado do CTC por comando |
| --- | ---: | --- | --- |
| “nós”/“noz”, negativas humanas | 8 | 0 aceitações. Nox foi o primeiro candidato em 7/8 antes do limiar | 0 aceitações |
| “duro”, controles lexicais | 2 | 1/2 correspondências | 1/2 correspondências |
| “Nox”, controle em inglês americano | 1 | Correspondência com Nox. O modelo emitiu `n aː k s` | Rejeição pelo bloqueio de Nox decidido na calibração anterior |
| Positivos de comando em pt-BR | 0 | Sem medição | Sem medição |

A gravação inglesa apresentou o segmento `k` antes de `s`. Oito negativas portuguesas ficaram sem `k` no resultado do decodificador. É evidência dirigida de que o modelo consegue emitir o contraste em uma voz humana, com proximidade relevante ao feitiço na fala portuguesa. A amostra é insuficiente para medir recall pt-BR ou garantir a meta de falsos positivos. O bloqueio calibrado de Nox não foi retirado para aprovar o controle.

## Reprodução e adjudicação

Baixar os originais pelas URLs do manifesto, validar o SHA-256 de origem e normalizar com FFmpeg para PCM WAV, mono, 16 kHz e 16 bits. Foram usados FFmpeg 7.1.5, ONNX Runtime 1.32.0 e os pesos fixados na rodada anterior. Executar `python3 scripts/evaluate_human_acoustic_contrast.py --lab LAB --baseline docs/auditoria/voz-piloto/fonemas-evidencias.zip --manifest MANIFESTO`, com o manifesto no diretório dos WAV. O programa verifica o arquivo de referência, os pesos, as vozes, os hashes do corpus e o idioma de cada positivo. As gravações permanecem fora do repositório.

O manifesto tem SHA-256 `a03e2d3ca00eb38b0b5ab5a852718d234f3a85c19cb536c42f8eb4e2ccbd432b`. O recibo tem SHA-256 `9b36d528e321c6bee838a879ffdd53fe1763b2f5be1e34b489cac2eb093d933d`. A inspeção pós-ensaio confirmou os 11 WAV, a referência dos 171 exemplos, o bloqueio congelado de Nox e a recusa de classificar o controle inglês como positivo pt-BR. As sete matrizes passaram na conferência de SHA-256.

**INT-039 e E2E-006 seguem com evidência parcial.** A revisão técnica assistida é favorável a preservar a evidência humana em staging. O teste não produz execução Android, autorização, fusão multimodal nem análise de tráfego do provedor. Os gates e recibos anteriores permanecem atribuídos aos SHAs produtores. O próximo insumo necessário é um conjunto reservado de positivos humanos pt-BR autorizados para Nox, começando com a intenção “nóks”, e para nomes personalizados. Os positivos devem ser submetidos à mesma rotina de avaliação, mantidos separados da calibração, antes de escolher um motor e acionar o ensaio Android.
