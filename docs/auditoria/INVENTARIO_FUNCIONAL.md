# Inventário funcional dos 40 módulos

Triagem em 840310c16b6c8522d894062e7ba068e956cd8f52. Cada registro contém os dois requisitos funcionais originais, caminhos de código existentes e lacuna residual. Não é veredito PASS nem inspeção exaustiva de cada linha. Mantêm-se 16 requisitos transversais sem adjudicação integral. Consulte `functional_inventory.json` para o inventário estruturado.

## M01 — Perfis de jogadores (V1.0)

**Requisitos:** RF-01-01, RF-01-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/ProfileScope.kt`, `app/src/main/java/br/com/mundomagia/app/ProfilePracticeRepository.kt`, `app/src/main/java/br/com/mundomagia/app/WandBindingVault.kt`, `app/src/main/java/br/com/mundomagia/app/IndependentV1Panel.kt`.  
**Implementação observada:** Perfis, progresso, preferências Room e vínculo local exclusivos implementados; associação não autentica criptograficamente a varinha.  
**Lacuna/ação:** Validar novos fluxos de troca/vínculo, persistência da seleção após reinício, eventual desvinculação sem varinha conectada e backup; autoria física reservada.

## M02 — Comunicação Bluetooth (V0.1)

**Requisitos:** RF-02-01, RF-02-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/BleLab.kt`, `app/src/main/java/br/com/mundomagia/app/CasterLab.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/ScanGuard.kt`.  
**Implementação observada:** Busca BLE, negociação GATT, fila de uma operação e reconexão manual existem.  
**Lacuna/ação:** Testar controlador de callbacks e cancelamento, replay e concorrência com transporte real/fixture; conexão física e erro 2 dependem de dispositivo.

## M03 — Calibração (V0.1)

**Requisitos:** RF-03-01, RF-03-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/MotionTraining.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PhysicalLearning.kt`, `app/src/main/java/br/com/mundomagia/app/PhysicalLearningPanel.kt`.  
**Implementação observada:** Calibrador sintético e modelo IMU diagnóstico; vínculo por varinha/perfil recém integrado.  
**Lacuna/ação:** Calibração física específica de orientação, viés e intervalo por dispositivo ainda não integrada como fluxo produtivo; desenvolver pipeline e corpus.

## M04 — Reconhecimento de movimentos (V0.1)

**Requisitos:** RF-04-01, RF-04-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/MotionTraining.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PhysicalLearning.kt`, `app/src/main/java/br/com/mundomagia/app/PhysicalLearningPanel.kt`.  
**Implementação observada:** Classificador de toque e modelo IMU diagnóstico segregados.  
**Lacuna/ação:** Produzir classificador físico com rejeição e integração autorizada; medir recall/falsos positivos em corpus independente antes de habilitar atuação.

## M05 — LEDs e vibração (V0.1)

**Requisitos:** RF-05-01, RF-05-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/CasterLab.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/CasterProtocol.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LabSecurity.kt`.  
**Implementação observada:** LED e vibração limitados, sessão com expiração e comandos específicos.  
**Lacuna/ação:** Provar duração/cancelamento e estado em trânsito; não alegar que envio GATT encerrou efeito físico.

## M06 — Livro de feitiços (V1.0)

**Requisitos:** RF-06-01, RF-06-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/IndependentV1.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/CataloguePractice.kt`, `app/src/main/java/br/com/mundomagia/app/CataloguePracticePanel.kt`.  
**Implementação observada:** 52 verbetes e guias editoriais virtuais, busca/favoritos e TTS.  
**Lacuna/ação:** Revisão editorial, direitos de distribuição, gestos oficiais e pronúncia/gravações próprias não comprovados; não usar assets não licenciados.

## M07 — Treinamento (V1.0)

