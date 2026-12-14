# Catálogo 62 · Certificação virtual em 11/12/2026

**Veredito técnico assistido por IA: favorável à certificação virtual** do candidato `3cd9c33a517b55c924ec4f9b4d8c0d7f478529b0`, na branch `staging/mmbr-catalogue62`. A [matriz de 27 critérios](../../matrizes/catalogue62-1/criterios_certificacao.csv) registra **24 favoráveis, 2 parciais e 1 bloqueado**. As parcelas virtuais de C10, C23 e C25 foram concluídas. O parecer tem o escopo da etapa autônoma.

## Plano executado

1. Fixar o candidato e reaproveitar por equivalência a base pós-F06, a autoridade central, os recibos de áudio e o release privado.
2. Apurar as lacunas de regressão. A rodada Android inicial autenticou 25 resultados aprovados. Corrigir somente quatro classes de teste com expectativas anteriores ao catálogo aprovado. A busca mantém a equivalência com e sem acento, identifica as três variantes de Lumos e verifica favoritos por ID estável. As outras correções preservam a unicidade dos 62 nomes e rejeitam o feitiço retirado na rota do jardim.
3. Recuperar os 34 pares caso/API faltantes com um APK de teste compartilhado. Tratar KVM nos runners 31 e 34 e o HTTP 429 do Maven Central. A recuperação fixou os insumos KSP do plugin e do Room por faixa exata de versão e SHA-256 e usou um espelho Maven público, com verificação byte a byte dos binários associados ao bloqueio. As provas válidas permaneceram creditadas por caso e API.
4. Implementar a interface cinematográfica em branch própria e validar a navegação e o contraste. Emitir o parecer no candidato técnico sem misturar a alteração de interface com o release já conferido.

## Evidências verificadas

| Prova | Resultado e procedência |
|---|---|
| JVM | **208 métodos aprovados**. 18 preservados no relatório do release privado, 187 na rodada complementar e 3 recuperados. O corpus lexical autenticado teve 349 transcrições distintas e zero falsos positivos. |
| Android API 31 | **16/16** no run 48858981166, artefato 16562233024. |
| Android API 33 | **16/16**, sendo 15 aproveitados do artefato 16557473952 e 1 recuperado no artefato 16561054159. |
| Android API 34 | **16/16** no run 48858981166, artefato 16560974237. |
| Android API 35 | **16/16**, sendo 10 no artefato 16556379057, 5 na prova dirigida 16459413432 e 1 recuperado no artefato 16561667861. |
| APK de produção, C23 | Release sem assinatura de distribuição, montado e aprovado no lint em ambiente privado. O código de produção do checkout `b0a0922` e do candidato certificado foi comparado. As diferenças são quatro arquivos de teste e documentação. O release contém as 275 narrações exatas, 189 preservadas e 86 novas aprovadas pelo titular. SHA-256 `706903b5f6aa0a8e9fb8e9cd0086618b846778036468013a33c35c7cb928ad4f`. |
| Interface visual, C17 | Branch `feat/mmbr-catalogue62-cinematic`, commit `0b3986416f248b5b0c238ee76ceb4aa79a4be4e9`. Arte original offline, rotas diretas e composição visual dos painéis. API35 aprovou os dois casos de navegação afetados, incluindo início e parada da simulação. O contraste foi aprovado na mesma versão da paleta. |

O [registro Android por caso e API](CATALOGO62_REGRESSAO_ANDROID_20261211.json) contém a identidade dos checkouts, hashes dos ZIPs e dos APKs e o resultado de cada método. Os quatro artefatos da recuperação foram autenticados, com CRC íntegro. A união dos resultados deu a mesma lista de 16 casos por API, sem somar duplicatas. O [checkpoint precedente](https://github.com/contaos9999/mundo-magia-br-android/issues/2#issuecomment-7632018308) preserva a procedência das correções e do corpus.

## Elementos de homologação final

- **C16.** Medições de início e volume acústicos, varinha e vibração no APK cumulativo, na campanha após a fase autônoma 20.
- **C17.** Integração controlada da branch visual à evolução cumulativa e aceite humano da interface no mesmo APK final.
- **C26.** A integração protegida exige os checks efetivos `build`, `android-instrumented (31)` e `android-instrumented (35)`, mais uma aprovação independente. A PR #23 permanece no candidato pós-F06 certificado. O laboratório dirigido não substitui os checks da integração protegida.

As provas digitais de gesto, narração, escuta e controle parental reportadas no S25 Ultra foram reaproveitadas. A mídia autorizada de uso pessoal permanece em acervo privado. As cinco execuções do workflow dirigido correspondem a uma rodada inicial e quatro recuperações delimitadas. Os outros workflows de produto e os cenários do S25 Ultra não foram repetidos.
