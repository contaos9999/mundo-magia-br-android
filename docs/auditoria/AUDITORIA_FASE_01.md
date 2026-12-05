# Auditoria material da Fase 01 — 40 módulos (MMBR-FASE-01)

Base: HEAD `c82e5f33bd1992b76aa99d6eac62081efd4ff6ec`; commit anterior desta auditoria: `36bad2a8f5ce5785c41623f82b3f5ccac898d3b5`. Revisão complementar (reconciliação com CI, RNF/E2E/CV, conferência de código) abaixo. Consolida `matrizes/*.csv`, `docs/auditoria/functional_inventory.json` e `executable_bindings.json` sem reexecutar workflows nem alterar código funcional. Classificação conforme AGENTS.md §8. As matrizes originais de planejamento seguem Planejado/Pendente (80 RF + 16 RNF, 123 INT, 257 T), mas a adjudicação do CI no HEAD base registra 28/257 PASS MATERIAL, 229 pendentes e 115 casos com vínculos XML autenticados. Esses resultados não constituem homologação integral dos requisitos, integrações ou módulos. Veredito baseado em leitura de inventário e vínculos, não em nova execução.

Legenda (colunas T/V/P corrigidas na complementação): T = casos T-RF rastreados ao módulo; V = com vínculo XML autenticado; P = PASS MATERIAL no job de adjudicação. **EmDes** = Em desenvolvimento (código existe, lacunas); **DepFís** = Dependente de validação física (além de lacunas autônomas). 

| Módulo | Fase | Classe | RF | INT (prov/cons) | T | V/P | Dep. externa |
|---|---|---|---|---|---|---|---|
| M01 Perfis de jogadores | 16 | EmDes | 2 | 6/3 | 2 | 2/1 | Varinha (vínculo) |
| M02 Comunicação Bluetooth | 03 | DepFís | 2 | 7/1 | 2 | 1/0 | Varinha BLE real |
| M03 Calibração | 04 | DepFís | 2 | 3/1 | 2 | 2/0 | Varinha/IMU real |
| M04 Reconhecimento de movimentos | 04 | DepFís | 2 | 7/4 | 2 | 2/0 | Varinha/IMU real |
| M05 LEDs e vibração | 03 | DepFís | 2 | 2/1 | 2 | 2/0 | Varinha LED/vibração |
| M06 Livro de feitiços | 12 | EmDes | 2 | 2/4 | 2 | 2/1 | — |
| M07 Treinamento | 12 | EmDes | 2 | 5/7 | 2 | 2/0 | — |
| M08 Duelos | 14 | EmDes | 2 | 1/5 | 2 | 2/1 | 2 varinhas |
| M09 Jogos interativos | 13 | EmDes | 2 | 4/4 | 2 | 2/2 | — |
| M10 Automação residencial | 10 | EmDes | 2 | 2/9 | 2 | 2/0 | Dispositivos residenciais reais |
| M11 Feitiços personalizados | 12 | EmDes | 2 | 4/5 | 2 | 2/2 | — |
| M12 Configurações | 16 | EmDes | 2 | 6/0 | 2 | 2/0 | — |
| M13 Reconhecimento de voz offline | 05 | EmDes | 2 | 4/4 | 2 | 1/0 | Aparelho com modelo PT-BR local |
| M14 Narração e pronúncia | 05 | EmDes | 2 | 3/2 | 2 | 1/0 | Gravações próprias revisadas |
| M15 Sincronização de voz e movimento | 05 | EmDes | 2 | 9/2 | 2 | 2/0 | Varinha |
| M16 Inteligência adaptativa | 06 | EmDes | 2 | 2/5 | 2 | 2/0 | Varinha (baseline) |
| M17 Escola de magia | 12 | EmDes | 2 | 1/4 | 2 | 2/2 | — |
| M18 Missões e aventuras | 13 | EmDes | 2 | 3/6 | 2 | 1/1 | — |
| M19 Companheiro mágico | 13 | EmDes | 2 | 0/3 | 2 | 1/1 | — |
| M20 Realidade aumentada | 15 | DepFís | 2 | 1/5 | 2 | 1/1 | Aparelho ARCore |
| M21 Transmissão para televisão | 15 | DepFís | 2 | 0/5 | 2 | 1/0 | TV/Cast reais; registro Cast |
| M22 Multiplayer local | 14 | DepFís | 2 | 4/5 | 2 | 2/0 | 2 aparelhos + 2 varinhas |
| M23 Multiplayer remoto opcional | 14 | DepFís | 2 | 1/3 | 2 | 2/0 | Provisionamento externo (servidor/credenciais) |
| M24 Campeonatos e rankings | 14 | EmDes | 2 | 0/4 | 2 | 2/2 | 2 aparelhos |
| M25 Medalhas e conquistas | 13 | EmDes | 2 | 6/2 | 2 | 2/2 | — |
| M26 Professor virtual | 12 | EmDes | 2 | 1/4 | 2 | 2/0 | — |
| M27 Editor de cenas residenciais | 11 | EmDes | 2 | 2/4 | 2 | 2/1 | — |
| M28 Agendamento de automações | 11 | EmDes | 2 | 1/2 | 2 | 2/1 | Aparelho (reboot/relógio) |
| M29 Home Assistant | 09 | DepFís | 2 | 2/1 | 2 | 1/0 | Home Assistant real |
| M30 Matter | 07/08 | DepFís | 2 | 1/1 | 2 | 1/0 | Hub/Thread/dispositivos Matter |
| M31 Integrações com fabricantes | 09/10 | DepFís | 2 | 2/1 | 2 | 2/0 | TVs/Hue/tomadas reais |
| M32 Controle parental | 02 | EmDes | 2 | 12/2 | 2 | 2/1 | — |
| M33 Privacidade e segurança | 02 | EmDes | 2 | 13/0 | 2 | 2/0 | — |
| M34 Diagnóstico técnico | 19 | EmDes | 2 | 0/2 | 2 | 2/1 | Varinha (firmware/bateria) |
| M35 Backup e restauração | 16 | EmDes | 2 | 1/3 | 2 | 2/1 | — |
| M36 Simulador de varinha | 03 | EmDes | 2 | 0/0 | 2 | 2/1 | — |
| M37 Atualizações e migrações | 16 | EmDes | 2 | 2/2 | 2 | 2/2 | — |
| M38 Acessibilidade | 16 | EmDes | 2 | 2/1 | 2 | 2/0 | TalkBack em aparelho |
| M39 Caixa original | 03 | DepFís | 2 | 0/2 | 2 | 2/0 | Caixa original/firmware |
| M40 Futuras varinhas | 03 | DepFís | 2 | 1/4 | 2 | 1/0 | Varinhas futuras |

