# Villager Civilization

*Um mundo que vive sem depender do jogador.*

Mod de Fabric para o Minecraft Java 26.4 que transforma aldeões em cidadãos persistentes e vilas em
sociedades. O plano completo está em [Villager_Civilization_Projeto.pdf](Villager_Civilization_Projeto.pdf).

## O que já existe (0.1 a 1.0)

- **Identidade.** Todo aldeão que aparece no mundo vira um cidadão com nome, sobrenome, gênero, idade,
  personalidade (seis traços), comidas e passatempo preferidos. O nome aparece ao olhar para ele.
- **Persistência.** O cidadão mora num registro do mundo (`data/villagercivilization/citizens`), separado
  da entidade: a entidade só guarda o UUID lógico.
- **Ficha.** Olhe para um aldeão e aperte **V** (a tecla pode ser trocada nos controles do jogo). A mesma
  tecla fecha a ficha.
- **Conversa.** Com a ficha ou a conversa aberta o aldeão fica parado, olhando para você, e volta a andar
  quando a tela fecha. São mais de 1.300 falas de aldeão e 400 respostas suas, em português e inglês. O botão **Conversar** da ficha abre a conversa: o aldeão fala e você escolhe uma
  resposta, que leva a outra fala, faz uma pergunta ou encerra. A fala que abre a conversa sai do que ele
  é e do momento: o primeiro encontro, o ofício (lavrador, ferreiro, bibliotecário, cartógrafo, clérigo,
  pescador, pastor, açougueiro, flecheiro, pedreiro, coureiro, guarda), o jeito dele, a opinião sobre
  você, a família, a hora, a chuva, a despensa da vila, um assalto na estrada, um presente recente ou os
  dias que você passou sem aparecer. Criança brinca; hostil e inimigo só ouvem desculpas. Quem governa
  o reino fala como governante. Quem lembra de um crime seu (uma agressão, um golem derrubado, uma
  morte, ou o que lhe contaram) cobra o crime, e quem lembra de um pedido cumprido ou da comida
  preferida agradece. Nascimento, casamento e morte na vila viram assunto por três dias.
  - **As respostas mexem na opinião.** Gentileza rende até +3, uma vez por dia por aldeão, e só até +30:
    conversa abre a porta, amizade se ganha com atos. Grosseria tira pontos na hora, sempre. O hostil
    aceita um pedido de desculpas por dia (+2); o inimigo e o esquentado não aceitam.
  - **Perguntas.** De qualquer fala se chega às perguntas gerais: **novidades**, **sobre você**,
    **boatos**, **como ajudar** e **um favor**, cujas respostas continuam dependendo da opinião (o
    amigável diz onde ficam as vilas conhecidas, o amigo fala da família e faz um favor por dia, o amigo
    próximo dá em dobro com uma esmeralda). Algumas respostas abrem o comércio dele. Quem pergunta por
    trabalho ouve o pedido em aberto (de entrega, de caça ou de patrulha) e pode aceitá-lo ali mesmo; a
    entrega continua sendo no quadro.
  - **Os diálogos são dados.** Ficam em `data/villagercivilization/villagercivilization/dialogue/*.json`
    e os textos nos arquivos de idioma (`villagercivilization.dialogue.<nó>` e `...<nó>.<resposta>`),
    com `%1$s` o jogador, `%2$s` o aldeão, `%3$s` a vila, `%4$s` o ofício, `%5$s` o cônjuge,
    `%6$s` o melhor amigo, `%7$s` uma vila conhecida, `%8$s` a idade e `%9$s` os dias de ausência.
    Um pacote de dados pode acrescentar ou trocar nós (com `"text"` no próprio arquivo, se não tiver
    tradução), e `/reload` relê tudo. Cada nó tem condições (`when`: ofício, opinião, traço, hora,
    tempo, família, estado da vila...), peso (`priority`), variantes e até seis respostas, cada uma com
    destino (`next`), ação (`action`) e efeito na opinião (`affinity`).
- **Boatos do que existe.** O aldeão só fala de um lugar se ele existe de verdade a até 224 blocos da
  vila: mina abandonada, posto de saqueadores, portal em ruínas, naufrágio, cidade antiga, câmaras de
  desafio, pirâmide, templo da selva, monumento do mar, cabana do pântano, iglu, ruínas enterradas e
  fortaleza. A vila procura esses lugares aos poucos, um tipo a cada cinco segundos, quando o centro
  dela está carregado. Perguntando **onde fica**, ele diz a direção e a distância.
