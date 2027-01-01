# Varinha estável e proteção sem PIN

Decisão do titular em 31/12/2026: nada da varinha depende de PIN e o PIN do responsável sai do aplicativo inteiro.

## O que protege cada ação

| Ação | Proteção |
|---|---|
| Conectar a varinha, ver informações, luz, vibração, movimento, treino, feitiços e dono da varinha | Nenhuma senha. Trocar o dono pede um toque em "Tem certeza?" |
| Duelos, feitiços pessoais e jogos | Nenhuma senha |
| Comandar aparelho real (lâmpadas, cenas, horários, TV) ou apagar algo | Um toque em "Tem certeza?" |
| Guardar ou apagar a chave da casa, parear ou tirar lâmpada Matter | Digital ou bloqueio de tela do próprio celular |
| Sala privada pela internet | Digital ou bloqueio de tela do próprio celular |
| Limite de volume | Digital ou bloqueio de tela do próprio celular |
| Cópia de segurança | Senha própria do arquivo |

O limite de volume já escolhido continua valendo depois da atualização. Os dados do PIN antigo são apagados do celular.
Os documentos de auditoria anteriores a esta data descrevem as versões que tinham PIN e ficam como registro histórico.

## Conexão da varinha

- A tela fica acesa enquanto a varinha está conectada. Mudar de tela não desconecta. Em segundo plano, a conexão espera 2 minutos.
- O aplicativo escuta e responde à varinha desde o primeiro instante.
- Uma leitura recusada ou sem resposta aparece como "não informada" e não derruba a conexão.
- Se a conexão cair, o aplicativo tenta até 5 vezes, com espera crescente, sem nova busca e só com a varinha escolhida.
- "Desconectar" e a parada de emergência cortam na hora e não reconectam.
- Mudar o modo escuro, o tamanho da letra ou o tamanho da tela não derruba a conexão.
- Depois de uma queda, nenhum comando antigo é repetido.
- O histórico guarda os últimos 50 acontecimentos. O relatório copiado não leva número de série nem endereço.

## Feitiço que acende a luz da casa

- A chave da casa é escrita antes do feitiço e vale enquanto a página estiver aberta. Ela não é gravada nem aparece em relatório.
- Nas cenas do Home Assistant, se a chave de todos os aparelhos da cena já foi guardada neste celular, ela é usada sem escrever de novo. Guardar a chave continua pedindo a digital ou o bloqueio de tela.
- Ao reconhecer o feitiço, a pergunta "Tem certeza?" abre sozinha. Um toque em até 15 segundos confirma.
- A varinha não desliga televisão: a cena que faz isso só acontece pelo botão "Usar esta cena".

## Varinha nos jogos

- Segurar os quatro pontos começa o movimento e soltar termina. Nada precisa ser tocado no celular, sem PIN e sem digital.
- Vale no treino, nas lições do castelo, nas aventuras, nos minijogos e no duelo de treinamento. O dedo continua funcionando em todos.
- O acerto da varinha no treino dá a mesma estrela do dedo. Um movimento errado ou desconhecido vira só uma dica.
- A varinha só reconhece o que aprendeu. A Aula da varinha pede 36 movimentos curtos e repete apenas os que se confundiram. Cada movimento começa na posição da aula.
- A varinha de outro perfil não joga no lugar do dono.
- Um jogo nunca acende lâmpadas nem comanda outro aparelho.
- O feitiço reconhecido ocupa a tela inteira. A luz da varinha acompanha depois que um adulto confirma que ela acendeu. Movimento reduzido e "Parar tudo" continuam valendo.

## Pendente no aparelho físico

O reconhecimento dos movimentos nos jogos e a Aula da varinha foram testados só com uma varinha simulada [REVISAR].
Bateria, sinal, modelo, código do produto, número de série e caixa pareada só podem ser confirmados com a varinha real [REVISAR].

## Biblioteca nativa sem uso

`libmmb_pin_kdf.so` ainda é compilada e conferida pela esteira, mas o aplicativo não a usa mais. A retirada fica para uma mudança própria.
