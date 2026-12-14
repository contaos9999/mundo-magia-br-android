# Parecer e certificação virtual conjunta das Fases 07 a 10

11/12/2026. Revisão técnica assistida por IA. Escopo autônomo.

- Candidato examinado `86683dce1140aa047a2b58df5bc985976453a6ee`, árvore `c956be3ec454f93084ef38b987bab6ff4dca3585`, branch `staging/mmbr-f07-f10`. Pai `6199ead` (Catálogo 62) e base pós-F06 `2b8c7ca` (PR #23).
- [Adjudicação inicial](FASES_07_A_10_ADJUDICACAO_VIRTUAL.md). A única alteração funcional do candidato é a validação de faixa e temperatura-alvo informadas no diagnóstico de leitura. Sete hashes das matrizes originais conferidos. Nenhuma alteração em dependências, manifesto, autorizações residenciais, narração, SDK Matter ou integração Alexa.
- Uma compilação Android dirigida no [run 48869288411](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48869288411), receita isolada `aef21d06fedba1c91ab61098d1d52dfd26967cb8`. Um par de APKs sem mídias privadas, artefato 16567021925, ZIP SHA-256 `a7fa78f6bc1f1c16327be52e3c723c629731d32924165f226d8293edba0bbbda`. APK de teste e APK debug conferidos por SHA-256, CRC e identificação do checkout. PIN nativo herdado do artefato 16395673115, sem recompilação nativa. A [recuperação 48870764023](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48870764023) usou o mesmo par de APKs e executou exclusivamente o método de fallback Hue.
- Testes locais aprovados na adjudicação inicial: 38 Kotlin/JVM e 47 Python.

## Adjudicação por fase

| Fase | Critérios | Decisão e limite |
|---|---|---|
| 07. Certificados e revogação Matter | RF-30-01, RF-30-02, INT-093 | Favorável virtualmente. Testes criptográficos com cadeias e CRLs assinadas comprovam caminhos válidos e negativas por revogação de PAI ou DAC, validade temporal, assinatura, emissor e escopo divergentes. Prova Android do SDK e registro de revogação no artefato 16362535050, reaproveitada por identidade dos componentes. A consulta atual ao DCL confirmou três cadeias públicas PAA/PAI, com cinco CRLs diretas distintas vigentes. As 1.738 CRLs vencidas do inventário anterior e as três amostras vencidas permanecem como limites explícitos. A autorização produtiva depende de prova de revogação e atestação do DAC do dispositivo real. |
| 08. Controlador Matter Android | RF-30-01/02, INT-093, INT-110, E2E-012 | Favorável virtualmente. Artefato 16362535050 comprova abertura de fabric autorizada, PASE/CASE, leitura, controle, remoção e negativa após remoção com `Software Light`. Código do SDK e testes Matter idênticos à origem. No candidato, o caso dirigido confirma a preservação do treino offline e o fallback explícito pelo adaptador autorizado, sem repetição automática. |
| 09. Adaptadores de TVs e iluminação | RF-31-01/02, INT-030, INT-088, INT-094, E2E-009, E2E-012 | Favorável virtualmente. Artefato 16403074441 sustenta os contratos de Samsung, LG, Android TV, Hue, autorização e wake. No candidato, os casos dirigidos confirmam capacidades no editor, fallback explícito e falha parcial de cena com confirmação por ação e bloqueio de replay. Firmware, conectividade e efeito em equipamento real estão reservados. |
| 10. Tomadas, climatização e Alexa | Diagnóstico residencial R01, Alexa Y01/Y03 | Favorável virtualmente. Consulta de tomadas e climatização com validação de entidade, capacidade e faixa. Prova oficial Android do novo limite de temperatura. Artefato 16398588040, com Home Assistant real em laboratório, confirma descoberta filtrada, leitura após comando, escopo, revogação e defesa contra repetição. Vinculação Amazon, implantação e equipamento real ficam no escopo final. |

## Evidências das execuções dirigidas

Na primeira execução, 20 observações em modo avião passaram. O teste Hue parou antes da conexão TLS, pois a fixture precisa de IPv4 privado e o emulador estava sem Wi-Fi. Na recuperação, a infraestrutura de laboratório ativou a rede local, verificou o endereço privado e manteve o teste original, com troca TLS real, leitura, comando e nova leitura. Os cinco demais métodos por API foram preservados.

24 observações finais aprovadas em instrumentação Android. Os oito ZIPs foram conferidos por SHA-256, CRC, candidato, procedência, hashes do par de APKs e lista de métodos efetivamente executados.

| API | Casos aprovados | Recibo dos cinco métodos em modo avião | Recibo do fallback Hue com rede local |
|---|---:|---|---|
| 31 | 6/6 | [16568025383](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48869288411/artifacts/16568025383) | [16566368459](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48870764023/artifacts/16566368459) |
| 33 | 6/6 | [16566427857](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48869288411/artifacts/16566427857) | [16566188797](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48870764023/artifacts/16566188797) |
| 34 | 6/6 | [16566712782](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48869288411/artifacts/16566712782) | [16568011475](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48870764023/artifacts/16568011475) |
| 35 | 6/6 | [16565958691](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48869288411/artifacts/16565958691) | [16568181058](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/48870764023/artifacts/16568181058) |

Métodos examinados:

- `HueRevocationTest#unavailablePrimaryRoutesDoNotPreventExplicitDirectHueAndNeverReplay`.
- `MainNavigationTest#unavailableEmbeddedMatterLeavesLocalTrainingUsable`.
- `ResidentialDiagnosticTest#climateOnlyConfirmsConsistentTemperatureLimits`.
- `ResidentialDiagnosticTest#onlyReadEndpointsAndMatchingCapabilities`.
- `ResidentialSafetyMaterialTest#actualSceneEngineAndUiSummaryKeepSecondFailurePartialAndNeverReplay`.
- `SceneEditorCapabilityTest#m27ConsumesDirectHueAndBrandRegistryCapabilitiesWithoutSubstitution`.

## Evidência pública dirigida de revogação

Consulta ao observador de produção do DCL em 11/12/2026, 17h33, horário de Brasília. Foram consultados apenas os cinco emissores dos três pares selecionados a partir do recibo autenticado 16350946657. Cada ponto retornado coincidiu com o registro auditado. As duas raízes foram confirmadas pelo certificado DER aprovado no DCL e pela identidade no recibo anterior. Cada CRL foi coletada por HTTPS e verificada por assinatura, emissor, finalidade, janela temporal e escopo. Nenhum dos três PAIs estava listado em sua CRL de raiz.

| Índices PAI/PAA do recibo | SHA-256 da CRL de PAI | SHA-256 da CRL de PAA |
|---|---|---|
| 1748 / 1747 | `9d067c52f5080108fd205728892bc1f5498763a233075d2bdb22e098a1de3fa8` | `02fdc021be495b024b8cea301918926ba1b14c8a5fdabbc3f12f2498d956649b` |
| 1750 / 1760 | `d31493274348b1162420727cac03a76c5a273750809e4b6d743a051317251b63` | `6454c90be5796e6cbce113e963ba57b7bfc3c95936b06f967e1a9834460dc108` |
| 1755 / 1760 | `89019184a28c8d11a1ad1973430d72f031115a00d286d463c17ead67682fb438` | `6454c90be5796e6cbce113e963ba57b7bfc3c95936b06f967e1a9834460dc108` |

A amostra cobre a avaliação de raízes, intermediárias e material de revogação. O dispositivo de software cobre o fluxo virtual de atestação e comissão. A evidência de produção para um dispositivo exige seu DAC e a atestação vinculada à sessão. As regras de admissão continuam a recusar provas expiradas ou insuficientes. [Consulta por emissor no DCL](https://github.com/zigbee-alliance/distributed-compliance-ledger/blob/master/docs/transactions.md).

## Reservas e continuidade

Certificação virtual favorável das quatro fases no escopo adjudicado acima. A homologação final conserva os testes físicos, a atestação de dispositivos reais, o aceite visual e a revisão humana independente após a Fase 20. A integração protegida e os gates aplicáveis de promoção continuam registrados como pendentes. A receita dirigida ficou na branch de laboratório. Telemetria de franquia indisponível.
