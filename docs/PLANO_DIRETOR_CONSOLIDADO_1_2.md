# PLANO DIRETOR DE DESENVOLVIMENTO — MUNDO MAGIA BR

> Determinação do titular de 25/12/2026: não há revisão independente nem assistida por terceiros. As menções a `edivan5002` abaixo são históricas; vale a seção 11.1 do AGENTS.md.

> A revisão Gesture First de 06/12/2026 está em [Gesture First](GESTURE_FIRST.md). Este documento preserva os critérios e registros da baseline 1.2.

**Baseline documental 1.2 | 29 de novembro de 2026 | Proposta consolidada para aprovação e implementação**

**Histórico da revisão:** 1.2 sucede a documentação 1.1 exclusivamente para consolidar a nova denominação e a continuidade do projeto; as sete matrizes técnicas permanecem inalteradas.

## 1. Visão e escopo
Mundo Magia BR será uma plataforma Android nativa de magia interativa, independente do aplicativo da Warner e de servidores próprios para o núcleo. A Magic Caster Wand original comunica-se diretamente com Android por BLE; o celular processa movimentos e voz falada em português brasileiro, produz efeitos físicos e digitais e integra lâmpadas e TVs autorizadas. Escola, jogos, duelos, companheiro, realidade aumentada e extensões usam a mesma base modular. O projeto deve permanecer funcional offline mesmo se integrações, TV, câmera ou serviços opcionais estiverem indisponíveis.

**Princípio central:** construir uma plataforma única, não seis aplicativos desconectados. Cada versão amplia contratos existentes, preserva dados, catálogo, testes e funcionalidades anteriores. As 40 áreas funcionais serão entregues incrementalmente, com um núcleo comum e interfaces preparadas desde a primeira etapa. Não implementar dependências futuras desnecessariamente: usar portas e simuladores com contratos testados.

## 2. Escopo consolidado e cobertura
| Indicador | Planejado |
|---|---:|
| Versões funcionais | 6 |
| Módulos | 40 |
| Requisitos funcionais | 80 |
| Requisitos não funcionais | 16 |
| Relações de integração | 123 |
| Fluxos ponta a ponta | 23 |
| Pares de migração entre versões | 15 |
| Casos de teste (incluindo contratos e migrações) | 257 |
| Riscos registrados | 14 |

Esses números descrevem o planejamento inicial, não execução. A matriz é expansível: cada feitiço, capacidade de equipamento e variante de hardware ganha caso próprio na fase correspondente. O catálogo de 52 magias é meta, não inventário comprovado.

## 3. Regras de produto
- Português do Brasil escrito e falado, com áudio original revisado; aceitar sotaques e vozes infantis e adultas mediante validação. Nomes canônicos e variantes brasileiras precisam de revisão, sem reproduzir gravações comerciais.
- Conjuração por movimento, voz, ou voz + movimento. Para automação, padrão mais seguro: ambos, com sessão Casa explicitamente autorizada. Treinamento e jogos não enviam comandos residenciais por padrão.
- Modo offline, sem cadastro externo obrigatório; dados locais, controle parental, ausência de publicidade e coleta de áudio por padrão. O microfone funciona durante sessão autorizada.
- Automação modular: HA opcional; integração direta depende da capacidade e protocolo de cada dispositivo. Matter depende do caminho técnico escolhido, hub/fabric/rede quando aplicável. TV como tela de jogo é um contrato separado de energia/volume.
- A segurança prevalece sobre efeitos: comandos proibidos por padrão, confirmação de estado, expiração, deduplicação, falhas parciais visíveis, botão de parada e nenhum replay após reconexão.

## 4. Versões e integração cumulativa
| Versão | Entrega | Gate principal |
|---|---|---|
| V0.1 | Viabilidade e fundação | BLE e pelo menos um gesto e efeito comprovados fisicamente; pacote de diagnóstico, CI e fixtures; caixa pendente impede declarar caixa homologada. |
| V1.0 | Magia Essencial | Corpus e métricas RNF-03/04/05/07/08; APK assinável, offline, migração; lista individual de feitiços homologados. |
| V2.0 | Casa Encantada | Lâmpada e TV reais com estados confirmados, rede perdida, dedup, autorização; ao menos um caminho direto e HA validados; Matter só declarado para dispositivos testados. |
| V3.0 | Escola de Magia | Progressão, replays, modelo validado e alternativa sem casa inteligente; regressão V1–V2. |
| V4.0 | Arena Mágica | Duas varinhas físicas, partidas e autoria consistentes; receptor compatível, perda de transmissão, conflito com automação; regressão cumulativa. |
| V5.0 | Universo Mundo Magia | Fallback 2D, salas seguras, driver novo sem regressão original, migrações de todas as versões; distribuição conforme licença e políticas. |

## 5. Mapa dos módulos
| Módulo | Versão | Contrato | Dependências lógicas obrigatórias |
|---|---|---|---|
| M01 Perfis de jogadores | V1.0 | `ProfileContext` | M12, M32, M33 |
| M02 Comunicação Bluetooth | V0.1 | `WandTransport` | — |
| M03 Calibração | V0.1 | `CalibrationProfile` | M02 |
| M04 Reconhecimento de movimentos | V0.1 | `GestureCandidate` | M02, M03 |
| M05 LEDs e vibração | V0.1 | `EffectPort` | M02 |
| M06 Livro de feitiços | V1.0 | `SpellCatalog` | M04, M14, M38 |
| M07 Treinamento | V1.0 | `TrainingResult` | M01, M03, M04, M06, M13, M14, M15 |
| M08 Duelos | V4.0 | `DuelState` | M04, M15, M22, M25, M32 |
| M09 Jogos interativos | V3.0 | `GameAction` | M07, M15, M25, M32 |
| M10 Automação residencial | V2.0 | `AutomationIntent` | M15, M27, M29, M31, M32, M33 |
| M11 Feitiços personalizados | V2.0 | `CustomSpell` | M04, M06, M13, M15, M32 |
| M12 Configurações | V0.1 | `AppSettings` | — |
| M13 Reconhecimento de voz offline | V1.0 | `VoiceCandidate` | M12, M33 |
| M14 Narração e pronúncia | V1.0 | `SpeechPrompt` | M12, M33 |
| M15 Sincronização de voz e movimento | V1.0 | `SpellEvent` | M04, M13 |
| M16 Inteligência adaptativa | V3.0 | `ModelProfile` | M01, M03, M04, M07, M13 |
| M17 Escola de magia | V3.0 | `CurriculumState` | M07, M09, M25, M26 |
| M18 Missões e aventuras | V3.0 | `MissionState` | M09, M15, M17, M25 |
| M19 Companheiro mágico | V3.0 | `CompanionState` | M01, M18, M25 |
| M20 Realidade aumentada | V5.0 | `SpatialEffect` | M09, M15, M18, M32, M38 |
| M21 Transmissão para televisão | V4.0 | `DisplaySession` | M09, M18, M22, M32 |
| M22 Multiplayer local | V4.0 | `PlayerSession` | M01, M02, M15, M32, M33 |
| M23 Multiplayer remoto opcional | V5.0 | `RemoteSession` | M22, M32, M33 |
| M24 Campeonatos e rankings | V4.0 | `Leaderboard` | M08, M22, M25 |
| M25 Medalhas e conquistas | V3.0 | `AchievementEvent` | M01, M07 |
| M26 Professor virtual | V3.0 | `TutorPrompt` | M07, M14, M15, M32 |
| M27 Editor de cenas residenciais | V2.0 | `SceneDefinition` | M12, M29, M31, M32 |
| M28 Agendamento de automações | V2.0 | `SchedulePolicy` | M27, M32 |
| M29 Home Assistant | V2.0 | `DeviceAdapter.HA` | M33 |
| M30 Matter | V2.0 | `DeviceAdapter.Matter` | M33 |
| M31 Integrações com fabricantes | V2.0 | `DeviceAdapter.Vendor` | M33 |
| M32 Controle parental | V0.1 | `PolicyDecision` | M12, M33 |
| M33 Privacidade e segurança | V0.1 | `SecurityContext` | — |
| M34 Diagnóstico técnico | V0.1 | `DiagnosticReport` | M02, M33 |
| M35 Backup e restauração | V1.0 | `BackupManifest` | M01, M33, M37 |
| M36 Simulador de varinha | V0.1 | `WandTransport.fake` | — |
| M37 Atualizações e migrações | V0.1 | `SchemaVersion` | M33 |
| M38 Acessibilidade | V1.0 | `AccessibleUI` | M12 |
| M39 Caixa original | V0.1 | `BoxEffectPort` | M02, M05 |
| M40 Futuras varinhas | V5.0 | `WandDriver` | M02, M04, M05, M37 |

