# Reconhecimento fonético | Segunda rodada da Fase 02

Trabalho retomado em `34f07e3d3d09d55ea68fe6c6e6bdec104f1444b9`, branch `feat/mmbr-fase-02-acustica`. O [checkpoint anterior](https://github.com/contaos9999/mundo-magia-br-android/issues/2#issuecomment-7448080182) estabeleceu a ausência de um modelo pt-BR reproduzível no provedor Android. Os resultados abaixo tratam da alternativa fonética e não substituem a prova positiva no aplicativo.

## Observação que decide a arquitetura

A passagem de uma voz de síntese para outra derrubou o CTC de 56/57 na calibração para 5/57 na avaliação com os limiares congelados. Ampliar os exemplos para duas vozes melhorou o primeiro colocado em voz reservada para 55/57. Esse número mede apenas ordenação antes da regra de aceitação.

A calibração ampliada encontrou colisão concreta. Na voz Jeff, as gravações distintas de **Nox** e **Nós** produziram ambas a sequência `n a ʃ` no modelo fixado. A negativa recebeu custo de alinhamento zero para Nox, com distância de aproximadamente 2,57 para o segundo feitiço. Nenhum limiar global avaliado satisfez as negativas de calibração sem desativar a aceitação. Na voz Cadu, as duas sequências foram diferentes. A conclusão vale para a representação e as vozes ensaiadas. O recibo `ambiguity.json` guarda os quatro SHA-256 dos WAV e as sequências efetivamente emitidas.

A classificação por comando foi calculada sobre os recibos existentes, sem redecodificar o PCM. Ela isolou Nox e preservou os outros nomes na calibração. O resultado reservado de 14/57 deixou o candidato abaixo da meta original de 95% de macro recall. O caminho independente de MFCC e alinhamento temporal teve 0/10 acertos fora das vozes de desenvolvimento.

## Resultados locais sobre PCM

| Método | Calibração | Voz reservada | Negativas aceitas na avaliação |
| --- | ---: | ---: | ---: |
| CTC, referência eSpeak e Cadu, avaliação Jeff | 56/57 | 5/57 | 0/33 |
| Distância de edição fonética com as mesmas vozes | 47/57 | 1/57 | 0/33 |
| CTC global, referências eSpeak, Cadu e Jeff, avaliação Faber | Sem limiar seguro | Gate fechado | 0/33 com gate fechado |
| CTC por comando, com os recibos da calibração ampliada | 112/114 | 14/57 | 0/33 |
| Distância de edição por comando com os mesmos recibos | 106/114 | 14/57 | 0/33 |
| Alinhamento espectral MFCC/DTW, janela exploratória de dez comandos | 20/20 | 0/10 | 0/31 |

O baralho amplo contém os 52 nomes oficiais e cinco nomes personalizados. O teste espectral priorizou seis oficiais e quatro personalizados. Os recibos identificam positivos por nome, negativas por categoria, procedência, transcrição, velocidade, resultado, hash PCM e tempos locais. Dez leituras públicas pt-BR do FLEURS, CC BY 4.0, foram reaproveitadas como negativas em todos os ensaios. A avaliação fonética inclui fala cotidiana, aproximações, parciais, repetições, narração, sinal com banda de TV, silêncio e ruído sintético. Os exemplos positivos continuam sintéticos e não dão cobertura humana por idade ou sotaque. Zero negativos aceitos nesta amostra não permite generalizar a taxa de falsos positivos.

Os testes de voz usaram Linux x86_64, Python 3.12, NumPy 2.5.5, ONNX Runtime 1.32.0, CPU com duas threads de inferência e Piper 1.5.0. A política seccomp foi sincronizada com as threads e bloqueou criação de socket, conexão e envios. Um controle AF_INET retornou EPERM. Essa prova é de execução local em Linux. A ausência de tentativa de tráfego com a rede disponível e a privacidade dinâmica do aplicativo Android seguem pendentes. O P95 do caminho fonético conjunto foi de 1.081 ms na primeira avaliação e 1.111 ms na avaliação ampliada. O P95 da prova espectral foi de 7,9 ms. O pico RSS do processo ampliado foi 1.360.400 KiB, incluindo o sintetizador. Esses tempos incluem a leitura do WAV e a avaliação local de candidatos e não representam medições de latência ou memória no Android.

## Reprodutibilidade

- O modelo [Wav2Vec2 XLSR-53 eSpeak CTC INT8](https://huggingface.co/Dayfob/wav2vec2-xlsr-53-espeak-cv-ft-onnx/tree/a1d9b48992586e2d6c5b31e27bd3124d2a90277d) deriva dos pesos Apache-2.0 da Meta. O ONNX tem 355.373.822 bytes e SHA-256 `ccc9099a2609c587bc0f37530bd4c3e090b8cdcdae51c9a8b0ea9cab0510609c`. O vocabulário original está pinado no script.
- As vozes Piper Cadu, Jeff e Faber vêm da [revisão a6a610ca](https://huggingface.co/rhasspy/piper-voices/tree/a6a610ca99eea18a5730d7db5b46ad129b80d5ac/pt/pt_BR). Os cartões declaram CC0 para as gravações das três vozes. Elas foram usadas para produzir PCM de laboratório. Os pesos e arquivos de configuração têm hashes nos recibos. A origem da base de Faber está identificada no cartão.
- Reutilizar a reconstrução do [corpus canônico](README.md) no subdiretório `pilot` de um diretório local `LAB`. Guardar ali os pesos e vocabulário Wav2Vec2 em `phonetic/model`, os pesos/config do Cadu em `piper`, do Jeff em `phonetic/jeff` e do Faber em `phonetic/faber`. Rodar `python3 scripts/evaluate_phonetic_voice.py --lab LAB`, acrescentando `--augment-pronunciations` para reservar Faber. Para avaliar os limiares por comando sem inferência, executar `python3 scripts/evaluate_phonetic_voice.py --score-receipt augmented-receipt.jsonl`. A prova espectral usa `python3 scripts/evaluate_spectral_voice.py --lab LAB`.
- [Arquivo integral de recibos](fonemas-evidencias.zip), SHA-256 `7386d4c33718bc2b54cc8e87bbb7d2ebb69685fa04623111225918fbc39e71c3`. O inventário SHA-256 dentro do ZIP identifica as saídas brutas e as fontes publicadas. O modelo, as gravações e o runtime são insumos locais da triagem.

## Adjudicação e revisão técnica assistida por IA

A revisão do diff e das saídas conclui pela preservação do experimento em staging. Seis verificações funcionais locais passaram, incluindo recusa de empate, desconhecido, ausência de separador CTC, colisão que afeta um só comando e rejeição de silêncio. As sete matrizes originais passaram na comparação de seus SHA-256. O resultado por comando foi reproduzido byte a byte sobre os recibos. O trabalho desta rodada altera apenas ferramentas e evidência de laboratório. O aplicativo de produção continua usando Android SpeechRecognizer on-device, com a proteção de contexto do candidato anterior. A instalação de um motor no aplicativo exige aprovação acústica e medição nativa.

**INT-039 e E2E-006 permanecem com evidência parcial.** Foram reaproveitadas as provas anteriores de recusa por contexto e de bloqueio fora do primeiro plano. O cenário acústico positivo no Android, a revogação durante captura, a fusão com voz e gesto, a rejeição de replay e interferência no fluxo Android, o armazenamento do provedor e o PCAP com microfone em uso permanecem sem prova nesta rodada. A compilação API 35, os 14 testes JVM de autoridade e os 12 gates do SHA cumulativo anterior conservam as origens registradas. As APIs 31/33/34/35 aguardam o próximo candidato apto. Nenhum workflow foi acionado pelo experimento.

A próxima prova precisa de amostras positivas humanas autorizadas e reservadas dos nomes, começando pelo contraste entre a pronúncia pretendida de Nox e as palavras nós e noz. O candidato deve distinguir o contraste com os limiares congelados e manter a calibração separada da avaliação, com positivos dos nomes oficiais e personalizados. Após atingir o limiar original e rejeitar os negativos críticos, o primeiro teste Android deve usar PCM, gesto e autoridade, com revogação e captura atribuída ao UID na API 35.
