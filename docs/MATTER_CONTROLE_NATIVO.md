# Matter: decisão de integração e requisitos não satisfeitos

O fluxo Android existente usa play-services-home Commissioning API para a fabric local Android, com PIN e consentimento. RESULT_OK não fornece por si só autoridade para ler ou controlar clusters pelo app.

Rotas técnicas verificadas:
1. Google Home APIs Android: SDK atual requer login no portal de desenvolvedores e download das bibliotecas locais; OAuth do aplicativo (package e certificado) e autorização de estrutura pelo usuário; hub compatível e Thread Border Router quando necessário. Não é uma dependência Maven pública padrão. Não inventar artefato nem obter credenciais sem autorização.
2. connectedhomeip: controlador CHIP Android pode ser compilado de revisão pinada com JNI e bibliotecas por ABI. Produção exige gestão segura de fabric (NOC, certificados operacionais, attestation, chave e remoção de nós), descoberta e clusters OnOff/LevelControl, política central e readback. O app de demonstração Google foi arquivado e seu demo fabric não constitui segurança de produção. Não usar credenciais de demonstração nem ignorar attestation.

Requisitos RF-30-01/02 e INT-110 continuam parcialmente atendidos via Matter vinculado no HA e comissionamento Android. O controle nativo direto ainda requer implementação real com uma das rotas acima; não simular PASS. Campanha única inclui comissionamento, descoberta, estado, on/off, nível se suportado, revogação, perda de hub/Thread e continuidade offline.

Referências:
- https://developers.home.google.com/apis/android/sdk
- https://developers.home.google.com/apis/android/oauth
- https://developers.home.google.com/apis/android/permissions
- https://github.com/project-chip/connectedhomeip/blob/master/docs/platforms/android/android_building.md
- https://github.com/google-home/sample-apps-for-matter-android

## Implementação SDK opcional
Foi adicionado o source set app/src/homeSdk, com factory do Home SDK 17.1.0, registro de autorização, descoberta de tipos de iluminação, leitura e comandos explícitos on/off e level quando suportados. O build padrão usa source set noHomeSdk, não simula o provedor. Para compilar a variante, obtenha o repositório Maven do SDK pelo portal oficial autenticado e execute `gradle -PmmbHomeSdkRepo=/caminho/repositorio :app:assembleDebug :app:lintDebug :app:assembleDebugAndroidTest`. Configure OAuth para package e certificado efetivos; não faça upload do SDK restrito ao repo público. A variante SDK ainda não foi compilada ou homologada neste ambiente. O Google Home pode usar hub/nuvem e abstrai Matter e cloud-to-cloud; não equivale a fabric própria, nem garante transporte Matter. Rota CHIP própria continua pendente. Referências: https://developers.home.google.com/apis/android/device/control e https://github.com/google-home/google-home-api-sample-app-android .

## Rota independente Linux implementada experimentalmente
Código em integrations/matter, painel IndependentMatterPanel e workflow matter-native.yml. Controlador nativo CHIP v1.4.2.0 SHA 06523c22640ceb8b89f9a11ff2325a4481a178a3, host Linux com fabric própria, allowlist de lâmpadas, TLS, chave por operação, reserva durável, leitura, on/off e nível com readback. O workflow tenta construir e comissionar dispositivo virtual Linux nativo; não afirmar PASS até execução. Não equivale a controlador JNI no celular nem homologação comercial. Comissionamento/attestation de produção, infraestrutura e controle físico continuam dependentes do responsável. Ver README específico.

Despacho físico independente: pré-verificação e leitura ocorrem em prepare, sem ação; set exige lease efêmero de cinco segundos vinculado à operação, token, configuração e ID, consumido uma vez e protegido por ledger persistente. Cancelamento local antes de set impede novo envio pelo app; ação já despachada não pode ser desfeita por cancelamento, revogação também deve ocorrer no controlador. Não habilitar rotinas automáticas.

A API oficial de releases do connectedhomeip aponta a v1.6.1.0, commit `3bcdd56ba54fb88b2afb4bfef575014671df7aa7`, com mudanças no comissionamento, atualização de raízes PAA e mudanças de mDNS no Linux. A revisão v1.4.2.0 segue fixada no laboratório que comprovou descoberta e readback. A atualização precisa repetir comissionamento, descoberta e todos os testes de readback e revogação com o binário candidato antes de adoção. A compatibilidade do parser de saída e a migração da fabric existente requerem verificação. Para Android embarcado, o SDK upstream fornece build JNI, mas o projeto atual não empacota essas bibliotecas nem gerencia os certificados operacionais da fabric no celular. [Notas upstream](https://github.com/project-chip/connectedhomeip/releases/tag/v1.6.1.0).

O laboratório compara as duas revisões fixadas num mesmo workflow. A v1.6.1.0 roda com uma fabric de laboratório nova, em Ubuntu 24.04, e deve provar o mesmo comportamento HTTPS e Matter antes de qualquer promoção. O serviço de produção conserva a revisão anterior durante a comparação. Cenas Matter independentes usam a autorização central, um despacho manual com PIN, lease de uso único, checagem por dispositivo e leitura após o comando. Credenciais não entram na definição salva.

A primeira compilação comparativa da v1.6.1.0, run 46547569474, job 142302243750, chegou à compilação do OpenThread Commissioner e parou porque o runner não tinha o cabeçalho `event2/event.h`. O laboratório passou a instalar `libevent-dev` e verificar sua presença antes de compilar. A promoção continua condicionada à comparação material.
