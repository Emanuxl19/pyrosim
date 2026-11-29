# Fase 31 — MapBiomas Fogo em 30 m

Pedido: a chave de uma conta de serviço do Google Earth Engine (fora do repositório) e "faça o resto só". A fase
estava na fila desde a 25, esperando essa conta.

## O plano

| Fase | O que é |
|---|---|
| 30 | Episódios fortes: três causas testadas no passado (PR #31) |
| **31** | **Saltos das brasas em 30 m com o MapBiomas Fogo (esta)** |

## O problema

Na fase 25, o número de brasas por célula (`n`) foi escolhido em Careiro contra o AQ1km, a área queimada do INPE com
pixel de 1,1 km. Ganhou `n` = 0 (sem brasas) nos dois terrenos, porque as brasas só acrescentavam área a um modelo
que já queimava mais que o AQ1km. Um pixel de 1 km não mostra um fogo cruzando uma via de 30 m, e a validação dos
saltos ficou pendente.

O MapBiomas Fogo tem a área queimada em 30 m, o tamanho da célula do quadro de Careiro. Duas fontes no Earth Engine:
- **Coleção 5.1** (`mapbiomas_fire_collection51_monthly_burned_v1`): uma banda por ano de 1985 a 2025, com o mês da
  queima em cada pixel;
- **monitor** (`monitor/mapbiomas_fire_monthly_burned_v1`): uma imagem por mês desde janeiro de 2019 (na sonda, até
  setembro de 2026; na rodada, outubro de 2026 já tinha saído), com 1 onde queimou.

Numa sonda, as duas não batem: em setembro de 2023, o monitor marcou 4.036 células do quadro, e a Coleção 5.1, 8.457.

## Especificação

**Pergunta:** com a área queimada em 30 m no lugar do AQ1km, a escolha de `n` da fase 25 muda? E o modelo reproduz o
quanto o fogo aparece dos dois lados das vias e dos rios estreitos?

**Entra:**
- **O acesso ao Earth Engine** (`EarthEngine`, no geo): a chave da conta de serviço vira um token (JWT assinado com
  RS256), e o `getPixels` pede uma banda direto na grade do quadro (512 × 512 células de 30 m, lineares em latitude e
  longitude), em NPY. A chave fica em `~/.pyrosim/earthengine.json` ou no caminho da variável `EARTHENGINE_KEY_FILE`, e
  nunca vai para código, log, documento ou commit. As respostas ficam no cache (`~/.pyrosim/cache/mapbiomas`).
- **A área queimada do mês** (`MapBiomasFire`, no geo): uma célula queimou se o monitor tem 1 naquele mês, ou se a
  Coleção 5.1 tem o número do mês na banda do ano. Uma célula da grade é quase um pixel: o passo da grade é 0,67% maior
  que o pixel do MapBiomas na latitude (0,00027130° contra 0,00026949°, este lido nos metadados do acervo) e 0,18% na
  longitude, e o Earth Engine pega o pixel mais perto; nas 512 células, umas 3 linhas e 1 coluna do MapBiomas ficam de
  fora.
- **As fontes, fixadas antes de rodar:** a referência principal é o **monitor**, nos 10 meses, porque é a única fonte
  de 2026 (o teste) e assim o ajuste e o teste usam o mesmo produto. A Coleção 5.1 entra em 2023–2025 como conferência.
- **A rodada** (`ScarRun`, `:pyrosim-app:scars`):
  - as temporadas da fase 25 (os dois terrenos, `n` em 0, 1, 4 e 16, 5 sementes, os 10 meses de 2023 a 2026),
    medidas contra o MapBiomas em 30 m;
  - a escolha de `n` com a regra da fase 25: o maior IoU somado de ago–nov/2023, média das sementes, por terreno;
  - o IoU de 2024–2025 e de 2026 para o `n` escolhido e para os outros, e o IoU esperado ao acaso com as mesmas
    áreas; contra o AQ1km, só a escolha de `n` (a tabela completa é a da fase 25);
  - **as travessias:** uma faixa de via (ou de água) com até 3 células de largura (90 m), numa linha ou numa coluna
    da grade, é atravessada quando as duas células logo antes e logo depois dela queimaram no mês. As travessias
    contadas no MapBiomas são comparadas com as da simulação em cada terreno e `n`. O fogo pode aparecer dos dois
    lados andando em volta, e a conta não separa um salto de um contorno: ela mede só se o modelo reproduz a
    frequência com que isso acontece.

**Fica de fora:**
- recalibrar o `B` da fase 24 ou qualquer outro número;
- outras áreas além de Careiro;
- usar o MapBiomas na fumaça ou no boletim.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-geo` | `EarthEngine` | a chave, o token, o pedido de pixels na grade e a leitura do NPY | — |
| `pyrosim-geo` | `MapBiomasFire` | a área queimada do mês na grade, das duas fontes, com cache | `EarthEngine`, `LandCoverRaster` |
| `pyrosim-geo` | `LandCoverRaster` | uma fábrica para um raster já alinhado com a grade | — |
| `pyrosim-app` | `ScarRun` (`:pyrosim-app:scars`) | as temporadas da fase 25 contra o MapBiomas, a escolha de `n` e as travessias | `EmberRun`, `RothermelRun` |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | O JWT tem os campos do Google e a assinatura RS256 confere com a chave pública | teste do `EarthEngine` (chave gerada no teste) |
| A02 | A chave sai do arquivo ou da variável; sem chave, o erro diz onde pôr e não traz a chave privada | teste do `EarthEngine` |
| A03 | O pedido de pixels põe a grade do quadro (oeste, norte, passo em graus, dimensões) e a banda | teste do `EarthEngine` |
| A04 | O NPY de `\|u1` e `\|i1` vira os valores na ordem da grade; formato ou tamanho errado é erro | teste do `EarthEngine` |
| A05 | A máscara do mês: monitor com 1, Coleção com o número do mês; cada célula cai no seu pixel | teste do `MapBiomasFire` |
| A06 | As travessias contam as faixas de até 3 células com queimado dos dois lados, nas linhas e nas colunas | teste do `ScarRun` |
| A07 | A rodada mede as temporadas contra o MapBiomas e o AQ1km, escolhe `n` e conta as travessias | rodada `:pyrosim-app:scars` |
| A08 | Gate `PASSED`, mutantes mortos e revisão `APPROVED` | `scripts/quality-gate.ps1 -Rerun`, script de mutantes, revisor |

## Riscos e decisões

- **O monitor e a Coleção 5.1 não batem** (4.036 contra 8.457 células em set/2023); a escolha do monitor como
  referência foi feita depois dessa sonda e antes de qualquer rodada do modelo contra o MapBiomas.
- **A chave é uma credencial:** ela não sai de `~/.pyrosim`, e as mensagens de erro nunca a trazem.
- **O IoU em 30 m será bem menor que o em 1 km:** um fogo deslocado de poucas células não conta. A comparação entre
  os valores de `n` é que importa.
- **Uma travessia não prova um salto:** o fogo pode contornar a via.

## A área queimada observada

Rodada `:pyrosim-app:scars`, três vezes (59, 42 e 35 s; da segunda em diante, com o MapBiomas no cache), com os mesmos
números; a terceira acrescentou o IoU ao acaso, as travessias por área e a conferência da orientação.
Área em hectares e travessias de vias e de água (faixas de até 3 células) no quadro de Careiro:

| Mês | Monitor: área · vias · água | Coleção 5.1: área · vias · água | AQ1km: área |
|---|---|---|---|
| ago/2023 | 179 · 0 · 0 | 56 · 0 · 0 | 583 |
| set/2023 | 363 · 19 · 0 | 761 · 26 · 0 | 3.776 |
| out/2023 | 8.200 · 116 · 3 | 3.751 · 33 · 0 | 4.529 |
| nov/2023 | 2.712 · 118 · 3 | 1.131 · 1 · 0 | 493 |
| set/2024 | 44 · 0 · 0 | 493 · 0 · 0 | 310 |
| out/2024 | 309 · 1 · 4 | 299 · 0 · 0 | 370 |
| set/2025 | 0 · 0 · 0 | 4 · 0 · 0 | 493 |
| out/2025 | 45 · 0 · 0 | 0 · 0 · 0 | 0 |
| set/2026 | 546 · 3 · 0 | — | 7.808 |
| out/2026 | 3.297 · 36 · 2 | — | 2.274 |

A área do AQ1km conta as células de 30 m dentro dos pixels de 1 km marcados como queimados.

- **As três fontes não concordam.** Em ago–nov/2023, o monitor viu 11.454 ha; a Coleção 5.1, 5.699 ha; o AQ1km, 9.381
  ha. As duas fontes do MapBiomas têm o pico em outubro; a Coleção põe mais em setembro (13% contra 3% do total) e o
  monitor, mais em novembro (24% contra 20%). Entre o monitor e a
  Coleção 5.1, o IoU das células somadas é 0,291 em 2023 e 0,130 em 2024–2025.
- **Em 2026,** o monitor viu 546 ha em setembro, e o AQ1km, 7.808 ha nos pixels queimados: um pixel de 1 km com pouco
  fogo dentro vira 100 ha de área.

## A escolha de `n`

IoU das células somadas de ago–nov/2023 contra o monitor, média das sementes (menor e maior):

| Terreno | `n` = 0 | 1 | 4 | 16 | Escolhido | Contra o AQ1km (fase 25) |
|---|---|---|---|---|---|---|
| sem aceiro | 0,146 | 0,148 (0,146 a 0,149) | 0,148 (0,147 a 0,149) | 0,148 (0,147 a 0,149) | **16** | 0 |
| todas as ruas | 0,144 | 0,148 (0,147 a 0,149) | 0,150 (0,146 a 0,152) | 0,150 (0,146 a 0,153) | **4** | 0 |

**IoU por intervalo** contra o monitor, média das sementes, o IoU esperado ao acaso (as mesmas áreas em cada mês, com
posições independentes) e a área simulada média (o monitor viu 11.454, 399 e 3.843 ha):

| Terreno | `n` | 2023 (treino) | 2024–2025 | 2026 (teste) |
|---|---|---|---|---|
| sem aceiro | 0 | 0,146 (acaso 0,078) · 12.310 ha | 0,041 (acaso 0,003) · 1.922 ha | 0,092 (acaso 0,019) · 2.678 ha |
| sem aceiro | 16 (escolhido) | 0,148 (acaso 0,082) · 14.473 ha | 0,029 (acaso 0,003) · 2.911 ha | 0,096 (acaso 0,020) · 3.248 ha |
| todas as ruas | 0 | 0,144 (acaso 0,072) · 10.687 ha | 0,066 (acaso 0,004) · 1.083 ha | 0,093 (acaso 0,018) · 2.471 ha |
| todas as ruas | 4 (escolhido) | 0,150 (acaso 0,078) · 12.147 ha | 0,054 (acaso 0,004) · 1.434 ha | 0,097 (acaso 0,019) · 2.903 ha |

Contra a Coleção 5.1, a mesma conta escolheria `n` = 0 nos dois terrenos: em 2023, 0,153 contra 0,150, 0,146 e 0,144
sem aceiro, e 0,159 contra 0,155, 0,153 e 0,150 com as ruas.

- **A escolha muda com a referência, por pouco.** Pela regra, fixada antes, o monitor escolhe brasas (16 e 4), e a
  Coleção 5.1 escolhe nenhuma. As diferenças de IoU entre os `n` (de 0,002 a 0,006) são do tamanho da variação entre
  as sementes (até 0,007). Sem aceiro, `n` = 1, 4 e 16 empatam em 0,148 com três casas, e o 16 ganha na quarta.
- **O modelo fica acima do acaso, mas não muito em 2023:** 0,146 contra 0,078 esperado com as mesmas áreas (o dobro);
  em 2026, 0,092 contra 0,019 (cinco vezes). As brasas sobem o IoU ao acaso junto com o medido, porque só acrescentam
  área.
- **No teste,** as brasas escolhidas sobem o IoU de 2026 em 0,004 nos dois terrenos e baixam o de 2024–2025 (de 0,041
  para 0,029 e de 0,066 para 0,054), quando quase nada queimou.
- **O que a fase 25 não via:** o IoU em 30 m fica entre 0,03 e 0,15, contra 0,06 a 0,37 nos pixels de 1 km. Um fogo
  deslocado de poucas células não conta.
- **A orientação, conferida com o dado real:** o monitor sobre o AQ1km em 2023 dá IoU de 0,179 (ao acaso, 0,088); com o
  monitor de cabeça para baixo, 0,109.

## As travessias

Faixas de via ou de água de até 3 células com queimado dos dois lados no mês, somadas nos intervalos; na simulação, a
média das sementes. Entre parênteses, por 1.000 células queimadas: a contagem cresce com a área, e as áreas da
simulação e do monitor são diferentes.

| | 2023: vias · água | 2024–2025: vias · água | 2026: vias · água |
|---|---|---|---|
| **monitor (observado)** | **253 (2,0) · 6 (0,0)** | **1 (0,2) · 4 (0,9)** | **39 (0,9) · 2 (0,0)** |
| sem aceiro, `n` = 0 | 962 (7,0) · 228 (1,7) | 274 (12,8) · 44 (2,1) | 286 (9,6) · 48 (1,6) |
| sem aceiro, `n` = 16 | 1.185 (7,4) · 276 (1,7) | 456 (14,1) · 65 (2,0) | 348 (9,7) · 49 (1,4) |
| todas as ruas, `n` = 0 | 279 (2,3) · 185 (1,6) | 7 (0,6) · 33 (2,7) | 37 (1,3) · 34 (1,2) |
| todas as ruas, `n` = 1 | 351 (2,7) · 204 (1,6) | 21 (1,5) · 39 (2,7) | 63 (2,1) · 37 (1,2) |
| todas as ruas, `n` = 4 | 401 (3,0) · 224 (1,7) | 32 (2,0) · 45 (2,8) | 122 (3,8) · 38 (1,2) |
| todas as ruas, `n` = 16 | 474 (3,3) · 242 (1,7) | 50 (2,8) · 48 (2,7) | 154 (4,5) · 39 (1,1) |

- **Nas vias, por área, o modelo mais perto do observado é o com as ruas sem combustível e sem brasas:** 2,3, 0,6 e 1,3
  travessias por 1.000 células, contra 2,0, 0,2 e 0,9 no monitor. Em contagem bruta, 279 contra 253 em 2023 e 37
  contra 39 em 2026; em 2024–2025, 7 contra 1, com 2,7 vezes a área. As brasas sobem a taxa a cada `n` (com `n` = 4:
  3,0, 2,0 e 3,8), e sem aceiro (a via é capim) a taxa fica de 3,5 a 70 vezes a observada (a de 2024–2025 vem de uma
  travessia só).
- **Na água, o modelo fica muito acima do observado** em todos os modelos: de 1,1 a 2,8 travessias por 1.000 células,
  contra 0,05 em 2023 e 2026 (6 e 2 travessias) e 0,9 em 2024–2025. O modelo queima dos dois lados de cursos d'água
  estreitos, e o MapBiomas quase nunca mostra isso. Uma explicação possível é que a beira da água, úmida e alagável,
  quase não queima, e o modelo a trata como o resto da cobertura; isso não foi testado.
- **Uma travessia não prova um salto:** o fogo pode contornar a via. A conta mostra que, na frequência com que o fogo
  aparece dos dois lados das vias, o modelo com as ruas sem combustível e sem brasas fica perto do observado, e as
  brasas passam dele.

## Como ler

- **Com o MapBiomas em 30 m, a pergunta da fase 25 fica sem resposta firme pelo IoU.** Ele escolhe brasas contra o
  monitor e nenhuma contra a Coleção, por diferenças do tamanho do ruído das sementes, num nível só o dobro do acaso
  em 2023.
- **As travessias de vias por área,** a medida mais direta de "pular a via", ficam com as ruas sem combustível e
  `n` = 0.
- **O dado mais forte da fase é outro:** o modelo cruza cursos d'água estreitos muito mais que a realidade.
- **Nada muda no produto:** o boletim e a previsão de fumaça não usam o `n`.

## Verificação

- **Gate:** `PASSED` (`BUILD SUCCESSFUL`) na terceira tentativa, com 642 testes e nenhuma falha (613 na fase 30), em 2
  min 22 s. As duas primeiras barraram:
  - na cobertura de linhas do app (31,6%, limite 32%), porque o `main` da rodada precisa do Earth Engine;
  - no SpotBugs do app (uma lista que só recebia dados) e na cobertura do geo (81,1% e 75,9%, limites 83% e 76%),
    porque o token e o `getPixels` não tinham teste.

  As funções da rodada ganharam testes; o endereço da API passou a aceitar outro, e um servidor local no teste faz o
  papel do Google. Depois dos achados da revisão, passou de novo com 646 testes (33 novos na fase), em 2 min 22 s.
  Nenhum limite baixado (histórico em `docs/ESTEIRA.md`). A catraca subiu: app 32% de branches, geo 77% de branches.
  SpotBugs com os mesmos 47 achados.
- **Mutantes:** 32, todos mortos (o JWT, a chave, o pedido, o NPY e a ordem de Fortran, a máscara, o raster, o cache,
  as travessias, o IoU e o IoU ao acaso, a regra, as áreas, a virada norte–sul, a taxa por mil e o token guardado).
- **A01 a A08:**
  - A01 a A06 têm testes: `EarthEngineTest`, `EarthEngineServerTest`, `MapBiomasFireTest` e `ScarRunTest`;
  - A07: a rodada acima;
  - A08: este gate, os mutantes e a revisão abaixo.
- **A chave:** fica em `~/.pyrosim/earthengine.json` e não aparece no código, no relatório nem neste documento; a
  primeira versão do relatório trazia o nome do projeto do Google Cloud, e a linha saiu antes da rodada que vale.
- **Revisão, primeiro ciclo:** `APPROVED`, sem bloqueante, sem vazamento da chave, com a geometria do pedido e a regra
  conferidas. Os achados e o que mudou:
  - (`MEDIUM`) as travessias crescem com a área, e o texto dizia que "batem" sem normalizar → o relatório passou a dar
    as travessias por 1.000 células queimadas, e o texto foi reescrito com elas;
  - (`MEDIUM`) o IoU não tinha referência de acaso → o relatório dá o IoU esperado com as mesmas áreas, e o texto diz
    que em 2023 o modelo fica no dobro do acaso;
  - (`MEDIUM`) a especificação dizia que a rodada refazia a tabela contra o AQ1km → corrigido: ela refaz só a escolha;
  - (`MEDIUM`) "4 a 7 vezes" estava errado → corrigido;
  - (`LOW`) o NPY não conferia a ordem de Fortran → confere, com teste; o pedido do token ganhou prazo; a frase das
    fontes em setembro e novembro, o período do monitor e o "uma célula é um pixel" (aproximado) foram corrigidos;
  - (teste) a orientação não tinha conferência com o dado real → o relatório compara o monitor com o AQ1km, como veio
    (0,179) e de cabeça para baixo (0,109).
- **Revisão, segundo ciclo** (só as correções): `APPROVED`, os achados resolvidos; uma ressalva de texto sobre o passo
  da grade contra o pixel do MapBiomas (0,67% na latitude, não 0,2%), corrigida com os metadados do acervo.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão. Nesta, os ciclos foram feitos
  por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.

## Limites

- **A referência muda a resposta:** o monitor e a Coleção 5.1 discordam (IoU de 0,29 em 2023), e a escolha de `n` vai
  junto. O monitor foi fixado antes como referência porque é o único com 2026.
- **As diferenças de IoU entre os `n` são do tamanho do ruído das sementes.**
- **A travessia não separa salto de contorno,** e a largura de 3 células (90 m) foi fixada antes, sem testar outra.
- **O cache guarda cada mês sem prazo;** se o MapBiomas revisar um mês, é preciso apagar o arquivo dele.
- **Sem nova tentativa:** um erro 429 ou 5xx do Earth Engine para a rodada (o que já veio fica no cache).
- **A água do mapa** é a classe de água permanente do WorldCover; a beira úmida e as várzeas não estão nela.
- **Só Careiro e só os 10 meses da fase 24.**

## Como reproduzir

Precisa da chave JSON de uma conta de serviço com acesso ao Earth Engine em `~/.pyrosim/earthengine.json` (ou o
caminho em `EARTHENGINE_KEY_FILE`).

```powershell
.\gradlew.bat :pyrosim-app:scars   # uns 40 a 60 s; o MapBiomas fica no cache em ~/.pyrosim/cache/mapbiomas
```

Dados: MapBiomas Fogo (Coleção 5.1 e monitor, CC-BY-SA), pelo Google Earth Engine; o resto como na fase 25.