- **O palerma.** O aldeão sem ofício (o palerma adulto) furta a vila uma vez por dia: somem três
  refeições da despensa e, às vezes, esmeraldas do tesouro. Os vizinhos comentam e, a quem estimam,
  dizem de quem desconfiam. Acuse-o na conversa e faça-o parar: com um conselho (ele precisa gostar de
  você, +15), com uma ameaça (só pega no medroso ou no tímido, e custa a simpatia dele) ou com 5
  esmeraldas (pega sempre). Ele fica quieto de quatro a sete dias, a vila inteira fica grata (+2 de
  cada morador) e depois ele volta a furtar.
- **A peça roubada do ferreiro.** Numa vila com ferreiro, a melhor peça dele (espada, picareta ou
  peitoral de ferro, encantada) pode sumir: furtada pelo palerma e vendida a um morador de uma vila
  conhecida, ou levada pelos saqueadores quando a estrada está perigosa. O ferreiro pede ajuda na
  conversa e diz onde ela está. Na outra vila, quem comprou a devolve por 6 esmeraldas, ou de graça a
  quem estima (+25) ou se for humilde; o palerma, apertado, confessa a quem vendeu. Com os saqueadores,
  o bando continua na estrada mesmo patrulhada, e o primeiro que cair deixa a peça. Devolvida ao
  ferreiro, rende 8 esmeraldas e a gratidão dele. Se ninguém for atrás, em doze dias ela some de vez.
- **Reputação por jogador**, de -100 a +100. Um cidadão hostil (até -25) se recusa a negociar.
- **Crimes e testemunhas.** Agredir um aldeão custa -25 com a vítima e -13 com quem viu; matar um aldeão
  ou um golem pesa em quem presenciou. Golpes seguidos na mesma vítima são uma agressão só. Sem
  testemunha, ninguém fica sabendo.
- **Memórias.** Cada acontecimento fica registrado (quem, a quem, onde, quando, quem viu) e cada cidadão
  lembra do que viveu, viu ou ouviu. A ficha mostra o que ele lembra de você.
- **Boatos e amizades.** Cidadãos próximos conversam: ficam mais amigos e um conta ao outro os crimes
  que conhece. Quem só ouviu falar sente um quarto (-7 por uma agressão), e a notícia chega com atraso.
- **Presentes.** Agachado, com comida na mão, clique num cidadão: a comida preferida dele vale +5,
  outra comida vale +2. Um presente por dia de jogo para cada cidadão.
- **Escritura.** A **Escritura de Residência** (papel + esmeralda), usada numa cama, registra a casa em
  seu nome. A casa é medida por dentro: precisa ser fechada, ter cama, porta, chão livre e iluminação; baú
  ou barril melhora a qualidade. Cada cama abriga um morador. Usada de novo na mesma casa, a escritura
  abre o registro dela. As casas das vilas geradas são reconhecidas sozinhas, pela cama do aldeão.
- **Só mora quem recebe a escritura.** Entregue a escritura a um cidadão: ele aceita se é amigável com
  você (+25), se a casa fica a até 128 blocos, se cabe a família toda (cônjuge e filhos crianças) e se a
  casa nova não é pior que a atual. Aceito, a família inteira se muda de uma vez. Na casa com escritura
  ninguém entra por conta própria nem toma uma cama: as camas ficam guardadas para os moradores. Quem não
  tem casa procura a da cama que já usa ou a do cônjuge ou dos pais.
- **Uma cama, uma casa.** Duas casas nunca dividem cama: a casa registrada antes de ficar pronta e
  reconhecida depois pela cama é uma casa só, e o painel da vila conta só as casas que valem.
- **Bloco antigo.** O Registro de Residência das versões anteriores continua funcionando nos mundos que
  já o têm, mas não tem mais receita.
- **Famílias.** Um homem e uma mulher, adultos e solteiros, que ficam amigos (amizade 15) se casam, passam a ter o mesmo
  sobrenome e a morar juntos. Um filho só nasce de um casal e só se a casa tem cama sobrando; a criança
  já nasce com sobrenome, pais anotados e casa. Quando o jogo a faz crescer, ela vira adulta no registro.
