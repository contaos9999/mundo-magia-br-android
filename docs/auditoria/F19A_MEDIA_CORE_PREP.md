# F19A · mídia opcional · núcleo local (MMBR-PREP-01)

Subescopo da missão MMBR-F19A-CLOSEOUT-MEDIA-01 e da política MMBR-ULTRA-ECONOMIA-01. Sem nova fase, PR ou redução de matriz. Base de preparação 2888961ff2c87dc25759d8a95999aacd5e029075, árvore d6dbd23cdacfd430fb8cc2582478cbb9a3a97bd5; PR #27 preservada em f2c9684f5f059b64233e236285e9a7a6b432db0d.

## Entrega e critérios

- Importador Kotlin/JVM independente OpenCasterMediaPack: cópia do ZIP em arquivo temporário, blocos de 64 KiB, manifesto fixado SHA-256, SHA-256 do ZIP, CRC e SHA de todas as entradas regulares listadas; nomes derivados de hashes, limites de tamanho e quantidade, promoção atômica após verificação, cancelamento e limpeza de staging em saída normal/exceção. Nenhuma leitura integral do ZIP em memória.
- Limites defensivos iniciais (não medições do ZIP): 640 MiB compactado, 2 GiB de expansão, 256 MiB por entrada, 4096 entradas e manifesto de 1 MiB. O ZIP original não foi aberto neste ambiente; a compatibilidade com a estrutura real e espaço Android permanece a provar. Reabertura de catálogo não equivale a nova autenticação; verificação selecionada fora do caminho gestual. O importador atual não substitui uma instalação existente.
- Classificação por convenção documentada no OpenCaster (10 categorias, incluindo suplementar) e correspondência canônica exata após normalização, rejeitando ambiguidades. Nenhuma autorização, pontuação, emissão BLE ou novo recibo gestual. Outras entradas autenticadas são descartadas após a leitura; não são executadas nem interpretadas como macros. Formato por extensão não é evidência de decodificação.
- Referência: OpenCaster ccb6449835f15a1206e4352e041cc2051ffcc3fb, docs/media.md e media_pack.py. Implementação independente. Não houve obtenção, download, publicação ou redistribuição de mídia nesta retoma. Hash do manifesto fixado não implica licença de distribuição.

## Validação local

Kotlin 1.9.0/JRE 21, execução standalone com kotlin-test.jar. Compilação das fontes novas e corpos dos oito testes (somente remoção local das anotações JUnit e import org.junit.Test para executar via runner reflexivo; não é a tarefa Gradle oficial). Fixture de transporte/hash, não arquivo audiovisual decodificável. Resultado: 8/8; ver F19A_MEDIA_CORE_JVM.txt. SHA-256 do log 4ef7195dfe0b00cbf20d5cb4fb732a232770d2bc32c38af546496d40e1239ea4.
Blobs locais testados: fonte 53a0c4faccddba131409481e80695b922b2e256e; teste 3b7f3af566186ffdcdefa40d27b2632d82506b1d.
Sem SDK Android, Gradle, emulador, ZIP ou credenciais de produção acessíveis nesta sessão. Não declarar novo PASS de gate oficial, decodificação real, instalação Android ou certificação.

## Retomada compacta (não repetir trabalho)

PREP-01: núcleo testado; falta prova com ZIP real, armazenamento Android noBackupFilesDir, SAF, espaço, progresso limitado, interrupção de processo/retomada, reparo/atualização e teste instrumentado. Não ampliar limites para contornar uma falha sem diagnóstico.
PREP-02: estender o consumidor existente LocalSpeechLab.confirmGesture depois da admissão única pelo SpellAudioEventGate; não reclamar GestureAudioReceipt novamente. Preservar validade 1000 ms, prioridade de áudio e autoridade central. Pré-carregar índice/arquivos verificados fora da janela de confirmação; vídeo opcional mudo por padrão enquanto confirmação toca; nenhuma emissão de autorização por mídia. Cancelar em revogação, mudança de perfil, foco, stopAll, onStop e fechamento. Ainda não implementado.
PREP-03/04: reconciliar a cópia local Work e a branch visual divergente antes de editar interface, seleção de Patronos, livro, duelos, celebrações. Usar roteamento por ID, sem acrescentar feitiços nem substituir os 62 sons/275 narrações. Prova Android e integração pendentes.
PREP-05: testes novos locais feitos; faltam testes de Android, parentalidade, desempenho, decodificação real e regressões dirigidas.
PREP-06: não alterar workflows nesta entrega. Branch de preparação fora dos triggers push; gates protegidos intactos. Delta de domínio/UI requer análise de impacto Android e evidência de não impacto dos produtores nativos; não omitir gates cumulativos da PR. Esquema de recibos atualmente fixa APIs 31/33/34/35 e insumos conhecidos; só evoluir após confirmar inventário autorizado e testes materiais, com negativos e compatibilidade. Sem assinatura ou check artificial.
PREP-07: preservar commit em staging e confirmar checkpoint. Sem integração à PR.

O Work relatou anteriormente 473 entradas e 468 mídias decodificadas. Sem ZIP, SHA integral, inventário/recibo recuperados aqui, esses números não são evidência autenticada desta execução. Recuperar os arquivos originais, caminhos e hashes, não baixar ou decodificar novamente por prevenção. Conciliar qualquer delta local antes de promover. Usar scripts determinísticos e retornar apenas totais/exceções. Não emitir PASS para o pacote real nem ampliar direitos de uso.
