# Campanha consolidada de homologação manual — rascunho vivo

> A revisão Gesture First de 06/12/2026 está em [Gesture First](GESTURE_FIRST.md). Este documento preserva os critérios e registros da baseline 1.2.

> **O aplicativo não usa mais PIN.** Onde os casos abaixo pedem PIN, vale o que está em [Varinha e proteção](VARINHA_E_PROTECAO.md): a digital ou o bloqueio de tela do celular só na chave da casa e no pareamento, na sala pela internet e no limite de volume; nas outras ações, um toque de confirmação. O caso B01 não se aplica.

**Decisão do titular:** não solicitar instalações/testes manuais intermediários. Manter todos os casos físicos pendentes até entregar um único APK cumulativo com as funcionalidades independentes desenvolvidas e CI verde. Os testes automatizados devem ser executados durante todo o desenvolvimento. A campanha final deve registrar HEAD, SHA-256 do APK, versão Android, modelo de aparelho, versão de firmware (quando disponível), resultado observado PASS/FAIL/NÃO EXECUTADO, mensagens e evidências opt-in sanitizadas. Sem MAC, número de série, senhas, áudio bruto ou dados pessoais. Nenhum caso desta lista é aprovado por sua mera inclusão.

## A. Instalação, interface, acessibilidade, ciclo de vida
- A01 Instalar/atualizar o APK consolidado; confirmar versão e preservação de dados.
- A02 Abrir offline, navegar nas áreas, português, contraste, fonte 200%, TalkBack, alvos táteis, rotação e retorno do background.
- A03 Configurações: som ligado/desligado, sensibilidade, reabrir e conferir persistência.
- A04 Exportar diagnóstico físico e simulado separadamente; checar ausência de dados sensíveis.
- A05 Revogar permissões, encerrar app e confirmar que sessões não reiniciam automaticamente.

## B. Segurança e perfis
- B01 Criar PIN do responsável, confirmação divergente recusada, PIN incorreto, cinco falhas e bloqueio persistente; validar após expiração.
- B02 Criar dois perfis, editar, alternar, lateralidade, isolamento de favoritos e progresso.
- B03 Parar tudo, revogar autorização, esperar expiração da sessão, reconectar sem reautorizar/repetir comando.
- B04 Confirmar treino simulado incapaz de atuar fisicamente; ações residenciais não disponíveis na V1.

## C. Catálogo, treino e voz (V1)
- C01 Contar 52 verbetes, buscar, filtrar dificuldade, adicionar/remover favorito, trocar perfil.
- C02 Calibrar simulador; executar seis fixtures, toque incompleto, movimento casual, dados fora de janela.
- C03 Desenhar os seis gestos de laboratório na tela; conferir feedback e tentativa registrada no perfil correto; gesto desconhecido não deve ser aceito.
- C04 Permitir microfone explicitamente, reconhecer vocabulário em PT-BR e nomes de feitiços, silêncio, frase não prevista, confiança insuficiente, fala divergente.
- C05 Sem internet com modelo local instalado; modelo ausente/incompatível deve mostrar alternativa sem nuvem; revogar permissão durante ciclo e confirmar encerramento.
- C06 Ouvir narração sintética local, interromper, testar áudio simultâneo e mudança de perfil; voz do próprio app não deve disparar reconhecimento.
- C07 Reabrir e conferir histórico; avaliar clareza do feedback e pronúncia, sem confundir a guia sintética com gesto oficial.

## D. Backup/migração
- D01 Exportar arquivo cifrado, confirmar senha, cancelar exportação; não incluir PIN ou credenciais.
- D02 Importar em instalação/perfis de teste sem colisão, conferir favoritos e treino.
- D03 Senha errada, arquivo truncado, conflito de perfil, versão não suportada: não alterar dados existentes.
- D04 Atualização entre versões suportadas e recusa de downgrade destrutivo.

