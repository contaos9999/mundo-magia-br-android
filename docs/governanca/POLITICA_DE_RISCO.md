# Política de liberação proporcional ao risco

**Situação:** aprovada pelo titular em 26/12/2026 e **canônica**: o fluxo está na `main` e a proteção do ramo exige o check `gate`.

## 1. Determinação do titular

Ficam extintas, para as próximas alterações, a certificação privada e a assinatura offline.

| Nível | Exigências |
|---|---|
| Baixo e médio risco | compilação, testes automáticos e aprovação do titular |
| Alto risco | as anteriores, mais emuladores |

## 2. Classificação

A classificação é automática, por `scripts/risk_tier.py`, a partir dos arquivos alterados. Só é baixo ou médio risco o que estiver na lista expressa do script. **Qualquer arquivo fora dela é alto risco**, inclusive os de CI, dependências, manifesto, PIN, Bluetooth, varinha, casa conectada, TV, chaves e a própria classificação.

## 3. Aprovação

A aprovação é a integração do pull request pelo titular, depois de o check `gate` ficar verde.

## 4. O que permanece

- Assinatura do APK pelo Android.
- Mídia privada e chaves fora do repositório público.
- Varredura de segredos e análise de segurança.
- Proteção da `main`: sem exclusão e sem reescrita de histórico.
- Evidências e recibos anteriores preservados como histórico.

## 5. O que se perde

Nenhuma alteração nova terá prova certificada de que o APK com a mídia privada foi testado. A conferência dessa mídia passa a ser feita no aparelho.

## 6. Reversão

Restaurar os checks `build`, `android-instrumented (31)` e `android-instrumented (35)` na regra da `main` e reverter o commit que ativar o fluxo novo.

## 7. Dependências de compilação

- No CI, o Gradle baixa primeiro do espelho do Maven Central mantido pelo Google (`scripts/maven-mirror.init.gradle`); os repositórios do projeto ficam como reserva.
- Cada dependência é conferida por SHA-256 em `gradle/verification-metadata.xml`. As impressões digitais registram o que foi baixado em 26/12/2026; não são uma auditoria das bibliotecas.
- Ao atualizar uma dependência, atualizar o arquivo no mesmo pull request: `gradle --write-verification-metadata sha256 <tarefas do gate>`. Em seguida, rodar `python3 scripts/complete_dependency_checksums.py`: ele completa as fichas de versões intermediárias, que o Gradle só lê em algumas ordens de consulta.
- O arquivo foi gerado em Linux. Compilar em outro sistema pode pedir entradas adicionais.


Alguns arquivos têm cópias diferentes em repositórios oficiais diferentes. Grupos publicados pelo Google vêm sempre do Google (o espelho do Central não é consultado para eles). Os descritores de plugin do Kotlin diferem entre o Maven Central e o portal de plugins do Gradle: ao atualizar a versão do Kotlin, registre as duas somas (`also-trust`) e compile uma vez sem o espelho.