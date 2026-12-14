# Alexa Smart Home v3 — contrato executável não publicado

Handler independente de infraestrutura, limitado à exposição de luz não crítica previamente autorizada pelo responsável. Implementa Discovery, ReportState, PowerController TurnOn/TurnOff, erro, escopo por usuário, reserva antes do envio e readback. A interface LightService é obrigatória: autenticação OAuth real, lista autorizada, reserva transacional persistente e integração material com a luz devem ser implementadas e implantadas. Fixtures não são provedor. Sem provedor, falha fechada. Não controla arbitrariamente um Echo existente.

Para ativar: proprietário cria projeto Smart Home no console oficial, define OAuth 2.0 Authorization Code e serviço seguro, vincula identidade do cliente, configura endpoint Lambda da skill, valida tokens e escopo em cada diretiva, vincula apenas luzes próprias e valida as respostas reais. Não ativar Send Alexa Events até implementar AcceptGrant. Não registrar ou implantar com cobrança sem autorização. Não guardar tokens, IDs de conta ou credenciais no repositório público.

Referências:
- https://developer.amazon.com/docs/alexaplus/account-linking/account-linking-for-sh-and-other
- https://developer.amazon.com/docs/alexaplus/smarthome/create-smart-home-addon
- https://developer.amazon.com/en-US/docs/alexa/device-apis/alexa-powercontroller.html

## Provedor implementado (não implantado)
`ha_service.py` implementa o transporte HTTPS real do Home Assistant, introspecção OAuth RFC 7662 por endpoint previamente configurado, validação de emissor/audiência/expiração/escopo mmb:lights e subject, allowlist de entidades light por subject, reserva SQLite transacional persistente (sem remoção automática) e revalidação antes de cada leitura/escrita. A configuração deve ser um arquivo 0600 em diretório privado; o banco deve residir em diretório 0700. O serviço exige introspecção com iss, aud, exp, sub, scope e active; não aceita um token HA como token Alexa.
O operador precisa fornecer um servidor OAuth já autorizado, configurar credenciais/allowlist e disponibilizar um endpoint Lambda autorizado com rota segura para o provedor (HA normalmente é privado). Não exponha HA ou secrets publicamente. A integração usa HTTPS verificado, sem proxy ou redirect; não disponibiliza um endpoint HTTP público nem cria conta, skill ou servidor. Testes de protocolo com fixture e reserva SQLite real, não homologação de dispositivo. A função handle_configured aceita evento e caminhos privados de configuração/ledger; não aponte uma Lambda efêmera para SQLite sem volume durável e exclusão concorrente.

O ponto de entrada `lambda_function.lambda_handler` lê somente os caminhos `MMB_ALEXA_CONFIG_PATH` e `MMB_ALEXA_LEDGER_PATH`, que devem apontar para armazenamento privado autorizado e durável. O laboratório HA também executa `https_lab.py`, com chamadas HTTPS do adaptador para o núcleo oficial Home Assistant e um emissor de credenciais exclusivo de teste. A prova cobre descoberta, leitura, controle e recusa sem replay após nova invocação. Não executa vinculação na Amazon nem instala uma skill.
