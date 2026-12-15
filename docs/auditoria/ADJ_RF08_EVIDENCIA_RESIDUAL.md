# ADJ-RF-08 — contrato de evidência complementar
Base de homologação: 85/96 (checkpoint #7743337571). Candidato de produção d3da33dffd63f6b4a71b90d331b598327b840f39. Workflow dirigido publicado em ac1e5d49f506ff2c121583068a91535363a4d0ed; não executado. Meta 93/96, não certificação antecipada.

## Seleção residual
| RNF | Preservar | Prova residual obrigatória |
|---|---|---|
| 01 | Capturas 16823999607, backup e ausência de microfone | Logs canário sintéticos, atribuição UID com controle positivo, cobertura de fluxos offline. O teste uidAttributionPositiveControl exige argumento mmbCapture=true e captura real; não contar execução simples como prova. |
| 03 | 62 sequências digitais, aprendizagem sintética | Corpus consentido independente por jogador, classe e faixa etária, macro recall >=95%, matriz de confusão e intervalos. Fixtures não substituem corpus. |
| 04 | CanonicalGestureRejectionTest: 196 sequências não atribuídas e 3782 cruzamentos previstos no código; recuperar XML antes de afirmar PASS | Negativos reais por tentativa, taxa <=1%, zero comandos fora da sessão, áudio concorrente; não misturar os denominadores sintético e real. |
| 05 | 16825112576: p95 JVM; medições pessoais anteriores | Relógio monotônico no aparelho de referência, finalização até evento/efeito definido, carga registrada, p95 <=300ms, amostra bruta, hash do APK. |
| 07 | Jornadas locais aprovadas nas quatro APIs | Inventário completo de fluxos essenciais, somente lacunas com internet desligada e BLE ativo, sem pacote acústico, prova de estado e resultado por fluxo. |
| 08 | 275 narrações e 86 revisões editoriais reportadas | Equivalência byte a byte do áudio aprovado; inventário de strings visíveis, erros e revisão residual. |
| 09 | APIs 31/33/34/35 e diagnóstico pessoal API37 | Cobertura exigida da API37, não apenas 19 seletores dirigidos; BLE físico quando aplicável. |
| 10 | OSV 182 dependências zero achados, Gitleaks vazio | Adjudicação dos três achados TLS do SARIF 16825393131 e rastreabilidade dos 257 casos; recuperar resultados existentes antes de rodar lacunas. |

## Regras de admissão
Nenhuma aprovação por ausência de evidência. Nenhuma repetição das quatro APIs, JVM ou scans equivalentes. Evidências físicas privadas ficam locais, sem upload de áudio, dados identificáveis ou corpus infantil. A revisão independente deve apontar o SHA exato do workflow a executar. Não alterar main. O workflow ac1e5d49 é somente um subconjunto: não promover como candidato integral nem executar antes de corrigir a admissão do controle de captura e verificar os seletores compilados. Esta nota não constitui autorização de execução ou homologação.