- **Vilas.** Cada comunidade é uma vila com nome, centro e território (um círculo de 48 a 128 blocos, que
  cresce com as casas dos moradores). As vilas que o jogo gerou são reconhecidas sozinhas, a partir de quem
  mora nelas, já vêm com o Marco da Vila ao lado do sino e ganham um nome sorteado ("Vale Verde", "Pedra Alta", "Vila do Lago"). Ao entrar numa vila o
  nome dela aparece na tela. A categoria acompanha a população: assentamento, povoado (4), vila (10), cidade (25).
- **Fundação.** O bloco **Marco da Vila** (esmeralda, sino e tijolos de pedra), posto num lugar livre, funda
  uma vila com centro nele; renomeado na bigorna, dá o nome a ela. Não se funda vila encostada no território
  de outra. Posto dentro de uma vila que já existia, vira o marco dela, sem torná-la de ninguém. Clique no
  marco para abrir o painel da vila: população, moradia, empregados, guardas e a sua reputação. Quebrar o
  marco dissolve a vila fundada.
- **Reputação comunitária e expulsão.** A vila pensa de você a média do que os moradores pensam. Se a média
  é hostil (-25 ou menos), você é avisado ao entrar e os guardas da vila o atacam enquanto estiver no território.
- **Pedidos de todo tipo.** Quem não tem ofício pede a comida de que gosta ou coisas para a casa (tochas,
  tábuas, lã, baú). A vila com gente sem casa pede uma **casa nova**: construa, lavre a escritura, e quem
  pediu se muda para ela. A vila que não conhece nenhuma outra aceita, na conversa, que você vá **procurar
  vilas**. Todo pedido aceito pode ser entregue na conversa ("Está cumprido") ou no quadro.
- **Outros mods.** Todo item de outro mod que o jogo trata como comida vale como comida para a vila, e pode
  ser o prato preferido de um aldeão. Com mods de plantação (pelas tags comuns, como o Farms and Crops), o
  lavrador pede colheitas e sementes, o pescador peixes e o açougueiro carnes de lá. Com o Wild Animals, o
  guarda pede que feras sejam afastadas da vila, e o coureiro e o açougueiro pedem caça.
- **Criança brinca.** Na ficha da criança o passatempo é uma brincadeira; o de adulto aparece quando ela cresce.
- **Quadro de Pedidos.** O bloco **Quadro de Pedidos** (tábuas, papel e graveto), dentro de uma vila, mostra
  o que os moradores dela estão pedindo; as vilas geradas já vêm com um, ao lado do marco. Cada morador pede o
  que o ofício dele gasta (o bibliotecário, papel e cana; o ferreiro, ferro e carvão; o guarda, abates de
  zumbis e esqueletos perto da vila), e quem não tem ofício pede a comida de que gosta. A vila mantém de um a
  cinco pedidos, um por morador, sem repetir a mesma demanda.
- **Ciclo do pedido.** Você aceita (até três ao mesmo tempo; aceito, o pedido é só seu), cumpre e entrega no
  quadro. A entrega de itens é tudo ou nada; os abates só contam depois de aceitar e perto da vila. A
  recompensa são esmeraldas e a amizade do solicitante, que passa a lembrar do favor. Pedido aberto vence em
  três dias; aceito, em dois, e deixar vencer custa um pouco da confiança de quem pediu.
- **Estoque e tesouro da vila.** Cada vila tem um inventário comunitário (um registro de quantidades, não um
  baú) e um tesouro em esmeraldas; começa com um pouco de pão e 24 esmeraldas. O painel da vila mostra a
  comida guardada, para quantos dias ela dá, e o tesouro.
- **Economia diária.** A cada dia de jogo, quem tem ofício produz: o fazendeiro, o pescador e o açougueiro
  fazem comida; o bibliotecário gasta papel e faz livros; os ferreiros gastam ferro e carvão e rendem
  esmeraldas. Sem o material no estoque, o ofício fica parado. Depois todos comem do estoque, de preferência
  o que gostam.
- **Necessidades de verdade.** A alimentação cai sem refeição; a energia, sem casa; a segurança, sem guardas
  para o tamanho da vila; o convívio depende de cônjuge e amigos; a satisfação vai atrás das outras. Quem
  está com fome rende a metade.
- **Pedidos com lastro.** A recompensa sai do tesouro quando o pedido é gerado e volta se ele vence; o que
  você entrega entra no estoque. A vila com pouca comida guardada pede pão antes de qualquer outra coisa, e
  ninguém pede o que o estoque já tem de sobra.
