# Catálogo 62 · Auditoria dos gates virtuais em 11/12/2026

HEAD auditado `36b1cf277521a845b047bf0d868e7cb0fffabf3e`, branch `staging/mmbr-catalogue62`. Base certificada pós-F06 `2b8c7caff68701339c580cbd355bdfc621674edf`, PR #23. O checkout `c028655e45469812785df8d6bbdb677bf2f6c200` e o HEAD auditado têm os mesmos arquivos em `app/`, `core/`, Gradle e workflows. A comparação com a base pós-F06 identifica mudanças de código, testes e receitas de empacotamento que exigem provas próprias.

**Resultado**. Autoridade central (C20) e atualização/rastreabilidade das matrizes (C22) favoráveis no escopo comprovado. A matriz resultante tem 21 favoráveis, 5 parciais e 1 bloqueado. O parecer assistido é favorável ao escopo demonstrado. O certificado virtual cumulativo permanece pendente de C10 e C23. A homologação física e o aceite da interface no aparelho permanecem no roteiro após a fase autônoma 20.

## Evidência aproveitada

Os cinco ZIPs seguintes foram relidos e autenticados por SHA-256 e CRC. Os resultados dirigidos têm escopo e versões diferentes. Métodos sobrepostos não são somados.

| Run | Artefato | Evidência |
|---|---|---|
| 48528013129 | 16403074441 | Consolidado pós-F06, checkout bf4d7ae; 257 casos inventariados, 50 materiais aprovados e 207 pendentes na origem. |
| 48550192072 | 16408905720 | Checkout 7ccf3a1. Um método JVM de 124 fixtures, oito métodos API35 e o inventário editorial compilado. |
| 48558222846 | 16412401210 | Checkout 33be2f8. Três métodos da fila de áudio JVM e quatro métodos API35. |
| 48588578091 | 16426895457 | Checkout 2ce2315. 41 métodos JVM e quatro API35. |
| 48652294044 | 16459413432 | Checkout c028655. Cinco métodos API35 cobrindo backup dos IDs retirados, revogação, treino e quiz. Os outros dois jobs foram omitidos. |

O manifesto registra os digests de todos os ZIPs. Os 62 casos gestuais digitais, as 275 reproduções e a aprovação auditiva de 86/86 pelo titular permanecem adjudicados no escopo dos relatórios API37. A equivalência da autoridade central foi confirmada entre o candidato e a prova parental API37. O delta no player do laboratório limita-se à origem das narrações. Os 12 métodos de autoridade, 11 de transferência física e 3 de continuidade de 2ce2315, com insumos centrais preservados, foram cruzados com a jornada Android em c028655 e o relatório API37 de bloqueio/revogação em reprodução.

Foram verificados os sete checksums da baseline, a igualdade dos sete overlays Gesture First com a base pós-F06 e a preservação de IDs e linhas originais nos sete overlays do Catálogo 62. As contagens do manifesto coincidem com os estados de seleção do overlay, inclusive os itens preservados que ainda exigem validação. O auditador estrutural passou. Foram aprovados 20 testes locais de ferramentas de verificação de pacotes, delta editorial e laboratório privado.

## Lacunas virtuais delimitadas

| Critério | Prova que falta | Menor ação verificável |
|---|---|---|
| C10 · Regressões | A prova dirigida no checkout equivalente cobre cinco jornadas na API35 com runtime Android, mas o pós-F06 não cobre automaticamente o delta de catálogo, autoridade consumida na UI, migração e narração. | Conferir os métodos faltantes na evidência oficial e completar somente os métodos e ambientes aplicáveis ao delta. Priorizar caminhos de catálogo, treino, aventura/quiz, backup/migração, admissão gestual, revogação e inicialização/compatibilidade. Os gates protegidos do main são `build`, `android-instrumented (31)` e `android-instrumented (35)`; por ocasião da integração, atender os checks efetivos e a cobertura restante da matriz, inclusive APIs 33/34 se aplicáveis. |
| C23 · Execução obrigatória | As receitas do Android, da narração offline e do empacotamento Matter chamam o reaproveitador da F04. A execução local do planeador do delta com o ZIP F04 autenticado e o inventário compilado confirma 189 reaproveitadas e 86 ausentes naquele insumo. O reaproveitador aborta ao detectar essas chaves, antes da embalagem cumulativa. | Usar o arquivo autorizado já existente em ambiente privado autorizado, mantendo a mesma verificação de inventário, hashes e conteúdo do APK empacotado e as regressões exigidas. Preservar a distribuição privada. Se o produtor público não puder consumir o material, comprovar o trecho privado sem publicação de mídia e manter checks e revisão exigidos pela integração. |
| C25 · Parecer | Revisão assistida favorável à prova disponível, com gates cumulativos pendentes. | Emitir conclusão do certificado virtual após adjudicar C10/C23 no SHA efetivamente testado. |

