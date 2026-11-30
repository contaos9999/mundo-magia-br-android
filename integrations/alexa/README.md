# Alexa Smart Home v3 — contrato executável não publicado

Handler independente de infraestrutura, limitado à exposição de luz não crítica previamente autorizada pelo responsável. Implementa Discovery, ReportState, PowerController TurnOn/TurnOff, erro, escopo por usuário, reserva antes do envio e readback. A interface LightService é obrigatória: autenticação OAuth real, lista autorizada, reserva transacional persistente e integração material com a luz devem ser implementadas e implantadas. Fixtures não são provedor. Sem provedor, falha fechada. Não controla arbitrariamente um Echo existente.

Para ativar: proprietário cria projeto Smart Home no console oficial, define OAuth 2.0 Authorization Code e serviço seguro, vincula identidade do cliente, configura endpoint Lambda da skill, valida tokens e escopo em cada diretiva, vincula apenas luzes próprias e valida as respostas reais. Não ativar Send Alexa Events até implementar AcceptGrant. Não registrar ou implantar com cobrança sem autorização. Não guardar tokens, IDs de conta ou credenciais no repositório público.

Referências:
- https://developer.amazon.com/docs/alexaplus/account-linking/account-linking-for-sh-and-other
- https://developer.amazon.com/docs/alexaplus/smarthome/create-smart-home-addon
- https://developer.amazon.com/en-US/docs/alexa/device-apis/alexa-powercontroller.html
