# Triagem semântica individual — 30/11/2026

Base lida: bc3d6ef4e86173c6b138cf44e686d1069617ff2c. 96 requisitos, 123 integrações e 257 casos originais. Os CSVs são um ledger de triagem, não certificados. Cada requisito tem critério original, referências candidatas de código/teste e lacuna específica; integrações têm o contrato original e os caminhos candidatos de produtor e consumidor; cada caso contém seu procedimento original e ambiente. Referências de arquivo não são recibos de execução. Não se atribui PASS material a partir do CI global. Exige inspeção do contrato, teste causal e evidência por ID, HEAD e run/job; testes híbridos exigem observação física. Revisar referências candidatas, implementar lacunas e preencher resultado somente com prova. Baselines em matrizes/ continuam imutáveis.

Referência de capacidades TV: https://contributors.home-assistant.io/core/entities/media-player/ e https://github.com/home-assistant/core/blob/dev/homeassistant/components/media_player/const.py . Referência histórica de capacidades HA; adaptadores nativos locais também foram implementados experimentalmente, com homologação física pendente.

## Recibos automatizados parciais
O manifesto executable_bindings.json contém 183 vínculos de métodos de teste exatos a casos canônicos, com limitação explicitada. collect_case_evidence.py lê XML JUnit real, registra SHA-256 do XML, HEAD da PR, SHA base, checkout efetivamente testado, evento, run/attempt/job/API e resultados por método, produzindo 257 entradas por estágio. Ausência, falha ou skip de método mapeado falha o gate. Fixtures isoladas verificam os quatro cenários sem adjudicar casos materiais. Nenhuma entrada recebe PASS material a partir de prova parcial. Os XMLs e recibos ficam nos artefatos do CI. Matriz Android ampliada a APIs 31/33/34/35; requisitos de proteção atuais mantidos.

## Consolidação cumulativa
O job case-audit reúne cinco ambientes (JVM e Android 31/33/34/35), valida os 257 IDs, critério/ambiente originais, HEAD/base/checkout/run/attempt, manifesto de vínculos e hashes dos XMLs efetivos; verifica método e resultado PASS por XML. O artefato consolidated-case-evidence mantém PENDING para casos não comprovados e COMPLETE_PASS exclusivamente para critérios explícitos com evidência integral; PARTIAL_PASS/NO_MAPPED_EXECUTION para demais casos. Não confundir gate de integridade do recibo com homologação integral.

## Critérios completos automatizáveis
Dois critérios explicitamente delimitados em complete_case_rules.json (T-RF-35-02, T-RF-37-02) têm testes materiais do armazenamento, não fixtures de transporte. Somente a consolidação em GitHub Actions, com os quatro APIs e XMLs autênticos, pode atribuir PASS material automatizado a esses casos; não é aprovação humana nem certificação global. Demais casos permanecem PENDING até inclusão fundamentada de regra e prova integral. Foram adicionados vínculos parciais de métodos inspecionados, sem converter execução sintética em prova de hardware.

Fixtures SQLite dos schemas 1–7 foram congeladas a partir do DDL histórico e verificam a migração cumulativa para schema 8. Backups schema 1–6 exercitam restauração e reexportação. Os 15 casos CV de versões do produto não se confundem com os schemas; não recebem PASS ou vínculo indevido por isso.

Três regras completas adicionais candidatas: T-RF-19-01 e T-RF-25-01 pelo repositório transacional real usado na UI, conclusão dos objetivos escolares e observação de recompensas/nível por Room Flow; T-INT-119 pelo produtor Room e consumidor catálogo efetivos com flag, escopo e provedor inconsistente. PASS exige os quatro APIs no mesmo run; nenhum resultado presumido. Não representa aprovação humana.