## E. Varinha física (testes adiados)
- E01 Busca BLE sem erro 2; localizar varinha carregada; conectar; identificar GATT; autorizar com PIN; habilitar notificações.
- E02 Ler bateria, firmware, sensores de toque, IMU; movimentos vertical, horizontal e circular, evento nativo; parar IMU.
- E03 Testar LED breve, apagar LEDs, vibração e seu encerramento. Não repetir se efeito persistir.
- E04 Desconectar, reconectar, testar falha de link/timeout, Bluetooth e modo avião; sem replay; revogação e parada.
- E05 Calibração real e gesto físico: registrar como PENDENTE se o driver não estiver habilitado para isso; não inferir dos dados sintéticos. Medições reais de precisão, falsos positivos e latência dependem de corpus consentido e condições definidas.

## F. Caixa original (testes adiados)
- F01 Buscar, selecionar, conectar, identificar, PIN, notificações; bateria e firmware quando disponíveis.
- F02 Tampa/presença da varinha/USB; abrir e fechar, inserir e retirar, ligar e desligar carregador.
- F03 LED breve e desligamento; não enviar IMU/vibração da varinha à caixa.
- F04 Sem caixa, funcionamento do aplicativo e da varinha permanece disponível.

## G. Versões futuras — acrescentar ao MESMO roteiro, sem solicitar novo lote intermediário
- V2: cenas, política, adaptadores locais luz/TV, Matter/HA, estados confirmados e falhas; expiração, duplicação, parada e horários.
- V3: escola de sete anos, treino adaptativo, lições, missões, jogos, companheiro, medalhas, professor; progresso, pausa/retomada e ausência de automação.
- V4: duelo virtual, multiplayer local, autoria de duas varinhas, receptor TV, ranking, latência e falhas de transmissão.
- V5: fallback 2D, AR/câmera quando autorizado, drivers versionados, remoto opcional com autorização e sem dependência para offline.

A matriz original em matrizes/testes.csv (257 casos) é a referência integral mínima; acrescentar casos por feitiço, dispositivo, capacidade e versão quando os módulos forem implementados. Antes de liberar a campanha: mapear casos para CI/emulador/manual, registrar resultados efetivos, disponibilizar APK cumulativo único e instruções claras. Não substituir provas automatizadas, não reduzir escopo e não certificar hardware ou módulos futuros por checklist.

## H. Expansão independente — casos adicionais
- H01 Ranking familiar: terminar partidas virtuais com bot e dois perfis, reabrir aplicativo, verificar pontos, empate, derrota, dedup e backup/restauração.
- H02 Professor adaptativo: praticar seis trajetórias, observar recomendação baseada em histórico por perfil; não confundir com ajuste do modelo físico.
- H03 Aventura ramificada: escolher ponte/jardim, pausar, tentar resposta errada e retomar, completar sem penalização fictícia.
- H04 Home Assistant: servidor de propriedade do titular com TLS válido para IP privado; token digitado apenas em memória e PIN. Consultar luz/TV; conferir estado. Confirmar explicitamente ligar/desligar, verificar readback; falhas, token inválido, certificado inválido, HTTP, IP público, entidade proibida e ausência de PIN devem bloquear ou não confirmar. Cancelar e desconectar; comando já enviado não pode ser desfeito automaticamente. Não testar em equipamento crítico. Não publicar token ou endereço privado.
- H05 Tela externa Android: selecionar apresentação do sistema, jogar duelo e conferir vida/turno na tela externa; remover tela, encerrar, sair do app; jogo permanece local. Não exige receptor próprio nem afirma compatibilidade universal de TV.
- H06 Câmera: negar permissão e conferir 2D; conceder e abrir explicitamente, observar sobreposição na imagem ao vivo, fechar, sair do aplicativo e reabrir; não gravar imagem nem usar rastreamento espacial. Validar segurança física.

- H07 Personalização do limiar: coletar deliberadamente exemplos positivos/negativos por perfil nos conjuntos separados; validar, recusar degradação ou insuficiência, conferir persistência e reversão. Não usar dados físicos nem interpretar métricas locais como validação do produto.