As classes JVM alteradas que não aparecem no conjunto de XMLs **dirigidos** acima são `CanonicalAdventureRestrictionTest`, `CanonicalGestureRejectionTest`, `CanonicalSpell62Test`, `CanonicalSpellPolicyTest`, `Catalogue62MigrationTest`, `IndependentV1Test`, `MiniGameTest`, `NarrationContentTest`, `SpellAudioEventGateTest`. A ausência neste conjunto não invalida registros de outros laboratórios e não autoriza declarar aprovação coletiva. Comparar caso e insumos antes de nova execução. Home Assistant, Matter nativo, TV e upgrades históricos conservaram as provas já aplicáveis ao próprio escopo. Alterações na embalagem e nos caminhos Android requerem prova específica.

## Verificação do insumo privado e limite do parecer

O APK experimental de uso pessoal foi relido pelo SHA fixado no checkpoint 7600826418. O verificador canônico confirmou exatamente 275 narrações offline sem compressão, byte a byte com o ZIP autorizado, e a correspondência com o inventário compilado no run 48550192072. A biblioteca de 62 sons no APK corresponde ao SHA aprovado. Os dois ZIPs e o APK passaram por CRC. As 189 narrações reaproveitadas coincidem byte a byte com o artefato F04 16224491341. Essa prova de empacotamento recai na variante debug pessoal. O gate cumulativo de release e as regressões restantes ainda exigem seus resultados próprios.

Nesta execução, zero novos workflows e nenhum novo teste de aparelho. O executor disponível não tem Gradle/SDK Android, ADB ou KVM. A lacuna está na execução cumulativa do candidato e no fornecimento autorizado do ZIP privado à etapa de build, não na coleta de novas escutas no S25 Ultra. Nenhuma mídia privada foi publicada. A integração protegida (C26), a campanha física final e o aceite visual permanecem registrados separadamente.

## Retomada · Release privado e regressão JVM no candidato b0a0922

O checkout `b0a092247d399afdbadf51afee8ab326f03658ab` foi compilado em ambiente privado com Gradle 8.9, Temurin 17.0.21.1 e SDK 35. A verificação de PIN usou o artefato 16395673115 com o hash e o checkout originais, sem recompilação dos quatro binários nativos. O inventário de narração foi exportado de novo a partir das classes compiladas. Seu SHA-256 `1fce582585f2a5a22005edc1fb0d63268d0bc650ac31c9d460a7b5d83d9322a1` corresponde ao inventário dirigido já autenticado e os 275 IDs e textos coincidem com a coleção autorizada.

**C23, prova de empacotamento.** `assembleRelease` e `lintVitalRelease` passaram. Foram verificados CRC, 275 clipes sem compressão e correspondência byte a byte, incluindo 189 reaproveitados da F04 e 86 novos aprovados. Foram verificados ainda PIN, pacote `br.com.mundomagia.app`, versão 12, mínimo 31, alvo 35, ausência de microfone e de debug, backup automático e tráfego em claro desativados. O manifesto foi conferido com o verificador do SDK instalado e com o executável Build Tools 35.0.0 usando a biblioteca de execução disponível dos Build Tools 34.0.0. A variante release está sem assinatura de distribuição. Os 62 sons individuais continuam no fluxo privado de importação previsto para a variante release. Os SHA-256 do APK e do ZIP de prova são `706903b5f6aa0a8e9fb8e9cd0086618b846778036468013a33c35c7cb928ad4f` e `4ca135fe018ef9e319cc8371e72c28dafe45c4889f8f3faaed43871bb7a25fe3`. A mídia e o binário são de acervo privado.

O produtor público continua restrito à origem F04. A prova foi obtida com os insumos autorizados pelo caminho Gradle existente `mmbNarrationDir` e os mesmos verificadores canônicos de empacotamento. Trata-se de prova local do candidato. Os checks efetivos de integração continuam vinculados ao GitHub. A dependência de lint 31.7.3, seu conjunto transitivo e o cache local foram saneados com as versões exatas dos repositórios do fabricante e do Maven Central. Nenhuma regra de lint foi removida. O manifesto registra o hash da lista de dependências e do log bem-sucedido.

**C10, regressão JVM.** As nove classes identificadas na auditoria passaram, com 18 métodos e zero falhas, erros ou testes pulados. O manifesto indexa o hash de cada XML. Os APKs debug e de teste do candidato também compilaram. No ambiente local sem aceleração, o emulador API35 não atingiu `boot_completed` no limite da execução dirigida. Resultado de instrumentação desta retomada: zero métodos executados, nenhum novo PASS Android. As evidências API35 anteriores e os resultados reportados no S25 Ultra permanecem aproveitados.

**Veredito.** A prova de empacotamento de produção e a lacuna JVM foram encerradas. Para certificar virtualmente o conjunto de 27 critérios, resta a cobertura cumulativa Android aplicável ao delta (C10 e parcela restante de C23) e a conclusão do parecer C25. Nenhum workflow novo. A aprovação dos checks protegidos, a campanha física e o aceite visual seguem conforme o checkpoint.
