# Fase 32 — Só a parte do mapa em vista

Pedido, depois de abrir a janela com novembro de 2026: "está bom, mas precisa renderizar parte do mapa, precisamos
também programar baixo nível para diminuir o consumo de memória e a velocidade de carregamento". Os dois pedidos
viraram as fases 32 (esta) e 33. "Renderizar parte do mapa" foi lido como carregar e desenhar só a parte em vista,
para abrir mais rápido e gastar menos memória (dito ao usuário, sem resposta contrária).

## O plano

| Fase | O que é |
|---|---|
| 31 | Saltos das brasas em 30 m com o MapBiomas Fogo (PR #32) |
| **32** | **Só a parte do mapa em vista (esta)** |
| 33 | Baixo nível na carga e na memória: cache binário mapeado fora do heap e a fumaça do mês mais rápida |

Na mesma conversa, o usuário disse "quero vender o sistema para o governo". A pesquisa do que o governo precisa está
na nota `Governo - o que precisam` do Obsidian; as fases que saírem dela só entram na fila quando ele escolher.

## O problema

Antes de abrir, a janela monta tudo: o quadro de 61 km em 30 m (2.048 × 2.048 células), as ruas do OpenStreetMap,
o aceiro, o motor, o anel de 300 km (500 × 500 células de 600 m) e o de 2.000 km (500 × 500 de 4 km) com os focos da
América do Sul, as superfícies e estradas dos anéis e as três malhas. Na abertura do usuário em 29/11/2026, a janela
mostrou 263.169 vértices para o quadro, e a fumaça de novembro ficou pronta em 202 s.

## Especificação

**Entra:**
- **A medida da abertura** (`LoadTimer`, no app): o tempo de cada etapa, do começo do `main` até o primeiro quadro
  desenhado, numa linha do console (`carga: janela 0.5 s | quadro 2.3 s | ...`).
- **Os anéis em segundo plano** (`RingBundle`, no app):
  - o relevo, a cobertura e os focos dos anéis de 300 e 2.000 km, as superfícies com as estradas, os lugares do
    OpenStreetMap e as duas malhas são montados numa linha de fundo;
  - a janela abre só com o quadro simulado; quando os anéis ficam prontos, a linha de desenho os põe na GPU, nos
    painéis, na fumaça e na troca de mês, sem mexer no filtro de dias nem na câmera;
  - enquanto isso, o painel diz "Carregando o mapa em volta", a troca de mês espera (o mês novo também troca os focos
    dos anéis), e as vistas 9 e 10 de `--place` e a captura esperam os anéis chegarem;
  - a linha de fundo termina depois do trabalho, para nada do que ela guardou ficar vivo;
  - `--rings=sync` carrega os anéis antes da janela, como antes, só para comparar.
- **Só os blocos na vista** (`TerrainMesh.Tile` e `TileCulling`, no vulkan):
  - os índices de cada malha saem em blocos de 64 × 64 quadrados (8 × 8 blocos no quadro de Manaus, 8 × 8 em cada
    anel, menos os que o buraco esvazia), cada um com a caixa dos seus vértices;
  - a cada quadro, a caixa de cada bloco é testada contra os seis planos da pirâmide da vista (o
    `FrustumIntersection` do JOML), com a altura escalada pelo exagero do momento (tecla V); os blocos vizinhos na
    vista viram um desenho só;
  - `--culling=off` desenha todos, como antes, só para comparar; a captura diz quantos triângulos foram desenhados.

- **Medir sem o teto do monitor** (`--vsync=off`, `Swapchain.choosePresentMode`): o modo imediato, se o driver tiver;
  senão o mailbox; senão o FIFO. Entrou depois da revisão (abaixo).
- **Uma trava por arquivo do cache** (`PathLocks`, no geo), no recorte e no arquivo mensal do INPE: a linha dos anéis e
  a da fumaça pedem o mesmo arquivo ao mesmo tempo na abertura; uma baixa, a outra espera. Entrou depois da revisão.

**Fica de fora:**
- **Menos detalhe longe (nível de detalhe):** ver as decisões, com a medida sem vsync.
- **Os dados em baixo nível** (cache binário mapeado, memória fora do heap, a fumaça mais rápida): é a fase 33.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-vulkan` | `TerrainMesh` (mudou) | índices em blocos de 64 × 64 quadrados, com a caixa de cada bloco | `Landscape` |
| `pyrosim-vulkan` | `TileCulling` (nova) | um bloco na vista ou fora, com a altura escalada pelo exagero | JOML `FrustumIntersection` |
| `pyrosim-vulkan` | `TerrainRenderer` (mudou) | desenha só os blocos na vista, junta os vizinhos, conta os triângulos; `setCulling`; vsync opcional | `TileCulling`, `Swapchain` |
| `pyrosim-vulkan` | `Swapchain` (mudou) | `choosePresentMode`: FIFO com vsync; sem, imediato, mailbox ou FIFO | — |
| `pyrosim-geo` | `PathLocks` (nova) | uma trava por arquivo do cache, dentro do processo | — |
| `pyrosim-geo` | `InpeFocos` (mudou) | o recorte e o arquivo mensal dentro da trava do seu arquivo | `PathLocks` |
| `pyrosim-app` | `LoadTimer` (nova) | o tempo de cada etapa da abertura | — |
| `pyrosim-app` | `RingBundle` (nova) | anéis, superfícies, estradas, lugares e malhas, prontos para a GPU | `Surroundings`, `OsmMap`, `TerrainSurface` |
| `pyrosim-app` | `RegionalMap` (mudou) | `of`: um anel já montado (testes) | — |
| `pyrosim-app` | `MonthLoader` (mudou) | `withRings`: os anéis que chegam depois | — |
| `pyrosim-app` | `FireViewer` (mudou) | anéis em segundo plano, `--rings=sync`, `--culling=off`, a medida | todos acima |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | Cada etapa da abertura é medida desde a anterior, e o total vai do começo ao primeiro quadro | `LoadTimerTest` |
| A02 | Os blocos cobrem todos os índices uma vez, em sequência, e o bloco que o buraco esvazia não entra | `TerrainMeshTest` |
| A03 | A caixa de cada bloco contém os vértices dos seus triângulos e é justa | `TerrainMeshTest` |
| A04 | Bloco na frente entra; atrás, do lado ou além do plano de longe, não; o exagero escala a altura da caixa | `TileCullingTest` |
| A05 | Os anéis saem com superfície, estradas, lugares de cada um e a malha com o buraco certo; sem estradas ou com o Overpass fora, saem sem elas | `RingBundleTest` |
| A06 | A troca de mês recebe os anéis que chegaram depois | `MonthLoaderTest` |
| A07 | A janela abre sem esperar os anéis, e eles aparecem depois, com os focos e as estradas | rodada: `carga:` e `aneis na tela`, capturas |
| A08 | A abertura fica mais curta que com os anéis antes da janela, na mesma versão e sob o mesmo ruído | rodadas alternadas `--rings=sync` × padrão |
| A09 | Com o recorte, a imagem é a mesma de sem ele, e menos triângulos são desenhados de perto | par de capturas sem painéis; contagem de triângulos |
| A10 | A memória depois da abertura não sobe | `--memory` nas rodadas alternadas |
| A11 | O foco escolhido (`--select=strongest`, um clique) continua escolhido quando os anéis chegam, nos dois modos | capturas com `--select=strongest` |
| A12 | Duas linhas pedindo o mesmo arquivo do cache baixam uma vez; arquivos diferentes não esperam um pelo outro | `PathLocksTest` |
| A13 | Com vsync, FIFO; sem, imediato, mailbox ou FIFO, nessa ordem | `SwapchainTest` |

## Medida antes de mudar

O `LoadTimer` mede cada etapa da abertura, do começo do `main` até o primeiro quadro desenhado, e o `--memory` da
fase 18 mede a memória. Três aberturas de novembro de 2026, GPU, com a fumaça e 200 quadros, e três vistas (o quadro,
perto de Manaus e o mapa de 2.000 km) duas vezes cada, sem a fumaça e com 600 quadros.

**A abertura** (as três com a fumaça):

| Etapa | 1 | 2 | 3 |
|---|---|---|---|
| janela (GLFW) | 0,8 s | 0,5 s | 0,7 s |
| quadro (relevo, cobertura, focos, tempo) | 3,2 s | 2,3 s | 3,1 s |
| ruas, aceiro e motor | 1,3 s | 0,9 s | 0,9 s |
| **anéis (relevo, cobertura e focos até 1.000 km)** | **5,1 s** | **4,8 s** | **4,7 s** |
| superfície e estradas dos anéis | 1,0 s | 0,5 s | 0,5 s |
| Vulkan, painéis, malhas e o primeiro quadro | 2,6 s | 3,0 s | 2,2 s |
| **total até o primeiro quadro** | **13,9 s** | **12,1 s** | **12,1 s** |

Os anéis e as suas superfícies levavam 5,2 a 6,1 s, 43% a 44% da abertura. Nas seis aberturas sem a fumaça, o
total foi de 11,2 a 13,0 s, com os anéis em 4,5 a 5,2 s.

**A fumaça** ficou pronta em 4,3 a 5,9 s, não nos 202 s da abertura do usuário: o cálculo de novembro já estava no
cache do dia (`~/.pyrosim/cache/fumaca`). Os 202 s são o primeiro cálculo do dia, e ficam para a fase 33.

**A janela rodando** (sem a fumaça, 600 quadros):

| Vista | Quadros por segundo | Processo depois do GC | Heap vivo |
|---|---|---|---|
| o quadro (a de abertura) | 51,6 e 51,4 | 641 e 644 MB | 135 MB |
| perto de Manaus (`--place=1`) | 53,2 e 52,9 | 642 e 638 MB | 134 MB |
| o mapa de 2.000 km (`--place=10`) | 52,1 e 51,9 | 637 e 645 MB | 135 MB |

A velocidade é a mesma de perto e de longe, e a janela aloca 10,8 a 11,3 MB/s rodando. Nas aberturas com a fumaça, a
alocação foi de 385 a 454 MB/s, mas é a fumaça carregando em segundo plano nos mesmos segundos, não a janela.

## Resultados

### Uma máquina com ruído

A primeira série de depois (as mesmas aberturas e vistas, as vistas sem o recorte e um par de imagens) saiu muito mais
lenta em tudo, inclusive nas etapas que esta fase não mexeu: o quadro levou 9,5 a 15 s nas aberturas e vistas e 7,3 a
53,4 s contando as outras (antes, 2,3 a 3,3 s), a janela do GLFW 1,2 a 3,5 s (antes, 0,5 a 0,8 s), e a janela rodou a
7 a 37 quadros por segundo. A segunda série também (o quadro de 3,3 a 17 s). Na hora, a CPU estava
parada; o processo que mais gastou nos 5 s medidos foi o antivírus do Windows, e o IntelliJ estava aberto com 2,5 GB.
Com esse ruído, comparar com as medidas da manhã não vale. As duas séries ficaram de fora, e a comparação foi refeita
**na mesma versão, alternando as duas formas rodada a rodada** (`--rings=sync` e o padrão; `--culling=off` e o
padrão), com o quadro como controle: ele não mudou de código e mostra quanto a máquina pesava em cada rodada.

### A abertura

Oito pares alternados, sem a fumaça e com 200 quadros:

| Par | Anéis antes da janela: 1º quadro, com os anéis | Em segundo plano: 1º quadro | Em segundo plano: anéis na tela | Quadro, controle (antes / fundo) |
|---|---|---|---|---|
| 1 | 11,7 s | 10,0 s | 13,6 s | 2,5 / 4,7 s |
| 2 | 17,8 s | 8,0 s | 12,7 s | 6,9 / 3,0 s |
| 3 | 12,3 s | 7,8 s | 11,5 s | 3,1 / 3,3 s |
| 4 | 10,2 s | 6,7 s | 10,9 s | 2,8 / 2,7 s |
| 5 | 10,6 s | 7,5 s | 11,4 s | 2,8 / 2,9 s |
| 6 | 9,5 s | 8,4 s | 13,3 s | 2,5 / 3,3 s |
| 7 | 13,8 s | 7,7 s | 12,5 s | 3,9 / 3,3 s |
| 8 | 14,3 s | 8,0 s | 12,2 s | 4,4 / 3,0 s |
| **mediana** | **12,0 s** | **7,9 s** | **12,4 s** | 3,0 / 3,2 s |

- **A janela abre antes em todos os oito pares,** de 1,1 a 9,8 s antes (mediana da diferença: 4,0 s).
- **Os anéis aparecem na mesma hora de antes:** na versão antiga, eles aparecem com o primeiro quadro; contra ele, a
  mediana da diferença é de −0,05 s (de 5,1 s antes a 3,8 s depois). A montagem deles disputa a máquina com o Vulkan e
  a malha do quadro, que agora correm juntos.
- Na versão antiga, a linha "aneis na tela" do console sai no fim da montagem, antes do GC e do primeiro quadro (0,6 a
  1,4 s antes de os anéis aparecerem de fato); por isso, a coluna da versão antiga é o primeiro quadro.

### Um vazamento achado na medida

Nos cinco primeiros pares, o heap vivo depois de 200 quadros era de 163 MB com os anéis em segundo plano, contra
135 MB com eles antes da janela: 28 MB, o tamanho das duas malhas dos anéis. A variável local da tarefa no `main`
continuava viva durante todo o laço (o `main` só termina quando a janela fecha) e segurava o resultado com as malhas.
Com ela zerada depois de passar a tarefa à janela, os pares 6 a 8 deram o mesmo heap vivo:

| Pares 6 a 8 | Heap vivo | Heap reservado | Processo |
|---|---|---|---|
| anéis antes da janela | 135, 135 e 134 MB | 192 MB | 642, 654 e 672 MB |
| em segundo plano | 135, 135 e 135 MB | 196 MB | 673, 664 e 676 MB |

O processo ficou 31, 10 e 4 MB acima nos pares 6 a 8. A memória reservada do heap difere só 4 MB, então isso não
explica a diferença; o que sustenta "não sobe" é o heap vivo igual, que é o que o programa segura, e a variação do
próprio processo entre as rodadas da versão antiga (642 a 672 MB). São só três pares.

### Só os blocos na vista

Três pares alternados em cada vista, sem a fumaça e com 600 quadros:

| Vista | Triângulos desenhados | Quadros por segundo com o recorte | Sem o recorte |
|---|---|---|---|
| perto de Manaus (`--place=1`) | 103.288 de 1.489.232 (6,9%) | 50,2, 50,7 e 50,4 | 50,7, 51,0 e 50,9 |
| o quadro (a de abertura) | 681.644 de 1.489.232 (45,8%) | 49,9 (par 3; os pares 1 e 2 ficaram de fora, abaixo) | 32,1, 50,4 e 48,3 |
| o mapa de 2.000 km (`--place=10`) | 1.376.336 de 1.489.232 (92,4%) | 49,6, 50,3 e 49,0 | 37,5, 50,9 e 51,0 |

- **A imagem não muda:** as capturas sem os painéis do quadro de abertura, com e sem o recorte, são iguais pixel a
  pixel (0 diferenças em 958.720 pixels).
- **Com vsync, a velocidade não diz nada sobre a geometria:** a janela troca os quadros no modo FIFO, preso ao monitor
  (60 Hz, inferido: antes da fase, 601 quadros em 11,3 a 11,7 s, com a partida incluída). Os 50 a 53 quadros por
  segundo de todas as vistas, com e sem o recorte, são esse teto. (A primeira versão deste documento concluiu, daí, que
  a geometria não pesava; a revisão mostrou que a medida não permitia essa conclusão.)
- **Sem vsync** (`--vsync=off`, só para medir; na série 2, o console confirma o modo imediato; na série 1, as médias
  acima de 60 quadros por segundo mostram que não era o FIFO), duas séries alternadas, com 1.500
  quadros. Na tabela, a diferença de cada par (com o recorte contra sem, a mesma vista):

| Vista | Triângulos | Série 1 (3 pares) | Série 2 (4 pares) |
|---|---|---|---|
| perto de Manaus | 6,9% | −24,6%, +18,2% e +4,0% | −4,4%, +3,1% e −16,0% (um par caiu) |
| o quadro (a de abertura) | 45,8% | −3,7%, +4,6% e +4,3% | +18,1%, −11,7% e −6,0% (um par caiu) |
| o mapa de 2.000 km | 92,4% | −3,3%, +2,3% e −0,5% | −28,4%, +3,7%, −10,7% e +39,2% |

  - **Série 1:** os anéis em segundo plano. De 34% a 41% de cada rodada passou antes de eles chegarem, com a cena sem
    eles e, no mapa de longe, ainda na vista de abertura (o `--place=10` só vale quando os anéis chegam). A primeira
    versão deste documento comparou as medianas dos grupos (+7%, +4%, 0%) e leu nelas um ganho que acompanhava a
    fração tirada; a revisão mostrou que, par a par, de perto, o ruído vai de −25% a +18%.
  - **Série 2:** refeita com `--rings=sync`, para a cena e a vista finais valerem desde o primeiro quadro. Um processo
    Java de outro projeto (JDK 21 com o agente do Maven, perto de 4 núcleos) rodava na máquina, e o controle chegou a
    10,1 s. Dois pares caíram por um defeito antigo da captura (abaixo, na verificação). Num terceiro, o par 4 da
    vista de abertura, a rodada com o recorte saiu com a câmera afastada (todos os triângulos na vista, o mapa de
    2.000 km na escala de 200 km), o mesmo sintoma dos pares 1 e 2 da série com vsync; esse par já tinha caído.
  - **Conclusão: nesta máquina, com esse ruído, o efeito do recorte na velocidade não é mensurável.** As diferenças
    par a par vão de −28% a +39% e não seguem a fração de triângulos tirada. A medida não separa o custo da geometria
    do resto do quadro (o passo da simulação na mesma GPU, a cópia do estado de 4 MB, os painéis, a pintura de cada
    pixel). O que ficou medido é a quantidade de triângulos desenhados e a imagem igual.
- **Duas capturas de fora:** nos pares 1 e 2 da vista de abertura com o recorte, a captura saiu com a câmera afastada,
  no mapa de 2.000 km (escala de 200 km), com todos os triângulos na vista, embora os argumentos fossem os do par 3. O
  código não mexe na câmera nessa vista. A hipótese, não registrada no log, é uma entrada de fora: a janela abre na
  frente e pega o foco, e uma rolagem do mouse ou a tecla 9 nesse momento afastam a câmera. As duas contagens ficaram
  de fora; a velocidade delas (52,3 e 49,9) não muda a conclusão.
- As duas rodadas sem o recorte a 32 e 37 quadros por segundo são o ruído da máquina com a janela já rodando: a de 37
  teve o controle mais alto da série (5,6 s), a de 32 não (3,3 s), e as outras duas da mesma vista ficaram em 48 a 51.

![Os anéis em volta, chegados depois da abertura, no mapa de 2.000 km](img/aneis-em-segundo-plano-2026-11.png)

Novembro de 2026 no mapa de 2.000 km (`--place=10`), com os anéis que chegaram depois da abertura: as estradas, os
focos do anel de 300 km e o calor do de 2.000 km.

**Depois da correção do gate** (abaixo), o par sem painéis saiu de novo igual pixel a pixel
(0 de 958.720), com os mesmos 681.644 triângulos na vista de abertura e 103.288 perto de Manaus.

## Decisões

- **Os anéis, e não o quadro, saíram da abertura:** a medida mostrou os anéis como a maior etapa, e o quadro simulado
  é o que a janela mostra primeiro (a propagação, os focos do mês, os painéis). Carregar o quadro aos pedaços mexeria na
  simulação, que precisa dele inteiro.
- **O recorte ficou:** é o que o pedido descreve (desenhar a parte em vista), não muda a imagem e não custa memória (as
  caixas de 64 blocos por malha). O efeito dele na velocidade não foi mensurável nesta máquina: com vsync, a janela
  fica no ritmo do monitor; sem, o ruído é maior que qualquer diferença. A escolha de manter o recorte foi feita depois
  de ver isso, e está dita aqui.
- **Menos detalhe longe ficou de fora:** é onde o recorte tira pouco (de longe, 92% dos triângulos estão na vista), mas
  o ganho possível não foi medido, e um nível de detalhe por bloco traz frestas entre blocos de níveis diferentes
  (saias ou costura). Fica como possibilidade, para uma máquina ou uma medida (o tempo da GPU) que mostre o custo da
  geometria.
- **A troca de mês fica bloqueada enquanto os anéis chegam,** em vez de trocar os focos deles depois: os anéis levam
  segundos, e assim não há dois carregamentos do mesmo anel ao mesmo tempo. Pela linha de comando (`--load-month`), o
  pedido espera e é feito quando eles chegam; pelo teclado ou pelos botões, o pedido é ignorado, e o painel mostra
  "Carregando o mapa em volta".
- **A medida de antes** usou o `LoadTimer` sobre o fluxo antigo, numa versão que não ficou em nenhum commit; o
  `--rings=sync` é o jeito reproduzível de refazer o fluxo antigo, e foi ele que entrou nas comparações alternadas.

## Verificação

- **Gate de base:** `PASSED`, sem nada a refazer desde a fase 31.
- **Gate da fase:** barrou uma vez (branches do vulkan em 41%, limite 42%, com a junção de trechos dentro do
  `TerrainRenderer`, sem teste); a junção saiu para `TileCulling.visibleRuns`, com teste. Depois, `PASSED` com 663
  testes e, com o teste do mutante K05 e a catraca nova, `PASSED` com 664 testes, sem falha nem teste pulado. Com as
  correções da revisão, `PASSED` com 669 testes e, com as do segundo ciclo, com 671 (25 novos na fase). Nenhum limite
  foi baixado; a catraca do vulkan subiu para 30% de linhas e 44% de branches (medidos 31,0% e 44,1%) e depois para
  31% e 45% (medidos 31,3% e 45,5%).
- **TDD:** os testes do `RingBundle`, do `MonthLoader.withRings` e do `visibleRuns` falharam antes do código (não
  compilavam). Os do `LoadTimer`, dos blocos da `TerrainMesh` e do `TileCulling.visible` foram escritos junto com o
  código e não foram vistos falhando; foram para os mutantes.
- **Mutantes:** 20, todos mortos (16 do código da fase e 4 das correções da revisão). O K05 (a caixa sem o quarto vértice de cada quadrado) sobreviveu na primeira rodada:
  os outros quadrados do bloco cobrem esses vértices, menos o canto do último quadrado, e nenhum teste tinha esse canto
  como o único alto. Um teste novo (`aCaixaPegaOCantoQueSoOUltimoQuadradoTem`) o matou.

| ID | Mutação | Morto por |
|---|---|---|
| K01 | a etapa medida desde o começo | `cadaEtapaMedeDesdeAAnterior` |
| K02 | o total sem a casa decimal | os dois testes do `LoadTimer` |
| K03 | o bloco sem limite de linhas | blocos, caixas e `RingBundleTest` |
| K04 | o bloco vazio entra | `blocoQueOBuracoEsvaziaNaoEntra` |
| K05 | a caixa sem o quarto vértice | `aCaixaPegaOCantoQueSoOUltimoQuadradoTem` (na segunda rodada) |
| K06 | todo bloco começando no índice 0 | blocos e caixas |
| K07, K08 | a altura de baixo, ou a de cima, sem o exagero | `comODobroDoExageroUmBlocoNaAlturaDaCameraSobeParaForaDaVista` |
| K09 | o anel de 2.000 km com o buraco do quadro, não o do anel de 300 km | `osDoisAneisSaem...` |
| K10, K11 | as estradas fora da superfície; os lugares perdidos | `osDoisAneisSaem...` |
| K12 | a malha de perto sem o exagero | `osDoisAneisSaem...` |
| K13 | o carregador sem os anéis novos | `MonthLoaderTest` |
| K14 | cada bloco um trecho | `semORecorteTodosOsBlocosSeguidosViramUmTrecho` |
| K15 | o recorte mesmo desligado | `semORecorteTodosOsBlocosSeguidosViramUmTrecho` |
| K16 | o fim do trecho no começo do bloco | os três testes de trechos |
| K17 | sem a trava por arquivo | `duasLinhasPedindoOMesmoArquivoBaixamUmaVez` |
| K18 | sem vsync mesmo pedindo | `comVsyncSempreFifo` |
| K19 | o mailbox antes do imediato | `semVsyncImediatoSeHouverDepoisMailboxDepoisFifo` |
| K20 | uma trava só para todos os arquivos | `arquivosDiferentesNaoEsperamUmPeloOutro` (o teste novo do segundo ciclo; o antigo, numa linha só, deixaria passar) |

- **Sem teste de unidade** (precisam da GPU e da janela): o desenho por trechos no `TerrainRenderer` e o `applyRings`
  da janela. Foram conferidos nas rodadas: as capturas iguais pixel a pixel, as contagens de triângulos e os anéis na
  tela com estradas, focos e painéis.
- **Revisão independente, primeiro ciclo:** `CHANGES_REQUIRED`. O que mudou:
  - (`HIGH`) a chegada dos anéis apagava o foco escolhido, e isso quebrava o `--select=strongest` da fase 17, inclusive
    com `--rings=sync`. O código zerava a seleção achando que os números dos marcadores mudavam, mas os do quadro vêm
    primeiro no HUD. A seleção agora fica; as capturas com `--select=strongest`, nos dois modos, saíram com o cartão do
    foco de 60,4 MW de 13/11.
  - (`MEDIUM`) a linha dos anéis e a da fumaça pediam o mesmo arquivo do INPE ao mesmo tempo, sem trava. No mês
    corrente, com o recorte de mais de 6 h, as duas baixariam o CSV da América do Sul (110 a 180 MB). Agora há uma trava
    por arquivo do cache (`PathLocks`), com teste: duas linhas, um download.
  - (`MEDIUM`) a janela troca os quadros em FIFO, presa ao monitor, e o documento concluía, pela média de quadros por
    segundo, que a geometria não pesava. Entrou `--vsync=off`, só para medir, e a medida sem o teto (acima).
  - (`LOW`) o texto dos "anéis na tela" da versão antiga (a mediana passou de +0,7 s para −0,05 s), a explicação da
    memória do processo, a troca de mês pelo teclado (ignorada, não "espera"), e os limites da fumaça junto com os
    anéis, da captura quando os anéis falham e do `.part` ao fechar a janela.
  - (`INFO`) o exagero dos anéis passou a sair da mesma regra do quadro; a tecla 9 voltou ao console com
    `--rings=sync`; o README diz de onde veio o vazamento; as capturas descartadas são uma hipótese.
  - Os mutantes das correções (K17 a K19: sem a trava, sem vsync mesmo pedindo, mailbox antes do imediato) morreram.
    Gate `PASSED` com 669 testes.
- **Revisão independente, segundo ciclo:** `APPROVED`, com os achados do primeiro ciclo resolvidos e estes novos:
  - (`MEDIUM`) a medida sem vsync não sustentava "o ganho acompanha o que o recorte tira": a comparação era de medianas
    de grupo, e um terço de cada rodada foi antes dos anéis. A medida foi refeita com `--rings=sync` (série 2) e a
    conclusão reescrita: o efeito não é mensurável aqui.
  - (`LOW`) o teste "arquivos diferentes não esperam" pegava as duas travas na mesma linha, e uma trava única para todos
    os arquivos passaria (as travas do Java são reentrantes). O teste agora usa duas linhas; o mutante K20 (uma trava
    só) morreu.
  - (`LOW`) o uso da trava no `InpeFocos` e o contrato da ordem dos marcadores do `ViewerHud` sem teste: declarados nos
    limites, e o contrato comentado onde a lista é montada. (`LOW`) a trava é só do processo: nos limites.
  - (`INFO`) o modo de apresentação passou a sair no console ("apresentacao: imediato"); o "Como reproduzir" ganhou o
    `--vsync=off` e o `--select=strongest`; o javadoc da janela cita as três opções de medida; a sobrecarga sem uso da
    swapchain saiu; dois detalhes de texto.
- **Revisão independente, terceiro ciclo** (o último): `APPROVED`. Conferiu a captura gravada antes da apresentação
  (a cerca cobre a cópia e a barreira para o host; o semáforo da apresentação continua sinalizado; a imagem termina em
  `PRESENT_SRC`), o teste de duas linhas contra a trava única, os números das duas séries contra os logs e que nenhum
  texto afirma ganho de velocidade do recorte. Três `LOW` aplicados depois dele, sem um quarto ciclo (o limite da
  esteira é três): a causa da queda da captura deixou de culpar o modo imediato; a terceira captura com a câmera
  afastada foi declarada; a folga do teste de duas linhas subiu (2 s para 8 s; o mutante K20 continua morrendo, porque
  a linha presa só solta depois da espera). E três de texto: a mensagem dos anéis com `--rings=sync`, a frase do pixel a
  pixel no README e duas palavras.
- **Um defeito antigo da captura, achado na série 2:** duas das 24 rodadas sem vsync caíram com
  `NullPointerException` ao gravar a captura. Desde a fase 3, a captura era gravada depois de apresentar o quadro; se a
  apresentação pedisse uma swapchain nova, ela destruía o buffer da captura antes da gravação. As duas rodadas ficaram
  paradas 16 min e 3 min antes de cair (as outras levaram de 27 s a 1,5 min), o que aponta para a janela minimizada e
  restaurada no meio da captura, o que refaz a swapchain com ou sem vsync (hipótese; o log não registra). A captura
  agora é gravada antes da apresentação (a cerca já garante que a cópia terminou). Conferido: o par sem painéis saiu
  igual pixel a pixel e com o mesmo MD5 de antes da correção, e duas rodadas sem vsync gravaram normalmente. O cenário
  da queda não foi reproduzido, e não há teste de unidade (Vulkan).

## Limites

- **A máquina tinha ruído:** os tempos absolutos variam muito entre rodadas (o quadro, que não mudou, foi de 2,5 a
  6,9 s nos pares e até 17 s nas séries descartadas). As conclusões vêm das comparações alternadas na mesma versão.
- **O ganho é a janela abrir antes, não o mapa inteiro:** os anéis aparecem quase na mesma hora de antes. Numa máquina
  com menos núcleos, onde os anéis e o Vulkan disputam mais, o ganho pode ser menor.
- **O efeito do recorte na velocidade não foi mensurável** (Intel UHD, com outro processo pesado numa das séries): com
  vsync, a janela fica no ritmo do monitor; sem, as diferenças par a par (−28% a +39%) são ruído. Medir o tempo da GPU
  (timestamp queries) separaria o custo da geometria.
- **A média de quadros por segundo de uma rodada** é desde o começo do laço: inclui a partida e o quadro em que os
  anéis entram na GPU e os painéis são refeitos.
- **A captura abre a janela na frente:** uma rolagem do mouse ou uma tecla nesse momento muda a vista. Três capturas
  saíram com a câmera afastada, as três na vista de abertura com o recorte; a causa (uma entrada de fora) é hipótese, e
  nas rodadas sem o recorte a contagem de triângulos não mostraria uma câmera mexida. A linha da captura não diz onde
  a câmera estava.
- **As comparações alternadas rodaram sem a fumaça.** Com ela, a linha dos anéis e a da fumaça agora correm ao mesmo
  tempo na abertura. A trava por arquivo do cache (acima, na revisão) impede que as duas baixem o mesmo arquivo do INPE,
  mas a disputa pela CPU e pelo disco entre elas não foi medida.
- **A trava é só dentro do processo.** Dois processos ao mesmo tempo (o boletim diário agendado da fase 29 com a janela
  aberta, duas janelas, uma rodada `farmap`) ainda podem baixar o mesmo arquivo duas vezes, o que é seguro (cada um
  grava num `.part` e troca de uma vez). Num mês passado, com os dois recortes vencidos ao mesmo tempo, um processo pode
  apagar o arquivo inteiro enquanto o outro vai recortá-lo (hipótese, janela estreita: o outro dá erro de arquivo
  ausente). Uma trava entre processos seria um `FileChannel.lock` num arquivo ao lado.
- **O uso da trava no `InpeFocos` não tem teste:** o `PathLocksTest` testa a trava, mas tirar o `withLock` do recorte
  ou do arquivo mensal passaria nos testes (o endereço do INPE não é configurável, e o teste precisaria de um servidor
  local). A seleção mantida na chegada dos anéis também depende de um contrato do `ViewerHud` (os marcadores do quadro
  primeiro), comentado onde a lista é montada, sem teste: montar o HUD pede um mês inteiro carregado.
- **Se os anéis falham** (sem rede e sem cache), a janela segue sem eles e mostra o erro por alguns segundos; uma
  captura com `--place=9` ou `10` sai na vista do quadro, com saída 0.
- **Fechar a janela com os anéis carregando** mata a linha de fundo sem terminar o download: pode sobrar um `.part` no
  cache (o arquivo do cache nunca fica pela metade, porque só aparece pela troca atômica). A linha da fumaça já era
  assim.
- **Sem nível de detalhe:** cada bloco é desenhado inteiro, na resolução da malha.
- **O primeiro cálculo da fumaça do dia** (202 s na abertura do usuário) continua igual: é a fase 33.

## Como reproduzir

```powershell
# a abertura, com o tempo de cada etapa ("carga:") e quando os anéis aparecem ("aneis na tela")
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --memory"
# como antes da fase: os anéis antes da janela, ou todos os blocos desenhados
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --memory --rings=sync"
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --memory --culling=off"
# uma captura conta os triângulos desenhados: --capture=arquivo.png --frames=600
# o custo do quadro sem o teto do monitor (o console diz o modo de apresentação), com a cena completa desde o início
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --smoke=off --rings=sync --vsync=off --place=1 --capture=perto.png --frames=1500"
# a seleção do foco mais forte, que fica quando os anéis chegam
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --select=strongest"
```

As rodadas alternadas desta fase usaram `--smoke=off` e `--capture`: 200 quadros nas aberturas, 600 nas vistas com
vsync e 1.500 nas vistas sem vsync.