## I. Expansão avançada — campanha única
- I01 Matter via HA: vincular entidade light de dispositivo já comissionado por controlador autorizado, confirmar capacidades/estado, revogar acesso, desligar hub e testar núcleo offline. Comissionamento nativo ainda pendente.
- I02 Hue direto: bridge própria, UUID da luz, chave de aplicação e SHA-256 do certificado verificado externamente; recusar pin incorreto/certificado expirado, confirmar estado sem repetir pedido incerto.
- I03 Lumos/Nox: escolher ação e lâmpada, PIN, autorização explícita, escuta única local, confiança alta, expiração, rejeitar voz divergente/treino/simulação/narração, cancelar, testar falha de link e readback. Somente iluminação não crítica.
- I04 Escola: 28 lições em sete anos, exames, pré-requisitos, revisão, créditos históricos, backup e retomada. Jogos memória/quiz: completar, errar, pausar e retomar.
- I05 Aprendizado físico: perfis separados, exemplos IMU indexados, toque contínuo, treino e validação reservada, modelo cifrado e rollback; rejeitar lacunas, duplicatas, corpus insuficiente; nenhuma atuação por modelo diagnóstico. Medir desempenho real antes de habilitar classificação operacional.
- I06 Receptor Android TV LAN: instalar APK compatível, IP privado e chave única, confirmar estado sem nomes, recusar chave incorreta e replay, fechar sessão/desconectar, manter jogo local; demais plataformas dependem de adaptadores/receptores próprios.
- I07 ARCore: disponibilidade, consentimento câmera, detectar plano, tocar e ancorar até cinco cristais, verificar posição ao mover levemente a câmera mantendo o corpo parado; limpar, sair, negar permissão, perder tracking e retornar ao 2D. Sem cloud/geospatial/oclusão avançada.

- I08 Google Cast: após autorização e registro/hospedagem do receptor, build com ID real, selecionar receptor, autorizar exibição, verificar turnos e expiração, desligar receptor e preservar jogo local. Sem ID, botão deve permanecer inativo e LAN/Presentation disponíveis.

- I09 Aventuras adicionais: completar duas rotas de cada história, resposta errada sem perda, pause/reabra/retome perfil, narração local e fallback textual, isolamento de outro perfil. Estado ainda não incluído no backup.

## J. Inventário canônico da campanha e novas regressões
- O artefato `campaign-case-inventory` é gerado por `scripts/audit_baseline.py` diretamente das matrizes imutáveis. Contém os 257 IDs, procedimentos, ambientes e campos de evidência. Não é resultado de execução dos 257 casos.
- Executar os testes automatizáveis antes da campanha física, registrar resultado por ID e HEAD. Adjudicar individualmente os casos híbridos e materiais na campanha única; não repetir casos cujo critério integral já tenha sido comprovado no HEAD aplicável.
- J01 Cenas virtuais persistentes: criar duas cenas de nomes diferentes, salvar, reiniciar, carregar, editar, excluir; verificar que carregar não inicia sessão nem envia comandos reais. Validar janela de horário e rejeição de registros inválidos/incompatíveis. Não confundir persistência virtual com cenas residenciais reais.

## K. Cenas reais e backup de aventuras
- K01 Cadastrar cena HA com duas luzes próprias, janela local e credencial efêmera; reabrir sem disparo, confirmar PIN e estado individual; fora da janela, revogação, falha parcial, expiração e estado incerto interrompem novos comandos. Repetir com Matter vinculado e Hue direto. Não usar equipamento crítico. Não há agendamento autônomo em background nem rollback automático.
- K02 Migrar progresso de três aventuras narradas do armazenamento legado, abrir, pausar, exportar backup cifrado, importar em instalação limpa, retomar o mesmo nó por perfil; senha incorreta e conflito não podem alterar banco. Compatibilidade com backups 1–3. A aventura inicial jardim/ponte ainda usa sessão volátil.