## Detalhe por módulo
Para cada módulo: implementado (inventário), lacuna ausente/parcial, fontes e fase. Mocks/simulações: simulador (M36), calibrador/modelos IMU sintéticos/diagnósticos (M03/M04/M16), laboratórios virtuais (M08/M22/M30) não contam como homologação.

### M01 — Perfis de jogadores (V1.0) — Fase 16 — EmDes
- Requisitos: RF-01-01, RF-01-02
- Contratos: provê INT-011, INT-044, INT-057, INT-069, INT-080, INT-099; consome INT-001, INT-002, INT-003
- Testes: T-RF-01-01, T-RF-01-02
- Implementado/parcial: Perfis, progresso, preferências Room e vínculo local exclusivos implementados; associação não autentica criptograficamente a varinha.
- Lacuna: Validar novos fluxos de troca/vínculo, persistência da seleção após reinício, eventual desvinculação sem varinha conectada e backup; autoria física reservada.
- Fontes: `app/src/main/java/br/com/mundomagia/app/ProfileScope.kt`, `app/src/main/java/br/com/mundomagia/app/ProfilePracticeRepository.kt`, `app/src/main/java/br/com/mundomagia/app/WandBindingVault.kt`, `app/src/main/java/br/com/mundomagia/app/IndependentV1Panel.kt`
- Dependência física/externa: Varinha (vínculo)
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M02 — Comunicação Bluetooth (V0.1) — Fase 03 — DepFís
- Requisitos: RF-02-01, RF-02-02
- Contratos: provê INT-004, INT-005, INT-007, INT-070, INT-097, INT-104, INT-106; consome INT-117
- Testes: T-RF-02-01, T-RF-02-02
- Implementado/parcial: Busca BLE, negociação GATT, fila de uma operação e reconexão manual existem.
- Lacuna: Testar controlador de callbacks e cancelamento, replay e concorrência com transporte real/fixture; conexão física e erro 2 dependem de dispositivo.
- Fontes: `app/src/main/java/br/com/mundomagia/app/BleLab.kt`, `app/src/main/java/br/com/mundomagia/app/CasterLab.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/ScanGuard.kt`
- Dependência física/externa: Varinha BLE real
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M03 — Calibração (V0.1) — Fase 04 — DepFís
- Requisitos: RF-03-01, RF-03-02
- Contratos: provê INT-006, INT-012, INT-045; consome INT-004
- Testes: T-RF-03-01, T-RF-03-02
- Implementado/parcial: Calibrador sintético e modelo IMU diagnóstico; vínculo por varinha/perfil recém integrado.
- Lacuna: Calibração física específica de orientação, viés e intervalo por dispositivo ainda não integrada como fluxo produtivo; desenvolver pipeline e corpus.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/MotionTraining.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PhysicalLearning.kt`, `app/src/main/java/br/com/mundomagia/app/PhysicalLearningPanel.kt`
- Dependência física/externa: Varinha/IMU real
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M04 — Reconhecimento de movimentos (V0.1) — Fase 04 — DepFís
- Requisitos: RF-04-01, RF-04-02
- Contratos: provê INT-008, INT-013, INT-018, INT-033, INT-042, INT-046, INT-107; consome INT-005, INT-006, INT-115, INT-120
- Testes: T-RF-04-01, T-RF-04-02
- Implementado/parcial: Classificador de toque e modelo IMU diagnóstico segregados.
- Lacuna: Produzir classificador físico com rejeição e integração autorizada; medir recall/falsos positivos em corpus independente antes de habilitar atuação.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/MotionTraining.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PhysicalLearning.kt`, `app/src/main/java/br/com/mundomagia/app/PhysicalLearningPanel.kt`
- Dependência física/externa: Varinha/IMU real
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M05 — LEDs e vibração (V0.1) — Fase 03 — DepFís
- Requisitos: RF-05-01, RF-05-02
- Contratos: provê INT-105, INT-108; consome INT-007
- Testes: T-RF-05-01, T-RF-05-02
- Implementado/parcial: LED e vibração limitados, sessão com expiração e comandos específicos.
- Lacuna: Provar duração/cancelamento e estado em trânsito; não alegar que envio GATT encerrou efeito físico.
- Fontes: `app/src/main/java/br/com/mundomagia/app/CasterLab.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/CasterProtocol.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LabSecurity.kt`
- Dependência física/externa: Varinha LED/vibração
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M06 — Livro de feitiços (V1.0) — Fase 12 — EmDes
- Requisitos: RF-06-01, RF-06-02
- Contratos: provê INT-014, INT-034; consome INT-008, INT-009, INT-010, INT-119
- Testes: T-RF-06-01, T-RF-06-02
- Implementado/parcial: 52 verbetes e guias editoriais virtuais, busca/favoritos e TTS.
- Lacuna: Revisão editorial, direitos de distribuição, gestos oficiais e pronúncia/gravações próprias não comprovados; não usar assets não licenciados.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/IndependentV1.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/CataloguePractice.kt`, `app/src/main/java/br/com/mundomagia/app/CataloguePracticePanel.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M07 — Treinamento (V1.0) — Fase 12 — EmDes
- Requisitos: RF-07-01, RF-07-02
- Contratos: provê INT-023, INT-047, INT-049, INT-081, INT-082; consome INT-011, INT-012, INT-013, INT-014, INT-015, INT-016, INT-017
- Testes: T-RF-07-01, T-RF-07-02
- Implementado/parcial: Treino por toque e combinado, guia de 52 verbetes e escolha acessível.
- Lacuna: Integrar registro de prática de guia completo ao histórico sem creditar simulação como reconhecimento físico; revisar demonstração e prova acústica.
- Fontes: `app/src/main/java/br/com/mundomagia/app/TouchTrainingPad.kt`, `app/src/main/java/br/com/mundomagia/app/MultimodalTrainingPanel.kt`, `app/src/main/java/br/com/mundomagia/app/CataloguePracticePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalTutor.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M08 — Duelos (V4.0) — Fase 14 — EmDes
- Requisitos: RF-08-01, RF-08-02
- Contratos: provê INT-077; consome INT-018, INT-019, INT-020, INT-021, INT-022
- Testes: T-RF-08-01, T-RF-08-02
- Implementado/parcial: Motor determinístico, bot, arena por turnos, ranking derivado.
- Lacuna: Validar fluxo completo de novo PIN/handoff, eventos de duas varinhas e integração entre partida LAN e resultado persistente sem confiar em pontuação fornecida.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/VirtualDuel.kt`, `app/src/main/java/br/com/mundomagia/app/VirtualDuelPanel.kt`, `app/src/main/java/br/com/mundomagia/app/DuelResultStore.kt`
- Dependência física/externa: 2 varinhas
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M09 — Jogos interativos (V3.0) — Fase 13 — EmDes
- Requisitos: RF-09-01, RF-09-02
- Contratos: provê INT-050, INT-053, INT-060, INT-065; consome INT-023, INT-024, INT-025, INT-026
- Testes: T-RF-09-01, T-RF-09-02
- Implementado/parcial: Três modalidades, progresso, respostas canônicas e narração recém integradas.
- Lacuna: Testar UI de voz, pausa/retomada durante escuta, catálogo de desafios adicionais conforme Plano Diretor e erro sem penalidade.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/MiniGame.kt`, `app/src/main/java/br/com/mundomagia/app/MiniGamesPanel.kt`, `app/src/main/java/br/com/mundomagia/app/MiniGameProgressRepository.kt`, `app/src/main/java/br/com/mundomagia/app/VirtualSpellInputPanel.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M10 — Automação residencial (V2.0) — Fase 10 — EmDes
- Requisitos: RF-10-01, RF-10-02
- Contratos: provê INT-111, INT-112; consome INT-027, INT-028, INT-029, INT-030, INT-031, INT-032, INT-110, INT-118, INT-122
- Testes: T-RF-10-01, T-RF-10-02
- Implementado/parcial: Voz armada e cenas persistentes; Lumos/Nox Matter independente recém acrescentados.
- Lacuna: Integração física de gesto ainda bloqueada, validar readback/provedor/expiração e isolamento treino/jogo; não atuar sem concessão individual.
- Fontes: `app/src/main/java/br/com/mundomagia/app/SpellLightPanel.kt`, `app/src/main/java/br/com/mundomagia/app/ResidentialScenePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/SceneSpellPolicy.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/SpellLight.kt`
- Dependência física/externa: Dispositivos residenciais reais
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M11 — Feitiços personalizados (V2.0) — Fase 12 — EmDes
- Requisitos: RF-11-01, RF-11-02
- Contratos: provê INT-119, INT-120, INT-121, INT-122; consome INT-033, INT-034, INT-035, INT-036, INT-037
- Testes: T-RF-11-01, T-RF-11-02
- Implementado/parcial: Feitiços personalizados por perfil com prova de treino, PIN, edição/remoção, voz virtual.
- Lacuna: Modelos físicos e associação residencial personalizada não habilitados; colisões acústicas/movimento real e revisão de permissões pendentes.
- Fontes: `app/src/main/java/br/com/mundomagia/app/PersonalSpellPanel.kt`, `app/src/main/java/br/com/mundomagia/app/PersonalSpellStore.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PersonalSpell.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PersonalRecognition.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M12 — Configurações (V0.1) — Fase 16 — EmDes
- Requisitos: RF-12-01, RF-12-02
- Contratos: provê INT-001, INT-038, INT-040, INT-086, INT-095, INT-103; consome —
- Testes: T-RF-12-01, T-RF-12-02
- Implementado/parcial: Configuração PT-BR, som, sensibilidade, redução de movimento e preferências por perfil.
- Lacuna: Validar consumo em todos fluxos, falha de esquema, backup e aplicação do limiar em modalidades específicas; não confundir configuração com autorização.
- Fontes: `app/src/main/java/br/com/mundomagia/app/LocalPreferencesStore.kt`, `app/src/main/java/br/com/mundomagia/app/ProfilePracticeRepository.kt`, `app/src/main/java/br/com/mundomagia/app/PreferencesPanel.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M13 — Reconhecimento de voz offline (V1.0) — Fase 05 — EmDes
- Requisitos: RF-13-01, RF-13-02
- Contratos: provê INT-015, INT-035, INT-043, INT-048; consome INT-038, INT-039, INT-116, INT-121
- Testes: T-RF-13-01, T-RF-13-02
- Implementado/parcial: Reconhecedor Android on-device, filtro lexical fechado, escuta explícita.
- Lacuna: Disponibilidade de modelo local PT-BR depende do aparelho; corpus acústico, latência, adversarial e cancelamento em UI precisam prova.
- Fontes: `app/src/main/java/br/com/mundomagia/app/LocalSpeechLab.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/ClosedVocabulary.kt`, `app/src/main/java/br/com/mundomagia/app/VirtualSpellInputPanel.kt`
- Dependência física/externa: Aparelho com modelo PT-BR local
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M14 — Narração e pronúncia (V1.0) — Fase 05 — EmDes
- Requisitos: RF-14-01, RF-14-02
- Contratos: provê INT-009, INT-016, INT-083; consome INT-040, INT-041
- Testes: T-RF-14-01, T-RF-14-02
- Implementado/parcial: Narração TTS offline de catálogo, guias, escola, jogos e aventuras.
- Lacuna: Gravações próprias revisadas PT-BR e recursos de reprodução completos ainda faltam; licença e pronúncia não presumidas.
- Fontes: `app/src/main/java/br/com/mundomagia/app/LocalSpeechLab.kt`, `app/src/main/java/br/com/mundomagia/app/SchoolPanel.kt`, `app/src/main/java/br/com/mundomagia/app/AdditionalAdventurePanel.kt`, `app/src/main/java/br/com/mundomagia/app/MiniGamesPanel.kt`
- Dependência física/externa: Gravações próprias revisadas
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M15 — Sincronização de voz e movimento (V1.0) — Fase 05 — EmDes
- Requisitos: RF-15-01, RF-15-02
- Contratos: provê INT-017, INT-019, INT-024, INT-027, INT-036, INT-054, INT-061, INT-071, INT-084; consome INT-042, INT-043
- Testes: T-RF-15-01, T-RF-15-02
- Implementado/parcial: Fusão toque/voz e combinação IMU/voz em diagnóstico.
- Lacuna: Janela configurável e integração da fusão física em pipeline de evento autorizado ainda pendentes; proteger divergência, sessão e identidade.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/MixedTrainingFusion.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PhysicalDiagnosticFusion.kt`, `app/src/main/java/br/com/mundomagia/app/MultimodalTrainingPanel.kt`, `app/src/main/java/br/com/mundomagia/app/PhysicalLearningPanel.kt`
- Dependência física/externa: Varinha
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M16 — Inteligência adaptativa (V3.0) — Fase 06 — EmDes
- Requisitos: RF-16-01, RF-16-02
- Contratos: provê INT-115, INT-116; consome INT-044, INT-045, INT-046, INT-047, INT-048
- Testes: T-RF-16-01, T-RF-16-02
- Implementado/parcial: Limiar adaptativo local e modelos físicos diagnósticos, rollback e escopo por vínculo.
- Lacuna: Validar separação treino/reserva, baseline física e rollback/escopo; backup de modelos físicos não autorizado; modelagem real depende de dados.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/AdaptiveThreshold.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/PhysicalLearning.kt`, `app/src/main/java/br/com/mundomagia/app/PhysicalModelVault.kt`, `app/src/main/java/br/com/mundomagia/app/PersonalThresholdStore.kt`
- Dependência física/externa: Varinha (baseline)
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M17 — Escola de magia (V3.0) — Fase 12 — EmDes
- Requisitos: RF-17-01, RF-17-02
- Contratos: provê INT-055; consome INT-049, INT-050, INT-051, INT-052
- Testes: T-RF-17-01, T-RF-17-02
- Implementado/parcial: 28 lições, sete anos, pré-requisitos, créditos, revisão e narração.
- Lacuna: Expandir e revisar conteúdo pedagógico e integração com treino de feitiços; validar fluxo de exames e retomada no HEAD.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/SchoolBook.kt`, `app/src/main/java/br/com/mundomagia/app/SchoolPanel.kt`, `app/src/main/java/br/com/mundomagia/app/SchoolProgressRepository.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M18 — Missões e aventuras (V3.0) — Fase 13 — EmDes
- Requisitos: RF-18-01, RF-18-02
- Contratos: provê INT-058, INT-062, INT-066; consome INT-053, INT-054, INT-055, INT-056, INT-111, INT-113
- Testes: T-RF-18-01, T-RF-18-02
- Implementado/parcial: Quatro histórias com ramos, persistência, voz canônica e narração.
- Lacuna: Testar todos ramos, cancelamento de voz e modo sem TV/AR; ampliar missões e gestos virtuais integrados se previstos.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/AdventureBook.kt`, `app/src/main/java/br/com/mundomagia/app/AdventureProgress.kt`, `app/src/main/java/br/com/mundomagia/app/AdditionalAdventurePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/VirtualSpellInput.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M19 — Companheiro mágico (V3.0) — Fase 13 — EmDes
- Requisitos: RF-19-01, RF-19-02
- Contratos: provê —; consome INT-057, INT-058, INT-059
- Testes: T-RF-19-01, T-RF-19-02
- Implementado/parcial: Companheiro original, evolução/recompensas derivadas de fatos Room.
- Lacuna: Revisar conteúdo apropriado, interações adicionais, evolução e comportamento offline de todo fluxo.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/CompanionProgress.kt`, `app/src/main/java/br/com/mundomagia/app/CompanionPanel.kt`, `app/src/main/java/br/com/mundomagia/app/LocalDatabase.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M20 — Realidade aumentada (V5.0) — Fase 15 — DepFís
- Requisitos: RF-20-01, RF-20-02
- Contratos: provê INT-113; consome INT-060, INT-061, INT-062, INT-063, INT-064
- Testes: T-RF-20-01, T-RF-20-02
- Implementado/parcial: ARCore opcional e missão de três âncoras, fallback 2D.
- Lacuna: Prova de tracking/ancoragem em hardware e segurança do espaço; persistência/integração com jogos e progressos conforme critério.
- Fontes: `app/src/main/java/br/com/mundomagia/app/SpatialArActivity.kt`, `app/src/main/java/br/com/mundomagia/app/SpatialRenderer.kt`, `app/src/main/java/br/com/mundomagia/app/LocalVisualPanel.kt`
- Dependência física/externa: Aparelho ARCore
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M21 — Transmissão para televisão (V4.0) — Fase 15 — DepFís
- Requisitos: RF-21-01, RF-21-02
- Contratos: provê —; consome INT-065, INT-066, INT-067, INT-068, INT-112
- Testes: T-RF-21-01, T-RF-21-02
- Implementado/parcial: Display local e receptor autenticado Android TV, Cast opcional.
- Lacuna: Registro/hospedagem Cast autorizado, transmissão para modelos reais, fallback em perda de conexão; integração de aventuras além de estado de duelo.
- Fontes: `app/src/main/java/br/com/mundomagia/app/DuelExternalDisplay.kt`, `app/src/main/java/br/com/mundomagia/app/TvLanLink.kt`, `app/src/main/java/br/com/mundomagia/app/OptionalCastPanel.kt`, `app/src/main/java/br/com/mundomagia/app/TvReceiverActivity.kt`
- Dependência física/externa: TV/Cast reais; registro Cast
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M22 — Multiplayer local (V4.0) — Fase 14 — DepFís
- Requisitos: RF-22-01, RF-22-02
- Contratos: provê INT-020, INT-067, INT-074, INT-078; consome INT-069, INT-070, INT-071, INT-072, INT-073
- Testes: T-RF-22-01, T-RF-22-02
- Implementado/parcial: Arena compartilhada, novo duelo TLS direto entre celulares sem servidor e vínculo local de varinha.
- Lacuna: Validar sockets e PIN/controle de ciclo de vida em CI, provar dois aparelhos Wi-Fi e duas varinhas; não confundir convite com autoria física.
- Fontes: `app/src/main/java/br/com/mundomagia/app/LocalArenaEntry.kt`, `app/src/main/java/br/com/mundomagia/app/LanDuelLink.kt`, `app/src/main/java/br/com/mundomagia/app/LanDuelPanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalDuelHandoff.kt`, `app/src/main/java/br/com/mundomagia/app/WandBindingVault.kt`
- Dependência física/externa: 2 aparelhos + 2 varinhas
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M23 — Multiplayer remoto opcional (V5.0) — Fase 14 — DepFís
- Requisitos: RF-23-01, RF-23-02
- Contratos: provê INT-114; consome INT-074, INT-075, INT-076
- Testes: T-RF-23-01, T-RF-23-02
- Implementado/parcial: Salas HTTPS privadas, convite, ranking opcional e laboratório real.
- Lacuna: Provisionamento autorizado externo, expiração/revogação e teste de indisponibilidade no HEAD; não contratar servidor.
- Fontes: `app/src/main/java/br/com/mundomagia/app/PrivateRoomPanel.kt`, `app/src/main/java/br/com/mundomagia/app/PrivateRoomClient.kt`, `integrations/multiplayer/server.py`
- Dependência física/externa: Provisionamento externo (servidor/credenciais)
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M24 — Campeonatos e rankings (V4.0) — Fase 14 — EmDes
- Requisitos: RF-24-01, RF-24-02
- Contratos: provê —; consome INT-077, INT-078, INT-079, INT-114
- Testes: T-RF-24-01, T-RF-24-02
- Implementado/parcial: Ranking familiar e liga privada, resultado derivado de jogo real.
- Lacuna: Torneios completos e persistência de ranking LAN entre celulares ainda não implementados; identidade/resultado não confiáveis exigem política específica.
- Fontes: `app/src/main/java/br/com/mundomagia/app/DuelResultStore.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/VirtualDuel.kt`, `integrations/multiplayer/ranking.py`
- Dependência física/externa: 2 aparelhos
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M25 — Medalhas e conquistas (V3.0) — Fase 13 — EmDes
- Requisitos: RF-25-01, RF-25-02
- Contratos: provê INT-021, INT-025, INT-051, INT-056, INT-059, INT-079; consome INT-080, INT-081
- Testes: T-RF-25-01, T-RF-25-02
- Implementado/parcial: Conquistas derivadas de fatos persistidos, sem duplicação declarada.
- Lacuna: Verificar todas modalidades/versões e critérios de reprocessamento, integrar novas conquistas somente com eventos comprovados.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/CompanionProgress.kt`, `app/src/main/java/br/com/mundomagia/app/CompanionPanel.kt`, `app/src/main/java/br/com/mundomagia/app/LocalDatabase.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M26 — Professor virtual (V3.0) — Fase 12 — EmDes
- Requisitos: RF-26-01, RF-26-02
- Contratos: provê INT-052; consome INT-082, INT-083, INT-084, INT-085
- Testes: T-RF-26-01, T-RF-26-02
- Implementado/parcial: Professor adaptativo determinístico e instruções de toque.
- Lacuna: Ampliar recomendações orientadas a feitiços e resposta contextual por jogo/escola; avaliar ausência de avaliação falsa.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalTutor.kt`, `app/src/main/java/br/com/mundomagia/app/AdaptiveAdventurePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/IndependentExpansion.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M27 — Editor de cenas residenciais (V2.0) — Fase 11 — EmDes
- Requisitos: RF-27-01, RF-27-02
- Contratos: provê INT-028, INT-090; consome INT-086, INT-087, INT-088, INT-089
- Testes: T-RF-27-01, T-RF-27-02
- Implementado/parcial: Editor persistente, janela, etapas, prévia e resultado parcial; Matter independente integrado.
- Lacuna: Restaurar somente quando capacidade e consentimento explícitos; descoberta/capacidade multi-provider e revogação integral ainda precisam revisão.
- Fontes: `app/src/main/java/br/com/mundomagia/app/ResidentialScenePanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/ResidentialScene.kt`, `app/src/main/java/br/com/mundomagia/app/ResidentialSceneSummary.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M28 — Agendamento de automações (V2.0) — Fase 11 — EmDes
- Requisitos: RF-28-01, RF-28-02
- Contratos: provê INT-118; consome INT-090, INT-091
- Testes: T-RF-28-01, T-RF-28-02
- Implementado/parcial: Agendamento limitado a iluminação autorizada, janela, fuso, validade.
- Lacuna: Provar WorkManager, reboot/relógio e revogação em trânsito; sem promessa de horário exato nem ampliação perigosa.
- Fontes: `app/src/main/java/br/com/mundomagia/app/LightingSchedulePanel.kt`, `app/src/main/java/br/com/mundomagia/app/LightingScheduleWorker.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LightingSchedule.kt`
- Dependência física/externa: Aparelho (reboot/relógio)
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M29 — Home Assistant (V2.0) — Fase 09 — DepFís
- Requisitos: RF-29-01, RF-29-02
- Contratos: provê INT-029, INT-087; consome INT-092
- Testes: T-RF-29-01, T-RF-29-02
- Implementado/parcial: Transporte HA HTTPS e laboratório real, leitura e execução com readback.
- Lacuna: Provar estado/capacidade por dispositivo, armazenamento protegido quando autorizado; integrações sensíveis permanecem restritas.
- Fontes: `app/src/main/java/br/com/mundomagia/app/HomeAssistantTransport.kt`, `app/src/main/java/br/com/mundomagia/app/HomeIntegrationPanel.kt`, `app/src/main/java/br/com/mundomagia/app/ResidentialDiagnosticPanel.kt`
- Dependência física/externa: Home Assistant real
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M30 — Matter (V2.0) — Fase 07/08 — DepFís
- Requisitos: RF-30-01, RF-30-02
- Contratos: provê INT-110; consome INT-093
- Testes: T-RF-30-01, T-RF-30-02
- Implementado/parcial: Controlador CHIP host Linux e laboratório virtual aprovados em HEAD anterior; app cliente, cenas; SDK opcional.
- Lacuna: Controlador embarcado no Android sem Google ainda não concluído; hub/Thread e comissionamento físico, fabric e revogação reais.
- Fontes: `app/src/main/java/br/com/mundomagia/app/MatterCommissionPanel.kt`, `app/src/main/java/br/com/mundomagia/app/IndependentMatterPanel.kt`, `integrations/matter/controller.py`, `integrations/matter/native_lab.py`
- Dependência física/externa: Hub/Thread/dispositivos Matter
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M31 — Integrações com fabricantes (V2.0) — Fase 09/10 — DepFís
- Requisitos: RF-31-01, RF-31-02
- Contratos: provê INT-030, INT-088; consome INT-094
- Testes: T-RF-31-01, T-RF-31-02
- Implementado/parcial: Adaptadores nativos LG/Samsung/Android TV, Hue e wake; TLS revisado no HEAD anterior.
- Lacuna: Compatibilidade por modelo, readback físico, certificados públicos verificados, climatização/tomadas em leitura segura; não liberar cargas de risco.
- Fontes: `app/src/main/java/br/com/mundomagia/app/LgNativeRemote.kt`, `app/src/main/java/br/com/mundomagia/app/SamsungRemote.kt`, `app/src/main/java/br/com/mundomagia/app/AtvNative.kt`, `app/src/main/java/br/com/mundomagia/app/LightAdapters.kt`, `app/src/main/java/br/com/mundomagia/app/TvWake.kt`
- Dependência física/externa: TVs/Hue/tomadas reais
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M32 — Controle parental (V0.1) — Fase 02 — EmDes
- Requisitos: RF-32-01, RF-32-02
- Contratos: provê INT-002, INT-022, INT-026, INT-031, INT-037, INT-063, INT-068, INT-072, INT-075, INT-085, INT-089, INT-091; consome INT-095, INT-096
- Testes: T-RF-32-01, T-RF-32-02
- Implementado/parcial: Cadastro independente, PIN protegido, parada central e gates específicos.
- Lacuna: Política única cobrindo operações, limite de volume e equipamento; prova de revogação em trânsito e recuperação/troca do PIN requer política específica.
- Fontes: `app/src/main/java/br/com/mundomagia/app/ParentPinVault.kt`, `app/src/main/java/br/com/mundomagia/app/ParentPinSetupPanel.kt`, `app/src/main/java/br/com/mundomagia/app/MainActivity.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LabSecurity.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M33 — Privacidade e segurança (V0.1) — Fase 02 — EmDes
- Requisitos: RF-33-01, RF-33-02
- Contratos: provê INT-003, INT-032, INT-039, INT-041, INT-073, INT-076, INT-092, INT-093, INT-094, INT-096, INT-098, INT-100, INT-102; consome —
- Testes: T-RF-33-01, T-RF-33-02
- Implementado/parcial: Keystore, segredos efêmeros e TLS; três achados anteriores tecnicamente examinados.
- Lacuna: Auditar novos caminhos LAN e vínculo, armazenamento/log/tráfego e ciclo de vida; nenhuma conclusão automática de falso positivo em novo SHA.
- Fontes: `app/src/main/java/br/com/mundomagia/app/PinnedTvTrust.kt`, `app/src/main/java/br/com/mundomagia/app/TvCredentialVault.kt`, `app/src/main/java/br/com/mundomagia/app/WandBindingVault.kt`, `app/src/main/java/br/com/mundomagia/app/LanDuelLink.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M34 — Diagnóstico técnico (V0.1) — Fase 19 — EmDes
- Requisitos: RF-34-01, RF-34-02
- Contratos: provê —; consome INT-097, INT-098
- Testes: T-RF-34-01, T-RF-34-02
- Implementado/parcial: Envelope sanitizado, verificação e exportação explícita.
- Lacuna: Provar firmware, bateria, códigos em dispositivo e garantir relatório não contém novos identificadores locais.
- Fontes: `app/src/main/java/br/com/mundomagia/app/DiagnosticExport.kt`, `app/src/main/java/br/com/mundomagia/app/MainActivity.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalConfiguration.kt`
- Dependência física/externa: Varinha (firmware/bateria)
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M35 — Backup e restauração (V1.0) — Fase 16 — EmDes
- Requisitos: RF-35-01, RF-35-02
- Contratos: provê INT-123; consome INT-099, INT-100, INT-101
- Testes: T-RF-35-01, T-RF-35-02
- Implementado/parcial: Backup cifrado schema 7, Room 9, restauração transacional, preferências e dados de jogo.
- Lacuna: Validar schemas 1–7, falha atômica e migração; modelos protegidos, credenciais e vínculo físico excluídos; avaliar preferências globais comuns.
- Fontes: `app/src/main/java/br/com/mundomagia/app/LocalBackup.kt`, `app/src/main/java/br/com/mundomagia/app/LocalBackupPanel.kt`, `app/src/main/java/br/com/mundomagia/app/ProfilePracticeRepository.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M36 — Simulador de varinha (V0.1) — Fase 03 — EmDes
- Requisitos: RF-36-01, RF-36-02
- Contratos: provê —; consome —
- Testes: T-RF-36-01, T-RF-36-02
- Implementado/parcial: Simulador com sessões e fixtures, origem separada.
- Lacuna: Paridade da interface de transporte real e fake e negativos em E2E ainda requerem prova/integração.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/Foundation.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/MotionTraining.kt`, `app/src/main/java/br/com/mundomagia/app/MainActivity.kt`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M37 — Atualizações e migrações (V0.1) — Fase 16 — EmDes
- Requisitos: RF-37-01, RF-37-02
- Contratos: provê INT-101, INT-109; consome INT-102, INT-123
- Testes: T-RF-37-01, T-RF-37-02
- Implementado/parcial: Migrações explícitas Room 1–9, backup 1–7 e upgrades históricos.
- Lacuna: Reexecutar testes do novo schema; versionar e validar contratos de eventos e modelos, sem alterar fontes históricas.
- Fontes: `app/src/main/java/br/com/mundomagia/app/LocalDatabase.kt`, `app/src/main/java/br/com/mundomagia/app/LocalBackup.kt`, `scripts/historical_upgrade.py`
- Dependência física/externa: nenhuma identificada
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M38 — Acessibilidade (V1.0) — Fase 16 — EmDes
- Requisitos: RF-38-01, RF-38-02
- Contratos: provê INT-010, INT-064; consome INT-103
- Testes: T-RF-38-01, T-RF-38-02
- Implementado/parcial: Cabeçalhos, parada, alternativa por botões e 2D, redução de movimento.
- Lacuna: Auditoria completa de TalkBack, contraste, 200%, alvos e todos novos fluxos, alternativas de voz/texto.
- Fontes: `app/src/main/java/br/com/mundomagia/app/AccessibleControls.kt`, `app/src/main/java/br/com/mundomagia/app/CataloguePracticePanel.kt`, `app/src/main/java/br/com/mundomagia/app/LocalVisualPanel.kt`, `app/src/main/java/br/com/mundomagia/app/PreferencesPanel.kt`
- Dependência física/externa: TalkBack em aparelho
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M39 — Caixa original (V0.1) — Fase 03 — DepFís
- Requisitos: RF-39-01, RF-39-02
- Contratos: provê —; consome INT-104, INT-105
- Testes: T-RF-39-01, T-RF-39-02
- Implementado/parcial: Protocolo caixa e diagnóstico separado.
- Lacuna: Hardware/firmware, tampa/presença/USB e efeitos; validar que ausência de caixa não impede núcleo.
- Fontes: `app/src/main/java/br/com/mundomagia/app/CasterLab.kt`, `app/src/main/java/br/com/mundomagia/app/CasterPanel.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/CasterProtocol.kt`
- Dependência física/externa: Caixa original/firmware
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

### M40 — Futuras varinhas (V5.0) — Fase 03 — DepFís
- Requisitos: RF-40-01, RF-40-02
- Contratos: provê INT-117; consome INT-106, INT-107, INT-108, INT-109
- Testes: T-RF-40-01, T-RF-40-02
- Implementado/parcial: Registro de driver por serviços/capacidades com recusa de desconhecido.
- Lacuna: Integração de drivers futuros por versão, sem modificar núcleo; testes de contrato e dispositivos reais quando existentes.
- Fontes: `core/domain/src/main/kotlin/br/com/mundomagia/domain/DriverRegistry.kt`, `app/src/main/java/br/com/mundomagia/app/CasterLab.kt`, `core/domain/src/main/kotlin/br/com/mundomagia/domain/CasterProtocol.kt`
- Dependência física/externa: Varinhas futuras
- Evidência de aprovação: ver vínculos em `executable_bindings.json` e tabela V/P; PASS só onde listado em P.

## Dependências entre fases
- 02 (política/segurança) precede 03–16 nos gates de PIN/revogação.
- 03 precede 04, 05 (M15) e 12–15; 04 precede 06, 12, 14.
- 05 precede 06 e 13.
- 07 precede 08; 08 precede 09–11; 09/10 precedem 11.
- 12→13→14→15; 16 após 02 e 12–15 (backup/perfis).
- 17 (INT) e 18 (RF/T) consolidam 02–16; 19 audita; 20 homologa.

## Impedimentos externos (bloqueados, campanha física única)
Varinha/caixa reais, 2 aparelhos, TVs/Cast, hub Thread/Matter, HA real, ARCore, provisionamento do multiplayer remoto, credenciais Alexa/fabricantes, gravações próprias revisadas. Tratar como Bloqueado/Dependente de validação física; não bloquear pendências autônomas.

## Escopo recomendado Fase 02
M32 e M33: política única de PIN/parental cobrindo operações, volume e equipamentos; revogação em trânsito; auditoria de armazenamento/log/tráfego dos novos caminhos LAN e vínculo; testes RF-32-*, RF-33-* e INT com M32/M33 como provedor; RNF-01/02. Sem antecipar fases posteriores.

## Totais
Módulos auditados: 40. Pendências por fase (módulos): F02: 2, F03: 5, F04: 2, F05: 3, F06: 1, F07/08: 1, F09: 1, F09/10: 1, F10: 1, F11: 2, F12: 5, F13: 4, F14: 4, F15: 2, F16: 5, F19: 1.

## Complementação — reconciliação com o job de adjudicação (run 46781149359, job 143127197097, HEAD c82e5f3)

Log oficial: "Validated 257 original cases: 115 with authenticated XML links; 28 material PASS; 229 pending material adjudication"; resumo `{'PASS MATERIAL': 28, 'PENDENTE DE PROVA INTEGRAL': 229}`.
- Correção: a primeira versão deste documento dizia "0 homologados" e "28 COMPLETE/213 PARTIAL vínculos". O correto: 28 casos com PASS MATERIAL (`executable_bindings.json`, coverage COMPLETE: E2E-021, T-INT-119/120/121 e 24 T-RF), 87 casos com vínculo XML mas prova parcial (115−28) e 142 sem vínculo (257−115); 229 pendentes de prova integral. Os 241 registros de binding são linhas por método, não casos.
- As matrizes originais (`matrizes/*.csv`, Planejado/Pendente) são o ledger de planejamento e não foram alteradas; o resultado efetivo do CI é o da adjudicação acima. PASS MATERIAL de teste não equivale a requisito homologado: requisito/integração/módulo só avançam de classe após a Fase 18/20.
- Impacto na classificação dos módulos: nenhum módulo é "Homologado materialmente"; módulos com casos PASS (coluna P) têm evidência parcial preservada.

## Rastreamento de RNF, E2E e CV por fase

Totais em `matrizes/testes.csv`: 16 T-RNF, 23 E2E, 15 T-CV (além de 80 T-RF e 123 T-INT = 257). Todos com status original Pendente; PASS material apenas E2E-021. Fase 18 consolida; Fase 19 regressão; Fase 20 homologação.

| RNF | Tema | Fase responsável | Dependência física |
|---|---|---|---|
| 01 | Privacidade | 02 (M33) | tráfego/armazenamento em aparelho |
| 02 | Segurança/revogação | 02 | — |
| 03 | Reconhecimento | 05 | corpus por falante, varinha |
| 04 | Falsos positivos | 05/06 | gestos casuais, TV |
| 05 | Latência | 05 | aparelho de referência |
| 06 | Latência residencial | 10 | dispositivos reais |
| 07 | Offline | 05 | pacote de voz PT-BR local |
| 08 | Idioma | 05 | revisão linguística |
| 09 | Compatibilidade | 03 (BLE) + 19 | 2 aparelhos físicos |
| 10 | Qualidade | 19 | — (SAST/CI) |
| 11 | Acessibilidade | 16 | TalkBack em aparelho |
| 12 | Energia | 19 | medição em aparelho |
| 13 | Resiliência | 19 | — |
| 14 | Dados | 16 | — |
| 15 | Multiplayer | 14 | 2 aparelhos |
| 16 | Portabilidade | 03 (M40) + 19 | varinhas futuras |

| E2E | Fase | E2E | Fase | E2E | Fase |
|---|---|---|---|---|---|
| 001 | 04 | 009 | 11 | 017 | 14 |
| 002 | 03 | 010 | 11 | 018 | 15 |
| 003 | 03 | 011 | 11 | 019 | 15 |
| 004 | 05 | 012 | 10 | 020 | 15 |
| 005 | 16 | 013 | 11 | 021 | 14 (já PASS material; preservar) |
| 006 | 05 | 014 | 13 | 022 | 03 |
| 007 | 16 | 015 | 06 | 023 | 16 |
| 008 | 10 | 016 | 13 | | |

Critério: fase do módulo dominante do fluxo; E2E com dispositivo real (001, 002, 008, 009, 012, 017, 018, 022) permanecem Dependente de validação física na campanha única.

CV-01…CV-15 (matriz de compatibilidade de versões V0.1→V5.0): Fase 16 (M37 migrações/backup) com verificação em 18/19. Evidência existente: `HISTORICAL_UPGRADES.md` — 21/21 pares em run 46518643336; CV-05 com falha de infraestrutura (ADB) em run 46518944800, não PASS nem regressão; não há PASS integral de CV.

## Conferência direta no código (pontos que determinam fases posteriores)

Conferido em c82e5f3; sem nova auditoria exaustiva.
- M36/M02 (Fase 03): `Foundation.kt:16` `WandTransport` tem só `disconnect()` e `capabilities()`; única implementação é `SimulatedWand` (`Foundation.kt:56`), instanciada em `MainActivity.kt:50`. `BleLab`/`CasterLab` não implementam a interface → falta contrato de transporte real/fake comum (paridade). Confirma a lacuna.
- M32 (Fase 02): nenhum tipo `PolicyDecision` existe em `app`/`core` (contrato publicado em `modulos.csv` ausente). Não há política de volume parental; `Capability.VOLUME` e `LabAction.VOLUME` existem apenas como enums/laboratório. Revogação existe como `ProtectedSessionAuthority.revokeAll()/revoke()` (escopo por grant, expiração) — base aproveitável, sem prova de revogação em fila.
- M03/M04 (Fase 04): `PhysicalImuCalibration` e `IndexedImuCapture` (`PhysicalLearning.kt`) existem como diagnóstico; `CataloguePractice.kt:92` calibra com `Source.SIMULATED` e `stillFixture`. Calibração/classificação física oficial ainda não integrada.
- M13 (Fase 05): `LocalSpeechLab.kt:99,102` exige `isOnDeviceRecognitionAvailable`/`createOnDeviceSpeechRecognizer` e recusa quando indisponível; dependência do aparelho confirmada.
- M40 (Fase 03): `DriverRegistry.kt:8-12` resolve por serviço único e recusa ambíguo/desconhecido; falta teste de contrato com driver adicional.
- M28 (Fase 11): `LightingScheduleWorker.kt:75,83,120` usa WorkManager periódico com cancelamento; não há receiver próprio de BOOT_COMPLETED (reinício depende do WorkManager) — prova de reboot/relógio/revogação em trânsito pendente.
- M30 (Fases 07/08): fonte `app/src/matterSdk/` (`EmbeddedMatterFabric`, `MatterFabricStorage`, `EmbeddedMatterSdkProbe`) mostra controlador embarcado em flavor; `EmbeddedMatterSdkProbe.kt:70` registra que o padrão usa raízes PAA de teste e que a etapa não autoriza comissionamento → lacuna de certificados/revogação confirmada.
- Mocks/simulações confirmados: `SimulatedWand`, `Source.SIMULATED`, `VirtualScene`/`VirtualHomePanel` ("falha parcial simulada"). Não contam como homologação.

## Critérios de aceitação da Fase 01 (situação honesta)
Atendidos: avaliação individual dos 40 módulos; lacunas e fases; RNF/E2E/CV rastreados; dependências físicas; reconciliação com CI; conferência de código dos pontos críticos; commit anterior registrado. Parcialmente: a fundamentação por módulo vem do inventário (`functional_inventory.json`) e só os pontos acima foram reconferidos no código; os demais módulos seguem sem inspeção linha a linha. Limitações: créditos de IA não mensuráveis; inspeção direta de código parcial. A auditoria está publicada na PR #12, com destino feat/advanced-independent; SHA da complementação original: 219922f63663551f77f2d82ba9da2f08bed74445. A revisão e o HEAD de integração devem ser confirmados no checkpoint oficial. A inspeção específica restante será realizada nas fases responsáveis, sem dispensar a adjudicação individual nas Fases 17–18.
