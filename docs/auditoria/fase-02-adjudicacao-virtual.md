# Fase 02 — adjudicação preparatória do recorte virtual

Data: 05/12/2026. Candidato técnico examinado: `f8be745bef8a828f0028f02c08cdbb12834bf7de` (mesmos bytes de produção de 80cbd320, mais governança). Base cumulativa: `2ab29124b090983c19f5ecffefded8f483fb1b3d`. Decisões #7429637725, #7442530721, #7443900204, #7445833278 e #7445880811. Este ledger não é o recibo cumulativo nem altera critérios originais. Registra evidências reais por ID e lacunas, sem PASS MATERIAL inferido.

## Reuso e separação de execução

Conferidos ZIPs e XMLs de 20 artefatos recuperados do GitHub: 15885147734, 15889111707, 15906709164, 15905254353, 15905789250, 15906734335, 15946148707, 15946247053, 15947123754, 15947184055, 15948000018, 15948114816, 15948573843, 15948909408, 15949004064, 15949587835, 15950137092, 15952806529, 15953146798 e 15953322823. Hashes e resultados consultados nos recibos originais. O último ZIP, de captura isolada, contém instrumentação textual e PCAP, não XML JUnit. Não confundir PASS de método com conclusão do run. Os produtores mantêm seus SHAs.

O run 47458187860 (HEAD fcf0fa0e) contém 117 testes por API, 1 falha (recusa de câmera) e 4 skips. Os métodos de backup, contexto voz/narração, conflito, privacidade de vault/exportação, BLE/Caster, TV LAN, Cast, Matter independente e sonda TV passaram nas quatro APIs. A recusa de câmera foi corrigida e passou nos runs 47553282258 (35) e 47554594482 (31,33,34). Nenhum desses métodos foi reexecutado nesta missão. A mudança posterior de produção relativa a 5282f9a limita-se à extração de prepareDiagnosticExport em MainActivity e dispatchFrame em OptionalCastPanel; a primeira não modifica a solicitação de câmera, a segunda é coberta pelo laboratório Cast. A igualdade de árvore de produção a partir de 039875b foi confirmada. Comparar métodos/testes e demais dependências antes de adjudicar o conjunto cumulativo.

O coletor de rotina exige cada vínculo em XML PASS, inclusive os novos vínculos de métodos que só executam em laboratórios dedicados. Na suíte comum, não há assets HA, variante de narração nem opt-in mmbScheduleSafety, mmbAdventureCast, mmbCapture ou mmbVirtualCamera. Isso criaria falhas previsíveis de missing/skipped mesmo com prova dedicada existente. Corrigida a classificação: 309 vínculos de rotina (todos os 290 antigos preservados) + 11 vínculos PARTIAL em phase02_dedicated_bindings.json = 320, sem perda de IDs ou regras COMPLETE (50). O coletor de rotina continua estrito; o consolidado informa separadamente os 11 vínculos e materialVerdict PENDING. As provas dedicadas continuam obrigatórias na certificação virtual, exceto adiamentos expressos; não se ignora uma falha real. 10 vínculos têm recibo positivo a revisar, um não tem recibo exato (microfone sem foreground). Novos testes sintéticos de regressão do roteamento entram no teste de coletor já executado pelo workflow Android existente. Não criar workflow.

## Contratos (26 no recorte; 20 adjudicados anteriormente, seis abaixo)