## L. Capacidade de TV, treino combinado e acessibilidade
- L01 Em cenas HA, TV precisa declarar device_class tv e capacidade explícita 128/256 de ligar/desligar. Recusar speaker, estado desconhecido/standby, capacidade ausente; verificar TV real e wake separadamente. Não é adaptador direto de fabricante.
- L02 Treino combinado: voz real offline e traçado simulado, perfis, ordem inversa, divergência, expiração, troca de perfil e parada. Nenhuma ação física e nenhum mapeamento oficial de gestos. Varinha física continua bloqueada até corpus e calibração.
- L03 Redução de movimento: persistência, desligar câmera/AR, manter alternativa estática/textual, TalkBack, fonte 200%, contraste e foco. Não declarar conformidade WCAG sem auditoria.
- L04 Aventura jardim/ponte agora é quarta história persistente no mesmo backup schema 4; validar os quatro IDs, retomada e isolamento.

- L05 Fabricantes via HA: Samsung TV, LG webOS e Android TV Remote. Conferir plataforma no registry autenticado, classe TV e capacidades reais antes de enviar, rejeitar entidade errada/desabilitada, testar estado e wake sem presumir suporte. Não é integração direta; a conexão nativa do fabricante é gerenciada pelo HA.

## M. Associação persistente de cena e feitiço
- M01 Salvar cena com PIN e associação Lumos (ligar luz), Nox (desligar luz) ou Accio (ligar TV); reabrir sem disparo; negar associação incompatível e duplicidade; exigir PIN novamente para armar, verificar voz real local, janela, confiança, revogação, ausência de reenvio. Conferir cada estado físico e não usar gravação de TV como autorização. Voz de ambiente ainda não constitui identidade do responsável; sessão deve ser supervisionada. Nenhum agendamento em background nesta entrega.

## N. Programação autônoma de iluminação
- N01 Autorizar uma única luz própria por PIN, dias e horário, app fechado. WorkManager avalia a cada ~15 minutos; janela de 20 min e janela da cena devem ser respeitadas. Não repetir ocorrência reservada; testar relógio/reinício, sete dias, cancelamento, revogação por alteração de cenas, rede indisponível e estado incerto. Não programar tomadas, TV ou climatização. Cifra AES-GCM Keystore, segredo não exportado. Horário não garantido pelo Android; sem recuperação de horários perdidos. Referência https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work .

## O. Diagnóstico de TV direto
- O01 Samsung REST HTTPS 8002, IP privado, pin de certificado previamente verificado, leitura somente de estado com tipo esperado, sem credenciais/redirect/HTTP claro. Conferir resposta no modelo real. LG 3001 e Android TV 6467 apenas handshake TLS sem pareamento nem comandos; não interpretar indisponibilidade como desligado. Referências de compatibilidade https://www.home-assistant.io/integrations/samsungtv/ , https://www.home-assistant.io/integrations/webostv/ , https://github.com/tronikos/androidtvremote2 .

## P. Jogos persistentes
- P01 Completar memória e quiz, desbloquear desafio mestre, pausar e reabrir o app, trocar perfis, retomar rodada confirmada sem duplicar pontos. Uma sequência de memória parcialmente digitada reinicia na mesma rodada. Testar backup cifrado schema 5 e restauração sem sobrescrita. Sem ranking remoto, varinha ou controle físico.

## Q. Samsung direto
- Q01 TV própria com API TLS 8002, certificado previamente conferido, token de pareamento existente, PIN e confirmação. Estado inicial ligado, evento de conexão com cliente e token correspondentes, uma tecla KEY_POWEROFF, leitura posterior. Testar token/pin incorreto, revogação, perda de conexão e estado incerto. Não repetir nem alternar energia. Sem wake ou pareamento nativo. Modelos com resposta sem token correspondente ficam bloqueados.

## R. Diagnóstico de tomadas, climatização e alto-falantes
- R01 Usar HA HTTPS próprio, token efêmero, PIN; consultar switch com classe outlet/switch, climate com modos HVAC compatíveis, media_player classe speaker. Recusar estado indisponível, ID divergente, endereço público ou certificado inválido. Não emite comando físico nem identifica fabricante Alexa; tomada e climatização continuam sem atuação por magia.

## S. Comissionamento Matter via SDK Android
- S01 Com PIN, consentimento explícito e dispositivo próprio, abrir fluxo de comissionamento Google Play Services, na fabric local Android; verificar resultado no sistema, recusar PIN errado e cancelar/expirar autorização antes de abrir tela. Verificar falta de GMS/hub/Thread e continuidade do treino. Resultado da atividade não prova descoberta, controle de nível ou fabric própria. Sem serviços pagos, sem credenciais no repo. Referências: https://developers.home.google.com/codelabs/matter-sample-app e https://developers.home.google.com/matter/apis/home .