**Requisitos:** RF-07-01, RF-07-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/TouchTrainingPad.kt`, `app/src/main/java/br/com/mundomagia/app/MultimodalTrainingPanel.kt`, `app/src/main/java/br/com/mundomagia/app/CataloguePracticePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalTutor.kt`.  
**Implementação observada:** Treino por toque e combinado, guia de 52 verbetes e escolha acessível.  
**Lacuna/ação:** Integrar registro de prática de guia completo ao histórico sem creditar simulação como reconhecimento físico; revisar demonstração e prova acústica.

## M08 — Duelos (V4.0)

**Requisitos:** RF-08-01, RF-08-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/VirtualDuel.kt`, `app/src/main/java/br/com/mundomagia/app/VirtualDuelPanel.kt`, `app/src/main/java/br/com/mundomagia/app/DuelResultStore.kt`.  
**Implementação observada:** Motor determinístico, bot, arena por turnos, ranking derivado.  
**Lacuna/ação:** Validar fluxo completo de novo PIN/handoff, eventos de duas varinhas e integração entre partida LAN e resultado persistente sem confiar em pontuação fornecida.

## M09 — Jogos interativos (V3.0)

**Requisitos:** RF-09-01, RF-09-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/MiniGame.kt`, `app/src/main/java/br/com/mundomagia/app/MiniGamesPanel.kt`, `app/src/main/java/br/com/mundomagia/app/MiniGameProgressRepository.kt`, `app/src/main/java/br/com/mundomagia/app/VirtualSpellInputPanel.kt`.  
**Implementação observada:** Três modalidades, progresso, respostas canônicas e narração recém integradas.  
**Lacuna/ação:** Testar UI de voz, pausa/retomada durante escuta, catálogo de desafios adicionais conforme Plano Diretor e erro sem penalidade.

## M10 — Automação residencial (V2.0)

**Requisitos:** RF-10-01, RF-10-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/SpellLightPanel.kt`, `app/src/main/java/br/com/mundomagia/app/ResidentialScenePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/SceneSpellPolicy.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/SpellLight.kt`.  
**Implementação observada:** Voz armada e cenas persistentes; Lumos/Nox Matter independente recém acrescentados.  
**Lacuna/ação:** Integração física de gesto ainda bloqueada, validar readback/provedor/expiração e isolamento treino/jogo; não atuar sem concessão individual.

## M11 — Feitiços personalizados (V2.0)

**Requisitos:** RF-11-01, RF-11-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/PersonalSpellPanel.kt`, `app/src/main/java/br/com/mundomagia/app/PersonalSpellStore.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PersonalSpell.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PersonalRecognition.kt`.  
**Implementação observada:** Feitiços personalizados por perfil com prova de treino, PIN, edição/remoção, voz virtual.  
**Lacuna/ação:** Modelos físicos e associação residencial personalizada não habilitados; colisões acústicas/movimento real e revisão de permissões pendentes.

## M12 — Configurações (V0.1)

**Requisitos:** RF-12-01, RF-12-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/LocalPreferencesStore.kt`, `app/src/main/java/br/com/mundomagia/app/ProfilePracticeRepository.kt`, `app/src/main/java/br/com/mundomagia/app/PreferencesPanel.kt`.  
**Implementação observada:** Configuração PT-BR, som, sensibilidade, redução de movimento e preferências por perfil.  
**Lacuna/ação:** Validar consumo em todos fluxos, falha de esquema, backup e aplicação do limiar em modalidades específicas; não confundir configuração com autorização.

## M13 — Reconhecimento de voz offline (V1.0)

