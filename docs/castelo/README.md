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
| Televisões | "Procurar minha TV", escolher e aceitar na própria TV. Depois ela fica guardada com dois botões grandes, Ligar e Desligar. A identidade da TV é guardada no primeiro encontro; se mudar, o aplicativo para e avisa. | `TvHomePanel.kt`, `TvKeeper.kt`, `TvBook.kt` |
| Iluminação | Google Home em um botão, lâmpada nova lendo o código da caixa e Home Assistant com a chave colada uma vez. Depois cada lâmpada é um toque, com "Tem certeza?". | `LampPanel.kt`, `HouseLamps.kt`, `NativeHomeLightPanel.kt` |
| Aventuras | Dezesseis histórias em tela cheia, cada uma no próprio lugar. Dois caminhos, a magia certa muda a cena e dois finais. A Aurora vai junto em todas. | `AdditionalAdventurePanel.kt`, `StoryTheater.kt`, textos em `AdventureBook.kt` |
| Missão do dia | Uma carta por dia no castelo: aventura, treino, duelo ou aula. Perder um dia não tira nada. | `MissionPage.kt`, regra em `DailyMission.kt`, registro em `HouseJourney.kt` |
| Pontos da casa | A ampulheta do salão enche com pedras da cor da casa e soma os perfis da mesma casa neste aparelho. | `HouseGlass.kt`, regra em `HousePoints.kt` |
| Rivais | Ravi ataca, Clara se protege, Téo espera e cura, Nina surpreende. | `DuelRival` em `VirtualDuel.kt`, rostos em `RivalPortrait` |
| Aurora | A coruja em 3D, que pisca, pula de asas abertas e usa os enfeites de cada nível. | `AuroraBird.kt` |
| Trilha | Uma música para cada lugar: à frente no castelo e nos salões, ao fundo nas salas e bem baixa sob uma voz. Voltar a um lugar continua a música de onde parou. | `CastleSound.kt` |

## Regras

- **Menos movimento:** sem filme, sem aproximação e com a cena parada. As portas abrem na hora, a casa aparece sem animação e o duelo mostra direto o resultado de cada jogada.
- **Parar tudo:** está em todas as telas depois da chegada e também cala o castelo, até a próxima porta.
- **Primeiro encontro com a TV:** faça no Wi-Fi da sua casa. É nessa hora que o aplicativo aprende quem é a TV.
- **Chave da casa:** fica cifrada no celular, só para as lâmpadas escolhidas, e só vai para um endereço com cadeado (https). Guardar ou apagar a chave pede a digital ou o bloqueio do celular; acender uma lâmpada, não.
- **Cores da casa:** a casa do perfil ativo ilumina o alto das páginas e a moldura dos títulos. Trocar de perfil ou de casa troca as cores.
- **Cerimônia:** se as três respostas forem de casas diferentes, vale a última. Nenhuma casa é favorecida (há um teste para isso).
- **Pontos:** são contados do que já está salvo, sem placar separado. Cada conquista vale uma vez; repetir tem limite por dia (10 treinos, 3 duelos). Ninguém perde pontos. Só finais e missões têm registro próprio (`house_deeds`), que entra na cópia de segurança.
- **Viver de novo:** repetir uma história não mexe no progresso salvo. Um final novo conta para os pontos.
- **Som:** segue o áudio geral, a escolha do perfil e o limite de volume. Não começa por cima da música de outro aplicativo, abaixa durante narrações e feitiços, para numa chamada e termina quando o aplicativo sai da tela. O botão no alto do castelo liga e desliga só esse som.

## Origem do material

As imagens e o filme foram modelados e renderizados para este projeto. As pessoas (plateia, rivais e aluno) usam a malha básica do MakeHuman, em domínio público (CC0), e a coruja e as cenas das aventuras são originais. Os sons foram sintetizados por programa, sem gravações nem melodias conhecidas.

Uma montagem particular pode trazer a própria trilha em `assets/private_music` (`castelo`, `duelos`, `livro`, `treino`, `casa`, `efeitos`, `aventuras` e `final`, em `.ogg`). Essa pasta nunca entra neste repositório. Sem ela, o castelo e os salões usam os sons sintetizados e as salas ficam sem música.