## 6. Arquitetura e integração
Varinha → BLE → candidatos de gesto; microfone → candidatos de voz; ambos → fusão e catálogo → evento de feitiço → política de contexto → efeitos, treinamento, jogos ou automação. Eventos e dados versionados, IDs imutáveis, origem real/simulada e traceId. Adaptadores não conhecem telas; jogos não controlam lâmpadas diretamente; a política é a única autorização de atuação física. O mesmo evento alimenta progresso e conquistas. Expansões futuras dependem de contratos, não de alterações invasivas no núcleo.

Fluxos de exemplo: V1 treino Lumos reconhece voz+gesto sem tocar a casa; V2 Casa Lumos acende lâmpada autorizada e confirma estado; V3 missão opcional dispara cena somente em sessão permitida e pode continuar offline; V4 duelo atualiza ranking sem automação residencial e TV mostra jogo; V5 AR sem câmera retorna a 2D, novo driver preserva os demais fluxos.

A matriz de integrações detalha cada relação necessária e relações opcionais de evolução. Nem todo módulo deve se conectar diretamente a todos os outros: o grafo explícito evita dependências circulares. A matriz de compatibilidade prevê migrações de qualquer versão anterior para cada posterior, por cadeia ou caminho direto com fixtures.

## 7. Critérios de qualidade
Metas propostas: macro recall ≥95% por modalidade homologada, ≤1% de falsos positivos por tentativa negativa, p95 gesto ≤300 ms, automação LAN p95 ≤1 s para ações e modelos elegíveis (wake TV separado), 100% dos recursos essenciais homologados offline e 100% do conteúdo obrigatório PT-BR. Medir por dispositivo, feitiço, perfil e condição; não certificar por média isolada. A V0.1 mede viabilidade e ajusta orçamento de energia e amostragem. Metas só serão declaradas atingidas com evidência.

## 8. Governança e entrega
Planejar, implementar, testar, corrigir, revisar de forma assistida exclusivamente com `edivan5002`, integrar e atualizar o checkpoint. CI e regressões cumulativas automatizados; RCA e RED/GREEN quando úteis, sem cerimônias obrigatórias. Um resumo de validação por versão, sem auditor externo adicional ou certificações intermediárias. Hardware real comprova BLE, caixa, áudio, lâmpadas, TVs e multiplayer; simuladores não equivalem a homologação física. Para distribuição, verificar APK/AAB assinado, hash, licenças e instruções. Publicação e backend remoto exigem aprovação própria.

## 9. Documentos integrantes
| Documento | Conteúdo |
|---|---|
| `docs/PRD.md` | Requisitos e critérios de aceitação dos 40 módulos e transversais |
| `docs/ARQUITETURA.md` | ADRs, topologia, protocolos, eventos, dados, políticas e integração |
| `docs/ROADMAP.md` | F00–F09, versões, gates, sequência e riscos |
| `docs/IDENTIDADE_VISUAL.md` | Paleta, UX, navegação, 29 telas, acessibilidade |
| `docs/GOVERNANCA.md` | Ciclo enxuto, revisão assistida, CI/CD, evidências e continuidade |
| `docs/FONTES_E_LICENCAS.md` | Referências técnicas e restrições de reutilização |
| `docs/CHECKPOINT.md` | Situação inicial e prompt de continuidade |
| `docs/VALIDACAO_PLANEJAMENTO.md` | Verificação estrutural do planejamento |
| `matrizes/*.csv` | Módulos, requisitos, testes, integrações, E2E, versões e riscos |

## 10. Próxima execução
F00 executiva: aprovar baseline, determinar repositório independente e privado, inventariar hardware (varinha, caixa, Android, lâmpada, TV e eventual hub), registrar licenças, fixar SDK/dependências, critérios estatísticos e regras de segurança. Em F01 preparar build e contratos; em F02–F03, provar conexão e efeito físico. Priorizar a prova física; desenvolvimento em simulador pode avançar sem declarar homologação real.

**Estado real:** documentos elaborados localmente; nenhum repositório criado, código Android implementado, APK compilado, teste executado ou compatibilidade física certificada. O nome Mundo Magia BR foi definido pelo titular. Stack, metas, ordem de versões e design são decisões propostas; poderão ser ratificadas pelo titular.

---

# PRD — Mundo Magia BR

Baseline documental 1.2 • 29/11/2026 • Nenhum requisito certificado.

## Produto e usuários
Aplicativo Android nativo para famílias, jogadores e responsáveis. Uma criança aprende e conjura; um adulto configura permissões e dispositivos; um mantenedor diagnostica sem acessar dados privados. Instalação, treino, efeitos e jogos locais não exigem conta, servidor ou Warner. Internet somente para integrações explicitamente ativadas, pacotes opcionais e multiplayer remoto.

## Jornada principal
Instalar → selecionar perfil → consentir permissões necessárias → procurar varinha → calibrar → escolher modalidade (voz PT-BR, gesto, ambos) → treinar → receber feedback → jogar ou entrar separadamente em Casa Encantada autorizada. Em falta de equipamento, simulador identificado, sem comando físico. Em falta de voz offline, informar e oferecer gesto, nunca usar nuvem silenciosamente.

## Requisitos por módulo

### M01 — Perfis de jogadores (V1.0)
Dependências obrigatórias: M12, M32, M33. Contrato publicado: `ProfileContext`.
- **RF-01-01:** Criar, editar e alternar perfis locais com preferências e progresso separados. Aceitação: Criar dois perfis, alternar e verificar isolamento de progresso.
- **RF-01-02:** Associar varinha, lateralidade e modo de conjuração ao perfil. Aceitação: Trocar perfil durante sessão; encerrar sessão antiga e carregar preferências corretas.

### M02 — Comunicação Bluetooth (V0.1)
Dependências obrigatórias: nenhuma direta. Contrato publicado: `WandTransport`.
- **RF-02-01:** Descobrir, conectar e negociar serviços GATT sem internet. Aceitação: Conectar varinha física em modo avião com Bluetooth ativo; registrar serviços e firmware.
- **RF-02-02:** Serializar operações GATT, recuperar conexão e descartar quadros inválidos. Aceitação: Injetar desconexão e pacote truncado; reconectar sem reproduzir feitiço anterior.

### M03 — Calibração (V0.1)
Dependências obrigatórias: M02. Contrato publicado: `CalibrationProfile`.
- **RF-03-01:** Calibrar orientação, viés e intervalo de amostragem por varinha e perfil. Aceitação: Executar calibração imóvel e gestos conhecidos; verificar persistência.
- **RF-03-02:** Detectar calibração inválida e suspender classificação até correção. Aceitação: Mover varinha durante calibração; exigir repetição sem emitir feitiço.

### M04 — Reconhecimento de movimentos (V0.1)
Dependências obrigatórias: M02, M03. Contrato publicado: `GestureCandidate`.
- **RF-04-01:** Normalizar séries temporais e classificar gestos com confiança e opção desconhecido. Aceitação: Reproduzir corpus independente de gestos rotulados e calcular matriz de confusão.
- **RF-04-02:** Não classificar movimento casual, toque incompleto ou dados atrasados como feitiço. Aceitação: Executar corpus negativo e verificar limite de falsos disparos.

### M05 — LEDs e vibração (V0.1)
Dependências obrigatórias: M02. Contrato publicado: `EffectPort`.
- **RF-05-01:** Executar cores e padrões suportados pelo firmware com limites seguros. Aceitação: Testar cada comando suportado na varinha física e observar efeito.
- **RF-05-02:** Cancelar efeitos ao desconectar, parar sessão ou atingir limite. Aceitação: Desconectar durante efeito; verificar cancelamento lógico e estado físico documentado.

### M06 — Livro de feitiços (V1.0)
Dependências obrigatórias: M04, M14, M38. Contrato publicado: `SpellCatalog`.
- **RF-06-01:** Exibir catálogo versionado com meta de 52 feitiços, gesto, significado e áudio PT-BR. Aceitação: Conferir completude e licença de cada item; marcar itens não homologados.
- **RF-06-02:** Permitir pesquisa, filtro por dificuldade e favoritos por perfil. Aceitação: Buscar com e sem acentos, favoritar e verificar persistência por perfil.

