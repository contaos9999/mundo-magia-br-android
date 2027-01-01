# O castelo como menu

| Parte | O que faz | Onde está |
|---|---|---|
| Chegada | Portões fechados e um botão. Com movimento, um filme curto abre os portões e leva até a porta. Aparece uma vez a cada abertura do aplicativo e pode ser pulada com um toque. | `CastleArrival.kt` |
| Castelo | Cada janela acesa é uma parte do aplicativo. Com letras grandes, tela baixa ou deitada, os nomes viram uma lista. | `CastleMenu` em `CastleRooms.kt` |
| Biblioteca | O livro acordado sobre a mesa. "Abrir o livro" leva ao catálogo; voltar do livro é voltar para a biblioteca. | `CastleLibrary` |
| Salão comunal | Meu perfil, Companheiro mágico e Meus feitiços, na sala da casa de quem está jogando. Sem casa escolhida, é o salão do castelo. | `profileDoors`, `commonRoomPicture` |
| Cerimônia da casa | O cálice faz três perguntas com desenhos, pensa e mostra uma casa. É só uma sugestão: a criança aceita, pergunta de novo ou escolhe sozinha. | `HouseCeremonyScreen.kt`, regra em `HouseCeremony.kt` |
| Arena do duelo | O salão com plateia e os dois duelistas. Os feitiços voam de varinha a varinha. Vida, escudo e resultado vêm sempre das regras do duelo. Vale para o treino, a arena local, a rede e a sala privada. | `DuelArenaScene.kt` |
| Clube de Duelos | Duelo de treinamento, Arena local, Duelo em rede e Sala privada (esta só aparece quando um adulto já configurou o servidor da família). | `duelDoors` |
| Ajustes | Configurações, Televisões e Sobre. | `towerDoors` |
| Trilha | Uma música para cada lugar: à frente no castelo e nos salões, ao fundo nas salas e bem baixa sob uma voz. Voltar a um lugar continua a música de onde parou. | `CastleSound.kt` |

## Regras

- **Menos movimento:** sem filme, sem aproximação e com a cena parada. As portas abrem na hora, a casa aparece sem animação e o duelo mostra direto o resultado de cada jogada.
- **Parar tudo:** está em todas as telas depois da chegada e também cala o castelo, até a próxima porta.
- **Cores da casa:** a casa do perfil ativo ilumina o alto das páginas e a moldura dos títulos. Trocar de perfil ou de casa troca as cores.
- **Cerimônia:** se as três respostas forem de casas diferentes, vale a última. Nenhuma casa é favorecida (há um teste para isso).
- **Som:** segue o áudio geral, a escolha do perfil e o limite de volume. Não começa por cima da música de outro aplicativo, abaixa durante narrações e feitiços, para numa chamada e termina quando o aplicativo sai da tela. O botão no alto do castelo liga e desliga só esse som.

## Origem do material

As imagens e o filme foram modelados e renderizados para este projeto. As pessoas da plateia usam a malha básica do MakeHuman, em domínio público (CC0). Os sons foram sintetizados por programa, sem gravações nem melodias conhecidas.

Uma montagem particular pode trazer a própria trilha em `assets/private_music` (`castelo`, `duelos`, `livro`, `treino`, `casa`, `efeitos`, `aventuras` e `final`, em `.ogg`). Essa pasta nunca entra neste repositório. Sem ela, o castelo e os salões usam os sons sintetizados e as salas ficam sem música.
