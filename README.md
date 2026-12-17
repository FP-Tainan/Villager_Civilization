# Villager Civilization

*Um mundo que vive sem depender do jogador.*

Mod de Fabric para o Minecraft Java 26.4 que transforma aldeões em cidadãos persistentes e vilas em
sociedades. O plano completo está em [Villager_Civilization_Projeto.pdf](Villager_Civilization_Projeto.pdf).

## O que já existe (0.1)

- **Identidade.** Todo aldeão que aparece no mundo vira um cidadão com nome, sobrenome, gênero, idade,
  personalidade (seis traços), comidas e passatempo preferidos. O nome aparece ao olhar para ele.
- **Persistência.** O cidadão mora num registro do mundo (`data/villagercivilization/citizens`), separado
  da entidade: a entidade só guarda o UUID lógico.
- **Ficha.** Agachado e de mão vazia, clique com o botão direito num aldeão.
- **Reputação por jogador**, de -100 a +100. Agredir um aldeão custa -25 com a vítima e -13 com quem viu;
  matar um aldeão ou um golem pesa em quem presenciou. Sem testemunha, ninguém fica sabendo.
  Um cidadão hostil (até -25) se recusa a negociar.
- **Vila murada**, trazida do Codex Arcanum: vilas maiores e em mais biomas, Torre de Vigia, Forte, muralha
  com portões em volta das ruas e o **Guarda da Aldeia**, que defende os moradores e ataca quem ele tem
  por inimigo (até -75).
- **Comando `/vc`**: `info` (registro do cidadão mais próximo), `census` e `reputation <valor>` (operador).

## Compatibilidade

- **Profissões de outros mods** (como as do Industrial Nexus) funcionam sem nada a fazer: são aldeões
  vanilla com outra profissão, e a ficha usa a chave de tradução `entity.<mod>.villager.<profissão>`.
- **Outros tipos de entidade** viram cidadãos pela tag `villagercivilization:citizens` (tipo de entidade).
  O guarda do Codex Arcanum (`thaumcraft:village_guard`) já está nela.
- **Com o Codex Arcanum instalado**, este mod não acrescenta a torre, o forte e a muralha dele próprio,
  para a vila não receber tudo em dobro.

## Desenvolvimento

Precisa do Java 25.

| Comando | O que faz |
|---|---|
| `./gradlew build` | compila, roda os testes e gera o jar em `build/libs` |
| `./gradlew test` | testes de unidade dos modelos |
| `./gradlew runGameTest` | testes dentro de um servidor de verdade |
| `./gradlew runClient` | abre o jogo com o mod |

Os moldes `.nbt` da torre, do forte e do marcador da muralha são gerados por
`node tools/aldeia/{torre,forte,muralha}.js`.

## Roadmap

| Versão | Entrega |
|---|---|
| **0.1** | Identidade, ficha, persistência e reputação básica (feito) |
| 0.2 | Memórias, crimes, testemunhas e relações |
| 0.3 | Residências, famílias e crescimento |
| 0.4 | Vilas, nomes, territórios e fundação |
| 0.5 | Quadro de pedidos |
| 0.6 | Economia, necessidades e profissões reais |
| 0.7 | Simulação virtual, migração e exploração |
| 0.8 | Reinos, diplomacia e comércio avançado |
| 1.0 | Polimento, compatibilidade e testes |

## Créditos

Criado por Tainan Fermino Peres. O Guarda da Aldeia, a Torre de Vigia, o Forte e a muralha vieram do
Codex Arcanum, do mesmo autor, onde são um porte do Witchery de Emoniph.