### M07 — Treinamento (V1.0)
Dependências obrigatórias: M01, M03, M04, M06, M13, M14, M15. Contrato publicado: `TrainingResult`.
- **RF-07-01:** Demonstrar gesto e pronúncia, praticar e apresentar retorno. Aceitação: Completar exercício por cada modalidade e verificar feedback e histórico.
- **RF-07-02:** Separar sessão de treino de sessão residencial. Aceitação: Treinar Lumos com automação cadastrada; verificar nenhuma ação física residencial.

### M08 — Duelos (V4.0)
Dependências obrigatórias: M04, M15, M22, M25, M32. Contrato publicado: `DuelState`.
- **RF-08-01:** Implementar regras determinísticas, vida, defesa, vitória e adversário virtual. Aceitação: Reproduzir sequência de eventos; ambos os participantes obtêm mesmo resultado.
- **RF-08-02:** Impedir eventos duplicados, atrasados e automação durante duelo. Aceitação: Reenviar ataque e desconectar jogador; resultado único e nenhum comando residencial.

### M09 — Jogos interativos (V3.0)
Dependências obrigatórias: M07, M15, M25, M32. Contrato publicado: `GameAction`.
- **RF-09-01:** Criar desafios com estados, objetivos e efeitos originais. Aceitação: Concluir desafio e verificar desbloqueio e persistência.
- **RF-09-02:** Tratar pausa, retomada e erro de reconhecimento sem penalização indevida. Aceitação: Interromper jogo e retomar sem pontos duplicados.

### M10 — Automação residencial (V2.0)
Dependências obrigatórias: M15, M27, M29, M31, M32, M33. Contrato publicado: `AutomationIntent`.
- **RF-10-01:** Mapear feitiço confirmado e contexto a comandos autorizados por dispositivo. Aceitação: Lumos e Nox controlam lâmpada real com confirmação de estado.
- **RF-10-02:** Deduplicar, expirar e bloquear comandos sem autorização ou conexão. Aceitação: Simular repetição e perda da rede; sem ação duplicada nem replay na retomada.

### M11 — Feitiços personalizados (V2.0)
Dependências obrigatórias: M04, M06, M13, M15, M32. Contrato publicado: `CustomSpell`.
- **RF-11-01:** Gravar exemplos de gesto e palavra, efeito e associação por perfil. Aceitação: Criar feitiço, testar treino e salvar com ID estável.
- **RF-11-02:** Detectar conflito de gesto/fala e impedir automação sem validação do responsável. Aceitação: Criar feitiço confundível com Lumos; exigir ajuste e autorização.

### M12 — Configurações (V0.1)
Dependências obrigatórias: nenhuma direta. Contrato publicado: `AppSettings`.
- **RF-12-01:** Persistir idioma PT-BR, som, sensibilidade e preferências locais. Aceitação: Alterar preferências, reiniciar app e verificar valores.
- **RF-12-02:** Separar configurações sensíveis das preferências comuns. Aceitação: Perfil infantil tenta alterar política; acesso negado.

### M13 — Reconhecimento de voz offline (V1.0)
Dependências obrigatórias: M12, M33. Contrato publicado: `VoiceCandidate`.
- **RF-13-01:** Reconhecer vocabulário fechado PT-BR localmente com alternativa desconhecido. Aceitação: Testar falantes infantis e adultos com rede desligada e dados separados de treino.
- **RF-13-02:** Ativar microfone somente em sessão explícita e cessar ao sair. Aceitação: Negar permissão, encerrar sessão e reproduzir áudio de TV; não conjurar inadvertidamente.

### M14 — Narração e pronúncia (V1.0)
Dependências obrigatórias: M12, M33. Contrato publicado: `SpeechPrompt`.
- **RF-14-01:** Disponibilizar gravações próprias PT-BR, pronúncia revisada e controle de reprodução. Aceitação: Validar cada áudio com revisão humana e funcionamento em modo avião.
- **RF-14-02:** Impedir que a própria narração dispare reconhecimento. Aceitação: Reproduzir instrução durante sessão; nenhum evento confirmado de voz do aplicativo.

### M15 — Sincronização de voz e movimento (V1.0)
Dependências obrigatórias: M04, M13. Contrato publicado: `SpellEvent`.
- **RF-15-01:** Conciliar candidatos em janela configurável com relógio monotônico e confiança. Aceitação: Voz e gesto correspondentes produzem um único evento; modos exclusivos funcionam.
- **RF-15-02:** Rejeitar divergência, sessão expirada e candidatos de outro jogador. Aceitação: Cruzar gesto e fala distintos e eventos atrasados; rejeitar sem ação.

### M16 — Inteligência adaptativa (V3.0)
Dependências obrigatórias: M01, M03, M04, M07, M13. Contrato publicado: `ModelProfile`.
- **RF-16-01:** Aprender exemplos locais por perfil com versão de modelo e reversão. Aceitação: Treinar ajuste com exemplos novos e comparar corpus reservado.
- **RF-16-02:** Impedir degradação abaixo da baseline e proteger dados. Aceitação: Introduzir amostras incorretas; rejeitar atualização ou restaurar modelo anterior.

### M17 — Escola de magia (V3.0)
Dependências obrigatórias: M07, M09, M25, M26. Contrato publicado: `CurriculumState`.
- **RF-17-01:** Organizar sete anos com pré-requisitos, lições e exames. Aceitação: Concluir percurso e conferir desbloqueios previstos.
- **RF-17-02:** Permitir retomada e revisão de lições sem duplicar créditos. Aceitação: Repetir exame e restaurar progresso; resultado consistente.

### M18 — Missões e aventuras (V3.0)
Dependências obrigatórias: M09, M15, M17, M25. Contrato publicado: `MissionState`.
- **RF-18-01:** Executar missões narradas, ramificadas e orientadas a feitiços. Aceitação: Realizar missão com escolhas diferentes; verificar finais e persistência.
- **RF-18-02:** Manter experiência funcional sem TV, AR ou casa inteligente. Aceitação: Desativar integrações e concluir missão equivalente no celular.

### M19 — Companheiro mágico (V3.0)
Dependências obrigatórias: M01, M18, M25. Contrato publicado: `CompanionState`.
- **RF-19-01:** Evoluir personagem original por conquistas e interações locais. Aceitação: Concluir objetivos e verificar mudanças do companheiro.
- **RF-19-02:** Oferecer conteúdo apropriado e não exigir conta nem coleta externa. Aceitação: Testar modo infantil offline e ausência de tráfego externo.

### M20 — Realidade aumentada (V5.0)
Dependências obrigatórias: M09, M15, M18, M32, M38. Contrato publicado: `SpatialEffect`.
- **RF-20-01:** Exibir efeitos e objetos sobre ambiente com câmera autorizada. Aceitação: Em aparelho compatível, executar missão AR com alinhamento e feitiços.
- **RF-20-02:** Oferecer modo 2D e orientar segurança física. Aceitação: Negar câmera ou simular aparelho incompatível; experiência 2D disponível.

### M21 — Transmissão para televisão (V4.0)
Dependências obrigatórias: M09, M18, M22, M32. Contrato publicado: `DisplaySession`.
- **RF-21-01:** Transmitir estado do jogo a receptor compatível com sessão autenticada. Aceitação: Parear receptor, jogar e verificar estado audiovisual e latência.
- **RF-21-02:** Retomar jogo no celular em perda de transmissão. Aceitação: Desligar TV durante missão; progresso preservado e sem ação de energia não solicitada.

### M22 — Multiplayer local (V4.0)
Dependências obrigatórias: M01, M02, M15, M32, M33. Contrato publicado: `PlayerSession`.
- **RF-22-01:** Associar varinhas a jogadores e sincronizar eventos locais autenticados. Aceitação: Conectar duas varinhas físicas e verificar autoria correta.
- **RF-22-02:** Tratar entrada, saída, latência e mensagens inválidas. Aceitação: Simular perda de conexão e tentativa de forjar jogador; rejeitar eventos.

### M23 — Multiplayer remoto opcional (V5.0)
Dependências obrigatórias: M22, M32, M33. Contrato publicado: `RemoteSession`.
- **RF-23-01:** Estabelecer salas privadas autenticadas com consentimento responsável. Aceitação: Conectar dois clientes autorizados por rede externa; validar sessão.
- **RF-23-02:** Bloquear desconhecidos e preservar modo offline se servidor indisponível. Aceitação: Testar convite inválido, perda de rede e exclusão de conta/dados quando aplicável.

