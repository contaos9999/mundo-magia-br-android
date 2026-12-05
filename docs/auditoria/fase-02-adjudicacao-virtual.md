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
