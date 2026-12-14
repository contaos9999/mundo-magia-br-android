# Roteiro físico F02 (após CI aprovado)
1. Carregar a varinha e a caixa. Fechar outros aplicativos conectados a elas. Usar Android 12+, Bluetooth ativo e sem internet (modo avião + reativação do Bluetooth).
2. Instalar o APK de depuração gerado pelo workflow do HEAD aprovado; conferir a origem. Não instalar cópias de terceiros.
3. Buscar dispositivos; selecionar apenas a própria varinha. Conferir descoberta GATT e identificação de tipo. Confirmar propriedade e habilitar notificações.
4. Ler bateria; consultar firmware. Registrar apenas informações necessárias: modelo, versão Android, firmware, bateria, UUIDs públicos, resultado. Não publicar MAC, serial, gravações de voz ou dados pessoais.
5. Tocar os quatro contatos, soltar e observar máscara; conjurar um gesto nativo. Iniciar IMU, mover suavemente, confirmar amostras distintas, parar IMU antes de desconectar. Não assumir reconhecimento do catálogo completo.
6. Testar LED breve e uma vibração; observar efeito e seu encerramento. Usar Apagar LEDs se necessário; se persistir, interromper testes. Não repetir automaticamente.
7. Desconectar e conectar novamente; verificar reset de estados, ausência de replay e bloqueio sem nova autorização.
8. Repetir separadamente com a caixa: bateria, firmware, tampa, presença da varinha e USB; testar LED. Não enviar IMU ou vibração.
9. Registrar cada resultado como PASS observado, FAIL ou NÃO EXECUTADO. Um envio BLE bem-sucedido não comprova efeito físico.
10. Roteiro não certifica a V0.1 inteira: calibração, corpus, política parental, reconexão, persistência, regressões e demais requisitos da matriz continuam obrigatórios.
