# Tela "Sobre o criador"

Acesso: no castelo, toque em **Ajustes** e depois em **Sobre**. Retorno pelo botão "Voltar aos ajustes" ou pelo voltar do Android.

| Item | Como foi atendido |
|---|---|
| Código | `AboutCreatorScreen.kt`; entrada em `RestorationFeatureCards.kt` e `MainActivity.kt` |
| Foto | `res/drawable-nodpi/about_creator.webp` (684 × 684, sem metadados), incorporada ao APK |
| Offline e permissões | conteúdo estático; nenhuma permissão, dependência ou acesso à rede novos |
| Versão | lida de `BuildConfig.VERSION_NAME` |
| Ano de criação | 2026, do primeiro commit do repositório |
| Animação | entrada suave e partículas; desligadas quando o movimento está desativado nas preferências |
| Testes | `AboutCreatorTest` (abertura, foto, texto, versão, retorno pelos dois caminhos); executado no `gate` |

As capturas são do emulador em resolução 1440 × 3120, reduzidas. Não substituem a conferência no aparelho.

| Menu | Topo | História | Rodapé |
|---|---|---|---|
| ![Menu](sobre-menu.webp) | ![Topo](sobre-topo.webp) | ![História](sobre-historia.webp) | ![Rodapé](sobre-rodape.webp) |
