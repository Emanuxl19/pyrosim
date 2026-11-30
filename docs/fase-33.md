# Fase 33 — Baixo nível na carga e na memória

Pedido, na fase 32: "precisamos também programar baixo nível para diminuir o consumo de memória e a velocidade de
carregamento". Em 29/11/2026, depois do rascunho (nota `Rascunho - fase 33` do Obsidian), o usuário escolheu:

- **o escopo:** "Fumaça e carga; memória só medida". A fase acelera a fumaça do mês e troca a decodificação da carga
  por um cache binário pronto; a memória fora do heap só é medida, e o corte vira a fase 34;
- **a fumaça:** "Os dois". Só o dia novo calculado (um ponto de partida guardado) e a grade mais barata;
- **a fidelidade:** "Tolerância fixada antes". Igual bit a bit onde a conta não muda; onde mudar, uma tolerância
  escrita aqui antes da rodada.

## O plano

| Fase | O que é |
|---|---|
| 32 | Só a parte do mapa em vista (PR #33) |
| **33** | **Baixo nível na carga e na memória (esta)** |
| 34 | O corte da memória fora do heap, com a medida desta fase |

O item 34 entrou no fim da fila e não empurrou nada.

## O problema

**A fumaça do mês.** Na abertura do usuário em 29/11/2026, a fumaça de novembro ficou pronta em 202 s (fase 32). Na
fase 27, o mesmo mês levava de 39 a 43 s em lote, e as grades de 125 × 125 eram quase todo o tempo (de 0,37 a 0,40 s
cada). A fase 30 pôs 4 puffs por foco (a queima pelo ciclo do dia), e o teste do passado foi de 1.355 para 4.559 s. Pelo
código:

- **o cache do mês corrente vence todo dia:** o nome tem o último dia (`fumaca_2026-11_ate_28.bin`), e "hoje" é UTC;
- **nada de ontem é aproveitado:** o mês é refeito desde o aquecimento (22/10, para novembro): (10 + 28) × 48 = 1.824
  passos de meia hora, 672 medidas em Manaus e 112 grades;
- **o vento e o CAMS também têm o último dia no nome:** o período inteiro é baixado de novo a cada dia (o arquivo do vento
  de 28/11 tem 4.002.882 bytes; cada dia acrescenta uns 104 KB);
- **com o cache do dia pronto, a janela ainda lê os focos, o vento e o CAMS** só para saber o último dia: de 4,3 a 5,9 s
  (fase 32) e, na fase 27, 2,3 GB alocados em 7 s.

**A carga com o cache quente.** Na fase 32, o quadro (relevo, cobertura, focos, tempo) levou de 2,3 a 3,3 s, e os anéis
de 4,5 a 5,2 s. Com tudo no disco, a abertura ainda decodifica:

- o WorldCover a 10 m do quadro (uns 6.150 × 6.150 pixels, em 4 blocos);
- os mesmos 4 blocos a 1/20 para o anel de 300 km, com cada bloco interno de 1.024 × 1.024 descomprimido inteiro;
- 241 PNGs do Terrarium (196 no zoom 13, 25 no 9, 20 no 6);
- o CSV do INPE (o do Brasil para o quadro, o recorte da América do Sul para os anéis e a fumaça);
- 37 MB de XML do Overpass.

**A memória.** O processo tem de 620 a 700 MB, com 135 MB de heap vivo, 56 MB de buffers diretos e 49 MB fora do heap
(metaspace e código). Uns 320 a 400 MB nenhuma medida da JVM explica (conta com faixas de rodadas diferentes).

## Especificação

**Entra:**

- **A fumaça, só o dia novo** (`SmokeCheckpoint`, no app):
  - no começo do último dia de cada cálculo, os puffs vivos (o instante, as posições, as massas, as idades, as
    etiquetas) vão para um arquivo ao lado do cache do mês, com uma impressão digital das entradas até ali: os puffs
    soltos antes do instante, as horas de vento que eles usaram, os parâmetros e o passo;
  - no dia seguinte, o cálculo parte desse ponto e anda só o último dia e o dia novo. Os campos e Manaus dos dias de antes
    saem do cache de ontem;
  - impressão digital diferente, ponto ausente ou estragado: o mês é refeito desde o aquecimento, como hoje;
  - fica só o ponto mais novo de cada mês, e o cache de dias anteriores do mês corrente sai do disco.
- **A grade mais barata** (`PuffModel.addConcentrationGrid`, no core):
  - os laços em grupos de puffs e faixas de linhas da grade, com cada ponto somando os puffs na mesma ordem de hoje;
  - cada fator de fora além de 6σ, como na conta pontual de Manaus, e só as colunas e as linhas dentro de 6σ somando,
    dentro da tolerância abaixo (entrou depois da medida; ver "Medida antes de mudar");
  - a grade de hoje fica como `addConcentrationGridPerPuff`, a referência dos testes e do `--smoke=exact`.
- **O cache do dia sem ler o vento** (`SmokeMonth.load`): no mês corrente, o último dia sai dos focos (do cache binário
  dos focos); se o cache do dia existe, ele é lido sem baixar nem ler o vento e o CAMS.
- **A medida da fumaça por etapa:** o tempo dos focos, do vento, dos passos, de Manaus, das grades e da gravação, na
  `smokeview` e na janela. (Mudou na execução, declarado: o código separa só a leitura e o cálculo; a divisão dentro do
  cálculo sai do JFR, como na medida de antes, agora na `--tolerancia`.)
- **O cache binário pronto** (`BinaryCache`, no geo):
  - um arquivo por produto com um cabeçalho: a marca, a versão do formato e a chave (o nome, o tamanho e a data de cada
    arquivo de origem, a grade e a versão da conta), e as seções (arrays de bytes, floats, doubles, ints, longs e textos);
  - gravado num temporário trocado no fim;
  - lido por `FileChannel.map` num `MemorySegment` de uma arena confinada, copiado para os arrays de hoje, com a arena
    fechada antes de devolver (o arquivo deixa de estar mapeado e pode ser trocado no Windows);
  - chave diferente, arquivo cortado ou de outra versão: refaz do jeito de hoje e grava de novo.
- **Os produtos do cache binário:**
  - as camadas de cada grade: as classes do WorldCover e o relevo do Terrarium, do quadro e dos dois anéis
    (`MonthScenario`, `RegionalMap`);
  - o OpenStreetMap na grade: as ruas da cidade e as vias e os lugares de cada anel (`OsmMap`);
  - os focos do INPE de cada arquivo dentro da caixa da grade, em colunas (`InpeFocos.read`).
- **A medida da carga por etapa:** dentro do quadro e dos anéis (cobertura, relevo, focos, tempo, ruas), com o tempo e a
  alocação de cada etapa.
- **A comparação na mesma versão,** como na fase 32:
  - `--smoke=exact` faz a fumaça do jeito de hoje (o mês inteiro, a grade de hoje);
  - `--cache=off` carrega sem o cache binário;
  - as rodadas alternam as duas formas, com uma etapa que não muda como controle.
- **A memória, só medida:**
  - o NMT da JVM (`-XX:NativeMemoryTracking=summary` e `jcmd`);
  - os contadores do Windows (bytes privados, working set e memória de GPU do processo);
  - rodadas com `--engine=cpu` e `--engine=gpu`;
  - uma tabela do que explica o processo, sem corte.

**Fica de fora:**
- o corte da memória fora do heap e o terreno numa cópia só (`Landscape` sobre `MemorySegment`), que vão para a fase 34;
- as malhas prontas no cache, a menos que a medida mostre a montagem delas entre as maiores etapas;
- a grade da fumaça na GPU (disputaria a Intel UHD com a simulação e o desenho);
- qualquer mudança no modelo da fumaça;
- o nível de detalhe longe (fase 32).

**Tolerância, fixada antes da rodada.** Vale para o que mudar a conta da grade. A recorrência da gaussiana estava
prevista; depois da medida, quem entrou foi o corte em 6σ (abaixo, em "Medida antes de mudar"):
- em cada grade, a maior diferença de uma célula para a conta de hoje fica abaixo de 10⁻⁶ do máximo daquela grade;
- na `smokeview`, a média absoluta do campo do dia contra o exato em Manaus não sobe mais que 1 ponto percentual em
  relação ao caminho de hoje, na mesma rodada.

Todo o resto (o ponto de partida, a grade em blocos, os caches) tem que sair igual bit a bit.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-core` | `PuffModel` (muda) | `State`, `state()` e `resume()`: os puffs para guardar e retomar; a grade em grupos de puffs e faixas de linhas, com o corte em 6σ; a grade de antes como `addConcentrationGridPerPuff` | — |
| `pyrosim-geo` | `BinaryCache` (nova) | o arquivo com tipo, chave e seções, gravado num temporário trocado de uma vez e lido por `FileChannel.map` numa arena confinada; o carimbo das fontes; desligado por `pyrosim.cache.binario=off` | FFM do Java 25 |
| `pyrosim-geo` | `InpeFocos` (muda) | os focos da caixa da grade pelo cache, em colunas, dentro da trava por arquivo | `BinaryCache`, `PathLocks` |
| `pyrosim-geo` | `OsmMap` (muda) | as ruas na grade e as vias e os lugares do mapa regional pelo cache | `BinaryCache` |
| `pyrosim-geo` | `RealLandscape` (muda) | as classes e as elevações da grade pelo cache, abrindo a fonte só quando o cache não serve | `BinaryCache` |
| `pyrosim-geo` | `WorldCover` (muda) | a descrição da fonte (os blocos ou os níveis, com o tamanho e a data) para a chave | `BinaryCache` |
| `pyrosim-app` | `SmokeCheckpoint` (nova) | o ponto de partida da fumaça (os puffs, os campos e Manaus dos dias de antes) e a impressão digital das entradas | `PuffModel`, `BinaryCache` |
| `pyrosim-app` | `SmokeRun` (muda) | `simulateEachHour` a partir de um ponto e guardando outro; os focos lidos à parte (`loadDetections`) | `PuffModel` |
| `pyrosim-app` | `SmokeMonth` (muda) | `computeResumable`, `computeExact`; o `load` com as fontes por parâmetro, o cache do dia sem o vento, o ponto e a limpeza dos outros dias | `SmokeRun`, `SmokeCheckpoint` |
| `pyrosim-app` | `MonthScenario`, `RegionalMap` (mudam) | as classes e o relevo pelo cache | `RealLandscape`, `WorldCover` |
| `pyrosim-app` | `LoadTimer` (muda) | a alocação de cada etapa, na linha que a fez | `ThreadMXBean` |
| `pyrosim-app` | `SmokeViewRun` (muda) | `--exact`, `--tolerancia`, `--dia-novo` (`--dias-atras=N`) | `SmokeMonth` |
| `pyrosim-app` | `FireViewer` (muda) | `--smoke=exact`, `--cache=off`; o tempo e a alocação da montagem dos anéis | todos acima |
| `pyrosim-benchmark` | `SmokeGridTiming` (nova) | `:pyrosim-benchmark:smokeGrid`: a grade nova contra a de antes, alternadas na mesma JVM | `PuffModel` |
| `buildSrc` | convenções | o cache binário desligado nos testes, para nada ir ao `~/.pyrosim` | — |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | Guardar o estado dos puffs e retomar dá, passo a passo, os mesmos números de não ter parado, bit a bit | `PuffModelTest` |
| A02 | O mês calculado a partir do ponto de partida é igual, bit a bit, ao mês calculado do zero com as mesmas entradas | `SmokeCheckpointTest`, `SmokeMonthTest` (mês sintético) |
| A03 | Um puff, uma hora de vento ou um parâmetro diferente antes do ponto refaz o mês do zero; uma mudança depois dele não | `SmokeCheckpointTest` |
| A04 | Ponto estragado ou de outra versão refaz o mês sem erro; fica só o ponto mais novo; o cache de dias anteriores do mês corrente sai | `SmokeCheckpointTest`, `SmokeMonthTest` |
| A05 | Com um puff só, a grade nova é igual, bit a bit, à de hoje dentro de 6σ, e zero fora | `PuffModelTest` |
| A06 | Com milhares de puffs, a grade nova fica dentro da tolerância acima; na `smokeview`, a média em Manaus contra o exato não sobe mais que 1 ponto | `PuffModelTest`, `smokeGrid` e `smokeview` |
| A07 | No mês corrente, com o cache do dia no disco, a fumaça sai sem ler o vento nem o CAMS | `SmokeMonthTest` |
| A08 | O primeiro cálculo do dia fica mais curto que com `--smoke=exact`, em rodadas alternadas na mesma versão, na `smokeview` e na janela, com o tempo de cada etapa | rodadas |
| A09 | O `BinaryCache` devolve as seções que gravou; chave diferente, arquivo cortado ou de outra versão refaz; logo depois de lido, o arquivo pode ser trocado | `BinaryCacheTest` |
| A10 | As camadas da grade pelo cache são iguais, byte a byte, às calculadas | `RealLandscapeTest` |
| A11 | Os focos pelo cache são iguais, um a um e na mesma ordem, aos lidos do CSV e do ZIP, inclusive os campos ausentes; arquivo de origem mudado refaz | `InpeFocosTest` |
| A12 | As ruas e os lugares pelo cache são iguais aos lidos do XML | `OsmMapTest` |
| A13 | Com o cache quente, o quadro e os anéis ficam mais curtos que com `--cache=off`, em rodadas alternadas, com a janela do GLFW como controle | rodadas `carga:` |
| A14 | A alocação de cada etapa da abertura cai | rodadas com a alocação por etapa |
| A15 | A captura sem painéis sai igual pixel a pixel com e sem o cache binário, e com e sem `--smoke=exact` (mudou na execução, declarado: com e sem `--smoke=exact`, o véu foi comparado pelos bytes de opacidade, porque cada abertura com fumaça para a captura num dia diferente da simulação) | par de capturas (o cache); o véu byte a byte na `--tolerancia` (a fumaça) |
| A16 | Uma tabela separa o processo em heap, metaspace e código, buffers diretos, o resto que o NMT vê e o que fica de fora (driver), com `--engine=cpu` e `gpu`; o heap vivo e o processo depois do GC não sobem | NMT, contadores do Windows, `--memory` |

## Riscos

- **Arquivo mapeado no Windows:** não pode ser apagado nem trocado enquanto mapeado. A arena fecha antes de devolver
  (A09). A trava da fase 32 é só dentro do processo; dois processos que gravam o mesmo cache ao mesmo tempo continuam
  trocando o arquivo de uma vez, e o último ganha.
- **O ponto de partida esconder uma revisão das entradas:**
  - a mediana do FRP do período entra nos focos sem FRP e muda com cada dia novo;
  - o INPE pode acrescentar passagens a dias que passaram, e o GFS das últimas horas pode mudar.
  - A impressão digital pega os três casos. Se acontecerem todo dia, o ponto quase nunca vale; a medida diz quantos focos
    VIIRS vêm sem FRP.
- **Um cache errado é pior que um lento:** a chave tem os arquivos de origem e a versão da conta (A09 a A12).
- **O ruído da máquina** (fase 32): só valem as comparações alternadas na mesma versão.
- **A grade em blocos pode não ganhar nada:** se as exponenciais forem o custo, só a recorrência (com a tolerância) ajuda.

## Medida antes de mudar

O gate de base passou (`PASSED`, saída 0, `BUILD SUCCESSFUL in 1m 6s`), sem nada a refazer desde a fase 32.

### A fumaça em lote

`:pyrosim-app:smokeview`, código da fase 32, com o JFR ligado por `JAVA_TOOL_OPTIONS`
(`-XX:StartFlightRecording=...,settings=profile`), uma rodada em 29/11/2026, das 22:38 às 22:51:

| Mês | Dias | Puffs soltos | Leitura | Cálculo | Campo do dia contra o exato em Manaus |
|---|---:|---:|---:|---:|---|
| novembro de 2026 | 28 | 1.064.936 | 27 s | 339 s | média absoluta 7,5% |
| setembro de 2026 | 30 | 1.152.428 | 8 s | 412 s | média absoluta 10,5% |

- **Os 4 puffs por foco aparecem:** 1.064.936 puffs em novembro, contra 256.140 na fase 27, com 26 dias.
- **O cálculo em lote levou 339 s,** mais que os 202 s da abertura do usuário e mais que o dobro da conta pelos 43 s da
  fase 27 vezes 4. É uma rodada só, numa máquina que teve muito ruído na fase 32; a comparação desta fase é alternada,
  na mesma versão.

**Onde vai o tempo** (`jfr view hot-methods`, 159.707 amostras):

| Método | Amostras |
|---|---:|
| a grade (`PuffModel.addConcentrationGrid`) | 88,1% |
| o vento em grade (`LatticeWind.at`) | 5,9% |
| o passo dos puffs | 2,3% |
| Manaus a cada hora (`PuffModel.concentration`) | 1,1% |
| a leitura do INPE e o resto | menos de 3% |

Dentro da grade, pela linha do código: 82,7% na soma em cada ponto (`sum[offset + x] += row * gx[x]`, a linha 210) e
17,0% nas exponenciais das colunas e das linhas.

### A grade sozinha

`:pyrosim-benchmark:smokeGrid` (nova): uma grade de 125 × 125 com 299.375 puffs de 0 a 10 dias, a ordem dos puffs vivos
de novembro, a grade puff a puff (a de hoje) e a nova alternadas 8 vezes na mesma JVM, depois de 3 de aquecimento.

| Versão da grade nova | Puff a puff (mediana) | Nova (mediana) | Razão | Maior diferença de um ponto |
|---|---:|---:|---:|---|
| só os blocos (faixas de 8 linhas, grupos de 64 puffs) | 2,323 s | 2,124 s | 1,09 | 0 (igual bit a bit) |
| os blocos e o corte em 6σ | 2,451 s | 1,112 s | 2,20 | 3,65 × 10⁻⁹ do máximo da grade |

- **Os blocos sozinhos não resolvem:** a soma não estava presa à cache L2.
- **Com o corte em 6σ, a grade fica 2,2 vezes mais rápida.** Sem o corte, longe de cada puff novo, a exponencial e o
  produto caem abaixo de 10⁻³⁰⁸ (números subnormais), onde a CPU faz cada conta por um caminho lento.
- **Escolha feita depois de ver o teste:** o corte em 6σ entrou depois da medida dos blocos. Ele muda a conta, então vale
  a tolerância fixada antes (10⁻⁶ do máximo de cada grade, e a média em Manaus contra o exato sem subir mais que 1 ponto).
  A recorrência da gaussiana ficou de fora, porque as exponenciais são só 17% da grade.

## Resultados

### A grade nova com os dados reais (A06)

`:pyrosim-app:smokeview --args="--tolerancia"`: novembro de 2026 (29 dias, 1.086.028 puffs soltos) calculado duas vezes
na mesma JVM, com a grade nova e com a de antes, em 30/11/2026, das 12:22 às 12:27:

| Medida | Resultado | Tolerância |
|---|---|---|
| Maior diferença de um ponto, em todos os dias | 1,08 × 10⁻⁷ do máximo do campo do dia (dia 28) | 10⁻⁶: dentro |
| Campo do dia contra o exato em Manaus, média absoluta | 7,61% com as duas grades (diferença +0,00 ponto) | +1 ponto: dentro |
| O véu da janela (os bytes de opacidade que vão para a GPU) | 0 de 453.125 bytes diferentes | — |

- **A imagem da fumaça não muda:** o véu que a janela desenha sai igual byte a byte com as duas grades, em todos os
  dias. A diferença fica abaixo do degrau de opacidade.
- **No mês inteiro, a grade nova ganhou menos que na grade sozinha:** 137 s contra 166 s (razão 1,21), contra 2,20 na
  `smokeGrid`. O JFR depois da mudança (abaixo) mostra que o ganho menor é da própria grade, e não do resto do cálculo.

### Onde vai o tempo depois da mudança

A mesma `--tolerancia`, com o JFR (`settings=profile`) ligado pelo `jcmd` na JVM da `smokeview`, em 30/11/2026, das
13:40 às 13:46: 376 s gravados, 97.531 amostras (pelo `jfr summary` da gravação). Desta vez, 166 s com a grade nova contra 210 s com a de antes (razão
1,26). (Pelo `JAVA_TOOL_OPTIONS`, como na medida de antes, o JFR ligava também nas JVMs que o Gradle usa para sondar o
JDK, e o Gradle deixava de reconhecer o JDK 25.)

| Método (`jfr view hot-methods`) | Amostras | Parte |
|---|---:|---:|
| a grade de antes (`addConcentrationGridPerPuff`) | 48.320 | 49,5% |
| a grade nova: a soma (`addConcentrationGrid`) | 30.819 | 31,6% |
| a grade nova: os fatores e o corte (`factors`) | 6.534 | 6,7% |
| o vento em grade (`LatticeWind.at`) | 6.074 | 6,2% |
| o passo dos puffs | 2.914 | 3,0% |
| Manaus a cada hora (`concentration`) | 1.402 | 1,4% |
| o resto | 1.468 | 1,5% |

- **No mês real, a grade nova é 1,29 vez mais rápida que a de antes** (37.353 amostras contra 48.320), e não 2,2 vezes
  como na `smokeGrid`. A causa não foi separada; a `smokeGrid` usa uma só hora de puffs (299.375, de 0 a 10 dias), e o
  mês passa por todas as horas, do aquecimento ao fim.
- **A grade continua sendo quase todo o cálculo:** o vento, os passos, Manaus e o resto rodam nas duas contas, umas
  5.900 amostras em cada (11.858 ao todo). Com a grade nova, ela fica em uns 86% do cálculo (89% com a de antes). A próxima conta mais barata da fumaça
  está na grade, não no resto.
- **No dia a dia, isso pesa pouco:** com o ponto de partida, o primeiro cálculo do dia anda só 1 ou 2 dias (7–10 s na
  janela).

### A abertura com o cache quente

Janela de novembro de 2026, GPU, sem a fumaça e sem os painéis, 200 quadros e a captura; uma abertura antes montou os
caches. Depois, aberturas alternadas: sem o cache (`--cache=off`) e com ele, em 29/11/2026, das 23:45 às 23:52. Os pares
1 a 4 estão inteiros; a 5ª abertura com o cache não terminou, porque a sessão acabou.

| Par | Quadro (sem / com) | Anéis montados (sem / com) | 1º quadro (sem / com) | Anéis na tela (sem / com) | Janela do GLFW, controle (sem / com) |
|---|---|---|---|---|---|
| 1 | 11,5 / 0,7 s | 16,1 / 1,1 s | 24,6 / 8,5 s | 33,3 / 7,0 s | 1,6 / 1,0 s |
| 2 | 8,7 / 1,1 s | 8,5 / 1,5 s | 16,5 / 11,4 s | 21,3 / 9,5 s | 1,3 / 1,4 s |
| 3 | 13,1 / 0,8 s | 16,8 / 1,5 s | 26,4 / 11,3 s | 35,6 / 9,3 s | 1,9 / 1,3 s |
| 4 | 16,3 / 2,9 s | 30,6 / 3,3 s | 39,1 / 23,5 s | 56,9 / 20,6 s | 1,6 / 3,5 s |

**A alocação de cada etapa** (pelo contador da linha que a fez; igual em todas as aberturas da mesma forma):

| Etapa | Sem o cache | Com o cache |
|---|---:|---:|
| quadro (relevo, cobertura, focos, tempo) | 1.812 MB | 87 MB |
| ruas da cidade | 61 MB | 4 MB |
| anéis (relevo, cobertura, focos, estradas, malhas), na linha deles | 2.304 a 2.313 MB | 131 a 132 MB |

- **Com o cache, o quadro e os anéis ficam muitas vezes mais curtos em todos os pares:** o quadro de 8,7–16,3 s para
  0,7–2,9 s, e os anéis de 8,5–30,6 s para 1,1–3,3 s. A alocação das duas etapas cai de uns 4,1 GB para uns 220 MB.
- **A máquina estava bem mais lenta que na fase 32:** sem o cache, o quadro levou de 8,7 a 29,1 s, contra 2,3 a 3,3 s
  na fase 32, com o mesmo trabalho. Só a comparação dentro de cada par vale. No par 4, a janela do GLFW, que não muda,
  levou 3,5 s com o cache, contra 1,0 a 1,4 s nos outros pares com o cache: a máquina pesou mais naquela abertura.
- **O primeiro quadro fica de 5 a 16 s mais cedo.** O que sobra com o cache são a malha do quadro (3,1 a 6,0 s), o
  primeiro quadro (2,4 a 5,6 s) e a janela; os anéis chegam antes do primeiro quadro.
- **A imagem não muda (A15):** as capturas sem os painéis com e sem o cache saíram iguais byte a byte. Uma ficou de fora:
  na 2ª abertura sem o cache, a câmera saiu do lugar (832.300 triângulos na vista, contra 681.644), como nas duas
  capturas que ficaram de fora na fase 32.
- **A memória não sobe:** depois de 200 quadros e do GC, o heap vivo ficou em 134 MB sem o cache e 133 MB com ele. O
  processo ficou de 654 a 679 MB sem o cache e de 627 a 645 MB com ele.
- **A abertura que montou os caches** levou 24,6 s no quadro e 11,0 s nos anéis. A captura dela ficou 11 minutos à
  espera, com a janela escondida (o limite da fase 20).

### A fumaça na janela

O primeiro cálculo da fumaça do dia, na janela de novembro de 2026 (GPU, sem os painéis, 200 quadros e a captura, com o
cache binário). Antes de cada abertura, o cache da fumaça do dia saiu; o ponto do começo do último dia ficou. O dia UTC
era 30/11, e o último dia com focos publicados, 29/11: a retomada calcula 1 dia de 29. Aberturas alternadas em
30/11/2026, das 12:02 às 12:14:

| Par | `--smoke=exact` (desde o aquecimento, a grade de antes) | A partir do ponto (a grade nova) |
|---|---:|---:|
| 1 | 250,9 s | 10,1 s |
| 2 | 216,1 s | 7,4 s |
| 3 | 207,7 s | 7,7 s |

- **O primeiro cálculo do dia cai de 208–251 s para 7–10 s** nos três pares. Os 202 s da abertura do usuário em
  29/11 eram desse tipo.
- **Com um dia novo publicado, a retomada calcula 2 dias:** na `smokeview`, 46,0 s (acima).
- **A abertura que gravou o ponto** (desde o aquecimento, com a grade nova, sem ponto guardado) levou 262,4 s, mas
  não entra na comparação: a janela rodou a 559 quadros por segundo, sinal de que estava escondida e girando sem o
  teto do monitor, e o cache dos focos estava sendo refeito para o CSV do INPE baixado de novo.
- **As capturas da fumaça não comparam a imagem:** a captura espera a fumaça, e cada abertura parou num dia diferente
  da simulação. O véu foi conferido byte a byte na `--tolerancia` (acima): igual com as duas grades.
- **A memória não sobe:** o heap vivo depois do GC ficou em 136 MB nas seis aberturas.

### A memória da janela, só medida

Janela de novembro de 2026, sem a fumaça e sem os painéis, 1.500 quadros, com o NMT da JVM
(`-XX:NativeMemoryTracking=summary -XX:+PrintNMTStatistics`, pelo `JAVA_TOOL_OPTIONS`), alternando a GPU e a CPU, duas
vezes cada, em 30/11/2026, das 12:14 às 12:18. As medidas do `--memory` são depois do GC, no fim.

| Motor | Heap vivo | Heap reservado | Fora do heap (metaspace, código) | Buffers diretos | Processo | NMT comprometido |
|---|---:|---:|---:|---:|---:|---:|
| GPU | 134 e 134 MB | 193 e 195 MB | 45 MB | 56 MB | 635 e 637 MB | 381 e 381 MiB |
| CPU | 142 e 142 MB | 206 e 206 MB | 35 MB | 0 MB | 497 e 489 MB | 330 e 324 MiB |

O `--memory` conta o MB como 1024 × 1024 bytes, a mesma unidade do MiB do NMT; o "processo" é a memória comprometida
do processo (`getCommittedVirtualMemorySize`), os bytes privados no Windows.

Do NMT da GPU, o que passa de 10 MB: o heap reservado (198 MiB), o GC (53 MiB), "Other" (56 MiB), a metaspace
(25 MiB), o código compilado (18 MiB) e o espaço de classes compartilhado (14 MiB).

- **Os 56 MB de buffers diretos são os arrays do TornadoVM no host** (H6): com a CPU, eles caem para 0 MB. Os 56 MiB
  aparecem no NMT como "Other", que é onde a JVM conta a memória fora do heap alocada pela FFM. Batem com a conta
  pelo código: 2 × 4 MiB do estado mais 3 × 16 MiB do combustível, da umidade e do relevo.
- **O que o NMT não vê:** uns 254 MiB com a GPU (635 − 381) e uns 167 MiB com a CPU (497 − 330). É a memória das
  bibliotecas nativas: o driver Vulkan, a LWJGL, a fonte do AWT e, com a GPU, o runtime OpenCL e o TornadoVM. A diferença
  entre os dois motores fora do NMT, uns 87 MiB, é a parte do OpenCL e do TornadoVM (H5, em parte: o driver Vulkan
  fica nos dois).
- **Os contadores do Windows** (outra abertura de cada, aos 40 s, pelo processo da janela): com a GPU, 654 MB de bytes
  privados e 646 MB de working set; com a CPU, 477 MB e 464 MB. Os contadores de memória de GPU por processo
  (`GPU Process Memory`) não responderam nesta máquina; desde a primeira rodada da fase, a JVM avisa "Unable to resolve
  PDH index", sinal de contadores de desempenho do Windows desligados. Quanto da memória da Intel UHD entra nos bytes
  privados ficou sem medida.
- **A conta pelo código para o Vulkan** (uns 81 MB, no rascunho) cabe nos 167 MiB que o NMT não vê com a CPU, mas não
  foi separada do resto do driver.
- **O corte fica para a fase 34,** com estes números: o terreno numa cópia só tiraria uns 48 MiB do heap ou dos
  buffers diretos; o grosso do processo está nas bibliotecas nativas.

### O dia novo, com os dados reais

`:pyrosim-app:smokeview --args="--dia-novo"`, em 30/11/2026 (UTC), das 23:11 às 23:19 do horário de Brasília. A rodada
calcula novembro como ontem (com o ponto no começo do último dia), depois como hoje, partindo do ponto, e por fim hoje
desde o aquecimento, para comparar. Todos com a grade nova.

| Cálculo | Último dia | Tempo |
|---|---|---:|
| como ontem, desde o aquecimento | 28/11 | 167 s |
| como hoje, a partir do ponto (começo do dia 28) | 28/11 | 11,3 s |
| como hoje, desde o aquecimento | 28/11 | 246 s |

- **O mês retomado do ponto saiu igual, bit a bit, ao calculado desde o aquecimento** (A02 com os dados reais).
- **Nenhum foco VIIRS sem FRP:** 0 de 515.980 no mês e no anterior. A mediana do FRP, que muda com cada dia novo, não
  entra em nenhuma massa, e a impressão digital não muda por ela (o risco R3 não aparece em novembro).
- **O que esta rodada não testou:** o INPE ainda não tinha publicado o dia 29, então ontem e hoje foram até o mesmo dia
  28, com o mesmo arquivo de vento. A retomada calculou 1 dia de 28; com um dia novo, seriam 2.
- **O mesmo cálculo levou 167 s e 246 s** nas duas vezes desde o aquecimento, na mesma rodada: o ruído da máquina.

Para testar o vento de dois arquivos diários diferentes, a mesma rodada com "ontem" dois dias antes
(`--dia-novo --dias-atras=2`, das 23:20 às 23:33):

| Cálculo | Último dia | Arquivo de vento | Tempo |
|---|---|---|---:|
| como ontem, desde o aquecimento | 27/11 | até 27/11 | 183 s |
| como hoje, a partir do ponto (começo do dia 27): 2 dias | 28/11 | até 28/11 | 46,0 s |
| como hoje, desde o aquecimento | 28/11 | até 28/11 | 496 s |

- **O ponto serviu com o vento de outro arquivo:** o GFS das horas antes do dia 27 é o mesmo nos arquivos baixados em
  28/11 e em 29/11, e o mês retomado saiu igual, bit a bit, ao calculado do zero.
- **O ruído de novo:** o cálculo desde o aquecimento até o dia 28 levou 496 s aqui e 246 s na rodada anterior; a
  retomada de 2 dias levou 46 s, e a de 1 dia, 11,3 s. Por isso a comparação de tempo é alternada, na janela.

## Decisões

- **O corte em 6σ entrou depois da medida:** os blocos sozinhos ganharam 9%; o custo vinha dos números subnormais
  longe de cada puff. A recorrência da gaussiana ficou de fora, porque as exponenciais eram 17% da grade. Vale a
  tolerância fixada antes.
- **O ponto fica no começo do último dia, não no fim:** o último dia pode ter passagens do satélite ainda não
  publicadas, e o dia seguinte o calcula de novo, com os focos completos.
- **A impressão digital é conservadora:** qualquer puff, hora de vento ou parâmetro diferente antes do ponto refaz o
  mês inteiro. Não há reaproveitamento parcial.
- **O `--smoke=exact` não lê nem grava o ponto:** as rodadas alternadas não dependem uma da outra.
- **O cache guarda o que a janela calcula, não o dado bruto:** as classes, o relevo, as ruas na grade, os focos da caixa.
  O formato da origem (TIFF, PNG, CSV, XML) continua no cache de downloads.
- **Os arrays do cache são copiados para os de hoje:** o arquivo é lido mapeado, fora do heap, e a arena fecha antes de
  devolver. Quem usa os dados continua com `float[]` e `byte[]`; o terreno fora do heap, que tiraria uma cópia, é a
  fase 34. Por isso a memória não muda.
- **O Terrarium entra na chave só pelo zoom:** o código nunca baixa de novo um bloco que já está no disco
  (`CachedHttpTiles`).
- **Nos testes, o cache fica desligado** (uma propriedade do Gradle), para nenhum teste gravar no `~/.pyrosim`; os
  testes do cache passam a própria pasta.
- **As malhas prontas ficaram de fora:** com o cache, a etapa "malha do quadro" (de 0,8 a 6,0 s) passou a ser a maior
  da abertura, mas ela junta a montagem da malha com a criação do renderizador e da swapchain, que não foram separadas.
  Fica como possibilidade, com a medida separada antes.

## Verificação

- **Gate de base:** `PASSED`, sem nada a refazer desde a fase 32.
- **Gate da fase:** barrou uma vez: o SpotBugs achou 26 problemas no geo, contra o limite de 25. O novo era o
  `BinaryCache.write` passando ao `Files.createDirectories` a pasta de um caminho sem pasta (`getParent()` nulo). Agora
  ele lança `IOException`, como o recorte do `InpeFocos`, e quem grava o cache segue sem ele; o teste
  `semPastaAGravacaoFalhaComIOException` falhou antes da correção (`NullPointerException`). Depois, `PASSED` com 715
  testes (44 novos na fase), sem falha nem teste pulado, e o geo com 25 achados (limite 25). Nenhum limite foi baixado;
  a catraca subiu no app para 33% de linhas e de branches (medidos 33,70% e 33,93%) e no geo para 85% de linhas
  (medidos 85,77%; branches em 77,74%, limite 77%). Com as correções da revisão, `PASSED` com 721 testes (50 novos na
  fase; a fase 32 terminou com 671), sem falha nem teste pulado, e os mesmos achados do SpotBugs. As contagens são a soma
  dos XMLs de `*/build/test-results/test` de cada rodada do gate.
- **TDD:** os testes do estado dos puffs, do ponto de partida (`SmokeCheckpointTest`), do `SmokeMonth` com o ponto e
  do `BinaryCache` falharam antes do código. Foram escritos junto com o código, ou depois dele, sem ser vistos falhando:
  os dois da grade com o corte (um puff só e a tolerância com milhares), que substituíram um teste de igualdade bit a
  bit derrubado pelo corte em 6σ (escolha declarada acima); os do cache nos focos, nas camadas e no OSM; os da alocação
  do `LoadTimer`; e os das comparações da `SmokeViewRun`. Todos foram para os mutantes.
- **Mutantes:** 32, todos mortos, cada um trocando um trecho e rodando os testes do módulo. A rodada foi repetida depois
  da correção do gate, com os testes que mataram cada um tirados dos relatórios:

| ID | Mutação | Morto por |
|---|---|---|
| K01 | o estado retomado sem o instante | `retomarDoEstadoGuardadoAndaIgualANaoTerParadoBitABit` |
| K02 | a retomada sem a capacidade mínima | `retomarDeUmEstadoVazioAceitaPuffsNovos` |
| K03 | as idades do estado sem cópia | `oEstadoEUmaCopiaQueNaoMudaComOModelo` |
| K04 | o corte em 2σ | os testes da grade, inclusive o de um puff só e o da tolerância |
| K05, K06 | sem a última coluna, ou a última linha, dentro de 6σ | `comUmPuffSoAGradeEIgualBitABitDentroDe6SigmaEZeroFora` e outros da grade |
| K07 | a primeira coluna nunca marcada | os testes da grade |
| K08 | a retomada pula o puff solto no instante do ponto | `oMesRetomadoDoPontoEIgualBitABitAoMesCalculadoDoZero`, `noDiaSeguinteOMesParteDoPontoESaiIgualAoDoZero` |
| K09 | o ponto guardado um dia depois | os testes do ponto e do `SmokeMonth` |
| K10 | o ponto sem conferir a impressão digital | `umPuffDiferenteAntesDoPontoRefazDoZeroEDepoisDeleNao`, `ventoOuParametroDiferenteAntesDoPontoRefazDoZero` |
| K11 | o ponto depois do último dia aceito | `pontoDepoisDoUltimoDiaNaoServe` |
| K12, K13 | os dias antes do ponto sem os campos, ou sem Manaus, dele | `oMesRetomadoDoPontoEIgualBitABitAoMesCalculadoDoZero` |
| K14 | a impressão digital sem o vento para leste | `ventoOuParametroDiferenteAntesDoPontoRefazDoZero` |
| K15 | a impressão digital sem a massa dos puffs | `umPuffDiferenteAntesDoPontoRefazDoZeroEDepoisDeleNao` |
| K16 | a limpeza apaga o cache do dia | `oMesCalculadoGuardaOPontoEApagaOsCachesDeOutrosDiasDoMes` |
| K17 | a limpeza apaga os outros meses | `oMesCalculadoGuardaOPontoEApagaOsCachesDeOutrosDiasDoMes` |
| K18 | o caminho exato grava o ponto | `oCaminhoExatoNaoUsaNemGravaOPonto` |
| K19 | a leitura sem conferir a chave | `chaveOuTipoDiferenteDevolveNulo` e os do cache nos focos, no OSM e nas camadas |
| K20 | a leitura sem conferir a versão | `arquivoCortadoOuDeOutraVersaoDevolveNulo` |
| K21 | o carimbo sem a data | `oCarimboMudaComOTamanhoOuADataEMarcaOArquivoAusente` e os do cache nos focos e no OSM |
| K22 | o cache que não desliga | `desligadoQuandoAPropriedadeDizOff` |
| K23 | a chave dos focos sem o carimbo | `comOCacheProntoOCsvSoELidoDeNovoQuandoMudaATamanhoOuAData` |
| K24 | o campo ausente vira NaN | os três testes dos focos pelo cache |
| K25 | o país sem `intern` | `oCacheGuardaOsCamposAusentesOSateliteDeReferenciaEOPais` |
| K26 | um cache só para todas as caixas | `cadaCaixaTemOSeuCache` |
| K27 | a chave das camadas sem a fonte | `outraFonteOutraGradeOuSemPastaCalculaDeNovo` |
| K28 | um cache só para as duas camadas do OSM | `soAsViasPrincipaisEAsRuasTodasTemCachesSeparados` |
| K29 | o tipo do lugar trocado pelo nome | `oMapaRegionalPeloCacheTemAsMesmasViasEOsMesmosLugares` |
| K30 | a alocação desde o começo, não desde a etapa | `comOContadorDeAlocacaoCadaEtapaDizQuantoAlocouNaLinhaDela` |
| K31 | a diferença sem dividir pelo máximo | `aMaiorDiferencaDeUmPontoEDivididaPeloMaximoDoCampoDeReferencia` |
| K32 | a comparação dos meses sem Manaus | `doisMesesSaoIguaisSoComTodosOsCamposEManausIguaisBitABit` |

- **Sem teste de unidade** (precisam da janela, da rede ou dos dados reais): o `--smoke=exact` e o `--cache=off` da
  janela, a leitura das camadas e dos anéis pelo cache no `MonthScenario` e no `RegionalMap`, e o `--tolerancia` e o
  `--dia-novo` da `smokeview`. Foram conferidos nas rodadas: as capturas iguais byte a byte, a retomada igual bit a bit
  com dados reais e a tolerância.
- **Revisão independente** (um agente só de leitura, com as regras de `.claude/agents/code-reviewer.md`; o agente do
  projeto não estava disponível na sessão): `APPROVED`, sem `CRITICAL` nem `HIGH`. Ele conferiu a retomada, a ordem de
  soma da grade, a leitura mapeada, as chaves dos caches, a arquitetura e os números do documento contra as rodadas.
  O que mudou, cada um com um teste que falhou antes:
  - (`MEDIUM`) o ponto não tinha a versão da conta do mês: quem mudasse a conta e subisse só o `MAGIC` do `SmokeMonth`
    refazia o cache do dia, mas o ponto velho continuava aceito. A versão entrou na chave do ponto
    (`pontoGravadoPorOutraVersaoDaContaDoMesNaoServe`).
  - (`MEDIUM`) uma falha ao gravar o ponto (disco cheio, o arquivo aberto noutro processo) derrubava o mês já
    calculado. Agora o cache do mês é gravado antes, e a falha do ponto só sai no console
    (`seOPontoNaoGravaOMesSaiEOCacheDoDiaFica`, que falhou com `AccessDeniedException`).
  - (`LOW`) uma seção de textos estragada, com uma contagem impossível, chegava a alocar um array gigante, e o
    `OutOfMemoryError` derrubava o processo (derrubou o processo dos testes, na primeira rodada do teste novo). A
    contagem é conferida com os bytes da seção (`secaoDeTextosComContagemImpossivelDevolveNulo`).
  - (`LOW`) colunas estragadas no cache dos focos e do mapa regional davam `ArrayIndexOutOfBoundsException`; agora o
    cache não serve e é refeito (`colunasDoCacheQueNaoBatemNaoServem`, `cacheRegionalQueNaoBateComAGradeOuEntreSiNaoServe`).
  - (`LOW`) o ponto não conferia o instante dos puffs com a hora; com um instante fora dela, não serve
    (`pontoComOInstanteForaDaHoraNaoServe`).
  - (`LOW`) o A15 pedia a captura com e sem `--smoke=exact`, e o que se comparou foram os bytes do véu: o critério foi
    reescrito como cumprido. (`LOW`) a contagem de testes ganhou a fonte.
  - (`INFO`) o comentário da grade dizia que o corte era como o da conta de Manaus; o da grade é por eixo, e o de
    Manaus, pela distância (diferem por menos de e⁻¹⁸ do pico). Corrigido. As outras duas observações estão nos limites.
- **Revisão, segundo ciclo** (sobre o commit das correções): `APPROVED`. As correções fecham os achados, e os números
  novos (o JFR, o README) batem com as saídas. Dois `LOW` aplicados sem um terceiro ciclo:
  - uma seção que falta no cache dos focos ou do mapa regional dava `IllegalArgumentException`; agora o cache não
    serve. Os casos novos nos dois testes falharam antes; o do `InpeFocos` foi simplificado junto com a correção e
    conferido com um mutante (sem o `IllegalArgumentException` no `catch`, ele falha);
  - o total de amostras e a duração do JFR ganharam a fonte (`jfr summary`).

## Limites

- **A máquina tinha ruído:** o mesmo cálculo da fumaça desde o aquecimento levou de 167 a 496 s em lote, e o quadro sem
  o cache, de 8,7 a 29,1 s na janela. As conclusões vêm das comparações alternadas na mesma versão.
- **A retomada da fumaça foi medida com 1 dia na janela e com 2 dias em lote.** Uma revisão real dos dados de antes do
  ponto (uma passagem do INPE publicada atrasada, o GFS de horas passadas mudando) não aconteceu nas rodadas: nos dois
  testes em lote, o ontem e o hoje leram o mesmo CSV do INPE. A impressão digital cobre esses casos (testes A03), mas
  eles não foram vistos com dados reais.
- **A chave do cache usa o tamanho e a data dos arquivos de origem:** um arquivo trocado por outro do mesmo tamanho e
  com a mesma data não refaz o cache (o teste mostra esse comportamento de propósito).
- **Os arquivos do cache ficam no disco:** 65 MB em `~/.pyrosim/cache/binario` depois das rodadas (24 e 15 MB dos focos
  de outubro e novembro, 21 MB das camadas do quadro, 4 MB das ruas) e 12 MB do ponto da fumaça de novembro. Só os caches
  da fumaça do mês em curso com outro último dia saem sozinhos. Se o processo morrer no meio de uma gravação, sobra o
  temporário (`.part`), também sem limpeza.
- **Na primeira abertura, as camadas do WorldCover são gravadas duas vezes:** a chave carimba os blocos antes do
  download, e sai como "ausente"; na abertura seguinte, com os blocos no disco, a chave muda e o cache é refeito uma
  vez. Não dá resultado errado.
- **Dois processos ao mesmo tempo** (o boletim agendado e a janela) podem gravar o mesmo arquivo do cache; cada um grava
  num temporário e troca de uma vez, e o último ganha. Se um deles estiver lendo o arquivo naquele instante, a troca do
  outro falha no Windows, e ele segue sem gravar o cache (a mensagem sai no console).
- **A memória do driver não foi separada:** os contadores de memória de GPU do Windows não responderam nesta máquina.
- **As capturas da fumaça não comparam a imagem do véu,** porque cada abertura parou num dia diferente da simulação; o
  véu é comparado pelos bytes, na `--tolerancia`.

## Como reproduzir

```powershell
# a fumaça em lote: o tempo de novembro e setembro (grade nova); --exact, com a grade de antes
.\gradlew.bat :pyrosim-app:smokeview
.\gradlew.bat :pyrosim-app:smokeview --args="--exact"
# a tolerância: novembro com as duas grades, a diferença e o véu byte a byte
.\gradlew.bat :pyrosim-app:smokeview --args="--tolerancia"
# o dia novo com os dados reais: ontem, hoje a partir do ponto, hoje do zero (--dias-atras=2 usa dois arquivos de vento)
.\gradlew.bat :pyrosim-app:smokeview --args="--dia-novo --dias-atras=2"
# só a grade, nova contra a de antes, alternadas na mesma JVM
.\gradlew.bat :pyrosim-benchmark:smokeGrid
# a janela: com e sem o cache binário; a fumaça como antes
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --memory --smoke=off"
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --memory --smoke=off --cache=off"
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --smoke=exact"
```

Para o NMT da JVM: `$env:JAVA_TOOL_OPTIONS="-XX:NativeMemoryTracking=summary -XX:+UnlockDiagnosticVMOptions
-XX:+PrintNMTStatistics"` antes da janela; o resumo sai no fim.