**Requisitos:** RF-13-01, RF-13-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/LocalSpeechLab.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/ClosedVocabulary.kt`, `app/src/main/java/br/com/mundomagia/app/VirtualSpellInputPanel.kt`.  
**Implementação observada:** Reconhecedor Android on-device, filtro lexical fechado, escuta explícita.  
**Lacuna/ação:** Disponibilidade de modelo local PT-BR depende do aparelho; corpus acústico, latência, adversarial e cancelamento em UI precisam prova.

## M14 — Narração e pronúncia (V1.0)

**Requisitos:** RF-14-01, RF-14-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/LocalSpeechLab.kt`, `app/src/main/java/br/com/mundomagia/app/SchoolPanel.kt`, `app/src/main/java/br/com/mundomagia/app/AdditionalAdventurePanel.kt`, `app/src/main/java/br/com/mundomagia/app/MiniGamesPanel.kt`.  
**Implementação observada:** Narração TTS offline de catálogo, guias, escola, jogos e aventuras.  
**Lacuna/ação:** Gravações próprias revisadas PT-BR e recursos de reprodução completos ainda faltam; licença e pronúncia não presumidas.

## M15 — Sincronização de voz e movimento (V1.0)

**Requisitos:** RF-15-01, RF-15-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/MixedTrainingFusion.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PhysicalDiagnosticFusion.kt`, `app/src/main/java/br/com/mundomagia/app/MultimodalTrainingPanel.kt`, `app/src/main/java/br/com/mundomagia/app/PhysicalLearningPanel.kt`.  
**Implementação observada:** Fusão toque/voz e combinação IMU/voz em diagnóstico.  
**Lacuna/ação:** Janela configurável e integração da fusão física em pipeline de evento autorizado ainda pendentes; proteger divergência, sessão e identidade.

## M16 — Inteligência adaptativa (V3.0)

**Requisitos:** RF-16-01, RF-16-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/AdaptiveThreshold.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PhysicalLearning.kt`, `app/src/main/java/br/com/mundomagia/app/PhysicalModelVault.kt`, `app/src/main/java/br/com/mundomagia/app/PersonalThresholdStore.kt`.  
**Implementação observada:** Limiar adaptativo local e modelos físicos diagnósticos, rollback e escopo por vínculo.  
**Lacuna/ação:** Validar separação treino/reserva, baseline física e rollback/escopo; backup de modelos físicos não autorizado; modelagem real depende de dados.

## M17 — Escola de magia (V3.0)

**Requisitos:** RF-17-01, RF-17-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/SchoolBook.kt`, `app/src/main/java/br/com/mundomagia/app/SchoolPanel.kt`, `app/src/main/java/br/com/mundomagia/app/SchoolProgressRepository.kt`.  
**Implementação observada:** 28 lições, sete anos, pré-requisitos, créditos, revisão e narração.  
**Lacuna/ação:** Expandir e revisar conteúdo pedagógico e integração com treino de feitiços; validar fluxo de exames e retomada no HEAD.

## M18 — Missões e aventuras (V3.0)

**Requisitos:** RF-18-01, RF-18-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/AdventureBook.kt`, `app/src/main/java/br/com/mundomagia/app/AdventureProgress.kt`, `app/src/main/java/br/com/mundomagia/app/AdditionalAdventurePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/VirtualSpellInput.kt`.  
**Implementação observada:** Quatro histórias com ramos, persistência, voz canônica e narração.  
**Lacuna/ação:** Testar todos ramos, cancelamento de voz e modo sem TV/AR; ampliar missões e gestos virtuais integrados se previstos.

## M19 — Companheiro mágico (V3.0)

**Requisitos:** RF-19-01, RF-19-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/CompanionProgress.kt`, `app/src/main/java/br/com/mundomagia/app/CompanionPanel.kt`, `app/src/main/java/br/com/mundomagia/app/LocalDatabase.kt`.  
**Implementação observada:** Companheiro original, evolução/recompensas derivadas de fatos Room.  
**Lacuna/ação:** Revisar conteúdo apropriado, interações adicionais, evolução e comportamento offline de todo fluxo.

## M20 — Realidade aumentada (V5.0)

**Requisitos:** RF-20-01, RF-20-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/SpatialArActivity.kt`, `app/src/main/java/br/com/mundomagia/app/SpatialRenderer.kt`, `app/src/main/java/br/com/mundomagia/app/LocalVisualPanel.kt`.  
**Implementação observada:** ARCore opcional e missão de três âncoras, fallback 2D.  
**Lacuna/ação:** Prova de tracking/ancoragem em hardware e segurança do espaço; persistência/integração com jogos e progressos conforme critério.

