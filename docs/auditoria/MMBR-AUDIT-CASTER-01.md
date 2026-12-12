# Fase 19A · MMBR-AUDIT-CASTER-01

**Parecer técnico assistido por IA de 12/12/2026. NO-GO TÉCNICO para a conclusão virtual da 19A.** O lote implementa e testa partes da missão. A configuração de fábrica, firmware, DFU e limiares persistentes continuam fora dos comandos permitidos. A F20 permanece vinculada à conclusão integral da 19A.

## Base, rastreabilidade e impacto

A execução partiu de `c3c185f0428d4967406f46c334de06103bf795ae` em `staging/mmbr-f11-f19a`. A [certificação 17–19](FASES_17_A_19_CERTIFICACAO_VIRTUAL.md) e a [triagem cumulativa](FASES_17_A_19A_TRIAGEM_CUMULATIVA.md) definem o ponto anterior. A [matriz executiva](MMBR-AUDIT-CASTER-01-MATRIZ.csv) unifica 24 frentes, os 516 IDs anteriores e oito atualizações ao APK cumulativo. Ela cobre 40 módulos, 80 requisitos funcionais, 16 RNF, 123 contratos e 257 casos, com 23 E2E e 15 CV incluídos. A coluna de impacto indica onde revalidar o contrato. A avaliação material restante continua aberta por ID.

O lote principal foi testado em `da2c3c9be0af722eb05d6f3987bfd6053f724790`, árvore `f8a9440732ba6164caf1b3f636515a6475e2b687`. O complemento de diagnóstico usa `815496e2d0d2328a4be10afb04a2f5957fd3571a`, árvore de código `1dde04b85acf03c2e8ccfd3bcf83aba931dd9c2f`. Das 24 frentes, duas já tinham evidência suficiente no recorte virtual inicial. O lote termina com três `PASS_VIRTUAL` (04, 05 e 14), três `PASS_EQUIVALÊNCIA` (13, 16 e 23), 16 `PENDENTE_TÉCNICO`, uma `PENDENTE_FÍSICO` e uma `REPROVADO` (DTW experimental). A reprovação do candidato encerra este experimento e mantém o reconhecedor atual. As reservas de cada frente ficam na matriz, inclusive as de achados com recorte virtual favorável.

A referência histórica `72aa454f9d12ba1d262dded476c07213583d2c26` difere do candidato vigente no som após aceitação, na abertura de sessão física e no painel de aprendizado. Essas alterações foram preservadas. O recorrente ponto INT-049 a INT-052 recebeu um caminho de consumo local da Escola. A projeção Room existente lê treino, jogos e fatos de conquista por perfil em uma única consulta. A Escola usa a avaliação canônica de medalhas e o tutor fornece orientação versionada por lição. O crédito continua dependendo da resposta e dos pré-requisitos originais. O novo teste Android exercita os produtores, perfil ausente, isolamento e ausência de crédito indevido. A execução instrumentada continua pendente.

O lote mantém o catálogo, áudios privados, narração, assinatura, Room, backup e dependências declaradas. Mudanças diretas em BLE, IMU, efeitos de laboratório, diagnóstico, tutoria e Escola exigem regressões próprias. Provas de Matter, Home Assistant, encadeamento acústico e troca de APK podem ser reaproveitadas mediante equivalência do caminho probatório e as proteções aplicáveis.

## Fontes externas

Os cinco identificadores foram resolvidos como commits. O objeto árvore de cada commit foi conferido separadamente. O código novo é Kotlin independente. As fontes externas foram usadas para comparar fatos do protocolo e hipóteses de medição. Nenhum código, áudio, modelo ou dependência nova foi incorporado.

