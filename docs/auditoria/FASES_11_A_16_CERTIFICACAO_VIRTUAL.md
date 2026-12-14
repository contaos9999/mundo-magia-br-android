# Certificação virtual das Fases 11 a 16

11/12/2026, horário da Bahia. Certificação técnica virtual no recorte abaixo. Candidato Android `e2d942cfbc50306f9e1cec3f219bb18bd673192e` em `staging/mmbr-f11-f19a`. Parecer anterior, de onde vêm os critérios e as reservas por fase. [Evidência consolidada](FASES_11_A_19_CONTINUIDADE.md)

| Fase | Resultado virtual |
|---|---|
| 11 · Cenas e agendamento | Certificada no recorte de cenas, regras de agenda, revogação e parada de emergência. |
| 12 · Escola e feitiços | Certificada no recorte de lições, créditos, tutoria local, acessibilidade e catálogo virtual já certificado. |
| 13 · Jogos, aventuras e conquistas | Certificada no recorte local, incluindo a regressão de origem das conquistas no RF-25-01 e no E2E-014. Dois perfis, persistência e recompensas por objetivos escolares e partidas confirmadas. |
| 14 · Multiplayer e campeonatos | Certificada no recorte de ranking familiar (RF-24-01/02) e prova LAN em emulador. Preservação do histórico, pontuação local baseada em partidas confirmadas e reconciliação de pares em ambiente de teste. |
| 15 · TV e realidade aumentada | Certificada no recorte de transporte local autenticado, consentimento, progresso após desconexão e alternativa 2D. |
| 16 · Perfis, backup e acessibilidade | Certificada no recorte de isolamento, restauração, migração Room e interface com fonte ampliada. |

## Correção e evidência

O backup guarda resultados e histórico de partidas. A classificação familiar e as conquistas de duelo passam a considerar partidas confirmadas no próprio aplicativo. A migração Room 10 → 11 preserva os resultados existentes no histórico, pois o banco antigo não distinguia a origem. A importação de arquivos usa o mesmo tratamento. O formato de backup continua na versão 9, e a leitura dos formatos compatíveis foi testada. A classificação da liga LAN tem armazenamento e verificação próprios.

A [rodada 48912234942](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48912234942) concluiu na tentativa 1. Build 150430271056, ZIP 16589260792, SHA-256 `4b7ddd0995cb2bde0bf762e96809d07c54d5c9038c8b0261efe222be1334d8ca`. O produtor compilou um par de APKs debug. Os quatro ZIPs foram autenticados pelo SHA-256 do GitHub, CRC, proveniência, hashes dos dois APKs e código terminal de cada método. O relatório confirma modo avião nas quatro APIs.

| API Android | Job | ZIP | SHA-256 | Resultado |
|---|---:|---:|---|---:|
| 31 | 150432061038 | 16589626399 | `29cf615fb9505877309f8ccdd5ce1c6f9a81153f4c80c841791b13b5204a7bf0` | 6/6 |
| 33 | 150432061044 | 16589770939 | `1820058a02af5781c97b51203f407d3884b88711c7ee500f3772a86655fe4af4` | 6/6 |
| 34 | 150432060999 | 16590046138 | `f9751adf8794f73683d0c3d4e26977399036f3ba802c8c72fade09538d53d305` | 6/6 |
| 35 | 150432061063 | 16590515888 | `fb6c8113a43e4507310ff692a20836d0b9204de70e7ed96245a350e4430bb70a` | 6/6 |

Os 24 resultados correspondem aos mesmos seis testes em quatro APIs. Eles cobrem torneio persistente, pontuação e conquistas após backup, objetivos escolares, migração Room desde as versões 1–10, arquivos legados e isolamento de perfis sem credenciais. A prova dirigida anterior de 14 testes inclui os três casos com rede LAN privada. Os arquivos e a prova anterior do catálogo foram reaproveitados. [Rodada anterior](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48876192923) · [Catálogo 62](CATALOGO62_CERTIFICACAO_VIRTUAL_20261211.md)

## Escopo da campanha F20

A F20 depende da conclusão da auditoria 19A. O APK de produção da campanha deve ter assinatura e SHA-256 registrados. A campanha reúne varinha e equipamentos reais, agendamento e parada verificáveis no equipamento, multiplayer em dois aparelhos e infraestrutura remota quando aplicável, Cast físico, rastreamento AR, latência acústica, captura externa do teto de volume, vibração, TalkBack, aceite do layout cinematográfico e revisão humana. Os relatórios do S25 Ultra já anexados ao checkpoint continuam válidos em seu escopo e serão reaproveitados onde o caminho executado permanecer equivalente.

O candidato visual está em `staging/mmbr-f19a-visual` no commit `848eb5943dfd844a9ffe12a23eb8d86e614316ca`. A integração em staging preserva os recursos aprovados. Navegação, contraste e fonte ampliada no candidato integrado permanecem para prova virtual, e o aceite visual final pertence à F20.
