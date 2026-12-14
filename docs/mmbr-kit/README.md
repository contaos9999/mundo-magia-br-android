# MMBR Agent Kit 1.0

Adaptação conceitual do AG Kit para GitHub Copilot, com perfis e Skills próprios do Mundo Magia BR. A fonte normativa é AGENTS.md; este pacote não a substitui. Base inicial: PR #11, SHA dd40faa3befe8cf45c223dbc1e2f04595156372e. Esta PR de kit depende da integração protegida da governança, sem modificar a PR #10 nem a #20.

## Instalação e ativação
- 15 perfis em .github/agents, 25 Skills em .github/skills e instruções de repositório.
- Após revisão independente, integrar primeiro #11 e reavaliar base/diff do kit; integrar kit na branch padrão pelo processo protegido. Não contornar checks. A disponibilidade no seletor de agentes depende da branch padrão e das políticas da conta. Para missões em branches divergentes, confirmar que AGENTS.md, instruções e Skills estão presentes; sincronizar via mudança revisada e autorizada sem sobrescrever PRs em curso. Até lá usar o protocolo manualmente, sem afirmar ativação.
- Selecionar mmbr-orquestrador para missão ampla ou um único especialista para tarefa delimitada. Consultar PLAYBOOK.md. Se não houver delegação nativa, executar transferências sequenciais explícitas; não criar scheduler nem disparar sessões automaticamente.

## Limites
Não instala NPM, Google Antigravity, hooks, MCP externo, credenciais ou workflows. Markdown orienta, não garante limites financeiros, segurança ou execução. Permissões GitHub e checks reais continuam indispensáveis. Não altera código Android nem comprova requisito funcional. Licença upstream preservada em UPSTREAM-LICENSE.txt; veja PROVENANCE.md.

## Referências oficiais
- https://docs.github.com/en/copilot/how-tos/copilot-on-github/customize-copilot/customize-cloud-agent/create-custom-agents
- https://docs.github.com/en/copilot/reference/custom-agents-configuration
- https://docs.github.com/en/copilot/how-tos/copilot-on-github/customize-copilot/customize-cloud-agent/add-skills
