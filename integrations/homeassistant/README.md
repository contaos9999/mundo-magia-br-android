# Laboratório Home Assistant

O workflow compila o APK de instrumentação e conecta o Android ao Home Assistant Core 2026.11.3 executado em contêiner isolado no runner. O núcleo oficial carrega duas luzes template com estados independentes. A chave de teste, o usuário e o certificado HTTPS são criados temporariamente. O fixture de identidade pertence exclusivamente a esse contêiner e não é necessário nas instalações residenciais.

O teste percorre a API real do Home Assistant com o adaptador Android. Verifica a listagem limitada à seleção do aplicativo, recusa de token e certificado inválidos, recusa por falta de autorização e leitura de estado separada após cada mudança. O recibo de CI associa a imagem usada, o checkout e o XML. As luzes template servem para verificar a integração de software. A atuação em dispositivos, firmwares e contas reais pertence à campanha física.

Em uso residencial, informe a origem HTTPS da sua instalação, usando o endereço da rede privada e certificado com identidade válida para aquele endereço. Autorize a operação com o PIN do responsável e uma credencial criada para essa instância. O cliente verifica o TLS do sistema. As chaves efêmeras do laboratório e a extensão `mmb_fixture` não entram no aplicativo de distribuição e não devem ser instaladas em instâncias reais. A lista consulta unicamente as entidades fornecidas à operação.

[API REST do Home Assistant](https://developers.home-assistant.io/docs/api/rest/) · [Autenticação](https://developers.home-assistant.io/docs/auth_api/)

Primeiro teste executado no run 46548855233, job 142306648997, API 35. A instrumentação executou um teste com sucesso. O job terminou com falha no post-run porque arquivos criados pelo usuário root do contêiner permaneceram no diretório temporário depois do teste. A limpeza passou a remover apenas o diretório criado para a execução. O próximo run deve comprovar o fluxo completo, inclusive o descarte.