## T. Combinação física e voz diagnóstica
- T01 Após calibrar e validar modelo por perfil, capturar movimento real com quatro contatos e índices íntegros, finalizar e falar nome editorial em até três segundos; confirmar modelo, perfil, conexão, autorização e origem; recusar divergência, atraso, revogação, troca de perfil, narração e replay. Sem efeito físico, sem classificação operacional certificada. Verificar comportamento com microfone indisponível e perda de BLE.

## U. Acessibilidade
- U01 Navegar por cabeçalhos semânticos das seções principais, localizar botão de parada no início da tela, validar texto e alvo de toque em fonte 200%, TalkBack, contraste e leitura de feedback. Teste Compose isolado comprova cabeçalho e botão com fonte 200%, não auditoria integral de todos os fluxos nem WCAG.

## V. LG webOS direto e Wake-on-LAN
- V01 LG própria, TLS pinado 3001, PIN, consentimento, registro SSAP com manifesto mínimo próprio; aceitar aviso na TV quando exibido, consultar estado Active, opcionalmente solicitar desligamento uma vez. Recusar chave divergente, erro, estado desconhecido, certificado inválido e revogação. ACK não prova desligamento físico. Compatibilidade de manifesto e pareamento depende do firmware; chave não persistida.
- V02 TV própria com wake habilitado, MAC e IPv4 privados conferidos, Wi-Fi local mesma subrede /16 a /30, PIN e consentimento. Um pacote WOL para broadcast da subrede, sem VPN, sem repetição. Conferir fisicamente se ligou; negar MAC multicast/zero, subrede distinta, rede indisponível e PIN errado. Nenhum sucesso declarado pelo envio.

## W. Android TV Remote v2 direto
- W01 Certificado da TV conferido, IP privado, PIN e consentimento. TLS 6467, chave RSA Android Keystore, código hexadecimal exibido na TV, validação de hash Polo, confirmação do servidor. Consultar via TLS 6466 e configuração de capacidades; solicitar SLEEP/WAKEUP sem toggle apenas após estado e capacidades, confirmar estado reportado ou mostrar incerto. Testar código errado, certificado divergente, cancelamento, expiração, dispositivo inacessível e wake não suportado. Nenhum ADB/HA. Referências de interoperabilidade: https://android.googlesource.com/platform/external/google-tv-pairing-protocol/ e https://github.com/tronikos/androidtvremote2 (Apache-2.0; implementação própria de subset de campos).

## X. Ledger cumulativo dos 257 casos
- X01 Conferir o artefato consolidated-case-evidence do HEAD aplicável, todos os critérios originais e evidências dos cinco ambientes. Completar cada lacuna material, inclusive equipamento/firmware e evidência física quando aplicável. Não emitir PASS a partir de PARTIAL_PASS.

## Y. Alexa e Matter — integrações oficiais condicionadas
- Y01 Alexa: somente após OAuth, provedor de luz autorizado, reserva persistente, endpoint e vinculação de conta reais, verificar descoberta, ReportState, TurnOn/TurnOff com readback, token inválido, outro usuário, repetição e falha da rede. Handler v3 testado por fixtures; não controla Echo nem constitui skill publicada.
- Y02 Matter nativo: completar SDK controlador, fabric/autorizações, descoberta, clusters e revogação conforme docs/MATTER_CONTROLE_NATIVO.md; não certificar a partir de RESULT_OK ou HA.

- Y03 Alexa provedor HA: verificar introspecção real com issuer/audience/escopo/subject/expiração, allowlist de luzes autorizadas, TLS, reserva persistente após reinício, desligamento revogado, rede e readback real; não divulgar token. CI usa fixture HTTP injetada e SQLite efetivo, sem vinculação Amazon.