Oito critérios materiais candidatos constam no manifesto atual. O run 46503723901 comprovou cinco (95 IDs com XML autenticado, 252 PENDING) no HEAD ee75eb269c997dd79400cfa209d3b2c3830cca9f. Três candidatos novos: T-RF-09-01, T-RF-09-02 e T-RF-18-01, ainda dependentes dos quatro ambientes no HEAD cumulativo. O caso T-RF-34-02 tem vínculo parcial do diagnóstico com hash e sanitização. Ver SEGURANCA.md para a nova análise estática e de dependências; não inferir aprovação da configuração.

Seis candidatos completos adicionais (total 14) para isolamento de perfil, busca/favoritos persistentes, escola/desbloqueio, exame/restauração, simulador determinístico e migração Room. Não declarar PASS sem XML dos quatro APIs no mesmo run.

Dois critérios completos candidatos de criação personalizada: a interface usa prova de enrollment vinculada ao rascunho, perfil e prazo, verificação PIN pelo Keystore e gravação transacional com revogação. Teste real em quatro APIs exigido; não pressupor reconhecimento acústico físico.

Contrato de multiplayer Android→servidor HTTPS Python real em cada API: dois clientes, PIN local, convite, replay, estado igual ao VirtualDuel e fallback offline. A chave e cert de fixture são gerados no runner e colocados apenas no APK androidTest; nenhum segredo persistido no repositório. T-RF-08-01 candidato completo (17 regras). Outros vínculos parciais, sem afirmar rede externa.

Candidatos completos 20: campeonato e ranking autorizado persistente (T-RF-24-01/02), exportação diagnóstica real em arquivo (T-RF-34-02). Resultado derivado do duelo, sem pontuação arbitrária; sessão encerrada no stopEpoch; envelope verifica esquema e sanitização mesmo se hash for recalculado. Hash não prova identidade. Quatro APIs obrigatórias.

## Rotas prioritárias de execução
O manifesto execution_routes.json identifica individualmente os 257 casos, sem alterar critérios. classify_remaining.py exige cobertura exata e gera CSV com critério, ambiente e próxima ação. CI_FIRST, CONTRACT_CI_FIRST e UPGRADE_CI_FIRST priorizam automação; rotas híbridas também exigem esgotar testes autônomos antes de pedir intervenção. Nenhuma rota atribui PASS ou dispensa requisito físico. O plano é publicado no artefato de inventário.

Candidatos completos adicionais: T-RF-27-02 (falha parcial e resumo efetivo), T-RF-32-02 (revogação e bloqueio de fila) e T-RF-28-01 (fuso, limites, DST). O port de falhas é fixture explícita e não representa atuação física; não comprova pontualidade do WorkManager. Aguardar quatro APIs.

Porta PersonalModelPort consumida pelo painel e pelo reconhecimento local, alimentada por PersonalCatalogueSource real. Flag de sessão para desligar reconhecimento personalizado; ao desabilitar cancela a sessão e narração. Contratos T-INT-120/121 candidatos completos com fonte Room, flag, colisão, indisponibilidade e isolamento. Sem inferir prova acústica ou vínculo físico. Quatro APIs obrigatórias.

Guia editorial virtual v1 para todos os 52 verbetes, sessão exclusiva por perfil, sequência de etapas, rejeição de trace físico, replay, cancelamento e expiração. Três novos vínculos parciais; 193 vínculos totais. Não registrar gesto oficial, áudio revisado ou certificação física.

Preferências de modalidade e sensibilidade do treino virtual persistem por UUID no DataStore; limiar efetivo nunca inferior ao global/adaptativo. Teste de reabertura, isolamento e esquema incompatível. Sem vínculo físico de varinha nem inclusão no backup atual. 196 vínculos programados.

Cadastro inicial do PIN nas configurações, independente da identificação BLE, com vault existente e nenhuma autorização de sessão. Teste Compose/Keystore real; prova pendente em CI. Configuração global indisponível bloqueia treino configurável e limiar se aplica ao reconhecimento de voz preferido. 198 vínculos programados.

Room 9, backup schema 7: preferências individuais em tabela transacional por perfil, leitura legada DataStore somente quando não existe linha, restauração de schemas 1–6 com defaults explícitos. Não inclui vínculos físicos nem credenciais. Validação instrumentada e matriz histórica ampliada; aguardam CI.

