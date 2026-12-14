# F02 — protocolo BLE experimental

> A revisão Gesture First de 06/12/2026 está em [Gesture First](GESTURE_FIRST.md). Este documento preserva os critérios e registros da baseline 1.2.

Escopo: conexão Android direta ao serviço específico do dispositivo, identificação separada de varinha e caixa, telemetria de bateria, firmware, toque, feitiço nativo, amostras IMU e estados de tampa/presença/USB. Decoder com limites e rejeição de pacotes inválidos. Comandos de laboratório limitados, explícitos, sem automação doméstica, sem alteração de firmware, pareamento proprietário, calibração persistente ou desbloqueio de fábrica. Uma leitura de feitiço nativo não comprova reconhecimento do catálogo completo.

Referências de fatos de protocolo (MIT, copyright 2025 eigger):
- https://github.com/eigger/hass-magic-caster-wand/blob/master/custom_components/magic_caster_wand/mcw_ble/mcw.py (blob 31f3a16997904c14462ab1e17584da4995f2ec1e)
- https://github.com/eigger/hass-magic-caster-wand/blob/master/custom_components/magic_caster_wand/mcb_ble/mcb.py (blob 7baf694bd0d2a1444cd9bd53126692e942df1e0b)
- https://github.com/eigger/hass-magic-caster-wand/blob/master/custom_components/magic_caster_wand/common_ble/macros.py (blob abc7057f8d6d5cb6cfad2fe391d9473480c0f6e1)
- https://github.com/eigger/hass-magic-caster-wand/blob/master/LICENSE (blob 78ef03315a11fb7528af3cc6d219f99283d888db)
- https://github.com/TeamRECaster/magic-caster-ble (MIT, referência complementar)
Implementação Kotlin própria, sem incorporar o modelo de reconhecimento ou conteúdo comercial. Aviso MIT preservado em THIRD_PARTY/eigger-LICENSE.txt.

Critérios reais: varinha e caixa selecionadas separadamente; serviço e características corretas; confirmação de inscrição CCCD, bateria quando disponível; toque e movimento observados; efeito LED curto e uma vibração observados fisicamente; caixa não aceita IMU/vibração; ausência de reenvio em reconexão; revogação de permissões e desconexão. Em caso de timeout, interromper e reconectar. Testes de fixtures não substituem hardware. Não certificar V0.1 sem completar a matriz original.