- Y04 Variante Google Home SDK: compilar com repo autenticado, OAuth do package/certificado, autorização da estrutura e dispositivos, consultar luz única, comandos explícitos e nível 1..254 somente ligado/suportado, revogar acesso e desligar hub. Diferenciar estado reportado, comando aceito e prova física. Build padrão sem SDK não faz controle. Não chamar isso de fabric própria.

## Z. Companheira Aurora e conquistas locais
- Z01 Em dois perfis, concluir treino, lição, aventura, jogo e duelo; conferir medalhas por ID único, evolução e isolamento; repetir resultados e reimportar backup sem duplicidade ou perda. Conferir recuperação após reinício, ausência de exigência de conta, texto acessível e funcionamento em modo avião. Regras v1 derivadas do progresso Room, sem novo saldo mutável ou rede.

## AA. Feitiço personalizado local
- AA01 Criar dois perfis, cadastrar nome original e dois gestos distintos, traçar duas vezes na UI, testar rejeição de nome Lumoz/Lu mos e sequência já cadastrada, PIN inválido, troca de perfil e parada. Salvar somente após treino/PIN, confirmar ID estável após Room 8 e backup schema 6, isolamento, compatibilidade leitura schema 1–5. Efeito virtual em texto; nenhum vínculo físico, voz ou automação. Colisão ortográfica aproximada não substitui teste fonético e corpus real.

- AA02 TV: LG salva chave recebida e validada em Keystore AES-GCM, vinculada ao IP e fingerprint; testar nova sessão, chave recusada, revogação local PIN e remoção também na TV. Android TV revoga marcador e chave privada local; não equivale a revogação no fabricante. Testar tentativa após cancelamento, expiração e wake não suportado, sem repetição.

- AA03 Tutor local: executar traçado correto, incorreto, baixa confiança e narração; conferir orientação específica em PT-BR e nenhuma ação física, texto com fonte 200%; buscar livro com e sem acentos e conferir IDs/favoritos. Testes de domínio não substituem áudio de TV físico.

- AA04 Compatibilidade local: testar Room schemas 1–7 → 8, perfis, treino, favoritos, escola, duelo, aventura, jogos, feitiços; backup schema 1–6 → 6 e reimportação. Fixtures reconstruídas do DDL de migração, não APK histórico; 15 casos CV permanecem sujeitos à execução origem/destino exata.

- AA05 Catálogo pessoal opcional: livro original permanece disponível com flag desligada ou provedor falho, busca por nome normalizado, IDs separados e isolamento de perfil. Desligar som nas configurações: interromper narração ativa, manter texto e treino por toque; microfone só por solicitação explícita. Preferências indisponíveis mantêm narração desabilitada.

- AA06 Escola/Aurora: completar lições pelo fluxo real, repetir resposta, verificar medalha única, nível e estágio por perfil, sem crédito por resposta errada. Verificar falha de provedor do catálogo pessoal e disponibilidade do livro original. Regras materiais candidatas T-RF-19-01/25-01 e T-INT-119.

- AA07 Troca de perfil: alternar A/B durante treino, jogo ou sessão, conferir cancelamento da composição anterior e reinício do estado, snapshot transacional de lateralidade/progresso/favoritos, sem cruzamento de dados. Pareamento físico por perfil permanece dependente de prova específica.

- AA08 Jogos e aventuras: persistência condicional contra estado anterior, pausa e retomada após reabertura, três jogos, quatro histórias e finais alternativos compatíveis com nós antigos; três novos critérios completos candidatos. Não prova TV/AR/casa física.

- AA09 Exportação voluntária de diagnóstico: envelope versionado com payload JSON, hash SHA-256 dos bytes UTF-8 do payload e origem da aplicação. Hash não é assinatura de identidade. Verificar sanitização, modo simulado e alteração de payload. Certificação exige jobs produtores aprovados e exatamente uma observação JUnit válida por método.

- AA10 Sala privada remota: hospedar servidor TLS autorizado, responsável cria sala, compartilha ID e convite único fora do app, segundo responsável conecta, verificar estado igual, turno, rejeição de convite inválido/repetição e perda de rede, encerramento/expiração, arena local preservada. Não armazenar credenciais nem publicar convite; não há chat ou ranking remoto. CI HTTPS local não prova rede externa.