### M24 — Campeonatos e rankings (V4.0)
Dependências obrigatórias: M08, M22, M25. Contrato publicado: `Leaderboard`.
- **RF-24-01:** Calcular pontuação a partir de resultados confirmados, com ranking familiar. Aceitação: Reproduzir campeonato e verificar ordenação e desempate.
- **RF-24-02:** Prevenir duplicação e manipulação de resultados. Aceitação: Reenviar resultado de duelo e tentar alterar pontuação sem autorização.

### M25 — Medalhas e conquistas (V3.0)
Dependências obrigatórias: M01, M07. Contrato publicado: `AchievementEvent`.
- **RF-25-01:** Desbloquear conquistas por regras versionadas e eventos confirmados. Aceitação: Completar requisito e verificar medalha uma única vez.
- **RF-25-02:** Preservar conquistas em atualização e reprocessamento. Aceitação: Reimportar eventos e migrar dados; nenhuma perda ou duplicação.

### M26 — Professor virtual (V3.0)
Dependências obrigatórias: M07, M14, M15, M32. Contrato publicado: `TutorPrompt`.
- **RF-26-01:** Oferecer instruções PT-BR locais, baseadas em erros e progresso. Aceitação: Executar gesto incorreto e verificar orientação pertinente.
- **RF-26-02:** Não apresentar avaliação falsa nem ativar ações residenciais. Aceitação: Simular baixa confiança e áudio do tutor; pedir nova tentativa sem conjurar.

### M27 — Editor de cenas residenciais (V2.0)
Dependências obrigatórias: M12, M29, M31, M32. Contrato publicado: `SceneDefinition`.
- **RF-27-01:** Criar sequência de ações, condições, limites e prévia por capacidade. Aceitação: Salvar cena luz+TV, validar capacidades e executar em ambiente autorizado.
- **RF-27-02:** Exibir falha parcial e permitir cancelar/restaurar quando suportado. Aceitação: Falhar segunda ação; registrar primeiro sucesso e não declarar cena completa.

### M28 — Agendamento de automações (V2.0)
Dependências obrigatórias: M27, M32. Contrato publicado: `SchedulePolicy`.
- **RF-28-01:** Definir janelas permitidas, expiração e fuso local por cena. Aceitação: Testar limites de horário e mudança de fuso.
- **RF-28-02:** Não prometer execução exata em segundo plano; rejeitar tarefas vencidas. Aceitação: Simular app suspenso e horário ultrapassado; não executar comando antigo.

### M29 — Home Assistant (V2.0)
Dependências obrigatórias: M33. Contrato publicado: `DeviceAdapter.HA`.
- **RF-29-01:** Configurar URL e credencial protegida, consultar capacidades e estados. Aceitação: Conectar instância de teste e listar somente dispositivos autorizados pelo app.
- **RF-29-02:** Enviar comando e confirmar resultado por REST/WebSocket conforme capacidade. Aceitação: Testar token inválido, TLS inválido e indisponibilidade; registrar falha sem replay.

### M30 — Matter (V2.0)
Dependências obrigatórias: M33. Contrato publicado: `DeviceAdapter.Matter`.
- **RF-30-01:** Comissionar ou vincular dispositivo em fabric autorizado conforme SDK selecionado. Aceitação: Com lâmpada Matter real, verificar descoberta, on/off e nível suportado.
- **RF-30-02:** Tratar dependências de hub/Thread e revogação sem afetar magia offline. Aceitação: Remover acesso ou desligar hub; exibir indisponibilidade sem interromper treino.

### M31 — Integrações com fabricantes (V2.0)
Dependências obrigatórias: M33. Contrato publicado: `DeviceAdapter.Vendor`.
- **RF-31-01:** Implementar adaptadores locais priorizados para luz e TV, com negociação de capacidades. Aceitação: Homologar pelo menos uma luz e uma TV em combinação modelo/firmware real.
- **RF-31-02:** Tratar desligamento, wake suportado e autenticação sem falsos sucessos. Aceitação: TV sem wake pela rede: mostrar não suportado e não anunciar ligada.

### M32 — Controle parental (V0.1)
Dependências obrigatórias: M12, M33. Contrato publicado: `PolicyDecision`.
- **RF-32-01:** Autorizar sessão, equipamento, volume e operação via política central e PIN protegido. Aceitação: Testar perfil infantil, PIN incorreto e ação proibida.
- **RF-32-02:** Oferecer parada de emergência, revogação e bloqueio de ações de alto risco. Aceitação: Revogar autorização durante cena; bloquear todas as ações pendentes.

### M33 — Privacidade e segurança (V0.1)
Dependências obrigatórias: nenhuma direta. Contrato publicado: `SecurityContext`.
- **RF-33-01:** Proteger segredos com Keystore e minimizar dados; sem áudio bruto persistido por padrão. Aceitação: Inspecionar logs, backup e armazenamento; não encontrar token/PIN/áudio.
- **RF-33-02:** Negar permissões, conexão não confiável e tráfego externo não autorizado. Aceitação: Executar testes de permissão, TLS e análise de tráfego em modo offline.

### M34 — Diagnóstico técnico (V0.1)
Dependências obrigatórias: M02, M33. Contrato publicado: `DiagnosticReport`.
- **RF-34-01:** Exibir conexão, firmware quando disponível, bateria e falhas sanitizadas. Aceitação: Simular falhas BLE e coletar diagnóstico sem dados sensíveis.
- **RF-34-02:** Exportar evidência opt-in com identificação de modo real/simulado. Aceitação: Exportar log e conferir proveniência, hash e remoção de segredos.

### M35 — Backup e restauração (V1.0)
Dependências obrigatórias: M01, M33, M37. Contrato publicado: `BackupManifest`.
- **RF-35-01:** Exportar dados locais com versão, integridade e sem credenciais. Aceitação: Exportar/importar perfis e progresso em instalação limpa.
- **RF-35-02:** Validar esquema e preservar dados em falha de importação. Aceitação: Importar arquivo corrompido e futuro incompatível; rollback sem perda.

### M36 — Simulador de varinha (V0.1)
Dependências obrigatórias: nenhuma direta. Contrato publicado: `WandTransport.fake`.
- **RF-36-01:** Reproduzir fixtures de sensores e eventos por interface idêntica ao hardware. Aceitação: Executar fluxo gesto/efeito com fake determinístico.
- **RF-36-02:** Isolar modo simulado da automação física e rotular evidências. Aceitação: Tentar emitir comando real a partir de fixture; política nega.

### M37 — Atualizações e migrações (V0.1)
Dependências obrigatórias: M33. Contrato publicado: `SchemaVersion`.
- **RF-37-01:** Versionar banco, eventos, catálogo e modelos com migrações explícitas. Aceitação: Migrar banco da versão anterior e verificar dados e esquema.
- **RF-37-02:** Manter compatibilidade por versão e interromper downgrade destrutivo. Aceitação: Abrir fixture futura ou inválida; não apagar dados nem forçar migração.

### M38 — Acessibilidade (V1.0)
Dependências obrigatórias: M12. Contrato publicado: `AccessibleUI`.
- **RF-38-01:** Suportar TalkBack, contraste, escalonamento de fontes e alvos táteis. Aceitação: Testar telas centrais com TalkBack e fonte 200%.
- **RF-38-02:** Oferecer alternativas de áudio/visual e redução de movimento. Aceitação: Desativar animação e áudio; tarefas essenciais continuam acessíveis.

### M39 — Caixa original (V0.1)
Dependências obrigatórias: M02, M05. Contrato publicado: `BoxEffectPort`.
- **RF-39-01:** Detectar caixa e validar efeitos suportados sem modificar firmware. Aceitação: Conectar caixa física e testar comandos documentados e autorizados.
- **RF-39-02:** Degradar sem caixa, sem travar varinha ou jogos. Aceitação: Retirar caixa durante sessão; varinha continua e recurso fica indisponível.

### M40 — Futuras varinhas (V5.0)
Dependências obrigatórias: M02, M04, M05, M37. Contrato publicado: `WandDriver`.
- **RF-40-01:** Registrar drivers versionados por capacidades, sem alterar núcleo. Aceitação: Adicionar driver fake e confirmar mesmos contratos do motor.
- **RF-40-02:** Recusar hardware desconhecido ou comandos incompatíveis. Aceitação: Conectar dispositivo não reconhecido; nenhum comando GATT indevido.