## M21 — Transmissão para televisão (V4.0)

**Requisitos:** RF-21-01, RF-21-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/DuelExternalDisplay.kt`, `app/src/main/java/br/com/mundomagia/app/TvLanLink.kt`, `app/src/main/java/br/com/mundomagia/app/OptionalCastPanel.kt`, `app/src/main/java/br/com/mundomagia/app/TvReceiverActivity.kt`.  
**Implementação observada:** Display local e receptor autenticado Android TV, Cast opcional.  
**Lacuna/ação:** Registro/hospedagem Cast autorizado, transmissão para modelos reais, fallback em perda de conexão; integração de aventuras além de estado de duelo.

## M22 — Multiplayer local (V4.0)

**Requisitos:** RF-22-01, RF-22-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/LocalArenaEntry.kt`, `app/src/main/java/br/com/mundomagia/app/LanDuelLink.kt`, `app/src/main/java/br/com/mundomagia/app/LanDuelPanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalDuelHandoff.kt`, `app/src/main/java/br/com/mundomagia/app/WandBindingVault.kt`.  
**Implementação observada:** Arena compartilhada, novo duelo TLS direto entre celulares sem servidor e vínculo local de varinha.  
**Lacuna/ação:** Validar sockets e PIN/controle de ciclo de vida em CI, provar dois aparelhos Wi-Fi e duas varinhas; não confundir convite com autoria física.

## M23 — Multiplayer remoto opcional (V5.0)

**Requisitos:** RF-23-01, RF-23-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/PrivateRoomPanel.kt`, `app/src/main/java/br/com/mundomagia/app/PrivateRoomClient.kt`, `integrations/multiplayer/server.py`.  
**Implementação observada:** Salas HTTPS privadas, convite, ranking opcional e laboratório real.  
**Lacuna/ação:** Provisionamento autorizado externo, expiração/revogação e teste de indisponibilidade no HEAD; não contratar servidor.

## M24 — Campeonatos e rankings (V4.0)

**Requisitos:** RF-24-01, RF-24-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/DuelResultStore.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/VirtualDuel.kt`, `integrations/multiplayer/ranking.py`.  
**Implementação observada:** Ranking familiar e liga privada, resultado derivado de jogo real.  
**Lacuna/ação:** Torneios completos e persistência de ranking LAN entre celulares ainda não implementados; identidade/resultado não confiáveis exigem política específica.

## M25 — Medalhas e conquistas (V3.0)

**Requisitos:** RF-25-01, RF-25-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/CompanionProgress.kt`, `app/src/main/java/br/com/mundomagia/app/CompanionPanel.kt`, `app/src/main/java/br/com/mundomagia/app/LocalDatabase.kt`.  
**Implementação observada:** Conquistas derivadas de fatos persistidos, sem duplicação declarada.  
**Lacuna/ação:** Verificar todas modalidades/versões e critérios de reprocessamento, integrar novas conquistas somente com eventos comprovados.

## M26 — Professor virtual (V3.0)

**Requisitos:** RF-26-01, RF-26-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalTutor.kt`, `app/src/main/java/br/com/mundomagia/app/AdaptiveAdventurePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/IndependentExpansion.kt`.  
**Implementação observada:** Professor adaptativo determinístico e instruções de toque.  
**Lacuna/ação:** Ampliar recomendações orientadas a feitiços e resposta contextual por jogo/escola; avaliar ausência de avaliação falsa.

## M27 — Editor de cenas residenciais (V2.0)

