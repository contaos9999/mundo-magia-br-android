# Gesture First

O titular autorizou a mudança em 06/12/2026. O movimento identifica o encantamento. Falar é opcional. O catálogo, o modo Aprendiz e a narração continuam em português brasileiro. O modo Bruxo Avançado permite combinar movimentos sem seguir uma guia na tela.

## Caminho da identificação

| Origem | Aquisição e reconhecimento | Limite do resultado |
| --- | --- | --- |
| Tela | Trajetória com timestamps monotônicos, detector existente de seis formas e finalização explícita | Resposta de jogo, treino ou efeito local |
| Varinha | BLE GATT, quatro contatos, captura IMU indexada, calibração do vínculo e classificador de exemplos do perfil | Identificação local em diagnóstico |
| Áudio | Gravação local ou voz PT-BR sem rede, com controles de perfil e limite parental | Narração, instrução e feedback |
| Alternativa acessível | Seleção explícita no treino ou jogo | Resultado virtual identificado como escolha |
| Cena residencial | Seleção e confirmação explícitas, PIN, janela, destino, escopo e revogação pelos controles existentes | Efeito residencial autorizado pela integração |

O catálogo editorial versão 1 preserva os 52 IDs. Seis entradas têm um movimento e as demais têm três. Um prefixo só acrescenta movimento à tentativa. A finalização é explícita e consome a tentativa, inclusive quando rejeitada. Perfis pessoais usam duas formas distintas e conservam o registro original, as regras de conflito e a validação de cadastro. O modo pessoal tem vocabulário próprio. Uma tentativa iniciada na tela só aceita trajetória simulada. A varinha usa o caminho separado de captura física.

A sessão de identificação preserva o contexto original da autoridade central e encerra em até 30 segundos, com até seis segundos de intervalo entre movimentos. Receber um resultado local não concede permissão de efeito externo. O laboratório da varinha usa o perfil ativo do aplicativo, o vínculo da varinha, a conexão corrente, a assinatura GATT, o modelo e a calibração. O protocolo documentado oferece quatro contatos; a finalização da cadeia ocorre na interface. A taxa física é estimada pela calibração. Os movimentos são editoriais e sua repetibilidade física depende de evidência material.

## Rastreabilidade e aceite

A auditoria da baseline continua verificando os sete originais e sua estrutura. A revisão incremental `matrizes/gesture-first-1/` registra alterações por ID e mantém os originais como fonte integral. A autorização não concede aceite a evidências acústicas históricas.

| Referência | Aceite revisado e limite atual |
| --- | --- |
| INT-039 | Contexto original, versão, perfil e revogação validados. Manifesto sem microfone. A reprodução de áudio não atua como entrada. Adjudicar com testes JVM, manifesto empacotado e instrumentação Android. |
| E2E-006 | Gesto válido e autorizado funciona sem voz; voz, TV, reprodução didática, gesto parcial, desconhecido, inválido ou revogado ficam sem efeito. Adjudicar separadamente a jornada virtual, o áudio efetivamente reproduzido e a separação do efeito residencial. |
| RNF-03, RNF-04, RNF-05 | Manter macro recall ≥95%, falsos positivos ≤1%, zero comando fora de sessão e P95 até 300 ms no alvo aplicável. Resultados de trajetórias geradas só descrevem os respectivos casos de teste. |
| RF-10-01, INT-027, INT-122 | Conservar as confirmações e verificações de destino. A futura associação física depende de uma ponte protegida entre vínculo BLE, contexto, intenção e destino, com uso único, confirmação e regressão das integrações. Não ampliar o escopo de uma autorização local. |
| RNF-07, RNF-08 | Verificar offline e idioma em execução Android. Modelo acústico ou pacote de fala não participa da decisão gestual. |

A versão histórica de `VoiceCandidate`, os pilotos e a adjudicação anterior ficam no histórico. `SpeechPrompt` e as preferências de áudio são saídas. As chaves de preferência e a estrutura de armazenamento pessoal continuam legíveis. `ProtectedSessionAuthority` e a forma de `SecurityContext` permanecem com a política original.

## Campanha

Retomar com instrumentação direcionada em Android 35, inclusive a reprodução local e a interação contínua do aplicativo. Após aprovação, cobrir as demais APIs previstas e os gates cumulativos aplicáveis. A campanha física consolidada precisa de usuários e faixas etárias variados, cadastro e avaliação independentes por perfil, seis gestos básicos, sequências compostas, movimentos cotidianos e incompletos, mudança de velocidade, interferência, calibração, reconexão, revogação e prova de destino único. Registrar matriz de confusão, falsos positivos e negativos por classe, P95, consumo de memória, configuração de firmware e limites dos dispositivos.