- **Simulação virtual.** A economia de uma vila roda igual com ela carregada ou não: longe do jogador, a
  vila continua produzindo, comendo e pedindo. A vila atrasada recupera no máximo três dias por vez.
- **Conhecimento entre vilas.** Uma vila não sabe das outras até alguém contar. O cartógrafo que trabalhou
  no dia descobre a vila desconhecida mais próxima (até 2000 blocos), e as duas passam a se conhecer. O
  painel da vila lista as que ela conhece.
- **Pedido de descoberta.** O cartógrafo pode pedir que você descubra uma vila: visite uma que a dele não
  conhece, volte ao quadro e registre. A recompensa são esmeraldas e um mapa da vila descoberta.
- **Migração.** Uma família passando fome (alimentação em 20 ou menos) se muda para a vila conhecida mais
  próxima que tenha comida guardada e uma casa com cama para todos. A mudança vale na hora no registro, com
  a casa reservada, e o aldeão recebe a cama na chegada. No máximo uma família por vila por dia; guardas
  não migram.
- **Estradas.** Uma estrada é um caminho contínuo de blocos de estrada que sai de até 12 blocos do centro
  de uma vila e chega a até 12 blocos do centro da outra. Valem tijolos de pedra, cascalho, pedregulho e
  caminho de terra, com suas lajes e escadas; tábuas, lajes e escadas de madeira servem de ponte. O traçado
  é seu: curvas, diagonais e degraus de um bloco valem. Cascalho debaixo d'água não conta, então rio e mar
  pedem ponte. A lista é a tag de blocos `villagercivilization:road`.
- **Pedido de estrada.** A vila que conhece outra e não tem ligação com ela põe no quadro o pedido de
  ligá-las, sem prazo. Aceito o pedido, o botão **Conferir** manda o servidor percorrer a estrada aos
  poucos; o resultado sai no chat: completa (e o pedido é pago), ou as coordenadas de onde ela para.
- **Porto.** Vilas separadas por mar se ligam por portos: um bloco de **Porto** em cada vila, a até 4 blocos
  da água. Duas vilas com porto que se conhecem ficam ligadas, e isso também cumpre o pedido de estrada.
- **Tempo de viagem.** Pela estrada, cinco ticks por bloco do caminho; por mar, dois por bloco de
  distância; sem ligação nenhuma, pelo mato, quinze. Quem vai pela estrada e está carregado anda por ela
  de verdade, de ponto em ponto, e chega quando entra na vila de destino. Longe do jogador, e por mar ou
  pelo mato, a viagem é uma conta de tempo e o aldeão aparece na vila nova na hora da chegada.
- **Saqueadores e patrulha.** Com você numa estrada conferida, fora das vilas, podem aparecer saqueadores
  por perto. Longe de você, cada viagem por estrada tem 20% de chance de assalto: a família chega no dobro
  do tempo e com medo, e as duas vilas põem no quadro o pedido de **patrulha** (abater 4 saqueadores na
  estrada). Patrulhadas, as estradas da vila ficam seguras por três dias. `/vc roads` mostra as ligações
  e a situação das estradas da vila onde você está.
- **Reinos.** A vila independente que chega a 8 habitantes funda um reino e vira a capital dele. A vila
  independente menor que tem estrada ou porto até uma vila de um reino entra nele; as outras ficam em terras
  livres. O governante é o adulto mais velho da capital (guardas não governam); se ele morre ou se muda,
  outro assume. Sem a capital, a maior vila que restou assume; o reino sem vilas acaba. O painel da vila
  mostra o reino e o governante.
- **Diplomacia.** Dois reinos passam a ter relação quando uma vila de um sabe de uma vila do outro. A nota
  vai de -100 a 100: aliança (50 ou mais), neutralidade, rivalidade (-30 ou menos) e hostilidade (-70 ou
  menos). Cada carga de comércio entre eles soma 3; cada assalto na estrada entre eles tira 8; sem nada
  acontecer, a nota volta um ponto por dia para o neutro. Rivais e inimigos não comerciam, e ninguém migra
  de um para o outro. Num reino hostil, os guardas expulsam o jogador que fundou uma vila do reino inimigo.
