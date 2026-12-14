---
name: mmbr-matter-crls
description: "Validar CRLs diretas, indiretas e delegadas. Use quando a missão Mundo Magia BR envolver este assunto."
---
# Validar CRLs diretas, indiretas e delegadas

Antes de agir, leia integralmente AGENTS.md na branch de trabalho (se ausente, consulte a PR #11 e registre a dependência), a Issue #2 e o HEAD real. AGENTS.md prevalece. Preserve segurança, escopo original e limites; não invente evidências, não repita trabalho comprovado, não publique segredos. Registre resultados e confirme checkpoint. Sem aprovação própria ou bypass.

## Procedimento
Analise trust anchors, assinaturas, issuer/AKI, IDP, certificateIssuer, escopo, cRLSign, freshness e revogação; use biblioteca e especificações pertinentes. Negue dados não confiáveis ou ambíguos conforme política; teste cadeia válida, emissor errado, CRL vencida, assinatura inválida e cert revogado. Confirme uso pelo caminho de confiança produtivo.

## Critério de aceite
Vetores e integração de produção verificáveis; não confunda parser isolado com enforcement.

## Saída
Informe objetivo, SHA, arquivos/IDs afetados, comandos, resultados, lacunas e próxima ação. Sem dados sensíveis.
