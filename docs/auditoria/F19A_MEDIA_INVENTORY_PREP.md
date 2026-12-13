# F19A · reconciliação econômica do inventário

Ferramenta local scripts/reconcile_opencaster_inventory.py. Lê manifesto já existente e catálogo canônico, sem baixar, extrair, decodificar ou assinar. Classifica arquivos previstos no importador, ausentes de roteamento, não mídia, variantes e IDs canônicos por igualdade normalizada (não substring). Valida o manifesto pinado, caminho/duplicidade/limites. Retorna somente resumo JSON.

Uso: python scripts/reconcile_opencaster_inventory.py --manifest /caminho/local/SHA256SUMS.txt

O modo opcional --prior-report, --prior-report-sha256 e --archive-sha256 exige registro normalizado conforme docstring e hashes obtidos de fonte anterior independente e confiável. Se o formato anterior for diferente, primeiro recuperar o original e adjudicar sua proveniência; não calcular o hash do relatório recém-normalizado e apresentá-lo como pin histórico. A ferramenta confere 100% das linhas do manifesto, por arquivo/hash/status, e conserva FAIL/NOT_RUN. Não autentica a verdade do decodificador, direitos de uso ou execução Android. Não incorpora a conclusão aos recibos oficiais. Entradas de diretório do ZIP não integram a contagem de arquivos do manifesto.

Prova local: Python 3.13.5, unittest 6/6, py_compile OK; fixtures, sem pacote real. Fonte 9583edc4a92921e7726251edad3b3a4229d24191, teste f1d7a18d0b8f156e7e12ce2377ebb6dc3c8a45bc, log SHA-256 f838656d1955aa25a599734f9aa3b052f4a42f18000ada4ed10d128dd4ca6bf2. Não executar auditoria real sem autorização/manifesto; não repetir decodificação comprovada. O registro 473/468 ainda não foi recuperado, e nenhum número de cobertura real foi inferido a partir das fixtures.