**Requisitos:** RF-27-01, RF-27-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/ResidentialScenePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/ResidentialScene.kt`, `app/src/main/java/br/com/mundomagia/app/ResidentialSceneSummary.kt`.  
**Implementação observada:** Editor persistente, janela, etapas, prévia e resultado parcial; Matter independente integrado.  
**Lacuna/ação:** Restaurar somente quando capacidade e consentimento explícitos; descoberta/capacidade multi-provider e revogação integral ainda precisam revisão.

## M28 — Agendamento de automações (V2.0)

**Requisitos:** RF-28-01, RF-28-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/LightingSchedulePanel.kt`, `app/src/main/java/br/com/mundomagia/app/LightingScheduleWorker.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LightingSchedule.kt`.  
**Implementação observada:** Agendamento limitado a iluminação autorizada, janela, fuso, validade.  
**Lacuna/ação:** Provar WorkManager, reboot/relógio e revogação em trânsito; sem promessa de horário exato nem ampliação perigosa.

## M29 — Home Assistant (V2.0)

**Requisitos:** RF-29-01, RF-29-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/HomeAssistantTransport.kt`, `app/src/main/java/br/com/mundomagia/app/HomeIntegrationPanel.kt`, `app/src/main/java/br/com/mundomagia/app/ResidentialDiagnosticPanel.kt`.  
**Implementação observada:** Transporte HA HTTPS e laboratório real, leitura e execução com readback.  
**Lacuna/ação:** Provar estado/capacidade por dispositivo, armazenamento protegido quando autorizado; integrações sensíveis permanecem restritas.

## M30 — Matter (V2.0)

**Requisitos:** RF-30-01, RF-30-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/MatterCommissionPanel.kt`, `app/src/main/java/br/com/mundomagia/app/IndependentMatterPanel.kt`, `integrations/matter/controller.py`, `integrations/matter/native_lab.py`.  
**Implementação observada:** Controlador CHIP host Linux e laboratório virtual aprovados em HEAD anterior; app cliente, cenas; SDK opcional.  
**Lacuna/ação:** Controlador embarcado no Android sem Google ainda não concluído; hub/Thread e comissionamento físico, fabric e revogação reais.

## M31 — Integrações com fabricantes (V2.0)

**Requisitos:** RF-31-01, RF-31-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/LgNativeRemote.kt`, `app/src/main/java/br/com/mundomagia/app/SamsungRemote.kt`, `app/src/main/java/br/com/mundomagia/app/AtvNative.kt`, `app/src/main/java/br/com/mundomagia/app/LightAdapters.kt`, `app/src/main/java/br/com/mundomagia/app/TvWake.kt`.  
**Implementação observada:** Adaptadores nativos LG/Samsung/Android TV, Hue e wake; TLS revisado no HEAD anterior.  
**Lacuna/ação:** Compatibilidade por modelo, readback físico, certificados públicos verificados, climatização/tomadas em leitura segura; não liberar cargas de risco.

## M32 — Controle parental (V0.1)

**Requisitos:** RF-32-01, RF-32-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/ParentPinVault.kt`, `app/src/main/java/br/com/mundomagia/app/ParentPinSetupPanel.kt`, `app/src/main/java/br/com/mundomagia/app/MainActivity.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LabSecurity.kt`.  
**Implementação observada:** Cadastro independente, PIN protegido, parada central e gates específicos.  
**Lacuna/ação:** Política única cobrindo operações, limite de volume e equipamento; prova de revogação em trânsito e recuperação/troca do PIN requer política específica.

## M33 — Privacidade e segurança (V0.1)