| ID | Evidência recuperada / decisão preparatória | Lacuna ou ação residual |
|---|---|---|
| INT-039 | Recusa de contexto antigo/futuro, ausente, inválido e revogado no consumidor LocalSpeechLab, 4 APIs no run 47458187860. | **ADIADO quanto ao reconhecimento acústico positivo**; teste exato de microfone concedido sem foreground ainda sem recibo. Preservar privacidade/recusa, não PASS integral. |
| INT-041 | Contextos recusados no run 47458187860; narração MediaPlayer real e revogação nas APIs 31/33/34/35, runs 47552367680/47554594482. | Revisar equivalência dos caminhos e variante; recibo dedicado, não repetir reprodução já comprovada. |
| INT-063 | Gate de política de câmera, recusa real da permissão nas quatro APIs (47553282258/47554594482), sensor virtual CameraX e encerramento na pausa (47560604649). | Vincular cenários de schema inválido/anterior/ausente ao consumidor, conferir resultado de domínio e guarda opt-in posterior. Não confundir E2E-020 com integralidade deste contrato. |
| INT-068 | Cast/TV LAN recusa contexto e troca de receptor, socket autenticado e apresentação externa; 4 APIs nos runs 47458187860 e seletivos; Android emite dois frames para receptor Web (47566822037; método PASS apesar do run FAILURE). | Consolidar matriz de consumidores e versões; transporte físico CAF adiado. |
| INT-093 | TLS independente com versões recusadas (47458187860); cinco métodos SDK (47558225450), comissionamento/atestado/leitura/controle/remoção virtual (47415755629), 17 arquivos equivalentes no relatório Matter. | Conferir versão/indisponibilidade no consumidor de painel nativo, não apenas booleano de autorização; rádio físico, mDNS e cobertura externa DCL não inferidos. |
| INT-094 | Samsung pinado/recusa contexto 4 APIs (47458187860); autorização ATV 4 APIs (47552367680/47554594482); pareamento mTLS e Remote v2 com revogação (47561455888). | Vincular recibos LG WebSocket e demonstrar esquema anterior/inválido/indisponível no consumidor atual de cada interface. |

## Fluxos (13 no recorte; E2E-021 preservado)

| ID | Decisão preparatória e prova | Limite residual |
|---|---|---|
| E2E-001 | Evidência virtual favorável: 47568528397, instrumentação, diagnóstico versionado, zero IP observado e contadores na janela isolada. | Fence de rede do emulador; não prova independência sem isolamento, rádio, varinha física ou áudio. |
| E2E-003 | Evidência virtual favorável na fronteira produtiva: 47557872177, zero envios simulados; 47458187860 BLE/Caster recusam contexto; teste de limpeza BLE 4 APIs seletivas. | Confirmar composição de rotas UI e adjudicação por critério; hardware adiado. |
| E2E-005 | Regra COMPLETE existente; backupAndUpgradePreserveTwoProfilesAndExcludeActualStoredCredentials PASS em 4 APIs do run 47458187860. | Aquele run global falhou por outro método; não reatribuir PASS cumulativo de outro SHA; consolidar regra existente. |
| E2E-006 | Negativas de fusão de eventos vinculadas no domínio, proteção de contexto e narração. | Acústica (TV/narração/voz) explicitamente adiada; não PASS integral. |
| E2E-008 | 47557872177: Lumos e Nox, um comando por evento, leitura de retorno no HA virtual; HA anterior 47415755414. | Eventos decodificados injetados; física/acústica adiadas. |
| E2E-009 | 47560273788: luz confirmada, TV virtual falha, sumário e ausência de reenvio. | Hardware adiado; revisar composição e fixture. |
| E2E-010 | Botão/worker e fila passaram em 47458187860; 47560506021 comprova ocorrência ativa cancelada e janela bloqueada. | Não alegar reversão de comando aceito; conferir opt-in posterior. |
| E2E-011 | 47458187860: conflito, isolamento, catálogo corrompido e autorização do feitiço pessoal PASS nas quatro APIs. | Vincular ausência de associação residencial no consumidor; componente acústico adiado. |
| E2E-013 | 47557872177: casa autorizada, comando único; simulação, replay e revogação sem novo envio. | Não prova reconhecimento acústico nem atuação física. |
| E2E-016 | Retomada e navegação 4 APIs seletivas; 47567743191: PIN inválido não altera luz virtual, válido executa, Room preservado. | Produtor correto 43ecc5bc1a65c166dd78ba64b529036b96f5c942, checkout 1cde8353ae121d2f7de439bc81ff55b5a2465514, run global FAILURE por captura; apenas o XML da aventura PASS. |
| E2E-019 | Política e consentimento de desligamento em 4 APIs seletivas, diálogo real 47560506021. | TV física adiada; não converter callback/fixture em prova de transmissão física. |
| E2E-020 | Regra COMPLETE existente; 4/4 APIs PASS em 47553282258 e 47554594482, recusa real do PermissionController e conclusão 2D. | Reconciliar método e fontes com HEAD final e consolidar recibo cumulativo. |
| E2E-021 | PASS MATERIAL anterior preservado; XML positivo 47458187860. | Não regressão; sem nova promoção por este ledger. |

