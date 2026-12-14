# Protocolo de onset acústico privado — Catálogo 62

Preservar a escuta e reprodução individual 62/62 já confirmadas pelo titular no diagnóstico API37 (Issue #2, 7604518942, 7604641568 e 7604656897). Não confundir esse diagnóstico separado com o APK de produção. Não repetir essa escuta. O novo ensaio mede a latência da aceitação válida do gesto até a chegada física de som, incluindo o fluxo do candidato atual.

## Captura

- Usar Android privado estável, com APK e SHA do código autenticados, conectividade indisponível e sem alterar o aplicativo pessoal instalado. Não executar com biblioteca privada em CI público.
- Registrar no fluxo integrado a aceitação definitiva do gesto, identificada por ID único e relógio monotônico. Capturar independentemente a saída acústica, com relógio de amostragem calibrado ao relógio da aceitação. Documentar a calibração, erro máximo e intervalos temporais de cada marca. Não tratar timestamp de toque, atualização visual, start(), posição de mídia ou captura interna como início acústico independente.
- Registrar amostra primária de cada um dos 62 IDs, sem seleção posterior por velocidade; incluir condição fria e quente, e analisar adicionalmente a primeira execução Lumos em partidas frias controladas. O protocolo numérico não certifica por si só a representatividade das condições.
- Verificar separadamente espera antes da aceitação, reprodução completa sem sobreposição, evento duplicado/rejeitado, revogação, teto parental, confirmação visual/háptica, 275 narrações e revisão auditiva das 86 novas. Nunca substituir sinais ausentes por proxies.
- Não transferir gravações ou captura bruta ao repositório público.

## Validador local

O script `scripts/adjudicate_acoustic62.py` recebe intervalos anotados após a revisão de uma captura externa, não cria a captura nem detecta automaticamente o onset. Verifica IDs pela biblioteca original, hashes dos arquivos locais, presença de calibração e condição offline declarada. A autenticidade e o conteúdo das capturas, a sincronização real, a identidade do APK e a representatividade exigem revisão separada.

Metadados JSON: scope=integrated_gesture_to_external_acoustic_onset, candidate (SHA Git completo), apk_sha256, clock=calibrated_shared_clock, method, reviewer, offline_verified=true, calibration_file, calibration_sha256.

Cabeçalho CSV: id,condition,accept_lo_ms,accept_hi_ms,onset_lo_ms,onset_hi_ms,sync_error_ms,capture,capture_sha256. Condições cold/warm; intervalos em milissegundos sobre o mesmo relógio calibrado. O limite superior de latência é onset_hi_ms menos accept_lo_ms mais sync_error_ms. A mediana e o P95 nearest-rank dos 62 limites superiores devem ser <=100 e <=200 ms. Os estratos frio/quente são também informados; não excluir primeira amostra. O relatório mantém certified=false mesmo se o gate numérico for favorável.

```sh
python3 scripts/adjudicate_acoustic62.py --library /privado/biblioteca.zip --metadata /privado/metadata.json --csv /privado/intervalos.csv --capture-dir /privado/capturas --out /privado/resultado-onset.json
```

Testes locais: `cd scripts && python3 -m unittest -v test_adjudicate_acoustic62`. Fixtures sem mídia real.

## Estado

A execução física do diagnóstico já foi reportada; a instrumentação privada integrada anterior abortou por ANR. O produtor dirigido 48652294044 disponibilizou evidências, não dupla de APKs do checkout c028655. Kit antigo 2ce2315 não comprova c028655. Nesta sessão não há SDK, ADB, KVM, USB nem host privado autorizado. Não promover candidato sem material, não repetir emulação TCG já falha nas mesmas condições e não iniciar nova campanha de CI antes de demonstrar impacto. Certificação e integração protegida pendentes.
