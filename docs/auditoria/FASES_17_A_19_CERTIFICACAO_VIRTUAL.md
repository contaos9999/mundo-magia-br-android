# Certificação virtual das Fases 17, 18 e 19

12/12/2026, horário da Bahia. Parecer técnico assistido por IA, favorável ao escopo virtual executado. Candidato Android `44d7b07e12147a8bb1450b2c073d6b864eda2cb1`. O estágio `231e982f5229ce2c1af49fb61de8a4378b904bfc` contém a atualização dos registros e do scanner. O código de produção, as dependências e as matrizes canônicas coincidem nos dois commits.

| Fase | Decisão e escopo |
|---|---|
| 17 · Contratos | Certificada virtualmente na consolidação, rastreabilidade e adjudicação por ID. As provas históricas, parciais e atuais têm origem e cobertura registradas. |
| 18 · Requisitos, testes e compatibilidade | Certificada virtualmente na consolidação dos requisitos e casos e nas 23 trajetórias Android comprovadas, sendo 15 históricas e oito até o APK cumulativo. |
| 19 · Diagnóstico, regressão e segurança | Certificada virtualmente na auditoria e regressão do candidato. Os resultados de diagnóstico, CI, dependências, segredos e análise estática foram conferidos. |

## Fase 17 · Rastreabilidade individual

A [matriz cumulativa](FASES_17_A_19_CONTROLE_DE_EVIDENCIAS.csv) reúne 516 registros, com 40 módulos, 96 requisitos, 123 contratos e 257 casos, incluindo 23 E2E. Os 109 contratos obrigatórios coincidem com o grafo. A [adjudicação dos contratos](integracoes.csv) preserva IDs e semântica. As referências de 35 contratos foram atualizadas após a remoção de dois painéis no aditamento Gesture First. Todos os arquivos Kotlin referenciados como candidatos foram verificados. O auditor estrutural e os sete testes do coletor passaram.

O consolidado histórico 16403074441 registra, entre os 123 contratos, 23 com PASS material no produtor de origem, 57 com prova parcial e 43 sem execução mapeada naquele produtor. No conjunto de 257 casos, o mesmo recibo registra 50 PASS materiais, 133 parciais e 74 sem execução mapeada. O roteiro atual tem 456 vínculos de método para 191 casos e 14 vínculos dedicados. As contagens descrevem as respectivas fontes. Os contratos INT-049 a INT-052 seguem com consumo pelo currículo sem prova material. A validação aprofundada de produtor, consumidor, falha, versão e origem dos dados cabe à Fase 19A.

## Fase 18 · Regressão de atualização

O job 150439230997 compilou os APKs das oito origens e um único destino, com assinatura temporária de laboratório. O ZIP 16589304904 teve CRC e SHA-256 conferidos, incluindo o manifesto de hashes de 36 arquivos. O APK cumulativo tem SHA-256 `d105ee31440f101394344f3d4775977ddaa91c15d811dfcf464e6edc25466a7a` e seu APK de teste, `494050688a5a652b1b728de4346f612e25118c8a49165b1428e3794b229471c2`. O alvo usa Room 11 e versionCode 12. O laboratório trabalhou com APK debug sem mídia privada.

Os oito jobs concluíram a substituição real com `adb install -r` em Android API 35. Os recibos confirmam o mesmo certificado na origem e no destino, `seed` e `verify` com código final aprovado. O ensaio cobre persistência de perfis, treino, favoritos, concessões escolares, preferências e PIN conforme a origem. O laboratório anterior já cobria CV-01 a CV-15 entre versões históricas. Os 15 pares preservam seu escopo de troca de APK. Os requisitos mais amplos de jornadas, flags e verificação física conservam suas próprias evidências.

| Caso | Esquema Room | Origem | Job | ZIP | SHA-256 do ZIP |
|---|---:|---|---:|---:|---|
| HEAD-0 | 2 → 11 | `a56b82fa0112` | 150444439244 | 16591301881 | `1e25c01a347e5b2ca4d7751ae4e79951af94e81c7be37cd4a413b089f88a0d0b` |
| HEAD-1 | 3 → 11 | `a221f39a7be9` | 150444439208 | 16591576218 | `f79f4a0806b83e1fb07922854ba514268918e9c3519faa1041ae305669cd6bbd` |
| HEAD-2 | 3 → 11 | `572cf720a393` | 150444439225 | 16590189599 | `1d2563922a5977b4a7c3b1c739b79de61cdca866063c25ad1efc5fb1c01bc5d7` |
| HEAD-3 | 4 → 11 | `f26f819a3812` | 150444439235 | 16589609915 | `dafc4f35bc20b25cf5703934a09c8c18313ac51fef6e6db9c5d491a68779d5fa` |
| HEAD-4 | 4 → 11 | `1a232c208d67` | 150444439267 | 16592040067 | `628c565054444e10b673f31943b3c1f072e7a9b95a182043c44d48dc86464480` |
| HEAD-5 | 4 → 11 | `c1b3d4150305` | 150444439234 | 16591152522 | `b6893b90ff0694134dc19356759c969b27e0963b83b3e76ce2928c3ae4c1b96e` |
| HEAD-ADVANCED | 8 → 11 | `35bbac5e03fd` | 150444439305 | 16591262503 | `3ceabb81dd2034fd52bc7250ba0e7e29e2c7f38ce7d52a8b2f33d9be958cd57d` |
| HEAD-PHASE04 | 9 → 11 | `b357f8a1649e` | 150444439251 | 16590973933 | `4c08f9712273750d3bc4b56d0b49f0bf3364536c6946833e72c0bff34d0487a5` |