## Próximos gates

1. Resolver as lacunas virtuais de consumidores e versão do contexto antes de campanha cumulativa; obter recibo de recusa de microfone sem foreground (teste negativo, sem reconhecimento acústico), se ainda exigido no recorte autônomo.
2. Verificar os testes de roteamento, preservar os 257 IDs, 50 regras completas, e integrar as provas dedicadas por produtor/teste, com equivalência fundamentada. Conferir o estado do run Android automático da branch cumulativa.
3. Revisão técnica assistida por IA do candidato consolidado, sem exigir intervenção humana intermediária. Não transformar as quatro evidências favoráveis do parecer #7445631488 em autorização do conjunto.
4. Congelar candidato e executar apenas a campanha necessária após os pré-requisitos do gate #7429637725, com as exceções expressas de física, acústica e revisão humana. Formalizar a certificação virtual somente com evidência e gates aplicáveis; as lacunas adiadas ficam expressas.
5. Última adjudicação material cumulativa preservada: 20/26 contratos, 1/13 E2E, 48/257 casos. FASE 02 AINDA NÃO CERTIFICADA. Não alterar proteção main.


## Fechamento preparatório do recorte virtual — 05/12/2026

Candidato de produção e testes examinado: `7f3ce61c6e52d17ed0357139becbdab39f1abb4e`; referência #7446960772. A prova seletiva que estava pendente no momento do checkpoint terminou **SUCCESS**, run 47577355945 tentativa 1, checkout ab676384c284c9a8fc71268ff397d41073dadd77, API35. ZIP 15957186110 SHA256 d8d56df2d1a8a2c95d59373f3fba4bf3b5d7e92650c56dea98e25ee0abdab630 conferido. Dois XML PASS únicos (Matter e LG, SHA256 8acdc8d9b639b3fef99595e818f43bf4d5bebb4f2f073a8dc398ff980e9e0f50) e recibo textual de instrumentação PASS do método exato de microfone, start 1/finish 0, OK (1 test), código final -1. Dois pacotes SDK históricos preservados, sem rebuild. Recusa de contexto e de microfone sem foreground concluída virtualmente. 183/183 verificações locais da autoridade, gate e política de câmera (119 Matter, 51 TV, 13 câmera); 10/10 adicionais do classificador de prontidão pt-BR com blob de produção 969e4dc9cb5beed6634cc288e67f6579bffdd3ff. Este último não comprova modelo instalado. Nenhum teste acústico positivo.

Os 19 vínculos novos de rotina anteriores foram conferidos individualmente: 17 têm XML PASS em campanhas/seletivos anteriores, 2 (política câmera e prontidão de modelo) têm execução local correspondente e serão coletados no próximo gate normal. Incluídos os dois novos métodos LG e Matter, 310 rotina + 12 dedicados = 322, todos os 320 vínculos históricos, 50 regras COMPLETE e 257 IDs preservados. Os 12 vínculos dedicados agora possuem referência positiva; permanecem PARTIAL e sujeitos à adjudicação separada, não atribuem PASS MATERIAL automaticamente.

### Parecer técnico assistido por IA — prontidão do gate cumulativo
Este parecer avalia a **suficiência preparatória virtual**, não constitui certificação, aprovação humana nem promoção de um resultado histórico para o SHA atual. Provas físicas posteriores e exceções acústicas expressas em #7442530721, #7443900204 e #7445833278. Componentes ainda não submetidos devem continuar classificados como tais.

