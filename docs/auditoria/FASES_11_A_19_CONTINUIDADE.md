# Continuidade das Fases 11 a 19A

11/12/2026, horário de Brasília. Parecer técnico assistido por IA sobre `947cc2cbb7c0bd8f3d2b52624f74cf84455a64eb` (árvore `1d2674ad2a316c91c7de3b9911a5347f4fbdf8e6`). Este SHA inclui a certificação das Fases 07 a 10 e conserva o código funcional `86683dc`.

## Evidência nova e reaproveitamento

- [Rodada dirigida 48876192923](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48876192923), concluída com sucesso. APK debug e APK de teste do mesmo candidato, sem mídias privadas. Build 150305435276, artefato 16568778738, SHA-256 `438b1b59761f718227f384dc07de5836f33dc3ec627e57ab0747c2ad500e60a3`. Os dois APKs foram conferidos por SHA-256, com proveniência coincidente no ZIP de testes.
- Instrumentação API 35, job 150307658234, artefato 16570636352, SHA-256 `442bb8b1fab9586957d77d17a8b3364a01036bb617226df7f78fa4fc59504b5e`. **14 aprovados, 11 em modo avião e 3 com IPv4 privado**. Verificação dos nomes e códigos terminais da instrumentação, zero falhas e zero skips.
- Agenda Home Assistant, artefato 16360902611, SHA-256 `aafbf7131088c758c8305fadb3ba598604ed70f96ae3a203225c00b86372cdf1`. Dois casos PASS no checkout `dd33ad9`, incluindo execução revogada em trânsito e janela fechada. `LightingSchedule`, worker, painel de agendamento e coordenador de parada coincidem entre `72aa454` e o candidato novo. A diferença do editor de cenas na leitura do catálogo pessoal foi complementada pelas provas dirigidas de cena, parada e preservação do catálogo.
- Consolidado anterior, artefato 16403074441, SHA-256 `1611da2e703d0f05b1eab2b1b789b73c3d86b2c6bb7174bbefba5111833a6614`. Base cumulativa `2b8c7ca`, checkout `bf4d7ae`. Seus resultados mantêm a classificação e a origem originais. Nenhum resultado parcial é promovido por contagem.
- 70 testes JVM e 3 testes Python aprovados na rodada local iniciada anteriormente. O teste isolado do receptor Web também passou. O ensaio de interoperabilidade Android/Web precisa dos frames emitidos pelo aplicativo. Sua prova histórica aproveitável é a registrada no [parecer da Fase 02](fase-02-adjudicacao-virtual.md), artefato 15952806529, com os componentes de TV e seu receptor iguais desde o consolidado pós-F06.

## Decisão por fase

| Fase | Critérios e limite |
|---|---|
| 11 · Cenas e agendamento | **Favorável virtual.** RF-27-01/02, RF-28-01/02; E2E-009/010. Cena mista reaberta, estado individual, falha parcial, janela/fuso, recusa após descontinuidade de relógio ou reinício em teste de domínio, revogação real com WorkManager e parada de emergência. Efeito sobre equipamento real e execução observada após reinício físico ficam na campanha. |
| 12 · Escola e feitiços | **Favorável virtual.** RF-17-01/02 e RF-26-01/02, catálogo em vigor e sua certificação vinculada. Pré-requisitos, créditos únicos, restauração de lições, tutoria sem ação física ou resultado enganoso e orientação com fonte ampliada. Acústica e aceite visual mantêm o escopo da campanha. |
| 13 · Jogos, aventuras e conquistas | Jogos e aventura local comprovados, assim como isolamento e preservação de recompensas no backup. **Fechamento pendente de RF-25-01 e E2E-014 no vínculo integrado com M24/M35.** O achado abaixo afeta a origem dos eventos de duelo usados nas conquistas. |
| 14 · Multiplayer e campeonatos | Implementação existente de ranking familiar, ranking LAN persistente e reconciliação assinada em rede confirmada. **Fechamento pendente de RF-24-01/02 na restauração de backup.** Ensaios com dois aparelhos, varinhas reais e infraestrutura remota permanecem na campanha. |
| 15 · TV e realidade aumentada | **Favorável virtual.** RF-20-01/02 e RF-21-01/02 no recorte aplicável, E2E-018/019/020. Socket autenticado, desconexão com progresso preservado, recusa de desligamento sem confirmação e câmera recusada com missão 2D. Cast físico, rastreamento AR e integração com equipamentos reais ficam na campanha. |
| 16 · Perfis, backup e acessibilidade | **Favorável virtual no recorte de perfis, restauração e acessibilidade.** RF-01-01/02, RF-35-01/02, RF-38-01/02 e E2E-005/007. Isolamento de perfis, upgrade/backup sem credenciais, restauração e fonte ampliada. O backup preserva a história; a validação de origem do resultado que alimenta a pontuação permanece aberta em F13/F14 e é gate para promoção. TalkBack e experiência visual seguem para a campanha. |

## Achado de integração M35 → M24 → M25

Em `LocalBackup.kt`, a restauração valida os resultados de duelo pelo esquema, IDs e valores aceitos do campo de resultado antes de gravá-los em `duel_results`. `DuelResultStore.kt` usa todos os registros da tabela ao apurar a classificação familiar. `LocalDatabase.kt` usa a mesma tabela para fatos de participação e vitória que alimentam conquistas. A verificação do arquivo com a senha e a validação estrutural não conferem evidência de que uma partida foi concluída no motor. Isso afeta a classificação e as conquistas locais. A prova da liga privada e a do ranking LAN têm produtores separados e conservam seu escopo.

A regressão precisa preservar o histórico importado, manter as versões de backup já suportadas e provar que um resultado sem origem confirmada não entra como pontuação ou conquista validada. A decisão de como reaproveitar confiança de outra instalação deve preservar compatibilidade e uma origem verificável.

## Fases 17, 18, 19 e 19A

A [matriz de continuidade](FASES_17_A_19_CONTROLE_DE_EVIDENCIAS.csv) correlaciona 40 módulos, 123 contratos, 96 requisitos e 257 casos, com 23 fluxos E2E incluídos nos 257. As 109 dependências obrigatórias do grafo coincidem com os 109 contratos obrigatórios. Outros 14 contratos são de evolução ou opcionais. O teste estrutural, a verificação de fonte e a existência de um recibo histórico não encerram a validação material.

A auditoria estrutural dos vínculos e a auditoria dirigida M35 → M24 → M25 estão registradas. A Fase 19A segue aberta para os demais vínculos materiais e para o fechamento dos achados. Fase 20 condicionada à conclusão da 19A. A campanha única usa APK cumulativo com assinatura e hash registrados e inclui testes físicos, aceite visual e revisão humana consolidada. O documento não dispara outra campanha ou antecipa o merge.
