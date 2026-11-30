# F04 — núcleo local e segurança
- PIN: seis dígitos, PBKDF2 com sal aleatório e HMAC Android Keystore, contador persistente, bloqueio após cinco falhas; instalação inicial sob responsabilidade do titular. Não armazena PIN bruto. Verificação real do Keystore exige Android. A limpeza de dados do sistema remove a configuração, portanto não é controle parental inviolável.
- Política central LabSecurity em todas operações GATT autorizadas: token de conexão, expiração em cinco minutos, bloqueio de automação/volume, limite de efeitos, sem autorização de origem simulada. Revogação impede novos envios; não confirma cessação de efeito em trânsito.
- Recuperação BLE: reconexão explícita após falhas de link/descoberta, sem replay, sem persistir endereço. Outros cenários físicos pendentes.
- Calibração: média da gravidade, viés, intervalo e estabilidade; seis trajetórias sintéticas com rejeição de baixa confiança e toque incompleto. Sem inferir timing IMU físico.
- Room v2: profiles e practice_attempts, migração explícita 1→2 sem fallback destrutivo; teste instrumentado preparado e compilação do APK de testes no CI. Execução instrumentada ainda não comprovada. Preferências DataStore preservadas.
- Os 30 testes físicos estão pendentes por decisão do titular. A V0.1 não está certificada. Desenvolvimento de V1.0 isolado em branch descendente.
