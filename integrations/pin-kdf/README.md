# PIN KDF nativo (RNF-06)

O cofre parental continua usando PBKDF2-HMAC-SHA256, 210.000 iterações,
PIN ASCII de seis dígitos, salt de 32 bytes, chave de 32 bytes e HMAC
com chave não exportável AndroidKeyStore. A única mudança é o executor da
derivação, OpenSSL 3.5.10 via JNI. Não há cache de PIN/chave, fallback
silencioso nem alteração de lockout. O resultado do probe x86_64 no SHA
cc2424b e run 48409136255 é 20/20, P95 609 ms; não certifica sozinho o APK
cumulativo nem dispositivos físicos.

O build oficial gera libcrypto estática do tarball upstream imutável
com SHA256 fixo, NDK 28.2.13676358, min API31 e quatro ABIs Android.
A biblioteca JNI é a única saída executável e tem símbolos internos
ocultados, alinhamento 16KiB, licença e recibo de origem. O produtor
Android publica uma única árvore de binários; os demais jobs internos
recuperam o artefato do mesmo HEAD/base e conferem archive SHA256, ELF,
hashes, origem e licença. O APK debug e release padrão deve conter os
quatro binários e a licença, com bytes idênticos ao produtor. Matter
preserva seus filtros ABI anteriores. A revisão OSV do commit upstream
complementa a revisão Maven, sem garantir ausência de CVEs.

Build local Linux: instalar NDK 28.2.13676358 e definir ANDROID_HOME
(ou ANDROID_NDK_ROOT). O Gradle executa o mesmo script de origem no
preBuild, ou usa um bundle previamente verificado indicado por
MMB_PIN_NATIVE_DIR. Não usar um APK ou libcrypto de terceiros sem
procedência. A certificação depende dos gates cumulativos do SHA final,
incluindo o teste RNF-06 original com PIN, 20 operações e P95 <= 1000ms.