## Requisitos transversais
- **RNF-01 (V0.1):** Sem áudio bruto ou credencial em logs; sem tráfego externo no modo offline. Verificação: Captura de tráfego e inspeção de armazenamento durante sessão e exportação.
- **RNF-02 (V0.1):** Bloqueio padrão de ações físicas e parada imediata de novos comandos; ações em trânsito reportadas. Verificação: Revogar sessão durante fila, verificar zero novos envios após revogação.
- **RNF-03 (V1.0):** Meta macro recall ≥95% em cada modalidade homologada; reportar por classe e por faixa etária. Verificação: Corpus reservado por falante/jogador, matriz de confusão, intervalos e piores classes.
- **RNF-04 (V1.0):** Meta ≤1% por tentativa negativa em sessão ativa; fora de sessão, zero comandos. Verificação: Testes com gestos casuais, conversas, TV, áudio do app e fala divergente.
- **RNF-05 (V1.0):** Meta p95 ≤300 ms gesto após finalização; voz após fim de fala reportada separadamente. Verificação: Medir em aparelho de referência com relógio monotônico e carga definida.
- **RNF-06 (V2.0):** Meta p95 ≤1 s do SpellEvent ao estado confirmado na LAN para dispositivos homologados; wake TV separado. Verificação: Medir por modelo, rede e ação, com percentis e timeout explícito.
- **RNF-07 (V1.0):** 100% dos fluxos essenciais homologados sem internet, com BLE ativo. Verificação: Instalação com pacote de voz disponível, modo avião, sessão completa.
- **RNF-08 (V1.0):** 100% das strings visíveis e conteúdo obrigatório em PT-BR, inclusive erros e áudio. Verificação: Lint de recursos, revisão linguística e teste de pronúncia falada.
- **RNF-09 (V0.1):** Meta minSdk 31 proposta; testar API 31, 33, 34 e versão estável mais recente no início da release. Verificação: Matriz emulador + pelo menos dois aparelhos físicos; permissões e BLE real.
- **RNF-10 (V0.1):** Zero vulnerabilidade crítica conhecida sem correção; todos os testes obrigatórios aprovados. Verificação: SAST, análise de dependências, secret scanning e relatório CI.
- **RNF-11 (V1.0):** Contraste WCAG AA como meta, TalkBack e fonte 200% nos fluxos principais. Verificação: Inspeção visual, scanner e teste manual com acessibilidade.
- **RNF-12 (V1.0):** Medir consumo em sessão de 30 min e definir orçamento a partir da V0.1; sem captura inativa. Verificação: Perfetto/Battery Historian ou métricas disponíveis, baseline por dispositivo.
- **RNF-13 (V0.1):** Nenhuma repetição de ação física após restart, reconnect ou expiração. Verificação: Matar processo durante cena, restaurar; verificar nenhuma reexecução.
- **RNF-14 (V1.0):** Migrações e importações atômicas, com backup e integridade verificável. Verificação: Teste de migração N-1 e importação truncada; dados preservados.
- **RNF-15 (V4.0):** Meta inicial duas varinhas físicas com autoria inequívoca; ampliar somente após medição. Verificação: Sessão concorrente com desconexão de uma varinha e repetição de mensagens.
- **RNF-16 (V5.0):** AR, remoto e novos drivers são opcionais; falha de qualquer expansão não impede núcleo. Verificação: Desativar cada flag, indisponibilidade de serviço e executar regressão offline.

## Fora do padrão obrigatório
Sem firmware modificado, sem dependência de APK legado, sem cópia de mídia comercial, sem publicidade infantil, sem chat aberto, sem pagamento obrigatório, sem destravamento de fechaduras/portões e sem automação de equipamentos críticos por magia. A expansão remota e AR é opcional. 52 feitiços são meta de produto e não lista já validada; catálogo final e pronúncias precisam de pesquisa e revisão de direitos.

---

# Arquitetura técnica e contratos de integração

## Decisões iniciais (ADRs propostas)
- ADR-001: Kotlin, Compose, coroutines/Flow, injeção de dependência, Gradle Kotlin DSL, catálogo de versões e build reproduzível. Monólito modular Android; não criar 40 aplicativos ou serviços. MinSdk 31 proposta; target/compile SDK e versões das bibliotecas fixados em F00 conforme política vigente.
- ADR-002: Room para dados relacionais, DataStore para preferências não sensíveis; Android Keystore para chaves usadas para cifrar credenciais. Migrations explícitas, sem fallback destrutivo. Sem backend obrigatório; multiplayer remoto tem backend isolado apenas em V5, mediante aprovação.
- ADR-003: BLE GATT nativo, interface WandTransport e drivers por capacidade. Uma fila serial por periférico; discovery → conexão → descoberta GATT → inscrição → READY; falhas classificadas e retry limitado com jitter. Sem supor UUID, endianness, frequência ou comandos até capturas e análise de licença. Revalidar bateria, toque e caixa por firmware. Não atualizar firmware no escopo inicial.
- ADR-004: reconhecimento híbrido. Registrar quadros brutos permitidos, normalização de tempo/orientação, segmentação por toque quando suportada, template matching/DTW ou algoritmo matemático comparável, calibrar limiares por classe; classificador local somente se corpus justificar. Resultados nativos, se disponíveis, são candidatos sujeitos a política. Treino/teste separados por jogador e sessão; versões e hashes de dataset/modelo. Gestos ambíguos rejeitados.
- ADR-005: voz PT-BR local com vocabulário de feitiços, aliases revisados e classe desconhecido. Avaliar SpeechRecognizer on-device quando disponível (não é garantido em todos os aparelhos/idiomas), motor embarcado alternativo com licença revisada e corpus próprio. Não depender de EXTRA_PREFER_OFFLINE como garantia. Gravações originais licenciadas, alternativa TTS PT-BR offline verificada. Pausar reconhecimento na reprodução do aplicativo, janela de escuta explícita, permissão RECORD_AUDIO somente quando necessária.
- ADR-006: eventos de domínio e interfaces estáveis, não chamadas diretas entre telas. Consumidores são inscritos por contexto e feature flag. Separar treinamento, jogo, Casa, simulação, duelo, AR; nenhuma modalidade ativa simultaneamente de maneira implícita. Sem event bus global não tipado. Efeitos físicos e automação recebem somente intenções autorizadas, não amostras brutas.
- ADR-007: HA REST/WebSocket via adaptador; Matter e fabricantes via DeviceAdapter. Google Home APIs podem depender de registro, hub e consentimento; não confundir com controlador Matter local próprio. Teste de viabilidade para SDK Matter e dependências de Thread; sem prometer compatibilidade universal. TV por capacidades: energia, wake, volume, mídia, transmissão são independentes. Google Cast requer receptor compatível; jogo interativo pode exigir receptor próprio e registro. Não usar ADB desprotegido.
- ADR-008: feature flags locais, desativadas por padrão para expansão experimental. Nenhuma funcionalidade posterior é dependência obrigatória da anterior. Implementar contrato/fake antes do consumidor; módulo novo não modifica regras antigas silenciosamente. API interna major/minor, eventos versionados, IDs estáveis e compatibilidade N-1 ou cadeia de migração.

## Topologia de código
```
app/                         # composição, navegação e flags
core/domain/                 # IDs, eventos, portas, políticas
core/data/                   # Room, DataStore, migrações
core/security/               # autorização, segredos e privacidade
core/bluetooth/              # transportes GATT, protocolo, drivers
core/recognition/            # gesto, voz, fusão e registro de modelos
core/effects/                # mídia, LED, vibração, caixa
core/automation/             # fila, cenas, permissões, estado
features/{profiles,spellbook,training,home,school,missions,duels,ar}/
integrations/{ha,matter,vendors,cast,remote}/
testing/{fixtures,fakes,contract,e2e}/
docs/  matrizes/  .github/workflows/
```
Setas de dependência: app → features/adapters → domain; data implementa portas; domínio Kotlin puro não importa Android, BLE, Room, Compose, redes ou fabricantes. Relações na matriz representam consumo lógico, não dependências Gradle necessariamente. Registro por injeção permite M16/M40 ampliar o núcleo sem ciclos. Testar DAG de Gradle no CI.