Vínculo de varinha local por HMAC Keystore do endereço GATT identificado, PIN específico, sem autorização automática, associação exclusiva perfil/dispositivo, revogação com novo escopo de modelo. Não exporta identificador. O endereço BLE não é prova criptográfica e pode variar; modelo legado por perfil não é automaticamente reaproveitado. A autoria de duas varinhas reais continua pendente.

Jogos e aventuras consomem palavras do catálogo através de VirtualSpellInput de sessão única por perfil/etapa, sem evento de automação; narração local de perguntas, sequência e escola. Cenas Matter independente permitem apenas Lumos/Nox armados com PIN e confirmação, descoberta autorizada antes de execução, leitura e expiração; teste negativo e de uso único. Nenhuma prova física ou acústica presumida.

Arena local acessível diretamente da sala privada, sem servidor, PIN parental para dois perfis e confirmação de troca de turno descartável. Não equivale à autenticação individual ou sincronização de dois celulares/varinhas. Regressão JVM vinculada parcialmente.

RCA Android 46565658447, job 142363808365: teste ResidentialSceneTest exigia antiga proibição absoluta de feitiço para Matter independente. Atualizado para exigir Lumos/Nox coerentes e rejeitar Accio, direção errada e origens inválidas. Não remover verificações de segurança. Build 46565106319 passou com Room9; instrumentações ainda pendentes na consulta. Renomeado método de migração histórica e atualizado vínculo/rule no mesmo commit, sem alterar critério original.

Duelo LAN entre dois celulares sem infraestrutura: TLS 1.2/1.3 padrão, certificado RSA efêmero com SAN do IP, chave aleatória 256 bits transferida no convite por canal confiável, autenticação única, cliente verifica PKIX e identidade exata da folha, rede Wi-Fi privada mesma sub-rede sem VPN, turnos e estados reproduzidos por dois motores, encerramento sem retomada. Nenhum ranking entre aparelhos, nomes, varinhas ou automação transmitidos. Teste instrumentado real loopback em dois peers e convite inválido; prova física e revisão de segurança pendentes. Convite não deve ser publicado.

Inventário funcional individual dos 40 módulos: `INVENTARIO_FUNCIONAL.md` e `functional_inventory.json`; IDs e caminhos conferidos na árvore do HEAD, 80 RF vinculados e 16 RNF relacionados. Triagem não é auditoria integral nem certificação. LAN passa a encerrar ao mudar rede, sem estado ativo residual; migração 8→9 testa também preservação de feitiço existente.

RCA CI 46565106319: APIs 31/34 falharam em LocalDatabaseTest por builder de teste ainda limitado a Room 8. Logs jobs 142364806686 e 142364806671. A cadeia de migrações explícitas passou a ter fonte única usada pela produção e pelos três testes de migração; sem fallback destrutivo, sem alterar código histórico. Aguardando nova evidência.

## Roteamento de laboratórios da Fase 02

O manifesto `executable_bindings.json` exige XML PASS na suíte normal. Os 12 vínculos exclusivos dos laboratórios especializados ficam em `phase02_dedicated_bindings.json`, com recibos de origem ou lacuna explícita. A consolidação normal mantém esses vínculos como PENDING e indica adjudicação separada obrigatória; não é certificação virtual. Ver `fase-02-adjudicacao-virtual.md` para as lacunas e o gate. Nenhuma regra COMPLETE foi transferida e nenhuma prova foi dispensada.

A revisão de fechamento (candidato técnico 7f3ce61) acrescentou um vínculo LG de rotina e um vínculo Matter SDK dedicado, preservando os 320 anteriores. Total atual: 322 (310+12); a recusa de microfone sem primeiro plano tem recibo textual real do run 47577355945. Ver `fase-02-adjudicacao-virtual.md`. O veredito cumulativo continua separado do parecer preparatório.