**Requisitos:** RF-33-01, RF-33-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/PinnedTvTrust.kt`, `app/src/main/java/br/com/mundomagia/app/TvCredentialVault.kt`, `app/src/main/java/br/com/mundomagia/app/WandBindingVault.kt`, `app/src/main/java/br/com/mundomagia/app/LanDuelLink.kt`.  
**Implementação observada:** Keystore, segredos efêmeros e TLS; três achados anteriores tecnicamente examinados.  
**Lacuna/ação:** Auditar novos caminhos LAN e vínculo, armazenamento/log/tráfego e ciclo de vida; nenhuma conclusão automática de falso positivo em novo SHA.

## M34 — Diagnóstico técnico (V0.1)

**Requisitos:** RF-34-01, RF-34-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/DiagnosticExport.kt`, `app/src/main/java/br/com/mundomagia/app/MainActivity.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalConfiguration.kt`.  
**Implementação observada:** Envelope sanitizado, verificação e exportação explícita.  
**Lacuna/ação:** Provar firmware, bateria, códigos em dispositivo e garantir relatório não contém novos identificadores locais.

## M35 — Backup e restauração (V1.0)

**Requisitos:** RF-35-01, RF-35-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/LocalBackup.kt`, `app/src/main/java/br/com/mundomagia/app/LocalBackupPanel.kt`, `app/src/main/java/br/com/mundomagia/app/ProfilePracticeRepository.kt`.  
**Implementação observada:** Backup cifrado schema 7, Room 9, restauração transacional, preferências e dados de jogo.  
**Lacuna/ação:** Validar schemas 1–7, falha atômica e migração; modelos protegidos, credenciais e vínculo físico excluídos; avaliar preferências globais comuns.

## M36 — Simulador de varinha (V0.1)

**Requisitos:** RF-36-01, RF-36-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/Foundation.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/MotionTraining.kt`, `app/src/main/java/br/com/mundomagia/app/MainActivity.kt`.  
**Implementação observada:** Simulador com sessões e fixtures, origem separada.  
**Lacuna/ação:** Paridade da interface de transporte real e fake e negativos em E2E ainda requerem prova/integração.

## M37 — Atualizações e migrações (V0.1)

**Requisitos:** RF-37-01, RF-37-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/LocalDatabase.kt`, `app/src/main/java/br/com/mundomagia/app/LocalBackup.kt`, `scripts/historical_upgrade.py`.  
**Implementação observada:** Migrações explícitas Room 1–9, backup 1–7 e upgrades históricos.  
**Lacuna/ação:** Reexecutar testes do novo schema; versionar e validar contratos de eventos e modelos, sem alterar fontes históricas.

## M38 — Acessibilidade (V1.0)

**Requisitos:** RF-38-01, RF-38-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/AccessibleControls.kt`, `app/src/main/java/br/com/mundomagia/app/CataloguePracticePanel.kt`, `app/src/main/java/br/com/mundomagia/app/LocalVisualPanel.kt`, `app/src/main/java/br/com/mundomagia/app/PreferencesPanel.kt`.  
**Implementação observada:** Cabeçalhos, parada, alternativa por botões e 2D, redução de movimento.  
**Lacuna/ação:** Auditoria completa de TalkBack, contraste, 200%, alvos e todos novos fluxos, alternativas de voz/texto.

## M39 — Caixa original (V0.1)

**Requisitos:** RF-39-01, RF-39-02.  
**Fontes:** `app/src/main/java/br/com/mundomagia/app/CasterLab.kt`, `app/src/main/java/br/com/mundomagia/app/CasterPanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/CasterProtocol.kt`.  
**Implementação observada:** Protocolo caixa e diagnóstico separado.  
**Lacuna/ação:** Hardware/firmware, tampa/presença/USB e efeitos; validar que ausência de caixa não impede núcleo.

## M40 — Futuras varinhas (V5.0)

**Requisitos:** RF-40-01, RF-40-02.  
**Fontes:** `core/domain/src/main/kotlin/br/com/mundomagia/domain/DriverRegistry.kt`, `app/src/main/java/br/com/mundomagia/app/CasterLab.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/CasterProtocol.kt`.  
**Implementação observada:** Registro de driver por serviços/capacidades com recusa de desconhecido.  
**Lacuna/ação:** Integração de drivers futuros por versão, sem modificar núcleo; testes de contrato e dispositivos reais quando existentes.
