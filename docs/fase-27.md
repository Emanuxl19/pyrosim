# Fase 27 — Fumaça na janela 3D

Pedido: "sim", à oferta da fase 27 da fila: "Fumaça na janela 3D: a pluma dos puffs da fase 23 desenhada sobre o
mapa".

## O plano

| Fase | O que é |
|---|---|
| 23 | Fumaça até Manaus: transporte pelo vento, comparado com medições de PM2.5 (PR #24) |
| 26 | Vento da tarde: o Rothermel e as brasas com o vento das 12–18 h (PR #27) |
| **27** | **Fumaça na janela 3D: a pluma dos puffs da fase 23 desenhada sobre o mapa (esta)** |
| 28 | Saltos das brasas em 30 m com o MapBiomas Fogo (depende de uma conta no Google Earth Engine) |

## Especificação

**Pergunta:** dá para ver na janela, dia a dia, a fumaça do modelo da fase 23 saindo dos focos e chegando a Manaus,
com o valor de Manaus igual ao da rodada `:pyrosim-app:smoke`?

**Entra:**

- **O mesmo modelo da fase 23, sem mudança:** os focos VIIRS do quadrado de 2.000 km (com os 10 dias de aquecimento),
  o vento de 925 e 850 hPa do GFS, os puffs da base (K = 5 × 10⁴ m²/s, τ = 4 dias, H = 1.500 m) e o passo de 30 min.
  O `SmokeRun.simulate` ganha um gancho a cada hora cheia; o comportamento dele não muda.
- **O campo do dia:** a concentração na grade de 125 × 125 células de 16 km da fase 23 (o quadrado de 2.000 km), às
  0, 6, 12 e 18 h UTC; a média das quatro é o campo do dia. O valor de Manaus continua o da fase 23: a média das 24
  horas no ponto da cidade, sem a grade.
- **De concentração a µg/m³:** a escala e o fundo ajustados contra os sensores PurpleAir em 2023–2025 na fase 23
  (relatório `fumaca.txt`): fumaça = 15,04 × a concentração do modelo; PM2.5 previsto = 15,6 + fumaça. A escala é um
  fator efetivo, não horas de queima de verdade (fase 23).
- **O véu:** cada camada da janela (o quadro de Manaus, o anel de 300 km e o de 2.000 km) pinta por cima do terreno um
  véu cinza-acastanhado com opacidade pela fumaça do dia, lida da mesma grade com interpolação bilinear. A opacidade
  é logarítmica: zero até 1 µg/m³ e 0,85 a partir de 300 µg/m³. As frentes de fogo e os focos ficam por cima do véu,
  para não sumirem.
- **O dia do véu segue o filtro:** "até o dia da simulação" mostra o dia corrente; "só o dia escolhido", o dia
  escolhido; "o mês inteiro", a média do mês.
- **Na janela:**
  - o cálculo do mês corre em segundo plano, com o aviso no HUD enquanto não termina;
  - um cache por mês em `~/.pyrosim/cache/fumaca`, com o último dia no nome (o mês em curso refaz quando sai dia
    novo);
  - a tecla P liga e desliga o véu, e `--smoke=off` abre sem ele;
  - o painel do fogo ganha a fumaça e o PM2.5 previsto em Manaus no dia do véu;
  - o cartão de uma célula do anel de 2.000 km ganha a fumaça dela;
  - a legenda ganha o véu.
- **Rodada `:pyrosim-app:smokeview`:** o mês de novembro de 2026 (e setembro de 2026, o do 3D da fase 16). Ela mede
  quatro coisas: o tempo do cálculo, a série de Manaus contra a da fase 23, a diferença entre o campo do dia (4
  horas, bilinear) e a média exata de Manaus, e o tamanho do cache. Os dois meses ficam gravados no cache da janela.
  A imagem do véu sai de capturas da própria janela.

**Fica de fora:**
- a animação hora a hora;
- a pluma em volume (o véu é uma cor sobre o terreno, sem altura);
- a fumaça de fora do quadrado de 2.000 km;
- os sensores na janela (a chave do PurpleAir é do usuário).

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-core` | `smoke.PuffModel` | `addConcentrationGrid`: a grade inteira de uma vez, com a gaussiana separada em linha e coluna (entrou depois da primeira rodada) | — |
| `pyrosim-app` | `SmokeRun` | `simulate` com um gancho a cada hora cheia; o mapa de 12 h UTC da fase 23 vira um uso do gancho | core, geo |
| `pyrosim-app` | `SmokeLayer` | o véu na janela sem Vulkan: o cálculo em segundo plano, quando o véu muda e o que o HUD mostra | `SmokeMonth`, `SmokeVeil` |
| `pyrosim-app` | `SmokeMonth` | o mês na janela: campo de cada dia, Manaus de cada dia, cache e o dia que o filtro mostra | `SmokeRun` |
| `pyrosim-app` | `SmokeVeil` | µg/m³ → opacidade (byte), a grade codificada e a transformação das células de uma camada para a grade da fumaça | geo |
| `pyrosim-vulkan` | `TerrainRenderer` | buffer da fumaça (binding 3), transformação por camada e a opção de véu no push constant | — |
| `pyrosim-vulkan` | `LayerConstants` | os 12 floats do push constant de uma camada | — |
| `pyrosim-vulkan` | `terrain.frag` | o véu bilinear por cima do terreno, abaixo do fogo e dos focos | — |
| `pyrosim-app` | `FireViewer`, `ViewerHud` | cálculo em segundo plano, tecla P, `--smoke=off`, painel, cartão e legenda | `SmokeMonth`, `SmokeVeil` |
| `pyrosim-app` | `SmokeViewRun` (`:pyrosim-app:smokeview`) | a rodada de conferência | `SmokeMonth` |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | A opacidade é zero até 1 µg/m³, cresce com o log da fumaça e para em 0,85 a partir de 300 µg/m³ | teste do `SmokeVeil` |
| A02 | A transformação leva o centro de uma célula de qualquer camada ao ponto da grade da fumaça com a mesma latitude e longitude | teste do `SmokeVeil` com as grades da janela |
| A03 | O dia do véu: o corrente, o escolhido ou a média do mês, conforme o filtro; dia além do último calculado fica no último | teste do `SmokeMonth` |
| A04 | O campo do dia é a média das grades das 0, 6, 12 e 18 h UTC, e Manaus é a média das 24 horas no ponto | teste do `SmokeMonth` com um mês sintético |
| A05 | O cache devolve o mesmo mês que gravou, e o nome muda com o último dia | teste do `SmokeMonth` |
| A06 | O `SmokeRun.simulate` com o gancho dá o mesmo resultado de antes | testes do `SmokeRun` |
| A07 | O shader compila e o push constant tem os 12 floats na ordem do shader | testes do `ShaderCompiler` e do `LayerConstants` |
| A08 | Na rodada, a série de Manaus de 20 a 26/11/2026 reproduz a tabela da fase 23 (fundo 16,5 + escala 6,584, arredondada) | `:pyrosim-app:smokeview` |
| A09 | A rodada traz o tempo de cálculo por mês, a diferença do campo para a média exata em Manaus e o tamanho do cache | `:pyrosim-app:smokeview` |
| A10 | A janela mostra o véu em 24/11/2026 no anel de 2.000 km (captura) e mede a memória com e sem a fumaça | captura e `--memory` |
| A11 | Gate `PASSED`, mutantes mortos e revisão `APPROVED` | `scripts/quality-gate.ps1 -Rerun`, script de mutantes, agente revisor |

## Riscos e decisões

- **Nenhuma decisão depende do usuário:** os focos e o vento de 2023–2026 já estão no cache da fase 23. Outros meses
  baixam o vento do GFS na primeira vez. Antes de 2023 não há o arquivo da América do Sul (a fase 22 usa o do
  Brasil); antes de o histórico do GFS na Open-Meteo começar, o HUD diz que não há fumaça.
- **O tempo do cálculo:** a fase 23 levou cerca de 15 s por mês e configuração só para os puffs; as 4 grades por dia
  somam o custo de 125 × 125 pontos contra todos os puffs vivos. Se passar de alguns minutos por mês, a grade ou o
  número de horas por dia cai, e isso é declarado.
- **A memória da janela** (−Xmx768m, fase 18): o cálculo lê de novo os focos do quadrado de 2.000 km de dois meses.
  A medição com e sem a fumaça entra no A10.

## Mudança depois da primeira rodada

A primeira `:pyrosim-app:smokeview`, com a conta ponto a ponto do `PuffModel.concentration` nas 4 grades por dia,
levou 775 s em novembro e 1.082 s em setembro de 2026: longe de "alguns minutos". Duas mudanças, decididas por
tempo, não pelo resultado:

- **A grade de uma vez (`PuffModel.addConcentrationGrid`):** a gaussiana de cada puff se separa num fator por linha e
  outro por coluna, com o cosseno da latitude do puff na distância em longitude (a conta ponto a ponto usa a média dos
  cossenos do puff e do ponto). Na linha do puff as duas são iguais; longe dela, a diferença cresce com a distância
  (até 1% a 3σ num teste a 1,5° do puff). O valor de Manaus continua o da conta ponto a ponto.
- **As horas por dia:** a regra, escrita antes de medir, é o maior número entre 24, 8 e 4 que deixe o cálculo de um
  mês abaixo de cerca de 1 minuto nesta máquina. Com 24, o campo do dia é a média exata das 24 horas nas células.

## A fumaça da janela contra a da fase 23

As três rodadas de `:pyrosim-app:smokeview` (novembro de 2026 até o dia 26, o último com focos publicados em 27/11;
setembro de 2026 inteiro). "Campo × exato" compara o campo do dia, lido no ponto de Manaus com a interpolação da
janela, com a média exata das 24 horas da fase 23 no mesmo ponto:

| Rodada | Conta da grade | Horas por dia | Cálculo nov / set | Campo × exato em Manaus, média com sinal nov / set | Pior dia nov / set |
|---|---|---|---|---|---|
| 1 | ponto a ponto | 4 | 775 s / 1.082 s | +0,1% / −1,0% | 28% / 54% |
| 2 | de uma vez | 24 | 244 s / 290 s | +0,3% / +0,2% | 3% / 3% |
| 3 | de uma vez | 4 | 39 s / 46 s | +0,1% / −1,0% | 28% / 54% |
| **4 (final, depois da revisão)** | **de uma vez** | **4** | **43 s / 57 s** | **+0,1% / −1,0%** | **28% / 54%** |

A rodada 4 só acrescentou duas medidas ao relatório: as linhas de cada dia saíram idênticas às da 3, e o tempo
variou de uma para a outra (novembro de 39 para 43 s, setembro de 46 para 57 s).

- **Com 4 horas por dia, a grade de uma vez dá o mesmo campo da conta ponto a ponto:** em Manaus, os valores das
  rodadas 1 e 3 diferem no máximo 0,001 (o arredondamento da terceira casa). A conta nova cortou o tempo cerca de 20
  vezes.
- **A rodada 2 mostra o tamanho das duas aproximações:** com 24 horas, o campo fica a até 3% da média exata. Isso é o
  que a interpolação e o cosseno do puff custam.
- **Com 4 horas, o véu de um dia erra bastante, e o do mês inteiro não** (rodada 4):

  | | Novembro | Setembro |
  |---|---:|---:|
  | Erro absoluto médio do véu do dia em Manaus | 10,1% | 15,1% |
  | Média com sinal das diferenças de cada dia | +0,1% | −1,0% |
  | Véu do "mês inteiro" contra a média exata do mês | −0,7% | +0,1% |

  Um dia pode sair até 54% fora (2 e 3/09/2026: −54% e +50%), porque 4 retratos não pegam uma pluma que passa em
  poucas horas. A média com sinal fica perto de zero porque os dias acima e abaixo se cancelam. O número de Manaus no
  HUD não sofre disso: é sempre a média exata.
- **Pela regra, ficam 4 horas:** o tempo do cálculo dividido pelo número de grades dá de 0,37 a 0,40 s por grade nas
  rodadas 2 e 3, quase todo o tempo. Por esse custo, 8 horas levariam de 80 a 95 s por mês (estimativa, sem rodada).
- **O resto da rodada final:**
  - 256.140 puffs soltos em novembro e 288.107 em setembro, com os 10 dias de aquecimento;
  - a leitura dos focos e do vento levou 4 s e 2 s, e 25 s na primeira rodada, que baixou de novo o arquivo de
    novembro;
  - o cache tem 1,6 MB (novembro) e 1,9 MB (setembro) e é lido em 0,03 a 0,06 s.
- **A coluna da fase 23 no relatório da rodada** é o valor recalculado com os coeficientes arredondados, não a tabela
  publicada; a comparação com a tabela publicada está logo abaixo.

**A série de Manaus de novembro de 2026 contra a tabela da fase 23 (A08).** A fase 23 publicou o valor com o fundo e
a escala do ajuste contra o CAMS, arredondados no relatório (16,5 e 6,584):

| Dia | Modelo (média exata) | 16,5 + 6,584 × modelo | Tabela da fase 23 | Fumaça, escala dos sensores (µg/m³) | PM2.5 previsto (µg/m³) |
|---|---:|---:|---:|---:|---:|
| 20 | 0,118 | 17 | 17 | 1,8 | 17,4 |
| 21 | 0,069 | 17 | 17 | 1,0 | 16,6 |
| 22 | 0,348 | 19 | 19 | 5,2 | 20,8 |
| 23 | 1,402 | 26 | 26 | 21,1 | 36,7 |
| 24 | 1,670 | 27 (27,495) | 28 | 25,1 | 40,7 |
| 25 | 1,682 | 28 | 28 | 25,3 | 40,9 |
| 26 | 0,925 | 23 | 23 | 13,9 | 29,5 |

- **Seis dias batem, e 24/11 fica na beira do arredondamento:** com os coeficientes arredondados do relatório, dá
  27,495. O fundo foi impresso com uma casa (16,5); a diferença cabe nessa precisão, e esta rodada não tem os
  coeficientes completos para fechar a conta. O arquivo de focos de novembro foi baixado de novo depois da fase 23,
  o que também poderia mexer na terceira casa.
- **O modelo continua abaixo dos dias de fumaça forte,** como a fase 23 mostrou: em 26/11 os sensores marcaram 124
  µg/m³ de média, e o PM2.5 previsto é 29,5.

## A janela

![A janela em 24/11/2026, com o véu de fumaça](img/fumaca-janela-2026-11-24.png)

![A mesma vista sem o véu (--smoke=off)](img/fumaca-janela-2026-11-24-sem.png)

24/11/2026 no mapa de 2.000 km (`--month=2026-11 --place=10 --filter=day:24`), com e sem o véu. Com o véu, o mapa
inteiro fica acinzentado, e os rios e o desenho do terreno aparecem menos. O painel do fogo mostra 25 µg/m³ de
fumaça em Manaus e PM2.5 previsto de 41 µg/m³. Uma célula de 4 km selecionada, a 385 km a sudeste, mostra 31 µg/m³.

![Outubro de 2026, com a fumaça calculada dentro da janela](img/fumaca-janela-2026-10-15.png)

15/10/2026, um mês sem cache: a fumaça foi calculada pela própria janela e ficou pronta antes da captura. Em Manaus,
12 µg/m³ de fumaça e 28 µg/m³ de PM2.5 previsto. Aqui o véu varia mais: mais claro ao sul, mais denso em volta de
Manaus e a leste.

**Quanto o cálculo leva dentro da janela:** depois da revisão, a janela imprime o tempo. Numa segunda rodada de
outubro sem cache, a fumaça ficou pronta em 125,9 s, com a janela a 50,7 quadros por segundo. Na primeira, sem esse
registro, a captura (que espera a fumaça) saiu uns 15 s depois da janela pronta, com 7,9 quadros por segundo. Os
126 s na janela, contra 39 a 57 s na rodada em lote, sugerem que o cálculo divide a CPU com o desenho; é hipótese,
sem medida dos quadros só durante o cálculo.

**Memória (A10), com `--memory`, em 61 quadros depois da janela pronta, outubro de 2026, três rodadas de cada:**

| | Heap depois do GC | Processo | Alocação nos 61 quadros | Quadros por segundo |
|---|---:|---:|---:|---:|
| sem o véu (`--smoke=off`) | 175, 175, 175 MB | 551, 552, 551 MB | 43, 43, 44 MB | 15,5, 10,9, 17,9 |
| com o véu lido do cache | 177, 177, 177 MB | 555, 550, 543 MB | 44, 44, 44 MB | 15,6, 14,3, 13,6 |

| Sem cache: o véu calculado pela janela | Heap depois do GC | Processo | Alocação |
|---|---:|---:|---:|
| 1ª rodada (118 quadros) | 177 MB | 628 MB | 2.417 MB em 15,0 s |
| 2ª rodada (6.406 quadros) | 177 MB | 596 MB | 3.312 MB em 126,3 s |

- **Com o cache, o véu fica 2 MB acima no heap nas três rodadas;** o processo, a alocação e os quadros por segundo
  das duas configurações se sobrepõem.
- **Calculado pela janela, o mês aloca de 2,4 a 3,3 GB de passagem** (os focos de dois meses da América do Sul e as
  grades), sem ficar no heap depois do GC.
- **No mês em curso, a janela lê os focos mesmo com o cache:** o último dia depende dos focos já publicados. Em
  novembro, isso alocou 2,3 GB em 7 s. A primeira versão fazia o mesmo nos meses fechados; depois dessa medição, o
  mês fechado passou a achar o cache sem ler nada (`SmokeMonth.knownLastDay`), e a tabela acima é dessa versão.
- **Os quadros por segundo durante o cálculo não ficaram medidos:** a primeira rodada sem cache teve 7,9, mas as
  medidas de 61 quadros das outras configurações vão de 10,9 a 17,9, e a média de 50,7 da segunda rodada cobre
  6.406 quadros, a maior parte depois do cálculo. Não dá para afirmar uma queda.

## Verificação

- **A01 a A07:**
  - testes do `SmokeVeil`: a opacidade e a transformação nas quatro grades da janela, com 1e-4 grau de tolerância;
  - testes do `SmokeMonth`: o dia do véu em cada modo do filtro, a média das 4 horas e a de Manaus num mês
    sintético, o cache, o mês fechado e a interrupção;
  - testes do `SmokeRun` (o gancho a cada hora, em ordem) e do `SmokeLayer` (cálculo, erro, troca de mês);
  - testes do `PuffModel.addConcentrationGrid`: igual na latitude do puff, a 1% fora dela, soma no que já estava,
    repetível;
  - testes do `LayerConstants` (os 12 floats na ordem do shader) e o `ShaderCompilerTest`, que compila o
    `terrain.frag` novo.
- **A08 e A09:** a rodada `:pyrosim-app:smokeview`, nas tabelas acima.
- **A10:** as capturas e as medições com `--memory` acima. A janela desenhou o véu na Intel UHD (Vulkan) nos três
  quadros; o anel de 2.000 km aparece nas capturas.
- **Gate (`scripts/quality-gate.ps1 -Rerun`):**
  - **Linha de base:** `PASSED` antes do código.
  - **Primeira rodada com o código:** `FAILED` no SpotBugs do app (8 achados, limite 7): um `getParent()` sem
    checagem de nulo em `SmokeMonth.write`.
  - **Segunda rodada:** `PASSED`, e de novo depois da correção da revisão: 513 testes sem falhas nem testes pulados,
    39 novos.
  - Cobertura do core: 98,8% de linhas e 95,7% de branches. Do app: 24,9% e 25,2% (a catraca subiu para 24% e 25%).
    Do vulkan: 29,4% e 42,2% (branches subiram para 42%).
  - SpotBugs: os mesmos 47 achados da linha de base. Nenhum limite foi baixado.
  - O vulkan entrou com 29,05% de linhas para um limite de 29%. O `TerrainRenderer` não tem teste com GPU, então a
    lógica do véu foi para o `LayerConstants`, testado.
- **Mutantes:** 33, aplicados um a um a partir de uma cópia e restaurados com conferência de hash, todos mortos.
  - **Core:** o cosseno, a coluna medida pela latitude, a amplitude, a soma trocada por cópia e o tamanho errado.
  - **Véu:** o teto da opacidade, a transformação, a escala dos sensores.
  - **Mês:** o fim do mês e o dia escolhido no filtro, as médias do mês e das horas, o ponto fora da grade, o peso
    da bilinear, o mês que fecha hoje, o cache de outras horas e de outra grade, a interrupção.
  - **Janela:** o véu que só olha o dia, a troca de mês que não limpa nem cancela, o corte da mensagem, o rótulo
    do dia, o mês sem focos.
  - **Rodada:** o dia sem fumaça na média, o módulo do erro absoluto e a divisão por zero na média do mês.
  - **Gancho e push constant:** o gancho não chamado; a largura no lugar da altura, a capacidade cheia, a grade vazia
    e a transformação fora do lugar.
- **Revisão independente, primeiro ciclo:** `APPROVED`, sem `CRITICAL` nem `HIGH`. O revisor conferiu os números do
  documento contra os relatórios e os logs. Achados:
  1. (`MEDIUM`) trocar de mês não cancelava o cálculo pendente, e os meses sem cache se enfileiravam → a troca
     cancela, o cálculo para quando interrompido, com testes escritos antes;
  2. (`MEDIUM`) "a média do mês continua certa" usava a média com sinal das diferenças de cada dia, que se cancelam
     → a rodada mede o erro absoluto médio (10,1% e 15,1%) e o véu do mês inteiro contra a média exata (−0,7% e
     +0,1%);
  3. (`MEDIUM`) a memória vinha de uma medição por configuração → três rodadas de cada, com a faixa;
  4. (`LOW`) "iguais até a terceira casa" → diferença de no máximo 0,001;
  5. (`LOW`) os 80 a 95 s com 8 horas são estimativa → dito;
  6. (`LOW`) os 23 s sem registro → a janela imprime o tempo da fumaça, e a medição nova entrou;
  7. (`LOW`) um mês fechado com menos dias no cache → não acontece: o `SmokeRun.lastDay` de mês fechado é sempre o
     fim do mês;
  8. (`INFO`) os quadros por segundo durante o cálculo, e a coluna da fase 23 no relatório, que é recalculada → a
     coluna renomeada; os quadros, ver o segundo ciclo.
- **Revisão, segundo ciclo:** `APPROVED`. Os achados 1 a 7 foram dados como resolvidos, e os números novos conferem
  com os logs. Três achados de texto, corrigidos:
  - (`MEDIUM`) a queda dos quadros por segundo durante o cálculo estava afirmada sem medida que a sustente → dito que
    não ficou medida;
  - (`LOW`) a faixa de tempo misturava os dois meses → uma faixa por mês;
  - (`LOW`) o véu do mês inteiro só foi medido no ponto de Manaus → dito nos limites.
- **Revisão, terceiro ciclo** (só os três textos): `APPROVED`, os três resolvidos e nenhum achado novo.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão. Nesta, os ciclos foram feitos
  por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.

## Limites

- **O véu de um dia é a média de 4 horas:** erra em média 10% a 15% em Manaus contra a média exata do dia, e até
  54% num dia. O número de Manaus no HUD não sofre disso. O véu do mês inteiro fica a menos de 1% da média exata no
  ponto de Manaus; nas outras células, por onde a pluma passa menos vezes, ele não foi medido.
- **A grade usa o cosseno da latitude do puff:** a diferença para a conta ponto a ponto cresce longe da linha do
  puff, e pelas pontas norte e sul da grade de 2.000 km pode passar de 1% a 3σ.
- **O modelo é o da fase 23:** fica abaixo dos dias de fumaça forte (26/11/2026: 124 µg/m³ nos sensores, 29,5
  previstos), sem altura de pluma, chuva nem química, e só com os focos do quadrado de 2.000 km.
- **O véu é uma cor sobre o terreno:** sem altura, sem animação hora a hora; o fogo e os focos ficam por cima.
- **O mês em curso lê os focos mesmo com o cache,** e o cálculo dentro da janela levou 125,9 s na rodada medida,
  contra 39 a 57 s em lote (provavelmente pela disputa com o desenho, sem medida que separe).
- **Antes do histórico do GFS na Open-Meteo,** e sem o arquivo da América do Sul (antes de 2023), a fumaça falta ou só
  tem os focos do Brasil; o HUD diz quando não há fumaça.

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:smokeview
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --place=10 --filter=day:24"
```

O relatório sai em `pyrosim-app/results/fumaca-janela/fumaca-janela.txt`, e o cache dos meses em
`~/.pyrosim/cache/fumaca`. Na janela, a tecla P liga e desliga o véu. Focos: INPE (BDQueimadas, América do Sul);
vento: GFS pela Open-Meteo; escala e fundo: o ajuste da fase 23 contra os sensores PurpleAir; relevo, cobertura e
vias como nas fases 16 a 22.