- **Comércio entre vilas.** Uma vez por dia, a vila a que falta comida (menos que a reserva) ou o que um
  ofício dela gasta compra de uma vila ligada por estrada ou por mar que tenha aquilo sobrando. Os itens
  saem de um estoque, viajam como carga pelo tempo do caminho e entram no outro; as esmeraldas mudam de
  tesouro. O preço é de tabela, 50% mais caro se o vendedor tem pouco, 25% mais barato se tem muito, e com
  20% de desconto entre aliados e dentro do mesmo reino. A carga que vai por estrada sem patrulha pode ser
  roubada. `/vc trade` mostra o que a vila quer e as cargas em viagem; `/vc kingdom` mostra o reino.
- **Mapa territorial.** O botão **Mapa** do painel da vila (ou `/vc map`) abre o mapa do que a vila
  conhece: as vilas, cada uma com o território na cor do reino, a área das vilas sem reino em cinza, as estradas, as
  ligações por mar e onde você está. Uma vila que a sua não conhece não aparece. O fundo é o chão em volta, nas cores dos mapas do jogo; o que o
  servidor não tem carregado fica em branco.
- **Configuração.** `config/villagercivilization.json` é criado na primeira vez, com: a população que funda
  um reino, a chance de assalto na estrada, se saqueadores aparecem, quantos dias atrasados uma vila
  recupera, e se há comércio, migração e reinos. Vale para o servidor.
- **Marco no centro.** A vila gerada ganha o Marco da Vila e o Quadro de Pedidos ao lado do sino, que é o
  centro da aldeia. O sino é procurado no território todo, não só junto de onde a vila foi reconhecida.
- **Tamanho pelo terreno.** Em chão plano e seco a aldeia nasce inteira, com muralha. Em terreno acidentado
  (mais de 12 blocos de desnível, descontados os extremos) ou com mais de um décimo debaixo d'água, nasce
  pequena e sem muralha. A muralha confere de novo o chão por onde passaria antes de ser levantada.
- **Mais vilas.** O espaçamento das aldeias do jogo cai de 34 para 24 trechos: cerca do dobro de aldeias.
  Vale para o terreno ainda não gerado.
- **Muralha uma vez só.** A aldeia gerada pode sortear mais de um marcador de muralha; só o primeiro a
  levanta. (Até a 1.0.0 cada marcador levantava a sua, uma em cima da outra. Aldeias já geradas com a
  muralha empilhada continuam como estão.)
- **Vila murada**, trazida do Codex Arcanum: vilas maiores e em mais biomas, Torre de Vigia, Forte, muralha
  com portões em volta das ruas e o **Guarda da Aldeia**, que defende os moradores e ataca quem ele tem
  por inimigo (até -75).
- **Comando `/vc`**: `info` (registro do cidadão mais próximo), `memories`, `home`, `village` (a vila onde você está; `village list`, `village name <nome>` para o fundador), `requests` (o quadro da vila; `requests new` gera um pedido, operador), `stock` (o estoque da vila; `stock day` roda um dia da economia, operador), `census` e `reputation <valor>` (operador).

## Telas

| | |
|---|---|
| ![Vila](docs/prints/1_mundo.png) | ![Ficha do cidadão](docs/prints/2_ficha_do_cidadao.png) |
| ![Painel da vila](docs/prints/3_painel_da_vila.png) | ![Registro de casa](docs/prints/5_registro_de_casa.png) |
| ![Quadro de pedidos](docs/prints/6_quadro_de_pedidos.png) | ![Pedido aceito](docs/prints/7_pedido_aceito.png) |
| ![Mapa territorial](docs/prints/10_mapa_territorial.png) | ![Mapa de uma vila](docs/prints/13_mapa_de_uma_vila.png) |
| ![Conversa](docs/prints/11_conversa.png) | ![Casa por dentro](docs/prints/4_casa_por_dentro.png) |

As fichas têm moldura de madeira e pergaminho, com o aldeão de corpo inteiro no retrato e as necessidades em
ícones. Numa tela com altura de sobra, a ficha do cidadão põe a família embaixo do perfil:

![Ficha em tela alta](docs/prints/9_ficha_em_tela_alta.png)

## Compatibilidade

- **Profissões de outros mods** (como as do Industrial Nexus) funcionam sem nada a fazer: são aldeões
  vanilla com outra profissão, e a ficha usa a chave de tradução `entity.<mod>.villager.<profissão>`.
