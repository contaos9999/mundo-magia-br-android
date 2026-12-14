# F19A · encerramento do lote independente — situação e limites

Base de retomada fd8ad6f282b47066642f1904f80e4cc9d5e88ade; delta c4632ce0da54fe89e77d81f4c46e68c5b1322083. Esta nota não é certificação nem congelamento do candidato.

## Prova efetivamente executada
verify_spell_evidence.py verifica semanticamente os logs das 62 reproduções: identidade do método, IDs do catálogo fixado, conclusão, tempos, pares serializados, resumos recalculados, mediana/P95 canônicos. 6 novos testes e 6 regressões do parser compartilhado, 12/12 em Python 3.13.5, fixtures sintéticas. Blobs e8beae93049b3a901105ba73086d797101e3c0fd, c3c3ef7c9bc163515fff67e308d188f1dafd2fe0, b6af5cb21ab6b00dc1252bac0b028587df90623d; log SHA256 c59727c6d61201366b281fab45207277c9f21e0ba27f9f0eac4a9aeca5f10f8b. Integração produtor/assinador e caso de teste de relatório incompleto com hash recalculado preparados, não executados. Nenhum resultado material novo.

## Auditoria estática do CI
Inspeção dos cinco blocos de chamada ao verificador nos três workflows exatos do commit c4632ce: android.yml blob 5fba73e8cc515f89f6f0633f8caf727e21b9ab43 linhas 302,454,535; offline-narration.yml blob 69348ac7c269b5f90475d63d6a9a1fb193644719 linha 45; matter-android-sdk.yml blob 0bcd5e190175c438b4e9cb051d5594b4fff36654 linha 416. Em 5/5 blocos: condições pareadas, três variáveis administrativas, checkout do verificador pinado com persist-credentials false, conferência SHA exata, set -euo pipefail, fetch do HEAD e Python -I. Isso é revisão de trechos, não validação YAML/actionlint integral, nem execução de workflow. Não ampliar seletor de impacto sem prova. Os gates permanecem ativos.

## Ordem da retomada material
1. Recuperar o estado local Work, arquivos autorizados, ZIP original, manifesto, SHA independente, relatório 473/468, log e metadados, 62 sons/275 narrações, PIN, SDK Matter e caches. Não repetir download/decodificação se houver equivalência autenticada.
2. Reconciliar exclusivamente deltas do Work. Primeira ação técnica: validar regressões integradas Python do scope/artefatos/publicador com fontes exatas, verificar CSV real e executar validação YAML/actionlint; recuperar Gradle/SDK/emuladores, compilar e executar lint/testes dirigidos dos deltas Android. Corrigir só falhas verificadas.
3. Concluir integrações dependentes da implementação Android e inventário: falhas, ambiente, casas/Colovaria, conquistas, duelos, efeitos tipados, remoção parental e atualização de manifesto; provar uso por todos os recursos autorizados/compatíveis. Não substituir sons antes da análise e nova validação.
4. Isolar execução e assinatura; recuperar credencial do App e identidade Ed25519 de produção, conferir autorização e fixar política/verificador. Campanha única nas quatro APIs, 62 sons, OpenCaster, 16 métodos Matter e interop virtual, migrações e gates afetados; autenticar provas.
5. Congelar e atualizar PR #27 uma única vez após evidências; check autêntico, quarto check protegido, adjudicação e certificação conforme governança. F20 bloqueada.

## Limites
Terminal sem resolução DNS de GitHub; conector permite leitura/escrita textual, mas não transferência direta de checkout ao terminal. Não repetir tentativas de transferência sem mudança do ambiente. Gradle, SDK, ADB, emuladores e actionlint indisponíveis; pacote e evidências originais Work e credenciais oficiais inacessíveis. Revisão estática adicional é possível, mas acumular implementações Android não compiladas aumenta retrabalho. A matriz original de 638 linhas foi atualizada em quatro registros sem mudar IDs canônicos, sem inventar inventário nem novos PASS materiais. Não declarar concluídas P01–P12. Nenhuma mídia, segredo, APK privado ou credencial publicada. Sem contratação, novos workflows ou PR prematura.
