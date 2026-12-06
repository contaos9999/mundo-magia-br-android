# Fase 02 | Pré-gate acústico en-US

Este recibo preserva somente a triagem material executada sobre o HEAD
`19cfc85e3b6cf734b3187ff2300e9ac5a829a163`. Não é certificação, benchmark
reservado, prova Android, prova de privacidade dinâmica nem aprovação para
integrar um motor.

O Gate A descartou `vosk-model-small-en-us-0.15`: 59 dos 68 tokens únicos do
catálogo de 57 nomes não existem no modelo. A gramática dinâmica do Vosk não
adiciona pronúncia acústica aos termos ausentes. Portanto, o corpus completo e
qualquer integração foram evitados.

O Gate B comparou seis frases críticas em PCM sintético de desenvolvimento.
O modelo Zipformer 20M mobile não reconheceu exatamente nenhuma das seis.
Moonshine Tiny também não reconheceu exatamente nenhuma. Moonshine Base
reconheceu exatamente apenas `Lumos`, produzindo 1/6. Não há negativos,
amostras humanas, calibração reservada, confiança de aceitação, garantia de
generalização ou prova Android nesse conjunto.

O arquivo `en-us-preflight.json` congela os hashes dos pacotes, árvores e WAVs,
licenças observadas, transcrições e adjudicação. Nenhum candidato foi aprovado:

| Critério | Estado |
| --- | --- |
| Motor acústico | Não selecionado |
| Modelo Android | Não integrado |
| Feitiços validados | 0/52 oficiais e 0/5 personalizados |
| Macro recall | Não medido; corpus insuficiente |
| Negativos críticos | Não medidos |
| Pronúncia didática | Não promovida |
| INT-039 | Parcial, sem positivo acústico |
| E2E-006 | Parcial, sem jornada PCM real |
| Certificação acústica virtual | Pendente |

Não houve alteração do código de reconhecimento, das matrizes, da autoridade
central ou dos workflows. A causa bloqueante é a ausência de cobertura lexical
ou de precisão crítica no gate mínimo. A próxima missão deve partir da hipótese
materialmente diferente de um modelo en-US ou arquitetura fonética que entregue
léxico extensível verificável, rejeição calibrada e prova humana reservada
antes de qualquer integração Android.