## Contratos canônicos
Todos os envelopes incluem `schemaVersion`, `eventId` UUID, `sessionId`, `profileId` pseudônimo local, `source` REAL/SIMULATED, `monotonicTimeMs`, `traceId`; wall time somente para apresentação e horários. Conteúdo mínimo, sem voz bruta, tokens ou MAC em telemetria exportada. Exemplo proposto, não captura real:
```json
{"schemaVersion":1,"eventId":"<uuid>","sessionId":"<uuid>","profileId":"<local-id>","source":"REAL","monotonicTimeMs":1234,"traceId":"<uuid>","type":"SpellConfirmed","spellId":"spell.lumos","mode":"VOICE_AND_GESTURE","confidence":0.97,"context":"HOME"}
```
- WandTransport: scan/connect/disconnect/observeFrames/sendCommand; retorna capability report, erros tipados, estado e acknowledgments quando suportados. Frame: deviceId local, seq, tempo, payload, qualidade. Fake não possui acesso a transportes reais.
- CalibrationProfile: id, driver/firmware, lateralidade, parâmetros, versão e qualidade. GestureCandidate/VoiceCandidate: spellId ou UNKNOWN, confiança calibrada, início/fim, origem, modelVersion; voz não inclui áudio bruto no evento.
- SpellCatalog: spellId imutável, localizedName, aliases pt-BR, gesto, licença, áudio, efeitos, status de validação, versão; sem IDs derivados do texto exibido. SpellEvent é emitido uma vez por tentativa após validação temporal e de identidade. Janela inicial proposta ±1,5 s, a calibrar; rejeitar sobreposição ambígua. Não comparar relógios monotônicos de dispositivos distintos sem sincronização.
- EffectPort: render/stop; recebe EffectIntent com limites de intensidade/duração, autorização de sessão e capability; não grava estado residencial.
- DeviceAdapter: discover(), capabilities(), readState(), execute(command), observeState(); capacidades tipadas como power, brightness, rgb, volume, mute, launch, wake, display. Retorno accepted/confirmed/failed/unsupported/unknown. HTTP 2xx não prova estado físico. Segredos nunca passam no evento.
- AutomationIntent: eventId, sceneId, deviceId, capability, desiredState, idempotencyKey, expiresAt, policyVersion; validar no despacho e antes de cada ação. TTL inicial 5 s e cooldown configurável; não repetir toggle, preferir set explícito. Se timeout com estado desconhecido, consultar estado antes de qualquer retry; sem replay após restart.
- PolicyDecision: allow/deny, reason, policyVersion, expiresAt. Contexto HOME autorizado, dispositivo e ação permitidos, confiança, modo, janela de horário e origem REAL; falha fechada. Parada bloqueia novos despachos; comando já entregue pode não ser reversível, informar estado real/indeterminado.
- SceneDefinition: sequência ordenada de ações e condições; cada ação tem status individual. Falha parcial não declara sucesso. Compensação somente se segura, previamente autorizada e estado anterior conhecido. SchedulePolicy impõe janelas; tarefas em segundo plano são melhor esforço, sem garantir hora exata.
- TrainingResult/AchievementEvent/CurriculumState/MissionState: IDs de tentativa e conteúdo, pontuação derivada de evento único, progresso versionado. Duelo/PlayerSession: autoridade local de partida, sequência, identidade e replays rejeitados. DisplaySession só espelha estado de jogo; não concede autorização de energia. RemoteSession separada, sem acesso a automação doméstica remota.
- BackupManifest: schemaVersion, appVersion, checksum, conteúdo permitido; exportação opt-in e cifrada se houver dados pessoais; reimportar em transação, nunca importar token/PIN, reautorizar casa. Dados críticos: Profile, WandBinding, Calibration, Spell, GestureTemplate, VoiceAlias, Attempt, Progress, Achievement, Device, Scene, Policy, ActionLedger, ModelVersion, MigrationHistory. Logs têm retenção definida e limpeza local.

## Integração transversal
```mermaid
flowchart TD
 W[Varinha BLE] --> G[Gestos]
 V[Microfone PT-BR] --> S[Voz offline]
 G --> F[Fusão e catálogo]
 S --> F
 F --> E[SpellEvent versionado]
 E --> P[Política por contexto]
 P --> T[Treino e escola]
 P --> J[Jogos e duelos]
 P --> FX[Efeitos locais]
 P --> A[Motor de cenas]
 A --> D[Adaptadores HA / Matter / fabricantes]
 D --> H[Lâmpadas e TVs]
 J --> TV[Receptor de jogo opcional]
 T --> R[Progresso local]
 J --> R
```
Contratos obrigatórios e opcionais, responsáveis lógicos, versões e respectivos testes estão em `matrizes/integracoes.csv`. Integração funcional não significa todos os módulos chamarem todos: preservar independência, explicitar fluxos e evitar acoplamento. `compatibilidade_versoes.csv` cobre os 15 pares de evolução; fixtures antigas devem ser preservadas e migradas.

## Segurança e privacidade
Sem microfone em espera permanente; sessão visível, permissão revogável, descarte em memória por padrão. Autorizar dispositivos por perfil e ação; PIN com derivação resistente e limitação de tentativas; políticas no domínio e não apenas UI. Segredos cifrados com chave Keystore, TLS e validação de certificado; não ignorar erro TLS. Descoberta LAN só após ação explícita. Home Assistant pode usar credencial com escopo maior que seleção interna: limitar conta/credencial conforme suporte, explicar risco. Perfil infantil sem chat aberto, sem compras, sem publicidade/analytics por padrão. Câmera só AR autorizada; evitar captura de terceiros. Retenção de diagnósticos proposta 30 dias local, exportação opcional sanitizada. Avaliação LGPD e direitos antes de publicação, sem afirmar conformidade antecipada.

---

# Planejamento detalhado das versões

Cada versão é cumulativa: contratos prévios, fixtures, dados e testes permanecem. O desenvolvimento pode ocorrer em paralelo apenas quando contratos já estiverem congelados e houver fakes; a validação funcional segue a ordem de dependências. Nenhuma versão posterior é necessária para executar uma anterior.

## V0.1 — Viabilidade e fundação
**Fases:** F00–F03.

**Entrega:** Android SDK/Gradle; protocolos, conexão real, calibração, gesto básico, LED/vibração, política e diagnóstico, caixa (quando disponível).

**Módulos introduzidos:** M02, M03, M04, M05, M12, M33, M32, M34, M36, M37, M39.

**Gate de saída:** BLE e pelo menos um gesto e efeito comprovados fisicamente; pacote de diagnóstico, CI e fixtures; caixa pendente impede declarar caixa homologada.

**Riscos e restrições:** Risco: firmware/varinha física ausente; sem prova, somente BUILD experimental.

**Regressão:** todos os requisitos, contratos e E2E aplicáveis de V0.1; matriz de migração a partir das versões anteriores.

## V1.0 — Magia Essencial
**Fases:** F04–F05.

**Entrega:** Catálogo 52 como meta, voz falada PT-BR, fusão, treino, perfis, backup, acessibilidade.

**Módulos introduzidos:** M01, M13, M14, M15, M35, M38, M06, M07.

**Gate de saída:** Corpus e métricas RNF-03/04/05/07/08; APK assinável, offline, migração; lista individual de feitiços homologados.

**Riscos e restrições:** Se 52 não atingidos, versão piloto com escopo explicitamente reduzido só com aprovação; não certificar V1 integral.

**Regressão:** todos os requisitos, contratos e E2E aplicáveis de V0.1, V1.0; matriz de migração a partir das versões anteriores.

## V2.0 — Casa Encantada
**Fases:** F06.

**Entrega:** Automação segura, editor, horários, feitiços personalizados, HA, adaptadores diretos, Matter como viabilidade e entrega homologada por capacidade.

**Módulos introduzidos:** M11, M29, M30, M31, M27, M10, M28.

**Gate de saída:** Lâmpada e TV reais com estados confirmados, rede perdida, dedup, autorização; ao menos um caminho direto e HA validados; Matter só declarado para dispositivos testados.

**Riscos e restrições:** Dependências de hub, SDK e modelos; bloquear capacidades indisponíveis.

**Regressão:** todos os requisitos, contratos e E2E aplicáveis de V0.1, V1.0, V2.0; matriz de migração a partir das versões anteriores.

## V3.0 — Escola de Magia
**Fases:** F07A.

