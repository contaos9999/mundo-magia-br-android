# F19A · auditoria de compatibilidade dos efeitos externos

Origem: OpenCaster commit ccb6449835f15a1206e4352e041cc2051ffcc3fb, media/spellbook.json blob dc444c8e03f8b460e3905cf07953f0122126d3b5. Catálogo canônico: adjudicacao_individual_62.csv blob 173fcdbfd97e0a7fe881d7d517c9b0a8c058f8a6, HEAD de referência 3f0ecf5005ee03878cd1bfa7436d11bf1c727e40. Inspeção determinística em memória, somente leitura; nenhuma mídia, macro original ou código externo copiado ao projeto. 61 registros externos, 62 canônicos, 29 correspondências únicas por normalização exata de ID/nome, 33 sem correspondência única. Não inferir correspondência por substring.

{
  "config_wand": {
    "sequences": 29,
    "withinNormalizedStructure": 1,
    "withinRawStructure": 1,
    "over16": 25,
    "over2500": 26,
    "unsupported": 11,
    "badFields": 7,
    "rgbRequiresNormalization": 28
  },
  "config_wandbox": {
    "sequences": 29,
    "withinNormalizedStructure": 8,
    "withinRawStructure": 1,
    "over16": 2,
    "over2500": 16,
    "unsupported": 11,
    "badFields": 7,
    "rgbRequiresNormalization": 28
  },
  "config_smartlamp": {
    "sequences": 29,
    "withinNormalizedStructure": 0,
    "withinRawStructure": 0,
    "over16": 2,
    "over2500": 16,
    "unsupported": 29,
    "badFields": 15,
    "rgbRequiresNormalization": 14
  }
}

Critérios conservadores extraídos de CasterMacro.kt: 1..16 comandos; soma de duração <=2500 ms, LED 0..3, fade/delay <=1000 ms, vibração <=800 ms, ausência de loops, RGB <=64. A coluna within_normalized_structure considera apenas possibilidade de normalizar RGB e ainda NÃO é frame aprovado; within_raw_structure exige também os componentes RGB já dentro do limite. Motivos de rejeição podem se sobrepor. Não executar, dividir ou truncar automaticamente macros incompatíveis para fingir equivalência. A autoridade, probes independentes, firmware e capacidade de continuidade devem ser comprovados separadamente. Box e residencial não são promovidos por esta auditoria. Todos os efeitos canônicos anteriores permanecem intactos. Para a próxima adaptação, utilizar somente comandos tipados autorizados e implementação independente; dados externos sujeitos à autorização de uso. A referência spellbook.json do repositório não substitui a autenticação do manifesto do pacote de 533 MB.

A matriz anexa tem 186 linhas (62 IDs × 3 destinos), nenhuma classificação PASS físico ou PASS material novo.
