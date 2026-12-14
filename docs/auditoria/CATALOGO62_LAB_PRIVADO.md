# Laboratório privado catálogo 62 (candidato, não executado)

O ZIP aprovado permanece privado. Não anexar arquivos, base64, gravações ou APK com mídia privada a commits, Actions ou artefatos públicos. A revisão da pronúncia pelo titular não implica direitos de distribuição.

Usar exclusivamente emulador dedicado Android 31/33/34/35, recém-criado para testes, sem dados reais. Compilar app/teste sem publicar a mídia (Gradle Android SDK local; sem introduzir serviço pago). Instalar APKs debug, desativar rede somente no emulador dedicado, confirmar que o controle parental permite áudio. Transferir a biblioteca localmente:

```bash
adb -s SERIAL exec-in run-as br.com.mundomagia.app sh -c 'cat > files/mmbr62-approved-test.zip' < MMBR_BIBLIOTECA_CANONICA_62_V1_CANDIDATA.zip
adb -s SERIAL shell am instrument -w -e mmbrPrivateSpellAudio true -e class br.com.mundomagia.app.PrivateSpellAudioMaterialTest br.com.mundomagia.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s SERIAL logcat -d -s MMBR62_PRIVATE:I '*:S'
adb -s SERIAL shell run-as br.com.mundomagia.app rm files/mmbr62-approved-test.zip
```

Conferir previamente SHA-256 do ZIP: 826d0e9a739fbd41f42b28ffa0698001e1d6b93c63b750737e1ed5b7dfd9829b. A importação confere novamente o arquivo e os 62 OGG. O teste mede chamada real MediaPlayer.start e callback de conclusão após evento virtual de treinamento, 62 IDs, repetição, entrada inválida, prefixo de dois passos, cancelamento, contexto revogado, catálogo retirado e áudio desativado. A meta de início real audível exige medição adicional por mecanismo de captura de saída autorizado e correlacionado; não declarar certificação acústica com proxy. Não comprova IMU/BLE físico nem todos os consumidores UI. O teste por padrão é SKIP intencional; nunca confundir com PASS. Descartar emulador após prova. Registrar somente recibos sem mídia.

Narração editorial: missão seção 25 proíbe nova síntese sem autorização. Reaproveitar bytes verificados da F04; a rotina de compilação falha antes de gerar qualquer clip novo e indica IDs pendentes. Textos permanecem acessíveis; não substituir gravação individual por TTS. A biblioteca privada pode ser validada por APK debug sem empacotar nova narração editorial, mas isso não satisfaz o gate de narração empacotada. A autorização para clips editoriais novos é distinta da homologação dos 62 sons.