| Critério residual | Parecer preparatório | Composição e limites |
|---|---|---|
| INT-039 | Negativas comprovadas; positivo acústico ADIADO | m13 quatro APIs, recusa real em API35 15957186110, prontidão local 10/10. Sem reconhecimento válido e proteção integral do áudio. |
| INT-041 | Favorável virtual | Contexto inválido/ausente/anterior/revogado 4/4; MediaPlayer e clipes de variante 4/4 (15946247053,15947123754,15947184055,15948000018). |
| INT-063 | Favorável virtual composicional | Gate câmera 13/13 local; CameraX STREAMING e pausa API35 15949004064; recusa PermissionController e fallback 4/4 15946148707/15947123754/15947184055/15948000018. Mesmos blobs de consumidores e método de recusa; método de câmera apenas ganhou opt-in. Não injeta todas as versões diretamente na Activity. |
| INT-068 | Favorável virtual | Socket TCP real e política Cast/TV LAN 4/4 no run 47572429617 e seletivos, apresentação externa 4/4, frames Android e receptor JS PASS 15952806529. CAF físico posterior. |
| INT-093 | Favorável virtual | TLS Matter independente 4/4, SDK cinco métodos 15948114816, lâmpada virtual 15889111707, contexto native 15957186110; 119 verificações de sete escopos. BLE/Thread físico, mDNS e cobertura DCL universal não inferidos. |
| INT-094 | Favorável virtual | LG TLS/WebSocket e Samsung 4/4 run 47572429617; contexto LG 15957186110; Android TV mTLS e Remote v2 15950137092 e gate ATV 4/4 seletivo; 51 verificações locais do gate LG. Hardware posterior. |
| E2E-001 | Favorável no recorte virtual isolado | Calibração IMU sintética, efeito e diagnóstico SIMULATOR, 15949587835/15953322823. Zero IP observado em janela com fence, não independência de rede em toda situação nem varinha física. |
| E2E-003 | Favorável virtual | Simulação recusada antes de envio; serviço HA 15948573843 contador sem escrita indevida, controle BLE e seleção nas quatro APIs. |
| E2E-005 | Favorável, regra COMPLETE preservada | Backup/upgrade 4/4 no run 47572429617; o run global falhou por E2E-020 antigo. Não alterar veredito formal sem gate novo. |
| E2E-006 | Negativas da fusão comprovadas; acústica ADIADA | Fusão rejeita narração, divergência, replay e contexto revogado; voz real de TV e reconhecimento adiado. |
| E2E-008 | Favorável virtual após fronteira acústica | Evento decodificado Lumos/Nox, HTTPS HA virtual, um comando e estado confirmado 15948573843. O recibo anterior 15885147734 é histórico; não depender de sua equivalência integral. |
| E2E-009 | Favorável virtual | Luz/TV virtual e falha parcial/sem reenvio 15949587835; sumário de UI e motor 4/4. |
| E2E-010 | Favorável virtual | WorkManager e cancelamento ocorrência ativa, janela fechada 15948909408; motor/coordenação 4/4. Comando já aceito não é reversível. |
| E2E-011 | Favorável virtual no critério de conflito | PersonalSpellStorageTest, PersonalCatalogueIntegrationTest e PersonalRecognitionTest: colisão, isolamento e ausência de associação residencial do feitiço pessoal. Sem reconhecimento acústico positivo. |
| E2E-013 | Favorável virtual | Serviço HA 15948573843, sessão Casa autorizada envia uma vez, simulação/replay/revogação bloqueados. |
| E2E-016 | Favorável virtual | Room, retorno local e navegação 4/4 seletiva, PIN inválido/válido, cena virtual 15953146798. Produtor correto 43ecc5bc1a65c166dd78ba64b529036b96f5c942. |
| E2E-019 | Favorável virtual | Motor e diálogo de consentimento específico 15948909408, quatro APIs seletivas. |
| E2E-020 | Favorável, regra COMPLETE preservada | 4/4 recusa do PermissionController e missão 2D concluída; método corrigido e helper idênticos. Não reexecutar HEAD antigo isoladamente. |
| E2E-021 | Preservar adjudicação anterior | Não regressão na campanha final. |

Conclusão preparatória: cinco contratos residuais favoráveis no escopo virtual e um com acústica adiada; onze fluxos novos favoráveis no recorte virtual e um com acústica adiada; E2E-021 anteriormente adjudicado. As novas classificações são parecer de preparação, não os totais materiais oficiais. Preservam-se os critérios originais; nenhuma exceção adicional foi criada. O próximo gate normal cumulativo (Android, Segurança) deve ser executado uma vez no candidato congelado pela sincronização da PR10, sem ci:full nem dispatch adicional; as rotas especializadas da PR10 têm dispensa de rotina já existente, suas evidências permanecem vinculadas. Se algum método/recibo falhar, manter o gate bloqueado, corrigir exclusivamente a causa raiz. Não mesclar main. A certificação virtual dependerá dos resultados e da adjudicação cumulativa final.