**Entrega:** Jogos, sete anos, missões, professor offline, companheiro, conquistas, adaptação.

**Módulos introduzidos:** M16, M25, M09, M26, M17, M18, M19.

**Gate de saída:** Progressão, replays, modelo validado e alternativa sem casa inteligente; regressão V1–V2.

**Riscos e restrições:** Conteúdo e dados licenciados; adaptação não pode degradar reconhecimento.

**Regressão:** todos os requisitos, contratos e E2E aplicáveis de V0.1, V1.0, V2.0, V3.0; matriz de migração a partir das versões anteriores.

## V4.0 — Arena Mágica
**Fases:** F07B.

**Entrega:** Duelos, multiplayer local, rankings e transmissão para TV.

**Módulos introduzidos:** M22, M08, M21, M24.

**Gate de saída:** Duas varinhas físicas, partidas e autoria consistentes; receptor compatível, perda de transmissão, conflito com automação; regressão cumulativa.

**Riscos e restrições:** Limites BLE, recepção de TV e rede local; máximo de jogadores só após prova.

**Regressão:** todos os requisitos, contratos e E2E aplicáveis de V0.1, V1.0, V2.0, V3.0, V4.0; matriz de migração a partir das versões anteriores.

## V5.0 — Universo Mundo Magia
**Fases:** F08–F09.

**Entrega:** AR opcional, multiplayer remoto privado, drivers futuros, homologação acumulada.

**Módulos introduzidos:** M20, M23, M40.

**Gate de saída:** Fallback 2D, salas seguras, driver novo sem regressão original, migrações de todas as versões; distribuição conforme licença e políticas.

**Riscos e restrições:** Servidor remoto, custos e tratamento de dados exigem decisão separada; ausência não invalida o núcleo offline.

**Regressão:** todos os requisitos, contratos e E2E aplicáveis de V0.1, V1.0, V2.0, V3.0, V4.0, V5.0; matriz de migração a partir das versões anteriores.

## Backlog de execução e dependências
F00: consolidar PRD, licenças, fontes, hardware e critérios de aceitação; criar repositório privado se autorizado, configurar CI, proteção simples e revisão assistida com `edivan5002`.
F01: skeleton, módulos de domínio, build, navegação, recursos pt-BR, fake, testes de contrato e política deny-by-default.
F02: laboratório BLE; inventário de firmware/GATT, capturas consentidas, reconhecimento básico com varinha física.
F03: comandos físicos, caixa, recuperação e diagnóstico; primeira prova ponta a ponta e gate V0.1.
F04: corpus real, validação de voz e gesto, segmentação, confiança, reconhecimento offline e fusão.
F05: catálogo, perfis, treinamento, mídia própria, acessibilidade, migrações e backup; gate V1.0.
F06: integração HA e direta, matriz de dispositivos, cenas, segurança e confirmação, customização; gate V2.0.
F07A: jogos, currículo, missões, professor, companheiro e conquistas; gate V3.0.
F07B: multiplayer, duelos, TV e rankings; gate V4.0.
F08: AR, drivers e remoto isolado; decisão própria de infraestrutura e privacidade.
F09: validação cumulativa, resumo único de release, licenças, assinatura e instalação, rollback e publicação somente após aprovação.

Priorizar blocos pequenos com evidências reaproveitáveis. Não atribuir datas, custos, precisão ou prazos sem inventário de hardware e benchmark V0.1.

---

# Identidade visual, UX e acessibilidade

Nome definido pelo titular: Mundo Magia BR. Slogan proposto: Sua magia ganha vida. Não utilizar brasões, logotipos, cenas, músicas, tipografia distintiva ou personagens protegidos sem autorização. Marca e naming precisam de busca e validação antes de distribuição.

## Sistema visual
Tema noturno de fantasia original, com alternativa clara de alto contraste. Fundo #101322, superfície #19192D, superfície elevada #262238, dourado #E6C68A, texto #F4EBDD, texto secundário #CBBDAA, destaque violeta #A88AE6, sucesso #86C9A5, erro #F39A91. Não comunicar estados apenas por cor. Validar contraste de cada combinação antes do congelamento. Tipografia proposta: serifada licenciada apenas em títulos, fonte sans do sistema para corpo. Espaçamento 4/8/12/16/24/32 dp, alvo tátil mínimo 48 dp, ícones com descrição, suporte a fonte 200%. Animações discretas, opção de reduzir movimento, sem flashes intensos, respeitar volume e vibração.

## Inventário de telas e navegação
| ID | Tela | Versão | Comportamento essencial |
|---|---|---|---|
| S01 | Boas-vindas | V0.1 | Explicar modo offline, permissões e simulação |
| S02 | Conectar varinha | V0.1 | Descoberta, seleção, conexão e bateria quando suportada |
| S03 | Calibração | V0.1 | Orientação, lateralidade, qualidade e repetição |
| S04 | Diagnóstico | V0.1 | Status, erros, exportar evidência sanitizada |
| S05 | Configurações e responsável | V0.1 | PIN, permissões, parar sessão |
| S06 | Início | V1.0 | Perfil, status varinha, atalhos e modo offline |
| S07 | Perfis | V1.0 | Criação, seleção e dados separados |
| S08 | Livro de feitiços | V1.0 | Filtros, busca, favoritos e estado homologado |
| S09 | Detalhe de feitiço | V1.0 | Gesto, áudio PT-BR, significado e prática |
| S10 | Treinamento | V1.0 | Voz, gesto, ambos; feedback e confiança |
| S11 | Progresso | V1.0 | Histórico e resultados por perfil |
| S12 | Backup | V1.0 | Exportar/importar, integridade e reautorização |
| S13 | Casa encantada | V2.0 | Contexto separado, botão parar, estados confirmados |
| S14 | Dispositivos | V2.0 | Descoberta, credenciais, autorização e capacidades |
| S15 | Editor de cenas | V2.0 | Ações, condições, prévia, teste autorizado |
| S16 | Horários | V2.0 | Janelas e expiração |
| S17 | Laboratório de feitiços | V2.0 | Gravar exemplos e validar conflitos |
| S18 | Escola | V3.0 | Anos, disciplinas, lições e exames |
| S19 | Missões | V3.0 | Narrativa, objetivos, pausa e alternativas |
| S20 | Companheiro | V3.0 | Evolução e interação |
| S21 | Medalhas | V3.0 | Conquistas e regras |
| S22 | Professor virtual | V3.0 | Feedback e narração local |
| S23 | Arena | V4.0 | Duelos, adversário virtual e regras |
| S24 | Sala local | V4.0 | Pareamento por jogador e estado de conexão |
| S25 | Ranking | V4.0 | Classificação e desempates |
| S26 | Transmitir à TV | V4.0 | Seleção de receptor, sessão e fallback |
| S27 | Realidade aumentada | V5.0 | Permissão, segurança, alternativa 2D |
| S28 | Sala remota privada | V5.0 | Convite, consentimento e desconexão |
| S29 | Gerenciar drivers | V5.0 | Capacidades, versão e hardware suportado |

Navegação principal V1: Início, Livro, Treino, Configurações; Casa acrescentada V2, Escola V3, Arena V4; expansões por atalhos contextuais. Usar layouts adaptativos para tablets e orientação horizontal na TV. Fluxos sensíveis não entram por deep link sem validação de perfil e sessão.

## Estados obrigatórios de cada tela
Inicial, carregando, vazio, sucesso, falha recuperável, indisponível, permissão negada, modo offline, simulação quando aplicável. Mensagem sempre em PT-BR: o que ocorreu, o que é possível fazer; não mostrar stacktrace. Exemplo: “A lâmpada não respondeu. Nenhum novo comando será enviado até você tentar novamente.” Proibir falso estado de sucesso. Revisão humana de pronúncia e voz, com variedade regional; rótulos de feitiços mantêm nome canônico e aliases brasileiros aprovados. A identidade é especificação textual, não marca final ou protótipo implementado.

---

# Governança simplificada, qualidade e entrega

## Responsabilidades
Titular do produto define escopo e aprova mudanças relevantes, despesas e publicação. O mantenedor implementa, testa e documenta. A revisão técnica será assistida exclusivamente com `edivan5002`, sem exigência de auditor independente adicional, parecer externo ou segunda aprovação. A aprovação no GitHub depende de acesso e permissões reais da conta; não presumir nem simular aprovação. O responsável familiar autoriza equipamentos e o responsável pelo teste físico registra resultados.