- AA11 Feitiços pessoais salvos: treino por toque/voz local/ambos, nome exato, confiança mínima 90% na voz, expiração e troca de perfil, efeito gráfico estático e texto. Nenhum SpellConfirmed ou EffectIntent residencial; confirmar áudio PT-BR e captura física somente na campanha, não por fixture.

- AA12 Matter independente: host Linux autorizado, certificado TLS, fabric privada com PAA/CD de produção, lâmpada autorizada, leitura Descriptor, on/off, nível, rejeição de plugue e replay, revogação e perda de hub. Teste de dispositivo Linux no CI não substitui hardware e attestation de produção.

- AA13 TV nativa: obter certificado público PEM por canal independente e conferir SHA-256 antes de importar no painel, sem confiar em captura não verificada. Certificado diferente deve bloquear; LG/Samsung exigem pin SPKI e folha, ATV exige mTLS com alias dedicado e código mostrado na TV. Revogação local não elimina autorização no aparelho; remover também na TV. Não usar certificados de teste em equipamento real.

## AB. Catálogo 62 e direção visual do APK cumulativo

A homologação física e a avaliação visual no aparelho ocorrerão juntas após as 20 fases autônomas, no único APK cumulativo de produção. Durante as fases autônomas, implementar o layout e verificar navegação, acessibilidade, estados e desempenho em ambiente automatizado ou virtual, por impacto. O responsável pelo desenvolvimento entrega a interface integrada antes da campanha.

As evidências anteriores permanecem creditadas no escopo em que foram obtidas: 62 casos gestuais digitais, 275 reproduções digitais (47 herdadas e 228 retomadas), aprovação auditiva dos 86 clipes novos e prova funcional das três condições parentais no laboratório API 37. Reutilizar por equivalência demonstrada. Referências: Issue #2, comentários 7608646913, 7616706561, 7618025263 e 7621453767.

### Direção visual para implementação autônoma

A referência de atmosfera é a escola de magia de Hogwarts nos filmes de Harry Potter. Usar direção de arte original com arquitetura gótica, corredores de pedra, velas, luz âmbar, interiores sombreados e vistas noturnas. Tratar imagens como cenários, com hierarquia que priorize título, tarefa atual e ação principal. Aplicar tipografia de título de caráter editorial e fonte de leitura clara em texto, controles e instruções. Trabalhar transições de cena e efeitos breves que respeitem a configuração de movimento reduzido.

| Área | Entrega visual |
|---|---|
| Início e navegação | Entrada por cenário de escola de magia, acesso direto ao Livro, Treino e Aventuras e retorno claro à atividade em andamento. |
| Livro de Feitiços | Grimório com páginas e ilustrações originais. Acesso legível à busca, aos detalhes, ao guia do gesto e à narração. |
| Treinamento | Sala de prática com área do gesto em destaque, orientação visível e estados claros para sucesso, recusa e espera pelo fim do áudio. |
| Aventuras e jogos | Composição por cenário, capítulo e momento da história, com escolhas, continuidade e progresso legíveis. |
| Perfis, controle parental e configurações | Identidade visual coerente, com leitura imediata de PIN, teto de volume, delegação, revogação, confirmações e parada. |

Usar um tema Android compartilhado e componentes reutilizáveis para integrar as telas que evoluírem ao longo das fases. Disponibilizar arte e efeitos offline. Conferir foco e leitura com TalkBack, fonte ampliada até 200%, contraste nas cenas escuras, movimento reduzido e previsibilidade da navegação. Em treino e aventuras, preservar o recibo do gesto, a reprodução integral do som correspondente, a espera antes da próxima admissão, os controles parentais e o funcionamento offline. Implementação visual e testes dos fluxos modificados integram o trabalho autônomo. O aceite visual humano ocorre no APK cumulativo.

### Provas finais do Catálogo 62

