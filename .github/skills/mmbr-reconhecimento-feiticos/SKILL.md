---
name: mmbr-reconhecimento-feiticos
description: "Reconhecer feitiços e movimentos. Use quando a missão Mundo Magia BR envolver este assunto."
---
# Reconhecer feitiços e movimentos

Antes de agir, leia integralmente AGENTS.md na branch de trabalho (se ausente, consulte a PR #11 e registre a dependência), a Issue #2 e o HEAD real. AGENTS.md prevalece. Preserve segurança, escopo original e limites; não invente evidências, não repita trabalho comprovado, não publique segredos. Registre resultados e confirme checkpoint. Sem aprovação própria ou bypass.

## Procedimento
Separe treino virtual, voz PT-BR e IMU física; valide limiares, falsos positivos, ambiguidade, perfil, feedback e consentimento. Não permita efeitos residenciais por reconhecimento incerto.

## Critério de aceite
Métricas e corpus identificados, testes de rejeição; gesto físico pendente quando necessário.

## Revisão Gesture First
Em Gesture First, use o movimento para identificar e trate áudio como saída. Meça o caminho de toque separadamente das amostras IMU. Finalização, revogação, ambiguidade, desconhecido, origens e efeitos locais/residenciais exigem evidências próprias.

## Saída
Informe objetivo, SHA, arquivos/IDs afetados, comandos, resultados, lacunas e próxima ação. Sem dados sensíveis.
