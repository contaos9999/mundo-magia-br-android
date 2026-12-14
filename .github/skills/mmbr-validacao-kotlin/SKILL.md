---
name: mmbr-validacao-kotlin
description: "Testar lógica Kotlin e concorrência. Use quando a missão Mundo Magia BR envolver este assunto."
---
# Testar lógica Kotlin e concorrência

Antes de agir, leia integralmente AGENTS.md na branch de trabalho (se ausente, consulte a PR #11 e registre a dependência), a Issue #2 e o HEAD real. AGENTS.md prevalece. Preserve segurança, escopo original e limites; não invente evidências, não repita trabalho comprovado, não publique segredos. Registre resultados e confirme checkpoint. Sem aprovação própria ou bypass.

## Procedimento
Use tarefas JVM específicas do Gradle existente, testes determinísticos de sucesso, rejeição, timeout, replay e concorrência aplicáveis. Não trate fixtures como dispositivo físico. Se SDK indisponível, registre limitação sem atribuir PASS.

## Critério de aceite
XML/log com comando, SHA, casos e resultado; cobertura de falhas e limites.

## Saída
Informe objetivo, SHA, arquivos/IDs afetados, comandos, resultados, lacunas e próxima ação. Sem dados sensíveis.
