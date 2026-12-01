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

## Laboratório de SDK Android embarcado (incremento em 01/12/2026)

A revisão upstream v1.6.1.0 / 3bcdd56ba54fb88b2afb4bfef575014671df7aa7 foi consultada diretamente: .github/workflows/full-android.yaml usa a imagem oficial ghcr.io/project-chip/chip-build-android:200; docs/platforms/android/android_building.md indica NDK 28.2.13676358, SDK 34 e targets android-arm64-chip-tool e android-x64-chip-tool. O builder copia oito JARs e libCHIPController.so/libc++_shared.so. A imagem tem tag fixa upstream, mas ainda não foi fixada por digest; o build e suas dependências transitivas precisam revisão antes de distribuição.

Novo workflow matter-android-sdk.yml compila as bibliotecas reais para arm64-v8a e x86_64, confere o SHA upstream e hashes dos binários, compara conteúdo de classes Java entre ABIs, empacota no APK do Mundo Magia via propriedade opcional mmbMatterAndroidSdkDir, verifica bibliotecas no ZIP e executa carregamento JNI no emulador API35. Sem SDK restrito, Google Home ou serviço pago. Não distribui o APK demo e não comissiona usando credenciais de teste. O build padrão continua sem SDK até a rota opcional ser comprovada e completada. Aguardando execução: não afirmar que compilou, que JNI carregou, que fabric própria existe ou que RF-30/INT-110 passaram. Próximas etapas: adaptar AndroidChipPlatform com armazenamento protegido e ciclo de vida, parâmetros de controlador/fabric, certificados e attestation sem bypass, comissionamento e cluster real OnOff/LevelControl sob autoridade central, descoberta, remoção e laboratório virtual interoperável; inspeção de dependências/licenças e assinatura. Não tratar este smoke test como implementação funcional integral.

## SDK embarcado no Android

A compilação de laboratório com o SDK nativo abre uma fabric no próprio Android
mediante PIN e autorização de sessão. O aplicativo cria um identificador e uma
chave de proteção de identidade (IPK) aleatórios por instalação. O armazenamento
operacional do SDK usa AES-GCM com chave no Android Keystore, associa cada cifra
ao nome do registro e interrompe a operação diante de erro de autenticação ou
persistência. O aplicativo verifica a identidade comprimida da fabric ao abri-la.
Não existe exportação da chave no backup.

O SDK usa a revisão upstream fixada no workflow e registra o SHA-256 do patch
local. No código upstream desta revisão, o emissor operacional local usava a IPK
de teste ao entregar as credenciais ao dispositivo, mesmo com uma IPK privada
configurada no controlador. O patch encaminha a chave configurada ao emissor.
Os binários ARM64 e x86_64 usados no laboratório devem registrar a mesma revisão
e o mesmo patch.

A inicialização nativa usa um repositório de atestação que recusa raízes por
padrão. O painel ainda não habilita pareamento, descoberta operacional, atuação
sobre dispositivos ou remoção remota de fabric. Essas etapas exigem completar o
fluxo de atestação e exercitar o SDK com um dispositivo virtual antes da
campanha física. A opção de controlador CHIP Linux permanece disponível.

### Descoberta Android autorizada

A API Java upstream da revisão fixada expõe discoverCommissionableNodes/getDiscoveredDevice mas não StopCommissionableDiscovery, embora o método C++ exista. O patch versionado acrescenta a ponte JNI com StackLock e propagação de erro. A descoberta usa a fabric local, concessão MATTER_DISCOVER, Wi-Fi sem VPN, limite de cinco segundos, validação de campos e encerramento explícito; não apresenta IP, nomes, rotating ID ou pairing instruction. A falha de encerramento invalida novas operações do controlador neste processo. Os anúncios mDNS são não autenticados e não autorizam pareamento. O teste adicionado verifica recusa sem autorização, não prova descoberta material de um equipamento. Recompilar ambos ABIs, provar cancelamento e anúncio de luz Matter virtual, e implementar atestação/pareamento/leitura/controle/remover fabric antes de afirmar conclusão. A atestação permanece deny-all.

### Fonte de confiança PAA de produção (evidência, não autorização)

A revisão fixada do connectedhomeip contém credentials/fetch_paa_certs_from_dcl.py, que consulta o observador principal https://on.dcl.csa-iot.org/dcl/pki/root-certificates e certificados aprovados por subject/SKID. Novo coletor usa apenas esse host HTTPS, sem redirecionamento, paginação limitada, verificação DER/SKID/identidade/assinatura/CA/validade com X509 real e hashes de saída. O laboratório coleta artefato independente e não insere automaticamente raízes no aplicativo. Acesso direto ao endpoint não pôde ser confirmado na interação; primeiro job ainda precisa passar. Certificados sintéticos são exclusivamente fixtures e nunca entram na coleta real. A procedência é uma consulta ao observador HTTPS, não prova criptográfica do consenso DCL. Lista de revogação, chaves CD, atualização/frescor e atestação material ainda precisam de adjudicação. O delegate do controlador permanece deny-all; não autoriza commissioning, não usa TestNet nem faz fallback silencioso a raízes demo.

### Revogação: validação criptográfica conservadora

O gerador upstream credentials/generate_revocation_set.py (revisão fixada) registra TODO na etapa 8, validação RFC 5280 §6.3. Não usar sua saída isolada como prova de revogação. Novo coletor guarda metadados de pontos DCL de produção com hashes e paginação; não segue URLs de terceiros. Novo validador independente verifica CRL direta DER, assinatura ECDSA P-256/SHA256, AKID, issuer, validade do emissor, uso cRLSign, janela temporal, número de CRL e extensão de distribuição quando presente; rejeita CRL delta, indireta/restrita e entradas não suportadas. Testes geram X509/CRL reais com chave sintética, recusa assinatura errada, expirado, AKID divergente e delta. O resultado é evidência parcial: associação ao ponto DCL, cadeia até PAA aprovada, digest/size, escopo RFC5280, CRLs delegadas, atualizações e consulta de serial DAC/PAI na atestação continuam pendentes. Não usa ausência de registro como autorização; delegate permanece deny-all.
