# Gesture First

O titular autorizou a mudança em 06/12/2026. O movimento identifica o encantamento. Falar é opcional. O catálogo, o modo Aprendiz e a narração continuam em português brasileiro. O modo Bruxo Avançado permite combinar movimentos sem seguir uma guia na tela.

## Caminho da identificação

| Origem | Aquisição e reconhecimento | Limite do resultado |
| --- | --- | --- |
| Tela | Trajetória com timestamps monotônicos, detector existente de seis formas e finalização explícita | Resposta de jogo, treino ou efeito local |
| Varinha | BLE GATT, quatro contatos, captura IMU indexada, calibração do vínculo e classificador de exemplos do perfil | Identificação local; intenção oficial elegível para confirmação de uma cena previamente salva |
| Áudio | Gravação local ou voz PT-BR sem rede, com controles de perfil e limite parental | Narração, instrução e feedback |
| Alternativa acessível | Seleção explícita no treino ou jogo | Resultado virtual identificado como escolha |
| Cena residencial | Seleção e confirmação explícitas, PIN, janela, destino, escopo e revogação pelos controles existentes | Efeito residencial autorizado pela integração |

O catálogo editorial versão 1 preserva os 52 IDs. Seis entradas têm um movimento e as demais têm três. Um prefixo só acrescenta movimento à tentativa. A finalização é explícita e consome a tentativa, inclusive quando rejeitada. Perfis pessoais usam duas formas distintas e conservam o registro original, as regras de conflito e a validação de cadastro. O modo pessoal tem vocabulário próprio. Uma tentativa iniciada na tela só aceita trajetória simulada. A varinha usa o caminho separado de captura física.

A sessão de identificação preserva o contexto original da autoridade central e encerra em até 30 segundos, com até seis segundos de intervalo entre movimentos. Receber um resultado local não concede permissão de efeito externo. O laboratório da varinha usa o perfil ativo do aplicativo, o vínculo da varinha, a conexão corrente, a assinatura GATT, o modelo e a calibração. O protocolo documentado oferece quatro contatos; a finalização da cadeia ocorre na interface. A taxa física é estimada pela calibração. Os movimentos são editoriais e sua repetibilidade física depende de evidência material.

## Ponte IMU → cena residencial

A seleção da cena ocorre no próprio painel da varinha, sem navegar para outra seção. Apenas uma intenção oficial produzida pela sequência IMU vinculada ao grant CASTER_LAB atual é elegível. A intenção não é uma autorização: expira após 15 s, não pode ser serializada ou reutilizada e é descartada em nova tentativa, mudança de vínculo, modelo, perfil ou revogação. A cena deve ser previamente salva e ser compatível com o feitiço; a definição e o vínculo persistidos são relidos após a verificação de PIN.

A transferência é uma substituição atômica do único grant CASTER_LAB por RESIDENTIAL_SCENE, no contexto original, com destino derivado da cena confirmada e expiração limitada. O grant BLE anterior não pode despachar, e o campo de observador do novo grant fica disponível para o transporte existente. O fence da conexão GATT invalida tanto o grant antigo quanto seu sucessor em perda da conexão; a decisão central consulta o fence. Aquisição/stop IMU pendentes impedem a transferência, e a conclusão do envio GATT não certifica a parada física do firmware. Requisições já admitidas podem estar em trânsito: não afirmar reversão do efeito.

Rotas HTTP(S) existentes usam HomeRequestGate e execução residencial de uso único. A rota Matter nativa (somente APK com SDK verificado) usa NativeMatterSceneAdmission para a mesma cena consumida, no contexto original. O patch da revisão upstream posiciona a admissão no C++ depois de StackLock, imediatamente antes de GetConnectedDevice, SendRequest e SendCommandRequest, sob o monitor da autoridade central. O guard requer ABI nativa versão 1 antes de executar o Runnable, escopo thread-local e remoção no finally. Nenhuma espera de resposta ou liberação de ponteiro ocorre sob o monitor. O SDK pode entregar callbacks síncronos, restritos a resultados/leases; a operação de luz permanece exclusiva até liberação do ponteiro. Uma escrita por destino é consumida mesmo se a resposta for incerta. O fence de perda BLE é invalidado no mesmo monitor. Não se presume cancelamento de envio nativo já admitido. A validação material JNI permanece pendente de compilação e teste do novo patch. Feitiços pessoais permanecem locais, conforme a associação opcional pendente INT-122. Não há ampliação da lista SceneSpellPolicy nem nova permissão. Não há evidência de identidade criptográfica da varinha ou de proteção contra replay bruto do rádio sem hardware. A fixture Android usa captura IMU sintética e TLS local real; não equivale à homologação física.

## Rastreabilidade e aceite

A auditoria da baseline continua verificando os sete originais e sua estrutura. A revisão incremental `matrizes/gesture-first-1/` registra alterações por ID e mantém os originais como fonte integral. A autorização não concede aceite a evidências acústicas históricas.

| Referência | Aceite revisado e limite atual |
| --- | --- |
| INT-039 | Contexto original, versão, perfil e revogação validados. Manifesto sem microfone. A reprodução de áudio não atua como entrada. Adjudicar com testes JVM, manifesto empacotado e instrumentação Android. |
| E2E-006 | Gesto válido e autorizado funciona sem voz; voz, TV, reprodução didática, gesto parcial, desconhecido, inválido ou revogado ficam sem efeito. Adjudicar separadamente a jornada virtual, o áudio efetivamente reproduzido e a separação do efeito residencial. |
| RNF-03, RNF-04, RNF-05 | Manter macro recall ≥95%, falsos positivos ≤1%, zero comando fora de sessão e P95 até 300 ms no alvo aplicável. Resultados de trajetórias geradas só descrevem os respectivos casos de teste. |
| RF-10-01, INT-027, INT-122 | Conservar as confirmações e verificações de destino. A ponte experimental vincula o reconhecimento oficial à conexão BLE, perfil, modelo e contexto original; exige destino previamente salvo, PIN, confirmação e regressão das integrações. A associação personalizada e o desempenho físico continuam pendentes. Não ampliar o escopo de uma autorização local. |
| RNF-07, RNF-08 | Verificar offline e idioma em execução Android. Modelo acústico ou pacote de fala não participa da decisão gestual. |

A versão histórica de `VoiceCandidate`, os pilotos e a adjudicação anterior ficam no histórico. `SpeechPrompt` e as preferências de áudio são saídas. As chaves de preferência e a estrutura de armazenamento pessoal continuam legíveis. `ProtectedSessionAuthority` e a forma de `SecurityContext` permanecem com a política original.

## Campanha

Retomar com instrumentação direcionada em Android 35, inclusive a reprodução local e a interação contínua do aplicativo. Após aprovação, cobrir as demais APIs previstas e os gates cumulativos aplicáveis. A campanha física consolidada precisa de usuários e faixas etárias variados, cadastro e avaliação independentes por perfil, seis gestos básicos, sequências compostas, movimentos cotidianos e incompletos, mudança de velocidade, interferência, calibração, reconexão, revogação e prova de destino único. Registrar matriz de confusão, falsos positivos e negativos por classe, P95, consumo de memória, configuração de firmware e limites dos dispositivos.
