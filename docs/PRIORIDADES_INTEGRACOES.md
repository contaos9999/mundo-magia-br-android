# Prioridades de compatibilidade residencial

Escopo de produto: Samsung Smart TV, LG webOS, Android/Google TV, iluminação Philips Hue e lâmpadas, Home Assistant, tomadas, climatização e integração Alexa/Echo. Não armazenar inventário residencial identificável, IPs, modelos privados ou credenciais no repositório público.

1. Iluminação HA/Matter/Hue: cena persistente e voz com PIN, precedência de confirmação, readback e revogação. Hue direto requer pin de certificado.
2. TV: capacidades e registro HA existentes; adaptadores nativos precisam pareamento/autenticação local e confirmação por modelo. Não confundir receptor de jogo com controle remoto.
3. Tomadas: primeiro descoberta/estado; energização bloqueada até classificação explícita da carga, sem equipamentos de risco.
4. Climatização: primeiro leitura e validação da faixa, sem ligar/desligar automaticamente até política específica e capacidade comprovada.
5. Alexa/Echo: avaliar integração oficial; não usar endpoints privados, serviços pagos ou credenciais de conta Amazon. Sem alegar suporte nativo a rotinas até prova.
6. Agendamento: autorização específica por cena e validade, revogação, armazenamento cifrado de credenciais, execução local sem prometer horário exato; nenhuma recuperação automática de autorização após reinício sem política comprovada.

Modelos e firmwares não especificados: confirmar exclusivamente na campanha final, sem bloquear a implementação de contratos e fixtures.
