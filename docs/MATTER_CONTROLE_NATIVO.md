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