- **Outros tipos de entidade** viram cidadãos pela tag `villagercivilization:citizens` (tipo de entidade).
- **Codex Arcanum:** o guarda, a torre, o forte e a muralha saíram de lá e agora só existem aqui.

## Desenvolvimento

Precisa do Java 25.

| Comando | O que faz |
|---|---|
| `./gradlew build` | compila, roda os testes e gera o jar em `build/libs` |
| `./gradlew test` | testes de unidade dos modelos |
| `./gradlew runGameTest` | testes dentro de um servidor de verdade |
| `./gradlew runClient` | abre o jogo com o mod |
| `./gradlew runClientGameTest` | abre o jogo, monta uma cena e tira os prints das telas (`build/run/clientGameTest/screenshots`) |

Os moldes `.nbt` da torre, do forte e do marcador da muralha são gerados por
`node tools/aldeia/{torre,forte,muralha}.js`, e as texturas dos blocos e itens por `node tools/texturas/<nome>.js`.

## Roadmap

| Versão | Entrega |
|---|---|
| **0.1** | Identidade, ficha, persistência e reputação básica (feito) |
| **0.2** | Memórias, crimes, testemunhas e relações (feito; a expulsão veio na 0.4, os mensageiros dependem da simulação virtual) |
| **0.3** | Residências, famílias e crescimento (feito; a viagem longa do convite vem com a simulação virtual) |
| **0.4** | Vilas, nomes, territórios e fundação (feito; mapa, limites desenhados no mundo e governo ficam para os reinos) |
| **0.5** | Quadro de pedidos (feito) |
| **0.6** | Economia, necessidades e profissões reais (feito; a produção é uma conta, sem trabalho físico no mundo) |
| **0.7** | Simulação virtual, migração e exploração (feito, com estradas, portos e patrulhas; o conhecimento é da vila, não de cada cidadão, e ainda não há mapa territorial) |
| **0.8** | Reinos, diplomacia e comércio avançado (feito; não há mercador andando no mundo nem tela de diplomacia, e o jogador ainda não governa nem negocia entre reinos) |
| **1.0** | Polimento, compatibilidade e testes (em andamento; ver "Testes e desempenho") |

## Créditos

Criado por Tainan Fermino Peres. O Guarda da Aldeia, a Torre de Vigia, o Forte e a muralha vieram do
Codex Arcanum, do mesmo autor, onde são um porte do Witchery de Emoniph.

## Testes e desempenho

`./gradlew build` roda os testes de unidade e 37 testes de jogo num servidor dedicado de teste. O plano de
testes do documento (seção 13) está coberto assim:

| Item do plano | Onde |
| --- | --- |
| Salvar e reabrir o mundo sem alterar identidade, relações ou estoque | `WorldSaveTest`: o registro inteiro vai e volta do formato de disco, igual campo a campo |
| Migração de dados | `WorldSaveTest`: um mundo no formato anterior (sem estradas, reinos e cargas) abre |
| Descarregar a vila por vários dias e reconciliar sem duplicação | `SimulationGameTest`: dez dias parada, recupera só o limite, ninguém é criado |
| Residência insuficiente, destruída ou inacessível | `HousingGameTest` |
| Crime com e sem testemunhas, propagação de memória | `CitizenGameTest` |
| Missão concorrente, recompensa única, expiração | `SimulationGameTest` (dois jogadores, um pedido) e `RequestGameTest` |
| Benchmark com 1, 10 e 50 vilas lógicas | `SimulationGameTest`, linhas `VC-BENCH` no log |

O que o plano pede e **não** foi testado: mundo existente com vilas geradas, vários jogadores reais,
desconexão no meio de um pedido, e comparação de TPS com o jogo sem o mod.

**Benchmark.** Um dia inteiro (economia, migração, política e comércio) de vilas de 12 habitantes ligadas em
fila, na máquina de desenvolvimento, em sete execuções: 1 vila, cerca de 1 ms; 10 vilas, de 4 a 7 ms;
50 vilas (600 cidadãos), de 11 a 21 ms em média, com pior dia de 42 a 91 ms. No jogo as vilas não rodam o
dia todas juntas: são 4 por segundo, então 50 vilas levam uns 13 segundos para virar o dia, a 1 ou 2 ms por
rodada. São números de vilas só no registro; não medem as entidades carregadas nem a navegação.