As migrações internas Room 1–10 → 11, a leitura de backups anteriores e o isolamento de perfis complementam a troca do APK. Essa regressão dirigida foi autenticada nas APIs 31, 33, 34 e 35. [Run de compatibilidade](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48914876597) · [Pares históricos](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48142221921) · [Room e backup nas quatro APIs](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48912234942)

## Fase 19 · Diagnóstico, segurança e regressão

| Verificação | Resultado autenticado |
|---|---|
| JVM | 207 testes aprovados em 75 suítes, zero falhas, um teste condicionado à presença do corpus dedicado. ZIP 16590169332. |
| Diagnóstico M34 | 3/3 no candidato, API 35 em modo avião. Contexto de exportação, versão de driver e dados sensíveis, hash e proveniência conferidos. ZIP 16592105462. |
| APK cumulativo | Manifesto mesclado de `br.com.mundomagia.app` sem permissão de microfone, tráfego em claro e backup automático desativados. Biblioteca nativa de PIN presente em arm64-v8a. |
| OSV e OpenSSL | 182 coordenadas verificadas, zero ocorrências retornadas. A consulta da revisão do OpenSSL 3.5.10 retornou zero IDs. ZIP 16589838069. |
| Gitleaks | A rodada inicial sinalizou 22 registros de seis linhas de hashes de artefatos públicos KSP. As ocorrências foram adjudicadas por impressão digital exata. A recuperação exclusiva passou com zero apontamentos. ZIP 16589399670. |
| CodeQL Python | Zero apontamentos no candidato. ZIP 16590139488. |
| CodeQL C/C++ e JS/TS | Zero apontamentos nos ZIPs autenticados 16398321423 e 16396057671. Insumos dessas linguagens iguais, com reaproveitamento por equivalência. |
| CodeQL Java/Kotlin | Três alertas TLS de TV preservados e adjudicados no candidato. ZIP 16589533568. |

O teste JVM condicionado ao corpus foi preservado da certificação do Catálogo 62. O laboratório antecedente autenticou 349 transcrições pt-BR com zero falsos positivos. A regra de reconhecimento lexical, a identificação pessoal, o próprio teste e a receita do laboratório mantêm os mesmos blobs. A única diferença nos 76 caminhos comparados é `CompanionProgress.kt`, que apura recompensas. [Prova anterior do corpus](CATALOGO62_CERTIFICACAO_VIRTUAL_20261211.md)

O alerta em `LgNativeRemote.kt` corresponde a um cliente com PKIX, `CertificatePinner` e conferência explícita de host e da folha. Os dois alertas em `AtvNative.kt` correspondem aos fluxos de pareamento e operação que passam pela mesma política de confiança, com a folha exigida no handshake e conferida antes do uso do socket. Os caminhos e testes de confiança coincidem com o produtor instrumental. Foram autenticados cinco métodos TLS por API em 31, 33, 34 e 35, com rejeição de folha divergente, mTLS, revogação e uso da chave Android não exportável. ZIPs 16401783708, 16398566217, 16402108758 e 16398501802. A conclusão é favorável quanto às alegações específicas dos três alertas, com procedência do certificado de TV e interoperabilidade no equipamento reservadas à campanha. [Adjudicação de segurança](SEGURANCA.md)

A rodada dirigida 48914876597 conserva a conclusão de falha do scanner inicial. Os demais jobs concluíram com sucesso. A recuperação do scanner, 48915366975, foi feita isoladamente, com cobertura integral do histórico e resultado autenticado. A revisão do escopo virtual e a publicação documental preservam os gates da integração protegida. [Rodada dirigida](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48914876597) · [Recuperação de segredos](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48915366975) · [Segurança histórica](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48528013080)

## Etapas pendentes

A **Fase 19A** fica pendente para a auditoria material aprofundada das integrações dos 40 módulos, incluindo os caminhos sem prova completa, segurança por fluxo e revisão das regressões do candidato integrado. A **Fase 20** fica pendente para o APK cumulativo assinado e a campanha única de homologação física, visual e humana. O aceite final inclui a cobertura integral dos casos obrigatórios, medições em equipamento e as proteções do merge.
