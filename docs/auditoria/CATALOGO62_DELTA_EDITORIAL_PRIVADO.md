# Entrada privada de narrações editoriais autorizadas
O inventário oficial do candidato tem 275 textos. Foram preservadas 189 gravações da F04 e produzidas 86 narrações sintéticas com autorização específica do titular em 10/12/2026. A revisão auditiva das novas gravações segue registrada separadamente. A rotina local scripts/import_authorized_narration_delta.py não gera áudio. A execução de relatório identifica o delta exato; a montagem exige um ZIP privado com approval.json e editorial/<SHA256 do texto UTF-8>.ogg para todas as 86 chaves faltantes. O titular deve aprovar as gravações, sua origem, permissões e a identidade dos textos e fornecer separadamente o SHA256 do ZIP e a referência de autorização. A rotina verifica atestações e hashes, não presume direitos ou escuta a partir de metadados. Formato: approval.json contém locale pt-BR, authorization (referência explícita), clips (objeto indexado pelo hash de texto; cada linha: text, sha256 dos bytes OGG, reviewed true, rightsConfirmed true, origin). Nenhuma gravação individual é reutilizada para substituir explicação. Não publicar material privado. O SHA F04 é fixado e os 189 bytes são preservados. A rotina rejeita arquivos adicionais, ausentes, repetidos, inválidos ou iguais a gravações individuais. ffprobe/ffmpeg somente analisam/decodificam, nunca sintetizam ou recodificam. A pasta final contém exatamente 275 clips e SHA256SUMS; o gate original de inventário e os testes Android permanecem obrigatórios. Usar localmente com --historical, --inventory, --report-only ou com --approved-delta, --approved-sha256, --authorization, --private-spell-library, --out. Não integrar ou divulgar o pacote privado sem revisão.

## Conferência do relatório de retomada

O APK `br.com.mundomagia.app.homolog62.resume` conserva os resultados anteriores das 47 chaves e registra separadamente as conclusões e avaliações locais. O relatório pode ser conferido mesmo quando interrompido. A lista herdada é a do APK gerado no checkout `239264e3d456d112432c3583766bff6dba52b029`.

```sh
git show 239264e3d456d112432c3583766bff6dba52b029:app/src/main/assets/homolog62/owner-confirmed-47.txt > /privado/owner-confirmed-47.txt
python3 scripts/adjudicate_narration62_resume.py \
  --archive /privado/MMBR62_NARRACAO_PRIVADA_275.zip \
  --inherited /privado/owner-confirmed-47.txt \
  --report /privado/relatorio-da-retomada.txt
```

O validador rejeita chaves duplicadas ou fora do inventário, avaliações de narrações sem conclusão e totalizações divergentes. O resultado distingue reprodução reportada, revisão ausente e clipes apontados para correção. O relatório não autentica por si só o APK em execução e não emite certificado.
