# MMBR-P0-CI-ECO — operação do CI

A Governança Canônica 2.0 e o ruleset da main permanecem inalterados. O objetivo é evitar processamento redundante, não reduzir testes nem atribuir PASS a execução omitida.

## Rotas

1. PR documental para feat/advanced-independent: ci-scope confere diff completo, sem renames, e somente admite a lista explícita de documentos em scripts/ci_scope.py. Valida integridade e estrutura das matrizes; Security evidence continua real. Android é omitido somente nesse caso, registrado como NOT EXECUTED, sem evidência material. Qualquer erro de classificação, caminho desconhecido, diff misto ou outro destino exige Android real.
2. PR funcional intermediária: Android e segurança reais; laboratórios especializados mantêm os filtros existentes. Não mesclar sem revisão independente e sucesso de todos os testes aplicáveis. Alterações transversais ou dependências não cobertas pelos filtros exigem campanha completa.
3. PR cumulativa #10, exclusivamente feat/advanced-independent -> main: Android e segurança continuam reais. Os seis laboratórios especializados são omitidos nos jobs de atualização rotineira, porque o diff acumulado repete o trabalho da PR intermediária. Podem aparecer registros de workflow com jobs skipped; isso NÃO é PASS, nem evidência de execução. Outras PRs não recebem essa exceção.
4. Campanha cumulativa: criar uma branch nova ci/full/fase-NN-SHA-CURTO a partir do SHA oficial exato (sem alterar arquivos), usando git push para a branch ou criação de ref autorizada e verificar se os oito workflows realmente iniciaram. Todos os oito possuem trigger push para ci/full/**, sem filtros de arquivos. Não depender de workflow_dispatch enquanto a configuração não estiver na default branch. Alternativa: label ci:full na PR #10, se disponível, que habilita os laboratórios especializados no diff acumulado; verificar se todos iniciaram e completar os ausentes pela branch de campanha. Remover label após campanha intermediária. Campanhas finais não autorizam merge por si só.

## Marcos e aprovação

Campanhas completas ao integrar as fases 05, 08, 11, 16, 18, 19 e 20; antecipar diante de risco transversal, falha relevante ou integração sem validação. O SHA testado deve ser o candidato real, registrar também base e checkout quando for PR. Alteração posterior invalida a certificação cumulativa daquele candidato. Não usar skipped, cancelado, pending ou artefato de outro SHA como aprovação. Antes de merge na main, comprovar todos os oito workflows com jobs materiais executados, revisar adjudicação dos 257 casos, verificar os checks obrigatórios build/android-instrumented (31)/(35), aprovação formal no HEAD, threads resolvidas e demais gates da governança. A rota de campanha não cria novo check obrigatório no ruleset; a exigência cumulativa continua sendo gate de revisão documentado, não uma nova proteção automática.

## Concorrência

Atualizações rotineiras da mesma PR cancelam execuções obsoletas do mesmo workflow. Campanhas completas por ref exclusiva, label ci:full ou execução manual são isoladas da concorrência rotineira. O grupo específico preexistente de revisão Matter é mantido. Não cancelar manualmente trabalhos em curso para aproveitar resultados de outro SHA.

## Limites

Os registros de workflow podem continuar aparecendo na PR cumulativa, embora jobs de seis laboratórios não usem runner. Não prometer redução de 75% de registros ou custos. Medir jobs e minutos efetivos, não apenas runs. A política é conservadora: Android e segurança continuam nas PRs funcionais; filtros especializados existentes não foram estreitados. Nenhum teste, passo, matriz, classificação ou ruleset removido. Não declarar validação integral até verificar a execução real das novas rotas.

## Correção da cadeia de dependências Android

O job ci-scope é sempre executado, inclusive na PR cumulativa, pushes e workflow_dispatch. Fora de PR documental intermediária sem pedido de campanha integral, emite run_android=true sem exigir SHAs de PR. A execução instrumentada possui condição explícita de build bem-sucedido. A auditoria só pode ser omitida quando classificação documental foi aprovada e ambos os produtores foram intencionalmente omitidos; fora disso exige sucesso dos três jobs. Falha de classificação não certifica o candidato. Omitir ci-scope no destino main foi a causa da regressão observada no run 46814404629. Preservar matriz 31/33/34/35 e todos os passos de teste. O novo teste estático protege a topologia e não substitui a comprovação real no Actions.

## Transição de rascunho para revisão

Ready for review é alteração de estado da PR, não de código. Nenhum dos oito workflows deve disparar somente pelo evento ready_for_review. Os seis laboratórios especializados executam em opened, synchronize, reopened e labeled (campanha ci:full conforme condições existentes), além de push ci/full/** e workflow_dispatch. Android e segurança mantêm os eventos padrão de pull_request. A abertura de PR em rascunho não dispensa os testes iniciais; a autorização de execução pelo mantenedor continua quando exigida. Não dispensar checks ausentes ou reusar evidência de outro SHA/base. Reabrir PR, alterar código/base ou solicitar campanha pode exigir validação adicional. O run redundante 47005751792 da PR #17 motivou a correção. O teste estrutural em test_ci_scope.py impede a reintrodução do gatilho; não substitui verificação em execução real.

## Maven Central HTTP 429 — recuperação limitada

As falhas de configuração KSP e de download Java do SDK Matter observadas na PR #18 exigem recuperação distinta de reexecução de testes. O wrapper Gradle consulta apenas um POM exato, aguarda 30–180 segundos conforme Retry-After (60 segundos quando ausente/inválido), e repete uma vez os mesmos argumentos sem refresh forçado. Se o endpoint não estiver acessível (HTTP diferente de 200/429) ou exigir espera acima do limite, termina com falha. Nunca repete falha de teste. O Matter verifica SHA-256 e limite de tamanho do artefato local antes de reaproveitá-lo; somente HTTP 429 permite uma tentativa adicional por artefato, com o mesmo limite de espera. Não são introduzidos espelhos, versões novas, credenciais, bypass TLS ou evidências artificiais. Os testes do ci-scope e o teste existente test_run_gradle_checked.sh (ampliado para sete cenários) exercitam a política com fixtures locais sem chamadas de rede; a validação material continua a cargo dos jobs reais. Cache local verificado não equivale a cache compartilhado entre runners.