| Caso | Evidência a colher no APK de produção |
|---|---|
| AB01 · Interface cinematográfica | Avaliar Início, Livro, Treino, Aventuras e controles no aparelho. Registrar capturas sanitizadas, verificar navegação, legibilidade, cor, contraste, animações, movimento reduzido, foco, TalkBack e fonte ampliada. Confirmar que arte e efeitos funcionam offline e que cenas, diálogos e controles permanecem responsivos. |
| AB02 · Gesto real e resposta integrada | Conferir varinha, transporte BLE, calibração/IMU e autorização no fluxo real conforme os casos de hardware da campanha. Registrar a resposta sonora, visual e háptica atribuída ao gesto aceito. Verificar rejeição e tentativa durante a reprodução, conclusão íntegra sem sobreposição e liberação da próxima tentativa. |
| AB03 · Latência acústica | Aplicar o protocolo em [CATALOGO62_ONSET_ACUSTICO.md](auditoria/CATALOGO62_ONSET_ACUSTICO.md) ao fluxo integrado. Registrar 62 amostras primárias nos estratos frio e quente, o primeiro Lumos em partida fria, sincronização e incerteza. Metas da matriz, mediana até 100 ms e P95 até 200 ms. |
| AB04 · Volume e controle parental | Capturar o áudio de saída externamente e de forma calibrada, com identificação da rota, do volume do dispositivo e do teto aplicado. Confirmar zero, recusa da nova execução e interrupção audível após revogação durante a reprodução, sem reavaliar os testes digitais já equivalentes. |
| AB05 · Vibração física | Verificar no aparelho e nos acessórios aplicáveis o retorno tátil efetivamente observado, incluindo configuração de vibração e acessibilidade. Registrar o resultado observado e sua associação com o evento no APK autenticado. |

Registrar versão, SHA do código, hash do APK, ambiente e resultado individual. Reavaliar casos aprovados apenas quando o fluxo de produção, a configuração ou outro insumo material tiver mudado. Manter as capturas brutas e bibliotecas de áudio fora dos registros públicos.

## Preparação do APK cumulativo

O job Android verifica o pacote release sem assinatura, o identificador, as versões mínima e alvo, as permissões do manifesto, o SHA-256 e a proveniência do checkout. O artefato de CI contém o recibo da compilação. A assinatura de distribuição fica no ambiente autorizado do responsável.

Depois de conferir no GitHub o SHA que atende aos gates automatizados, obtenha o código desse SHA em ambiente autorizado com Java 17, Gradle 8.9 e Android SDK/Build Tools 35.0.0. Gere o APK sem assinatura com `gradle :app:assembleRelease --no-daemon`. Confirme a identidade do pacote e alinhe o APK antes de assinar. Execute os comandos em terminal interativo, com o arquivo de assinatura e o alias já configurados pelo responsável. O `apksigner` solicitará as senhas no terminal quando necessário.

```bash
sdk="${ANDROID_HOME:?}/build-tools/36.0.0"
apk=app/build/outputs/apk/release/app-release-unsigned.apk
"$sdk/zipalign" -P 16 -f 4 "$apk" mundo-magia-br-alinhado.apk
"$sdk/apksigner" sign --ks /caminho/privado/assinatura.jks --ks-key-alias alias_autorizado \
  --out Mundo-Magia-BR.apk mundo-magia-br-alinhado.apk
"$sdk/zipalign" -c -P 16 4 Mundo-Magia-BR.apk
"$sdk/apksigner" verify --verbose --print-certs Mundo-Magia-BR.apk
sha256sum Mundo-Magia-BR.apk
```

Registre o SHA do código, a versão, o hash do APK assinado e a impressão digital do certificado. Use esse único APK para toda a campanha. Se o celular já tiver um pacote com o mesmo identificador, confira primeiro se o certificado permite atualização. Quando houver certificado incompatível, preserve os dados exportáveis pelo backup antes de decidir pela reinstalação. A reinstalação apaga o PIN e as sessões locais. Prossiga com o roteiro desta campanha e registre os resultados físicos e os modelos testados no mesmo recibo. Classifique a entrega conforme o resultado dos gates e da campanha.

[Assinatura de APK no Android](https://developer.android.com/tools/apksigner) · [Alinhamento de APK](https://developer.android.com/tools/zipalign)
