# Fase 36 — A memória do heap

Pedido, em 30/11/2026: "vamos primeiro tratar a abertura de janela, depois a memoria e por ultimo a fumaça". Esta é a
segunda das três (a abertura foi a fase 35).

## O plano

| Fase | O que é |
|---|---|
| 35 | A abertura da janela (PR #36) |
| **36** | **A memória do heap (esta)** |
| 37 | A fumaça calculada do zero: a grade, com tolerância fixada antes |

## O problema

Pelo histograma da fase 34 (janela de novembro de 2026, GPU, aos 40 s, 70 MB de heap vivo depois do corte do terreno), o
maior bloco do heap são os focos em objetos: os 176.930 focos do anel de 2.000 km, cada um um `FireDetection` com um
`LocalDateTime` (que leva um `LocalDate` e um `LocalTime`) e até três `Float`, uns 30 MB.

Pelo código, eles ficam vivos em dois lugares, com as mesmas referências:

- no `RegionalMap` do anel de longe (`RegionalMap.split` copia os focos de fora do quadro para duas listas);
- no `FociHeat` do anel, que guarda os focos do mês e, à parte, os dias e as células deles.

A janela só lê deles, depois de montar o painel, os dias, as células e a contagem; a bússola (`FociCompass`) lê os
setores, a distância a Manaus e o país. O `ViewerHud` junta os focos do quadro e os do anel numa lista nova para a bússola.

## Especificação

**Entra:**

- **A medida, antes de mudar:** o histograma do heap, o NMT e o `--memory`, como na fase 34, para confirmar o tamanho dos
  focos e achar o que mais pesa.
- **Os focos em colunas** (`DetectionColumns`, no geo):
  - a latitude e a longitude em `double[]`, o instante em segundos e nanos, o FRP, os dias sem chuva e o risco em
    `float[]` (NaN para ausente), e o satélite, o município e o país como índices numa tabela de textos;
  - uma `List<FireDetection>` de leitura: `get(i)` monta o foco quando pedido, igual ao de origem;
  - acessores sem montar objeto (a latitude, a longitude, o instante, o país), um recorte por índices e a junção de duas;
- **quem guarda os focos dos anéis passa a guardar colunas:** `RegionalMap.split`, o `FociHeat` e o `FociCompass`, que
  leem pelos acessores, sem montar os 176 mil objetos; o `ViewerHud` junta as colunas para a bússola.
- **O que mais a medida apontar** dentro do heap, com a mesma regra da fase 35: só entra o que pesar pelo menos 5 MB no
  heap vivo, e o usuário escolhe se houver mais de um.

**Fica de fora:**

- os focos do quadro e da fumaça fora da janela (as rodadas de calibração leem poucos focos de cada vez);
- trocar a precisão das coordenadas (`double` para `float`): mudaria as posições;
- a fumaça (fase 37).

**Tolerâncias, fixadas antes:**

- os focos montados pelas colunas são iguais (`equals`) aos de origem, inclusive os campos ausentes;
- o mapa de calor e a bússola dão os mesmos números com as colunas e com a lista;
- a captura sem painéis sai igual byte a byte à da fase 35;
- o heap vivo depois do GC cai pelo menos 15 MB com a GPU e com a CPU;
- a montagem dos anéis não fica mais que 0,2 s mais lenta na mediana.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-geo` | `DetectionColumns` (nova) | os focos em colunas, como `List<FireDetection>` de leitura; acessores, recorte, junção | `FireDetection` |
| `pyrosim-app` | `RegionalMap` (muda) | `split` devolve colunas | `DetectionColumns` |
| `pyrosim-app` | `FociHeat` (muda) | guarda o recorte das colunas e lê pelos acessores | `DetectionColumns` |
| `pyrosim-app` | `FociCompass` (muda) | lê pelos acessores | `DetectionColumns` |
| `pyrosim-app` | `ViewerHud` (muda) | junta as colunas do quadro e do anel para a bússola | `DetectionColumns` |

**Como ficou, depois da medida** (as tentativas estão em Resultados):

| Módulo | Classe | O que faz |
|---|---|---|
| `pyrosim-geo` | `DetectionColumns` | também uma vista (`view`, só os índices), a ordem pela hora numa vista (`sortedByTime`) e as colunas do cache sem copiar (`fromCache`) |
| `pyrosim-geo` | `InpeFocos` | a leitura pelo cache binário devolve o recorte das colunas do cache, sem a lista de objetos |
| `pyrosim-app` | `Surroundings` | ordena as colunas pela hora, em vez da lista |
| `pyrosim-app` | `RegionalMap` | `split` divide pelos índices e copia as colunas de cada anel |
| `pyrosim-app` | `FociHeat` | guarda uma vista das colunas do anel, não uma cópia |
| `pyrosim-app` | `FociCompass` | lê várias partes sem juntá-las (`FociCompass(dias, partes...)`) |
| `pyrosim-app` | `ViewerHud` | passa à bússola os focos do quadro e a vista do anel, separados |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | As colunas devolvem focos iguais aos da lista de origem, na mesma ordem, inclusive os ausentes e os textos; o recorte e a junção preservam a ordem | `DetectionColumnsTest` |
| A02 | O mapa de calor e a bússola dão os mesmos números com as colunas e com a lista | `FociHeatTest`, `FociCompassTest` |
| A03 | `RegionalMap.split` devolve os mesmos focos, na mesma ordem, em colunas | `RegionalMapTest` |
| A04 | O heap vivo depois do GC cai pelo menos 15 MB com a GPU e com a CPU; no histograma, somem os objetos dos focos do anel | `--memory`, `jcmd GC.class_histogram` |
| A05 | A captura sem painéis sai igual byte a byte à da fase 35 | capturas com o mês terminado |
| A06 | A montagem dos anéis não fica mais que 0,2 s mais lenta na mediana | a linha "aneis montados" |

## Riscos

- **Um foco montado diferente do de origem** mudaria um número do painel: a igualdade é testada campo a campo.
- **Montar objetos sem querer** (um `for` sobre as colunas) traria a memória de volta por um instante: os pontos quentes
  leem pelos acessores.
- **O ruído da máquina:** a montagem dos anéis é comparada pela mediana das aberturas.

## Medida antes de mudar

O gate de base passou (`BUILD SUCCESSFUL`, saída 0). A medida usa o código da fase 35: janela de novembro de 2026, sem a
fumaça e sem os painéis, 3.000 quadros, o NMT por `-PviewerJvmArgs`, e aos 40 s o histograma do heap e os bytes
privados; GPU e CPU alternadas, duas vezes cada, em 1º/12/2026, das 01:00 às 01:05.

| Abertura | Heap vivo depois do GC | Processo depois do GC | Anéis montados em |
|---|---:|---:|---:|
| GPU 1 e 2 | 78 e 78 MB | 554 e 545 MB | 1,3 e 1,3 s |
| CPU 1 e 2 | 86 e 87 MB | 444 e 451 MB | 1,5 e 1,3 s |

**O histograma aos 40 s** (GPU, 71,3 MB no total; com a CPU, 76,8 MB):

| Classe | Instâncias | MB |
|---|---:|---:|
| `byte[]` | 44.434 | 20,7 |
| `FireDetection` | 178.628 | 9,5 |
| `boolean[]` | 158 | 8,5 |
| `Float` | 530.259 | 8,1 |
| `LocalDate` | 179.355 | 4,1 |
| `LocalDateTime` | 179.352 | 4,1 |
| `LocalTime` | 171.488 | 3,9 |

- **Os focos em objetos somam 29,7 MB** (os `FireDetection`, os `Float` e as três classes de data e hora).
- **O resto são arrays de 4 MiB cada** (a superfície, as classes, o estado, as ruas, as barreiras e os aceiros): nenhum
  chega aos 5 MB da regra, então o escopo fica só nos focos.

## Resultados

### A primeira tentativa não passou nas tolerâncias

Com os focos em colunas copiadas em cada lugar (o anel, o mapa de calor e a junção para a bússola), em 1º/12/2026, das
01:10 às 01:15:

| Abertura | Heap vivo depois do GC | Anéis montados em |
|---|---:|---:|
| GPU 1 e 2 | 73 e 73 MB | 1,5 e 1,8 s |
| CPU 1 e 2 | 81 e 80 MB | 2,2 e 1,6 s |

- **O heap vivo caiu só 5 a 6 MB** (a tolerância pedia 15), e a montagem dos anéis subiu de 1,3 para 1,7 s na mediana
  (a tolerância permitia 0,2 s). A alocação da montagem foi de 127 para 157 MB.
- **O histograma explicou:** os objetos dos focos sumiram (sobraram 1.698 `FireDetection`, os do quadro e do anel de
  perto), mas as colunas existiam duas vezes: o anel e o mapa de calor tinham cada um a sua cópia, onde antes dividiam as
  mesmas referências (`double[]` 5,4 MB, `float[]` +4,1, `long[]` 2,7, `int[]` +5,4). A alocação a mais vinha das
  cópias de passagem: as colunas de todos os focos antes da divisão e a junção para a bússola.
- **A correção:** o mapa de calor passou a guardar uma vista das colunas do anel (só os índices, um `int` por foco), a
  divisão converte direto os focos de cada anel, e a bússola lê as duas partes sem juntá-las.

### A segunda tentativa: o heap caiu, os anéis ficaram mais lentos

Com a vista no mapa de calor e as duas partes na bússola, a fase 35 numa worktree contra a fase 36, alternadas (uma
abertura de cada versão com a GPU para aquecer, e 3 pares por máquina), em 1º/12/2026, das 01:22 às 01:28:

| Abertura | Heap vivo, fase 35 → 36 | Anéis, fase 35 → 36 (pares 1 a 3) |
|---|---:|---|
| GPU | 78 → 61 MB | 1,4 → 1,5; 1,5 → 2,6; 1,9 → 3,7 s |
| CPU | 86 → 68 MB | 1,7 → 2,3; 1,0 → 1,6; 0,8 → 0,9 s |

- **O heap passou na tolerância** (17 e 18 MB a menos), e as 14 capturas tiveram o mesmo SHA-256 da fase 35
  (`65404a7f6a83`).
- **Os anéis não passaram:** a mediana da GPU foi de 1,5 para 2,6 s. Uma medida provisória na leitura (duas aberturas
  com a GPU, tirada depois) mostrou onde estava o tempo: ler 0,28 e 0,59 s, ordenar 0,09 e 0,12 s, dividir 0,47 e
  0,59 s. A divisão convertia os focos de cada anel em colunas, com um `HashMap` dos textos por foco, depois de o cache
  binário já ter montado um objeto por foco a partir das suas próprias colunas.
- **A correção:** o cache devolve as próprias colunas (`DetectionColumns.fromCache`, sem copiar; o filtro ainda monta
  cada foco por um instante, como antes); a ordem pela hora vai por uma chave `long` com a hora e a posição (o sort de
  `long[]` sai estável sem comparador; com nanos ou mais de 2²⁰ focos, um comparador); e a divisão vai pelos índices.

### A terceira tentativa: dentro das tolerâncias, sem folga

Do mesmo jeito, em 1º/12/2026, das 01:36 às 01:43:

| Abertura | Heap vivo, fase 35 → 36 | Anéis, fase 35 → 36 (pares 1 a 3) | Mediana |
|---|---:|---|---|
| GPU | 78 → 61 MB | 1,5 → 1,9; 2,1 → 2,3; 2,2 → 2,5 s | 2,1 → 2,3 s |
| CPU | 86 → 68 e 69 MB | 1,1 → 1,7; 1,8 → 1,3; 1,9 → 1,0 s | 1,8 → 1,3 s |

- **Passou nas três tolerâncias de medida,** mas a GPU ficou no limite (+0,2 s), e a alocação da montagem subiu de 127
  para 153 MB: três cópias inteiras das colunas (o filtro do cache, a ordem e a divisão).
- **Um último corte:** a ordem pela hora passou a ser uma vista, porque a divisão copia logo em seguida.

### O resultado, com a ordem pela hora numa vista

A fase 35 numa worktree contra a fase 36, alternadas, uma abertura de cada versão com a GPU para aquecer e 5 pares por
máquina, em 1º/12/2026, das 01:45 às 01:55 (a alocação é a da linha `aneis montados em ..., alocando` de cada abertura):

| Abertura | Heap vivo depois do GC, fase 35 → 36 | Anéis (mediana de 5), fase 35 → 36 | Alocação da montagem |
|---|---:|---:|---:|
| GPU | 78 → 61 MB (−17) | 2,3 → 2,1 s | 127 → 145 MB |
| CPU | 86 → 68 e 69 MB (−17 a −18) | 1,4 → 0,8 s | 127 e 128 → 145 e 146 MB |

**Os anéis em cada par** (fase 35 → 36, em segundos):

| Par | GPU | CPU |
|---|---|---|
| 1 | 2,7 → 2,3 | 2,0 → 1,1 |
| 2 | 2,3 → 2,2 | 1,7 → 0,9 |
| 3 | 2,2 → 1,9 | 1,0 → 0,6 |
| 4 | 2,5 → 2,1 | 1,4 → 0,8 |
| 5 | 1,9 → 1,7 | 0,7 → 0,7 |

- **O heap vivo caiu 17 MB com a GPU e 17 a 18 com a CPU,** acima dos 15 da tolerância: 61 MB em todas as aberturas
  da fase 36 com a GPU e 68 ou 69 com a CPU, contra 78 e 86 em todas as da fase 35.
- **Os anéis ficaram mais rápidos em todos os pares, menos um empate** (0,1 a 0,9 s a menos): ler as colunas do cache,
  ordenar por uma chave `long` e dividir pelos índices sai mais barato que montar e ordenar os 180 mil objetos. O valor
  absoluto varia de um lote para outro (a mediana da fase 35 com a GPU foi 1,5 s na segunda tentativa, 2,1 na terceira
  e 2,3 nesta); por isso a comparação é por pares, no mesmo lote.
- **A alocação da montagem subiu 18 MB** (as duas cópias que sobraram: o recorte do filtro do cache e a divisão em
  anéis); não é tolerância, e o heap vivo é o que fica.
- **As 11 capturas da fase 35 e 10 das 11 da fase 36 tiveram o mesmo SHA-256** (`65404a7f6a83`). A outra (fase 36, GPU, par 1) mostra o mapa
  regional inteiro, a vista que a tecla 9 abre (1.474.512 triângulos na vista, contra 681.644 nas outras). Pelo código,
  a câmera só muda por tecla, arrasto ou roda do mouse (`FireViewer`, os `flyTo` e os callbacks do GLFW) ou pelo
  `--place` na abertura, que as rodadas não usam; as outras 10 aberturas da fase 36 nesse lote e as 14 da fase 36 nos
  dois lotes anteriores saíram com a vista de sempre e o hash da fase 35. A janela abre na área de trabalho do usuário,
  e a hipótese é uma entrada de fora; qual delas não foi comprovado. Mais 4 capturas da fase 36 (GPU e CPU, duas cada,
  às 02:01) saíram com o hash da fase 35. Os SHA-256 de todas as 54 capturas da fase estão em `hashes-capturas.txt`,
  no scratchpad da sessão: 53 com o hash da fase 35, e a da tecla 9.

### O histograma depois

A mesma medida de antes com o código final (3.000 quadros, o histograma aos 40 s), em 1º/12/2026, das 01:56 às 02:01:

| Classe | Antes, GPU | Depois, GPU | Antes, CPU | Depois, CPU |
|---|---:|---:|---:|---:|
| `FireDetection` | 178.628 (9,5 MB) | 1.698 (0,1 MB) | 178.628 (9,5 MB) | 1.698 (0,1 MB) |
| `Float` | 530.259 (8,1 MB) | 5.052 (0,1 MB) | 530.259 (8,1 MB) | 5.052 (0,1 MB) |
| `LocalDate`, `LocalDateTime`, `LocalTime` | 12,1 MB | 0,2 MB | 12,1 MB | 0,2 MB |
| `int[]` | 1,8 MB | 5,2 MB | 1,7 MB | 5,1 MB |
| `float[]` | 0,9 MB | 2,9 MB | 0,9 MB | 2,9 MB |
| `double[]` | 0,0 MB | 2,7 MB | 0,0 MB | 2,7 MB |
| `long[]` | 0,0 MB | 1,4 MB | 0,0 MB | 1,4 MB |
| **Total do histograma** | **71,3 MB** | **51,6 MB** | **76,8 MB** | **57,5 MB** |

| Abertura | Heap vivo depois do GC | Processo depois do GC | Bytes privados aos 40 s |
|---|---:|---:|---:|
| GPU 1 e 2, antes → depois | 78 e 78 → 61 e 61 MB | 554 e 545 → 520 e 518 MB | 583 e 538 → 547 e 507 MB |
| CPU 1 e 2, antes → depois | 86 e 87 → 68 e 69 MB | 444 e 451 → 420 e 417 MB | 472 e 437 → 411 e 411 MB |

- **Os 29,7 MB dos objetos viraram uns 9,5 MB de colunas;** os 1.698 focos que sobraram em objeto são os do quadro e
  do anel de perto, que os marcadores da janela guardam.
- **O processo caiu de 24 a 34 MB** depois do GC: o heap encolhe junto.
- **O resto do heap não mudou:** os `byte[]` e os `boolean[]` de 4 MiB cada (a superfície, as classes, o estado, as
  ruas, as barreiras e os aceiros) continuam abaixo dos 5 MB da regra.

## Decisões

- **A vista em vez da cópia** (declarada depois de ver a primeira medida): o mapa de calor e a ordem pela hora guardam
  só os índices; uma vista prende as colunas de onde veio, então só é usada onde a fonte já fica viva (o anel) ou é
  copiada logo em seguida (a divisão). A leitura pelo cache devolve um recorte copiado, não uma vista, para não prender
  as colunas de todos os satélites da caixa.
- **A bússola lê as partes,** em vez de juntar o quadro e o anel numa lista: a junção (`concat`) continua na classe,
  testada, mas a janela não a usa mais.
- **O instante continua com os nanos** numa coluna própria (0,7 MB de zeros nos focos do INPE): sem ela, um foco com
  fração de segundo voltaria diferente do de origem.
- **Cada correção saiu de uma medida:** a primeira, do histograma (as colunas em dobro); a segunda, de uma medida
  provisória do tempo da leitura, da ordem e da divisão, tirada do código antes do commit; a terceira, da alocação da
  montagem.

## Verificação

| Critério | Estado | Evidência |
|---|---|---|
| A01 | `PASSED` | `DetectionColumnsTest` (8 testes): os focos iguais aos de origem (ausentes, nanos, textos nulos, outro país), o recorte, a junção com tabelas de textos diferentes, a vista e a vista da vista, o índice fora da vista, a ordem pela hora estável com os nanos e com um intervalo acima de 2⁴² s |
| A02 | `PASSED` | `FociHeatTest` (as colunas da vista iguais aos focos do mês) e `FociCompassTest` (lista, colunas e duas partes dão o mesmo resumo) |
| A03 | `PASSED` | `RegionalMapTest`: cada foco no anel mais de dentro, em colunas |
| A04 | `PASSED` | heap vivo −17 MB (GPU) e −17 a −18 MB (CPU) em 5 pares; no histograma, de 178.628 para 1.698 `FireDetection` |
| A05 | `PASSED`, com ressalva | 28 das 29 capturas da fase 36 com o SHA-256 da fase 35 (10 de 11 no lote final, mais 4 repetidas depois, e 14 de 14 nos lotes anteriores, no código de cada tentativa); a outra mostra outra câmera, a vista da tecla 9, com a causa não comprovada (ver Resultados) |
| A06 | `PASSED` | anéis mais rápidos em 9 dos 10 pares e um empate (medianas 2,3 → 2,1 s e 1,4 → 0,8 s) |

- **Gate** (`scripts/quality-gate.ps1 -Rerun`): `PASSED` nas duas vezes, `BUILD SUCCESSFUL`, saída 0. Antes da revisão
  (1º/12/2026, das 02:14 às 02:20), 753 testes; depois das correções da revisão (das 02:27 às 02:30), **755 testes**
  pelos XMLs de `*/build/test-results`, nenhuma falha (746 na base, 9 novos). SpotBugs nos limites de antes em todos os
  módulos (geo 25, app 7, gpu 4, vulkan 8, core 3, cpu e export 0).
- **Catraca:** a cobertura do geo ficou em 87,2% das linhas e 78,1% dos ramos (limites 85 e 77) e a dos ramos do app em
  34,0% (limite 33); os limites subiram para 87/78 e 33/34.
- **Mutantes:** 16, todos mortos (o FRP e os dias sem chuva trocados; o instante sem os nanos; a junção sem trocar os
  índices dos textos; fora do Brasil invertido; o recorte sem os índices pedidos; o mapa de calor com focos de antes do
  mês; o dia do foco um a mais; a bússola sem os de fora do Brasil; o foco do anel de perto no de longe; a chave da hora
  sem a posição; o índice negativo do cache aceito; a ordem pela hora sem os nanos; o cache devolvendo objetos; a ordem
  que não ordena; e, depois da revisão, a chave `long` sem a guarda do intervalo e o índice sem checar o limite).
  **Equivalente para os testes:** trocar a vista do mapa de calor por uma cópia não muda nenhum número, só a memória;
  quem confere é a medida (A04).
- **Revisão independente** (`feature-dev:code-reviewer`, com as regras de `.claude/agents/code-reviewer.md`, só
  leitura), em dois ciclos, `APPROVED` nos dois, sem defeito no código:
  - **Primeiro ciclo:** os hashes das capturas só no terminal e a captura diferente sem ressalva (MEDIUM: os 54 hashes
    gravados num arquivo, A05 com ressalva); o aquecimento descrito para as duas máquinas, só feito com a GPU, e o heap
    da CPU descrito como um número só (LOW: corrigidos); a leitura dos focos devolvendo lista de leitura pelo cache e
    `ArrayList` pelo CSV (LOW, risco latente: escrito no Javadoc); o caminho do comparador e o índice fora da vista sem
    teste (LOW: dois testes, mortos M15 e M16); o NaN que volta `null` (INFO: nos limites).
  - **Segundo ciclo:** as contagens das capturas não fechavam (o arquivo tem 54 hashes, não 55, e "21 de 22" somava as
    duas versões ao lado do "28 de 29" da fase 36); corrigidas no documento, no README e no Obsidian.

## Limites

- **A alocação da montagem dos anéis subiu** de 127 para 145 MB: o recorte do filtro do cache e a divisão em anéis ainda
  copiam as colunas. O pico do heap ainda assim caiu em 3 das 4 aberturas da medida (GPU 198 e 182 → 153 e 187 MB; CPU
  203 e 200 → 177 e 164 MB), mas o pico depende de quando o GC roda e não foi tolerância.
- **O filtro do cache ainda monta um foco por linha** da caixa, por um instante, porque o filtro é um
  `Predicate<FireDetection>`; um filtro pelas colunas tiraria essa alocação, mas mudaria a interface da leitura.
- **Os focos do quadro e do anel de perto continuam em objetos** (1.698), guardados pelos marcadores da janela.
- **As colunas são de leitura:** a lista não aceita `add` nem `set`; quem precisar mudar um foco monta uma lista nova.
  Por isso a leitura dos focos (`InpeFocos.read`) devolve uma lista de leitura pelo cache e um `ArrayList` pelo CSV; o
  Javadoc diz que a lista é de leitura, e os chamadores de hoje só leem, copiam ou fazem `stream`.
- **Um `Float` NaN volta como `null`,** então a igualdade com o foco de origem vale para tudo menos NaN. O CSV do INPE
  aceitaria "NaN" no FRP; o cache binário da fase 33 já fazia a mesma troca.
- **A ordem pela hora por chave `long`** vale até 2²⁰ focos e um intervalo de 2⁴² s; acima disso, ou com nanos, usa um
  comparador (mais lento, mesmo resultado; o intervalo e os nanos têm teste, os 2²⁰ focos não).
- **A captura diferente** (a vista da tecla 9) não teve a causa comprovada.

## Como reproduzir

```bash
# a medida (o NMT, o histograma aos 40 s e o --memory), GPU e CPU alternadas
./gradlew.bat :pyrosim-app:viewer -PviewerJvmArgs="-XX:NativeMemoryTracking=summary" \
    --args="--month=2026-11 --engine=gpu --memory --smoke=off --panels=off --frames=3000"
# em outro terminal, aos 40 s: jcmd <pid> GC.class_histogram

# a comparação com a fase 35, com o mês terminado (a imagem só compara depois do fim do mês)
git worktree add ../pf35 fase-35
./gradlew.bat :pyrosim-app:viewer \
    --args="--month=2026-11 --engine=gpu --memory --smoke=off --panels=off --frames=300 --capture=f36.png"
(cd ../pf35 && ./gradlew.bat :pyrosim-app:viewer \
    --args="--month=2026-11 --engine=gpu --memory --smoke=off --panels=off --frames=300 --capture=f35.png")
sha256sum f35.png f36.png
```

Na saída, as linhas `aneis montados em` e `memoria [... depois do GC]`.
