# Prova virtual Matter da Fase 02

## Evidência composta do INT-093

O candidato `039875b4ccdcdb4332b581212f8e41cf26d30141` reúne a prova do aplicativo Android com o SDK Matter embarcado e a prova histórica do comissionamento de uma lâmpada de software. Cada resultado mantém o checkout que o produziu.

| Prova | Candidato e checkout | Recibo |
| --- | --- | --- |
| Android API 35 com o SDK nativo. JNI, autorização de fabric, descoberta, recusa de provisionamento BLE e cena sem fallback. | Candidato `04e636910bb346ac7a50378a46be31fd17a60aae`. Checkout `4c7f4e70589b5473586364c662f6dda24e62c386`. | [Run 47558225450](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/47558225450), cinco métodos PASS. Artefato 15948114816, SHA-256 `c9cae84f759474c042751d0a40e2d2cc38940971ec4224aa4eac1bb40e8fe6f5`. |
| Lâmpada virtual. Pareamento, atestação, leitura, controle e remoção. | Candidato histórico `813e50e369d2aa6a01257ee56cb5fa0e593aeceb`. | [Run 47415755629](https://github.com/contaos9999/mundo-magia-br-android/actions/runs/47415755629), XML PASS do método `NativeMatterVirtualInteropTest#commissionReadControlAndRemoveActualSoftwareLight`. Artefato 15889111707, SHA-256 `051b4c4b2357ee642060e6e97820e72dfba876d7cd32350b61b14c486834eb06`. |

Os ZIPs foram conferidos por SHA-256 e os resultados por classe e método. O laboratório Android restaurou os pacotes ARM64 e x86_64 do run 47235425432 por identificador, produtor e digest, antes de compilar o aplicativo candidato. O teste de lâmpada virtual usa uma fixture local com PASE, CASE e atestação nativa. Sua resolução virtual do endereço não comprova descoberta por mDNS nem transmissão pelo rádio BLE. O teste de recusa BLE comprova que uma operação sem autorização não alcança o envio nativo.

## Equivalência dos arquivos da jornada virtual

Os arquivos abaixo têm o mesmo Git blob no produtor histórico `813e50e` e no candidato `039875b`. A igualdade identifica o trecho reaproveitável, preservando a origem de cada resultado e o escopo dos ensaios.

| Arquivo | Git blob em ambos |
| --- | --- |
| `app/build.gradle.kts` | `642b7d51bdf2f7a9e362781782dcfabe9d6dc095` |
| `app/src/matterInteropAndroidTest/java/br/com/mundomagia/app/NativeMatterVirtualInteropTest.kt` | `a731aca03bfe4771976366c8e41ccace268e4144` |
| `app/src/matterSdk/java/br/com/mundomagia/app/EmbeddedMatterFabric.kt` | `f9890acd694b6d4e3863d7a30d60630aa04e6aaf` |
| `app/src/matterSdk/java/br/com/mundomagia/app/EmbeddedMatterSdkProbe.kt` | `94b0c2e3b4778a6eff1f7807da975069cfc5a9da` |
| `app/src/matterSdk/java/br/com/mundomagia/app/MatterFabricStorage.kt` | `7ab63d0815c7987476ed5b281a3863cfd2f2764e` |
| `app/src/matterSdk/java/br/com/mundomagia/app/MatterProductionTrust.kt` | `881c10e43c7717601e1f8e6190f3a1e4c9680c0e` |
| `app/src/matterSdk/java/br/com/mundomagia/app/NativeMatterLight.kt` | `739d385544b4655f80fa42b89efa6bc9e3cefa7f` |
| `core/domain/src/main/kotlin/br/com/mundomagia/domain/DirectMatterCrl.kt` | `4e4791de74ab805ff4ddea22133be7ab3911f170` |
| `core/domain/src/main/kotlin/br/com/mundomagia/domain/IndirectMatterCrl.kt` | `4454e85f659102af6a1947fa94bc74b0eddef08e` |
| `core/domain/src/main/kotlin/br/com/mundomagia/domain/MatterChainEvidence.kt` | `7e67731751f45fb2ad5450a9a64f87680e4f0212` |
| `core/domain/src/main/kotlin/br/com/mundomagia/domain/MatterCrlPointIdentity.kt` | `0dfefef79212530d8ee0ca27809493a561632d97` |
| `core/domain/src/main/kotlin/br/com/mundomagia/domain/MatterTrustWindow.kt` | `69ff8081767387c0c5df64a2ef053509f5e8a657` |
| `integrations/matter/android/commissioning-ipk.patch` | `2d622948ce6078eabb5d97e1281681bd4b5abc98` |
| `scripts/build_matter_virtual_android_sdk.sh` | `ec1b3d369f6942e1b69de0b6a3157f4a3d0acd7a` |
| `scripts/build_matter_virtual_light.sh` | `ed4a5f713629ec055f839608c516587d6d1a650f` |
| `scripts/matter_virtual_fixture.py` | `2e2312a4193e4c66984532c505906039f157bafd` |
| `scripts/run_matter_virtual_android.sh` | `b1bcf4cc9725b7a0414da9783426f413d27b6f41` |

O resultado composto integra a revisão virtual da Fase 02. Dispositivos físicos, descoberta por rádio e validação em rede real permanecem na campanha posterior à fase autônoma.