| Repositório | Commit conferido | Árvore | Licença no commit |
|---|---|---|---|
| [OpenCaster](https://github.com/Blues-Hailfire/OpenCaster/tree/ccb6449835f15a1206e4352e041cc2051ffcc3fb) | `ccb6449835f15a1206e4352e041cc2051ffcc3fb` | `274058d6b047c11bbf3b5d972a78911c0b01c1f6` | Sem licença geral identificada. O aviso localizado se refere a ícones. |
| [hass-magic-caster-wand](https://github.com/eigger/hass-magic-caster-wand/tree/1f3166fa19cbf79fbe7dbd2316fe0637bc927a44) | `1f3166fa19cbf79fbe7dbd2316fe0637bc927a44` | `a96097140d744b55dd1fc9a0223cd72a3a3730bb` | MIT |
| [magic-caster-ble](https://github.com/TeamRECaster/magic-caster-ble/tree/853213b53fb696447013e3885cd6a1a5645f493f) | `853213b53fb696447013e3885cd6a1a5645f493f` | `67aee33147398b88e8db64b97201ead58f8f2df7` | MIT |
| [magic-caster-wand-open-source-controller](https://github.com/oelison/magic-caster-wand-open-source-controller/tree/aa8812b2b0c44d27822d32ed1cbaa82b45c9a207) | `aa8812b2b0c44d27822d32ed1cbaa82b45c9a207` | `b44aa3239cb07f0f1c78038a32c68bbccfd3575b` | MIT |
| [OpenMagicCasterWand](https://github.com/Dakewlmancoding/OpenMagicCasterWand/tree/90c9ec90ede322ce462cdaaa43ba597c1ebaf5af) | `90c9ec90ede322ce462cdaaa43ba597c1ebaf5af` | `b30cc25d187d0e228c91a6f19c7833336d148d7c` | Sem licença geral identificada. |

## Protocolo e decisões de implementação

O serviço, a saída para comandos e a entrada de notificações usam `57420001`, `57420002` e `57420003` com `587e-48a0-974c-544d6163c577` na varinha e `587e-48a0-974c-54686f72c577` na caixa. Para a bateria são usados `180f` e `2a19`, e para a inscrição `2902`. A seleção usa descoberta e UUID.

| Código | Dispositivo, direção e formato | Decisão e prova |
|---|---|---|
| 00 | Ambos. Solicitação de um byte e resposta com versão composta de bytes. | Leitura existente por comando tipado, 2 a 9 bytes na resposta. Teste JVM. |
| 01 | Varinha. Notificação de um byte para challenge e registro de três bytes para resposta observada no HASS, campo u16 LE. A resposta de manutenção é um byte. | Responde só ao primeiro formato, na conexão autorizada e inscrita. Coalescência por descarte quando ocupado e janela de 750 ms. Sem autenticação derivada. JVM cobre formato, idade, frequência e descarte. Emissão espontânea e cadência reais pendentes. |
| 02 | Varinha → aplicativo, notificação Pong de um byte. | Passivo. O OpenCaster também responde a esse código, o que permanece hipótese de firmware. No candidato, Pong e resposta de três bytes jamais produzem nova resposta. |
| 08 / 09 | Ambos, consulta e retorno de endereço do próprio dispositivo ou associado, seis bytes LE no retorno identificado. | Sem uso para autorização ou identidade criptográfica; manter endereços fora do diagnóstico e das consultas automáticas. |
| 0E | Ambos, consulta com seletor em byte; retorno com seletor e conteúdo variável, como u32 LE ou ASCII conforme o campo. | Privacidade de serial e identificador preservada; sem inicialização automática por campos desconhecidos. |
| 10 | Varinha → aplicativo, máscara com quatro contatos em dois bytes. Na caixa, consulta de um byte e estado com dois bits em dois bytes. | Rotas separadas por UUID e tipo. Testes JVM do codec. |
| 11 / 12 / 13 | Caixa, solicitação de um byte e resposta em dois bytes, booleano para tampa, presença e USB. | Mantidos codecs e comandos separados de IMU e vibração. Prova do equipamento pendente. |
| 24 | Varinha → aplicativo, comprimento em um byte no quarto campo seguido do nome. | Texto ASCII sanitizado no caminho atual; origem nativa exclusivamente diagnóstica. A idempotência do evento canônico continua no reconhecedor. |
| 2C | Varinha → aplicativo, índice u16 LE, contagem u8, seis i16 LE por amostra. | Exige tamanho exato e compatível com ATT. Não remonta notificações. Hipótese mantida de índice da primeira amostra. Wrap, perda, atraso, duplicidade, saturação e captura inválida testados. |
| 30 / 31 | Aplicativo → varinha, início de três bytes, parada/reset de um byte. | Watchdog para silêncio, stop antes do único reinício e backoff de 250 ms. Captura interrompida descartada. Qualquer recuperação usa a autorização e conexão originais. |
| 40 | Aplicativo → dispositivo, clear de um byte. | Comando manual existente autorizado. O desligamento efetivo depende de observação. |
| 42 | Controle direto descrito pelas fontes, variante por grupo RGB e dispositivo. | Mantido fora da superfície ativa até comprovar comportamento por firmware. |
| 60 | Prefixo sem payload descrito antes de frames OpenCaster. | Sem introdução automática: as provas existentes usam a variante de macro sem esse prefixo. A sequência completa permanece em aberto. |
| 68 | Saída tipada com atenuação, espera, limpeza e vibração. Operações internas 10, 20, 22 e 50. Durações u16 LE; RGB em u8. | Limites de intensidade, duração e número de comandos. Teste de recorte somente entre operações. Vetores dos probes preservados byte a byte. Fila multiframe e suporte por firmware pendentes. |
| DD / DC | Varinha, leitura seletiva e escrita de limiar. Seletor e valor de um byte. | Escrita e inicialização por limiar bloqueadas. A leitura não é pré-requisito confirmado da sessão normal. |

O MTU é negociado uma vez por GATT identificado. O código usa o valor do callback do mesmo link e limita frames ao payload ATT. Uma notificação de 19 amostras precisa de MTU 235. No Android 14 em diante, a pilha pode solicitar 517 na primeira chamada, de modo que o código não toma o valor solicitado por efetivo. Recusa da operação conserva o limite conservador; timeout fecha o link. [API BluetoothGatt](https://developer.android.com/reference/android/bluetooth/BluetoothGatt#requestMtu(int))

A captura cresceu de 512 para 2.400 amostras, com teto de 10 s. Foram verificadas 2.204 amostras em 9,89 s com wrap de 16 bits. A fila de callbacks tem limite por conexão e invalida o link de origem ao esgotar a capacidade. A telemetria do painel retém um resumo limitado por sessão, com frequência de chegada, jitter, maior intervalo, perdas, duplicidades e causa de descarte. O diagnóstico distingue tentativa de recuperação da confirmação do efeito físico.

## Laboratório gestual e decisão de seleção

O candidato experimental de trajetória completa é restrito aos testes. Ele usa 32 pontos, normalização espacial, DTW com faixa limitada de quatro pontos, teto laboratorial de distância e margem entre primeiro e segundo. Esse caminho jamais chama o transporte físico. O atual usa o reconhecedor e a finalização segmentados já ativos. A mesma geometria foi usada nos dois, segmentada de um lado e concatenada do outro.

O piloto contém 62 IDs, 248 positivos e 434 negativos sintéticos, total de 682 exemplos e 1.364 avaliações. Inclui perturbação de velocidade/rotação, toque ausente, repouso, truncamento, movimentos rápidos e lentos, ruído e híbridos de quatro partes. Um laboratório reaproveitado de IMU inclui 120 positivos de seis movimentos e 300 negativos sintéticos, além dos testes de saturação e integridade. O teste experimental de orientação demonstra a invariância a uma rolagem axial sintética com gravidade e eixo de ponta fornecidos. Escalas de 2.048 contagens/g, 0,0625 grau/s e eixo +Y não foram promovidas a constantes de produção.

| Método | Certos | Falsos positivos | Confusões entre IDs | Falsos negativos |
|---|---:|---:|---:|---:|
| Atual segmentado | 248/248 | 0/434 | 0 | 0 |
| DTW de trajetória | 167/248 | 0/434 | 0 | 81 |

Nesta execução JVM, as latências por avaliação foram **0,175 / 1,154 / 1,528 ms** (P50 / P95 / P99) para o atual e **0,005 / 0,376 / 0,723 ms** para o DTW. A alocação observada por avaliação foi de 103.742 e 3.652 bytes, respectivamente. Essas medidas cobrem o software no host, com fixture preexistente. A latência depois da captura pelo Android, a memória de pico e a eficácia no corpus físico reservado continuam sem medição.

**Decisão.** Preservar o reconhecedor atual, pois o DTW rejeitou parte relevante dos exemplos corretos. O piloto já resolveu a decisão de promoção deste candidato. A ampliação para 17.980 amostras foi condicionada a uma metodologia e candidato que justifiquem a nova rodada. As duas matrizes [com dimensão 66 × 66](MMBR-AUDIT-CASTER-01-CONFUSAO.csv) registram todos os IDs e as categorias desconhecido, rejeitado, inválido e incompleto. Resultados sintéticos não homologam reconhecimento físico.

## Verificações locais e análise de impacto

| Verificação | Resultado do candidato |
|---|---|
| Gradle 8.9, JDK 17, Android SDK 35 | `:app:compileDebugKotlin` e `:app:compileDebugAndroidTestKotlin` concluídas. O host não dispõe de `/dev/kvm`. A execução instrumentada fica pendente. |
| Kotlin JVM | 44/44 em 12 suítes no lote principal. Inclui protocolo, tamanho ATT, callback antigo após timeout, integridade IMU, recuperações por relógio simulado, autoridade central, contextos, cenas, tutoria e piloto gestual. O complemento passou 7/7 na suíte de limites BLE e IMU, incluindo um caso novo para a coleta de cabeçalhos. Todos os resultados sem falhas ou skips. |
| Rastreabilidade | Auditor estrutural aprovado. Sete testes do coletor aprovados. Matrizes canônicas e esquema Room preservados. |
| Manifesto debug mesclado | Ausência de `RECORD_AUDIO`. Backup automático e tráfego em claro desativados. A prova do release privado do Catálogo 62 preserva seu escopo histórico. |
| Reuso autenticável | O manifesto e o SHA-256 do insumo PIN reaproveitado foram conferidos e `:app:verifyPinNative` passou. Os insumos oficiais de Matter nativo coincidem com a F19 (`90b035ff99fa9238333779b1755f8b3fef57918733097b276be5814a91042def`). |
| Revalidação aplicável | A projeção oficial de insumos encontrou diferenças em Android, segurança, Matter de aplicação, narração empacotada e atualização cumulativa. Os resultados integrais desses produtores não são automaticamente transferíveis. As provas de componentes preservados continuam disponíveis para reaproveitamento seletivo conforme os gates. |

Recibos locais desta execução. SHA-256 do log Gradle do lote principal `e0b4b84ad05ea1f94506f1b60aa19c896678abca4a34a0487a5ec016f70239f2` e do complemento `ea8f26033c93f80ba4ceec3856ba43fbafcdc949630a2d7d1c4299fe7c5e6dc9`. SHA-256 da matriz de confusão `96c92e7d62592c87e82efb2650e07976e5171fc65c805348baeef5509e09b611`. Os commits ligam a fonte testada às árvores conferidas e a matriz publicada permite verificar a contagem do piloto. Os checks protegidos e a autenticação dos recibos finais ainda dependem do candidato completo.

## Riscos residuais e próximos gates

- **BLE e autorização.** O candidato valida GATT de origem, tipo de dispositivo, sessão e fence. A fila fecha em sobrecarga. Terminar a prova Android dirigida de MTU, perda de callback, revogação durante stop/restart e nenhuma escrita após perda de autorização.
- **Efeitos.** Continuar a integração física dos 62 IDs, sincronização e limpeza autorizada, com testes de cancelamento e falha parcial. Valores desconhecidos de firmware precisam de observação antes de autorizar novas escritas. O perfil atual da autoridade permite uma sessão física ativa. Múltiplas varinhas requerem lease individual sem relaxar esse controle.
- **Calibração e diagnóstico.** Validar para gravação do modelo a janela entre aquisição, troca de perfil e revogação. Ampliar os cenários estruturados e completar o ensaio virtual prolongado com alternância, suspensão e perda de callbacks. O teste determinístico do lote cobre a fila, reaproveitamento de slots sem callback antigo e a frequência de resposta.
- **Transversal.** Executar o novo teste Android da Escola e adjudicar o vínculo produtor–consumidor dos contratos impactados. Concluir a inspeção material dos demais módulos. Rever o candidato integrado com a UI cinematográfica e os checks protegidos. Linhas de matrizes marcadas para revisão não recebem aprovação por contagem.
- **F20.** Reservar o APK pessoal assinado e a campanha única para varinha, caixa, negociação e frequências reais, LEDs, vibração, acústica, integração residencial autorizada, energia, experiência visual e revisão humana. Usar o diagnóstico local por conexão e anotar o firmware, o MTU, a ação, a frequência, as lacunas, o resultado e a observação física. Para validar a semântica dos índices, o painel autorizado oferece uma coleta selecionável com tempo monotônico relativo, primeiro índice e número de amostras por notificação. O histórico mantém até 128 cabeçalhos em memória, sem vetores, endereço, PIN ou perfil. A prova JVM inclui wrap, limite de retenção e descarte de cabeçalho anterior à sessão. A UI do diagnóstico ainda precisa de verificação instrumentada.

### Segurança do lote

Notificações fora de sessão, com origem antiga, acima do tamanho permitido ou com sequências inválidas são rejeitadas pelos respectivos limites. O excesso de notificações fecha o link, e o watchdog autoriza um reinício apenas dentro do mesmo contexto. O executor tipado recusa limites indevidos de intensidade, duração e quantidade e mantém os probes anteriores. As origens sintéticas permanecem isoladas da autoridade de efeitos físicos. Ainda é necessário exercer no Android o ordenamento da perda de permissão, da revogação e da troca de perfil contra as escritas da pilha BLE. Também permanecem abertas as provas de persistência de calibração durante revogação e de cancelamento de macro por falha parcial.

## Controle de execução

A publicação usa a branch cumulativa existente. Os gatilhos de push inspecionados não abrangem essa branch. A abertura de PR ativaria Android, segurança e a coordenação dos laboratórios especializados, por isso fica vinculada ao fechamento das lacunas de implementação. Este lote usa zero workflows manuais, zero dependências novas e nenhum job recuperado. A análise dos insumos de Matter comprova a possibilidade de reaproveitar a etapa nativa mediante recibo válido no gate aplicável. Consumo de franquia e economia monetária sem medição. A revisão é técnica e assistida por IA. A revisão protegida da PR e a revisão humana da F20 seguem pendentes.

## Retomada de 12/12/2026 · comportamento BLE e persistência

**Parecer técnico assistido por IA. NO-GO TÉCNICO para a certificação integral da Fase 19A.** A retomada partiu do checkpoint `341124af8f4d93704620e6a32f52b9bf6b443eaa`. O lote usa a árvore de código `d3dd3ebd1edbf91c1c20fe25d7ede621bd98b939` no commit `d65e626562486af7db213e220c3338934a9bf6d2`. A matriz passa a 5 `PASS_VIRTUAL`, 3 `PASS_EQUIVALÊNCIA`, 14 `PENDENTE_TÉCNICO`, 1 `PENDENTE_FÍSICO` e 1 `REPROVADO`. EXT-11 e EXT-15 ganham prova sintética dirigida no recorte virtual. O candidato DTW permanece encerrado e não sofreu novo piloto.

| Alteração | Escopo e prova |
|---|---|
| Calibração e modelo | Cálculo e criptografia precedem a autorização final. A gravação no modelo da varinha, a calibração e o rollback entram na fila de persistência somente enquanto o grant do vínculo original estiver válido. A admissão compartilha a mesma trava da revogação. Uma gravação admitida pode concluir em disco depois, segundo a semântica de `SharedPreferences.apply`. O formato criptografado anterior foi mantido. |
| Efeitos dos 62 IDs | O catálogo conserva o áudio canônico por ID. Uma confirmação oficial admite uma macro curta de LED, eventualmente com vibração, após confirmação explícita da observação dos probes na mesma conexão. O motor exige seu próprio probe. Efeitos restritos e `incendio` permanecem locais. Cena residencial e efeitos físicos conservam suas autorizações próprias. |
| Encerramento | Uma desconexão normal pode enviar parada de IMU e apagar o LED enquanto a autorização está ativa. Revogação, perda de link ou escrita em estado incerto encerram a sessão. O ACK do transporte confirma a comunicação com a pilha, e a observação física do efeito segue na campanha. |
| Cobertura sintética | A suíte dirigida passou nos 20 negativos adicionais de formas e duração, em três círculos independentes e no teste de viés estável versus deriva. Prova de hardware continua pendente para movimento real, frequência e orientação. |
| Android instrumentado | Cinco casos em `CasterLabMaterialTest` atravessam o mesmo controlador e a autoridade de produção, com GATT controlado. Cobrem MTU efetivo, callback tardio, timeout, revogação durante recuperação, gravação após revogação, limpeza e falha de envio. A execução em Android está pendente. O caso da Escola `SchoolMaterialTest#studyContextReadsScopedTrainingGamesAndAwardsWithoutGrantingSchoolCredit` segue na mesma rodada. |

O teste JVM executou **37 casos aprovados**, com 35 no lote dirigido e dois adicionais de movimento. SHA-256 do recibo principal `48b60ce89fc1868443d50033957cde7bf66af0a5ecbd5a0324da890c9455d063` e do recibo de movimento `0b9ae64a822a41d655765b59c7bbeca65c85badadd85801e242d6070ae7864b0`. Gradle 8.9, JDK 17 e Android SDK 35 concluíram `:app:compileDebugKotlin` e `:app:compileDebugAndroidTestKotlin`, com as duas classes materializadas. SHA-256 do log `afe4207a5c66f507df65c128b3e1555db51359790c43fe4499d8c89da9ff7f68`. O executor carece de KVM e o emulador por software da sessão anterior excedeu o armazenamento disponível para o volume de dados, deixando a execução instrumentada pendente.

O auditor estrutural confirmou as quantidades e os vínculos canônicos. Matrizes originais, dependências, manifesto e mídia foram preservados. No manifesto mesclado, `RECORD_AUDIO` segue ausente e backup e tráfego em claro seguem desativados. A projeção oficial confirmou novamente a equivalência dos insumos de Matter nativo. Android, segurança e os laboratórios de aplicação, narração e atualizações requerem adjudicação pela diferença de insumos. A publicação na branch existente é um checkpoint, sem disparo manual ou merge.

**Retomada exata.** Executar em uma única rodada Android os cinco métodos da classe `CasterLabMaterialTest` e o método da Escola indicado. Verificar os contratos consumidores, completar a adjudicação dos insumos alterados e preservar as evidências rejeitadas ou dependentes do firmware. A campanha da F20 reúne negociação no rádio, latência, vibração, caixa, energia, visual e revisão humana quando a 19A estiver certificada.

## Adjudicação das 14 pendências · 12/12/2026

**Parecer assistido por IA. O recorte técnico das 14 frentes foi adjudicado.** Partida em `b9b3a50d00953560a04352acfe15da9987488e93`. Código e testes em `493e47b6efd0d0c26ebd979fb838ecd6f8862e77`, árvore `b7afb5727f19844ef9629bc4b1f6149e88be464d`. Das 14 frentes, 11 receberam `PASS_VIRTUAL`, duas receberam `PASS_ARQUITETURAL` e uma depende de dados físicos para estimar limiares. Na matriz completa de 24 frentes há 16 aprovações virtuais, três por equivalência, duas arquiteturais, duas pendências físicas e um candidato experimental reprovado. O parecer se restringe às evidências obtidas. A certificação integral da Fase 19A depende da adjudicação cumulativa e dos gates protegidos.

| Frentes | Resultado e fronteira do teste |
|---|---|
| EXT-01, EXT-02 e EXT-06 | O Android aprovou Challenge limitado, descarte de callbacks antigos e limite de 232 bytes sob MTU 234 e 235. O watchdog descartou a captura e a revogação bloqueou o reinício. O rádio e a cadência reais dependem da F20. |
| EXT-07 e EXT-19 | A fila tipada permite um quadro pendente por vez e encerra por erro ou cancelamento. A liberação multiframe exige evidência expressa de continuidade por firmware. A exploração do prefixo 0x60 permanece restrita à F20. O Android confirmou parada seguida de limpeza, fechamento por falha e ausência de repetição. |
| EXT-09 e EXT-10 | O Android rejeitou a gravação de calibração após revogação. A prova JVM integra velocidade angular no tempo com gravidade, referência de pegada e lateralidade sintéticas. Os parâmetros do sensor real e eventual promoção dependem da F20. |
| EXT-12 | O ajuste experimental por ID recusa grupos compartilhados, lacunas de cobertura e erros no conjunto reservado. A definição de novos limiares depende do corpus físico separado para ajuste e validação. O reconhecedor e os limiares atuais permanecem em produção. |
| EXT-17, EXT-18 e EXT-21 | Os 62 planos preservam o ID de áudio canônico. O Android verificou adesão após probe, motor separado, um recibo e uma macro de Lumos por gesto concluído. O teste capturou o recibo de áudio e o envio virtual. A escuta, a atuação, a sincronização e a tabela por firmware ficam na F20. |
| EXT-20, EXT-22 e EXT-24 | O diagnóstico guarda motivos e contagens voláteis limitadas. O ensaio alternou 32 vínculos e dois perfis, com descarte dos dados e sem transferência de autorização. O limite canônico é de uma varinha física autorizada por vez. O firmware, a estabilidade e a autonomia ficam na F20. |

**Provas desta rodada.** Seis testes JVM passaram no JDK 17. Gradle 8.9 e SDK 35 compilaram e montaram o APK debug e o APK instrumentado. Um AOSP ATD API 31 x86_64 com emulação de CPU executou **oito testes aprovados**, sete de CasterLab e um da Escola. A Escola consumiu as origens de treino, jogos, conquistas e tutoria por perfil sem conceder crédito indevido, com prova para INT-049 a INT-052. BLE e IMU foram entradas controladas do teste e não houve APK de produção nem uso de mídia privada. [Recibo instrumentado](MMBR-AUDIT-CASTER-01-API31.txt)

| Recibo | SHA-256 |
|---|---|
| APK debug | `874d5ad5a69de034ab9fe5e77347a64de4c4eff6770e114f005378a9a4dbbe37` |
| APK instrumentado | `ac32abbd72ff8bfd80dee9fb7e5873d05aadba16d0d18d4a385a425bd5ca2e2c` |
| Saída do AndroidJUnitRunner | `43a3dba0eff941397e7a734a549512f2033ecb194854a33e678ce1f2495fbe9b` |
| Log do Gradle | `f6913221c624263c9d4a9b5ac26fb542f9331c8006894ca1093ff21e7042ebda` |
| Saída JVM | `79e1fd8cc0b400dab0c5cac6ec20db923054f933573b8404bdc8905e14b47716` |

As matrizes canônicas, o catálogo, o reconhecimento de produção e as dependências declaradas foram preservados. Sem novo workflow, PR ou merge nesta rodada. Para o certificado integral da Fase 19A, usar o seletor nos caminhos impactados e autenticar as regressões cumulativas ainda aplicáveis à árvore publicada. Preservar as provas anteriores sem impacto e manter as medições físicas e a revisão humana na campanha única da F20.