## Ciclo único de desenvolvimento
Planejar a entrega funcional → implementar → executar testes e regressões aplicáveis → corrigir falhas → revisão assistida com `edivan5002` → integrar → registrar o resultado. Investigar a causa raiz e reproduzir falhas com testes quando necessário; RED/GREEN não constitui cerimônia obrigatória em toda alteração. Agrupar mudanças coerentes em PRs, automatizar a execução e evitar autorização individual de tarefas já compreendidas no escopo aprovado. Não exigir emendas, pareceres formais, gates em cascata, certificações por fase intermediária ou relatórios redundantes. Mudanças materiais de escopo, segurança, licenças, custo ou publicação devem ser registradas e aprovadas pelo titular.

## GitHub e automação
Repositório próprio `mundo-magia-br-android` (organização e visibilidade a confirmar). Configurar CI com compilação, lint, testes unitários, contratos, integração, regressão, testes Android aplicáveis e verificação de segredos/dependências. PR por entrega coerente, checks essenciais e revisão assistida com `edivan5002`; não exigir outro revisor. Configurar proteção simples da branch principal se disponível, sem exigências administrativas adicionais. Gerar APK de teste automaticamente; para distribuição, verificar assinatura, hash, licenças e instruções de instalação, protegendo chaves e credenciais. Fixar dependências e actions de modo seguro. Não mascarar CI com falha.

## Validação por versão funcional
Usar um único resumo de entrega por versão: escopo implementado, testes e regressões, resultado da revisão assistida, limitações, APK/hash quando aplicável e situação física. BUILD_PASS, HML_PASS e CERT_PASS, onde citados no planejamento, são indicadores de evidência, não três processos ou certificados separados. O resultado final é aprovado no escopo comprovado ou pendente, com a razão explícita. Teste simulado nunca equivale a teste físico; funcionalidades que dependam de varinha, caixa, voz, lâmpadas ou TVs reais só serão declaradas homologadas após prova correspondente. É permitido desenvolver e testar módulos em simuladores enquanto faltar hardware, sem liberar funcionalidades físicas não comprovadas como homologadas. Preservar os 40 módulos, 96 requisitos, 123 integrações, 257 testes previstos e regressões cumulativas; não reduzir cobertura técnica para acelerar.

## Evidências mínimas
Aproveitar registros automáticos do CI e relatórios de testes. Para teste físico, registrar ID do teste, commit/APK, equipamento e versão de firmware/Android quando aplicável, resultado, data e evidência observável; vincular ao relatório da versão. Não duplicar registros nem exigir recibos individuais autenticados. Não armazenar segredos, dados pessoais infantis ou áudio bruto por padrão. Para reconhecimento, manter corpus de teste separado do treino, resultados por classe, negativos e variedade de perfis; medir precisão e latência conforme PRD. A ação residencial exige confirmação de estado quando suportada e indicação honesta se não confirmada.

## Continuidade
Manter um único `CHECKPOINT.md` atualizado automaticamente por entrega relevante e antes da troca de conversa, contendo HEAD, PRs, CI, resultado, pendências, limitações e próxima tarefa. Confirmar registro no GitHub antes de afirmar integração. Sem acesso, registrar o estado local. Não repetir tarefas comprovadamente concluídas. Usar um resumo de release, sem documentos duplicados ou fiscalização burocrática paralela.

---

# Fontes técnicas e análise inicial de licenciamento

Consulta em 29/11/2026. Referências públicas, não dependências autorizadas automaticamente. Antes de copiar qualquer componente, registrar commit SHA, licença por arquivo, titular, atribuição, dependências transitivas e autorização necessária. Código publicamente acessível sem licença expressa não equivale a autorização de reutilização. Realizar implementação própria a partir de requisitos e protocolos observados legitimamente; avaliar direitos sobre conteúdo, firmware, marcas e eventual publicação.

- OpenCaster: https://github.com/Blues-Hailfire/OpenCaster — referência funcional e de engenharia reversa; licença geral não confirmada; não copiar código, modelos ou mídia enquanto pendente.
- Eigger: https://github.com/eigger/hass-magic-caster-wand — referência de protocolo e integração; verificar licença MIT e arquivos de terceiros no SHA escolhido, sem pressupor disponibilidade do modelo complementar.
- Controlador ESP: https://github.com/oelison/magic-caster-wand-open-source-controller — referência de transporte e gestos; verificar licença e cobertura real.
- Android BLE permissões: https://developer.android.com/develop/connectivity/bluetooth/bt-permissions
- Android BLE segundo plano: https://developer.android.com/develop/connectivity/bluetooth/ble/background
- SpeechRecognizer: https://developer.android.com/reference/android/speech/SpeechRecognizer — consultar disponibilidade de reconhecimento on-device; serviço comum não garante offline e não deve ser usado como escuta contínua.
- Foreground service: https://developer.android.com/develop/background-work/services/fgs/service-types
- HA REST: https://developers.home-assistant.io/docs/api/rest/ ; WebSocket: https://developers.home-assistant.io/docs/api/websocket/
- Matter commissioning: https://developers.home.google.com/apis/android/commissioning ; requisitos Home APIs: https://developers.home.google.com/apis/android/sdk
- Cast Android: https://developers.google.com/cast/docs/android_sender/integrate ; receptores: https://developers.google.com/cast/docs/overview

Nenhuma fonte comprova a compatibilidade da implementação Mundo Magia BR, que ainda não existe. A documentação poderá evoluir; congelar dependências e revisar políticas no início de cada release.

---

# Checkpoint inicial — Mundo Magia BR

Data: 29/11/2026. Status: F00 — baseline documental 1.2 elaborada a partir da 1.1, governança simplificada. Última entrega comprovável: atualização local da documentação 1.1 para 1.2, com nome definido pelo titular, governança simplificada e matrizes técnicas preservadas. Repositório, branch, HEAD, PR, workflow, APK e testes materiais: inexistentes ou não verificados. Nenhuma prova de integração GitHub. Nenhum dispositivo físico testado. Nenhuma versão funcional liberada.

Próxima tarefa: iniciar F00 executiva, aprovar baseline e definir organização/repositório privado; confirmar varinha, caixa, Android e equipamentos de laboratório; verificar licenças e congelar ADRs antes do primeiro build.

Bloqueios: acesso a varinha/caixa física, dados de gestos e fala consentidos, modelos de lâmpada/TV, licenças e SDKs; disponibilidade da conta `edivan5002` para revisão assistida ainda não verificada. Não confundir documento com software concluído.

## Prompt de retomada
Continue o Mundo Magia BR a partir deste checkpoint e do Plano Diretor. Consulte o repositório real, se criado, e confirme HEAD, PRs, workflows e evidências. Não reaplique tarefas concluídas nem invente aprovação. Execute F00, F01 e V0.1 pela ordem de dependências; preserve os 40 módulos e contratos, priorize BLE e prova física, mantenha PT-BR falado e offline, política deny-by-default e independência de Warner. Implemente entregas funcionais em sequência, execute CI e regressões, investigue falhas quando necessário, realize revisão assistida somente com `edivan5002` e atualize o checkpoint. Sem auditoria externa adicional, certificações intermediárias ou relatórios duplicados. Separe testes simulados e reais; se equipamento faltar, registre homologação física pendente e avance no desenvolvimento simulado quando viável, sem declarar compatibilidade comprovada. Ao fim, registre status e próximo passo no GitHub, se autorizado e acessível.

---

# Validação estrutural do pacote

- 40 módulos únicos; grafo de dependências obrigatórias acíclico, sem dependência de versão futura.
- 96 requisitos (80 funcionais e 16 não funcionais), cada um com teste rastreável.
- 123 relações de integração com teste de contrato; 23 fluxos ponta a ponta; 15 pares de compatibilidade de versões.
- 257 casos planejados únicos, todos Pendente; 14 riscos abertos.

Validação feita por script sobre identificadores, dependências e referências. Não equivale a revisão técnica assistida, compilação ou homologação física. Revisão 1.1: governança simplificada, sem mudanças nas matrizes técnicas.

Revisão 1.2: denominação Mundo Magia BR, repositório sugerido `mundo-magia-br-android` e atualização de referências documentais. As sete matrizes CSV foram comparadas byte a byte com o ZIP 1.1 e permanecem idênticas. Não houve execução de testes de software ou integração GitHub.
