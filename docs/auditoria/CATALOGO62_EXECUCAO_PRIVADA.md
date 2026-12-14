# Execução material privada, sem repetir CI aprovado

O laboratório usa `scripts/run_catalogue62_private_lab.py` em emulador dedicado offline, com modo avião e sem instalação anterior do aplicativo. Para o checkout `2ce23151abe9c723bc4f02585d452201c3455a33`, use a dupla debug/test do artefato 16426121817, o recibo original de SHA-256 `b12885ce3efdd0abbbb54f1f1ed52b5001c61bc684d2aa05d16e9d5ccf67c5e8` e o ZIP privado aprovado. Os APKs estão disponíveis com assinatura debug v2, CRC e SHA-256 conferidos. O manifesto do catálogo registra a procedência. O launcher copia a biblioteca por ADB para o armazenamento privado do aplicativo, executa a instrumentação, guarda os recibos sem áudio e remove as instalações que criou.

A instrumentação verifica o retorno do `MediaPlayer.start`, o avanço do relógio de mídia e a conclusão. A medida de início audível exige saída independente sincronizada com a finalização de cada gesto e um erro temporal documentado. Mantenha qualquer captura no ambiente privado. A campanha dirigida do GitHub comprova a continuidade da interface com a dupla acima. A prova de reprodução e a homologação física têm critérios próprios.

```sh
python3 scripts/run_catalogue62_private_lab.py --serial emulator-5554 --dedicated-emulator \
  --candidate 2ce23151abe9c723bc4f02585d452201c3455a33 \
  --app-apk /caminho/app-debug.apk --test-apk /caminho/app-debug-androidTest.apk \
  --pair-receipt /caminho/pair-receipt.json \
  --pair-receipt-sha256 b12885ce3efdd0abbbb54f1f1ed52b5001c61bc684d2aa05d16e9d5ccf67c5e8 \
  --library /privado/MMBR_BIBLIOTECA_CANONICA_62_V1_CANDIDATA.zip \
  --out /privado/evidencia-api35
```

Executar localmente, nunca com mídia em CI público. Validar permissões aplicáveis antes de qualquer distribuição. O teste unitário de parser e importador usa fixtures de bytes/logs, não mídia e não Android.

## Variante pessoal e admissão de gestos

Em 10/12/2026, o titular autorizou a síntese apenas das 86 narrações editoriais ausentes e a incorporação das gravações individuais para uso pessoal e não comercial. O pacote privado da narração contém 275 textos, sendo 189 arquivos históricos preservados byte a byte e 86 gravações sintéticas em português brasileiro. A conferência técnica dos arquivos não equivale à revisão auditiva da pronúncia.

Para a compilação privada debug, `mmbNarrationDir` aponta para o inventário de narração verificado. `mmbPrivateSpellAudioDir` aponta para uma pasta privada que contém somente `private-spell-audio/catalogue62.zip`, com o SHA-256 aprovado. O aplicativo importa essa cópia autenticada em armazenamento interno. Builds públicos convencionais não recebem o arquivo. A importação manual continua disponível. Nenhuma mídia é publicada com o código.

Restaure o ZIP aprovado em um diretório novo do ambiente privado. Compile o inventário do próprio checkout e verifique o APK com o verificador existente:

```sh
gradle :core:domain:exportNarration --no-daemon
python3 scripts/prepare_private_narration.py \
  /privado/MMBR62_NARRACAO_PRIVADA_275.zip \
  core/domain/build/narration/source.tsv /privado/narracao-verificada
gradle -PmmbNarrationDir=/privado/narracao-verificada \
  :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon
python3 scripts/verify_packaged_narration.py \
  app/build/outputs/apk/debug/app-debug.apk /privado/narracao-verificada
```

O restaurador confere o SHA-256 do ZIP original, a identidade dos textos compilados, o conteúdo OGG e o manifesto de hashes, sem modificar os clipes. O APK resultante e os arquivos restaurados são privados. A conferência de empacotamento é evidência local. Os checks obrigatórios da PR precisam do produtor autorizado para a suíte de narração e dos respectivos XMLs.

O candidato cumulativo prepara a inclusão das 275 narrações e dos 62 sons no mesmo APK pessoal de produção. No ambiente privado da campanha, use `:app:assembleRelease` com `-PmmbPrivateRelease=true` e os dois diretórios aprovados. A opção exige o inventário completo e o SHA-256 canônico da biblioteca. Confirme os bytes do APK assinado com `python3 scripts/verify_packaged_narration.py APK RAIZ_NARRACAO --personal-release` e registre o hash do APK e do certificado. A compilação privada desse candidato e a prova de empacotamento ficam para a campanha após a F19A.

Por decisão do titular, treino guiado, gesto na tela e reconhecimento oficial da varinha aguardam o término da confirmação atual antes de admitir nova sequência. A interface sinaliza a espera e verifica novamente o estado antes da aceitação. Encerramento de sessão, emergência, revogação e preferências de áudio continuam aplicáveis. A espera antecede o reconhecimento e não modifica as metas de latência após o gesto aceito.

Para o produtor dedicado de binários sem mídia, usar adicionalmente --pair-receipt e --pair-receipt-sha256, com o SHA do recibo apurado por verificação independente do artefato oficial e do checkout. Isso autentica uma nova dupla debug, não transfere o PASS anterior para bytes recompilados. Não aceitar recibos de origem desconhecida.

## APKs recuperados e autenticados
Run 48580001630, job149270832684, artifact16422067666 SHA256 7b59609ecc3304ebf96786a592eb969dc7070b18a2f39ee29de14622f69dd3c3. APK app 6788b50629af4a9456a563f1cc7c46a37c0839e847943d25089329424287e8b9, teste 227e4e6b88d16eb5579311c953744ab7ebb9f46544e7500b764c4e8dc1ead734. Recibo SHA256 5c19846f3bb8f406c251a037ede3d38f8307ea4bb3b9052b586024b868fd2053, kit local sem mídia SHA256 eb851fbf819c561b03df34edea40c1f5bc277be98c7969172325758c4602dfd0. CRCs, hashes, checkout e ausência de mídia conferidos. Sem novo PASS de testes. Não recompilar para executar a instrumentação privada existente. Revisão estática: início de nova tentativa nos dois painéis locais chama parada global e pode cortar a confirmação anterior; preservar revogação até correção específica e validação de isolamento. O teste atual mede proxy de start e progresso, não onset acústico independente. Sem certificado.
