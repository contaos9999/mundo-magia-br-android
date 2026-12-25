# Protocolo de missão MMBR

1. Ler AGENTS.md e Issue #2 (inclusive comentários recentes); verificar PRs, HEAD, base, diff, evidências e conflitos. Não usar SHA antigo como verdade.
2. Delimitar objetivo, IDs, dependências, arquivos permitidos, critérios e orçamento da norma. Usar manifest.json para selecionar o especialista e Skills. Um dono de escrita por área; leitura paralela apenas se disponível e útil, sem duplicação. Transferência: objetivo, SHA, IDs, evidências anteriores, arquivos permitidos, risco, testes e limite.
3. Diagnosticar causa raiz, implementar menor mudança material, testar inicialmente componente alterado. Após duas correções equivalentes malsucedidas, mudar hipótese ou bloquear. Inspecionar triggers antes de publicar, sem modificar gates. Se CI obrigatório disparar automaticamente, registrar e verificar.
4. Registrar por ID: classificação canônica, teste/comando, SHA, run/job/artefato, resultado, limite da prova. Distinguir implementado, testado, homologado, bloqueado e físico.
5. Enviar a auditoria a agente revisor distinto do implementador, sem escrita, e registrar o parecer técnico por IA conforme AGENTS.md §11.1, com SHA, escopo, evidências, conclusão e ressalvas. Não simular identidade nem aprovar o próprio trabalho. Gates cumulativos conforme AGENTS.md. Merge somente protegido e autorizado.
6. Atualizar Issue #2 sem substituir histórico, confirmar comentário publicado; docs/CHECKPOINT.md quando pertinente, sem duplicar registros. Registrar HEAD, commits, PR, testes, consumo quando visível, impedimentos e próxima missão. Em contexto longo, alertar preventivamente, salvar checkpoint confirmado e produzir prompt de continuidade.

## Memória e continuidade
Issue #2 é fonte oficial de estado, não criar uma segunda memória concorrente. Decisões duráveis em docs existentes, com link e SHA. Evitar segredos/dados pessoais no repositório público. Não transformar evidência de um SHA em PASS de outro sem verificação de impacto.

## Modelo e custos
Use o catálogo e preço da conta no momento da sessão; tarefas de leitura/classificação com modelo econômico, mudanças críticas de concorrência, Matter/PKI e segurança com modelo mais capaz quando necessário. Não definir modelo fixo no frontmatter; não há troca automática garantida. Limites canônicos: 5% da franquia inicial mensurável, 60 minutos ativos, reserva 10%, duas tentativas equivalentes. Sem métrica, declarar e usar lote conservador, sem cobrança adicional. Comparar crédito real por resultado material somente quando mensurável.
