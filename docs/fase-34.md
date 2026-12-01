# Fase 34 — O corte da memória fora do heap

Pedido, na fase 32: "precisamos também programar baixo nível para diminuir o consumo de memória e a velocidade de
carregamento". A fase 33 acelerou a carga e mediu a memória; o corte ficou para esta. Em 30/11/2026, o usuário escolheu:

- **o escopo:** "Medida e os dois cortes". A medida dos cerca de 254 MiB que o NMT não vê, o terreno numa cópia só e o
  GC da janela trocado, se a medida mostrar ganho sem piorar os quadros;
- **a tolerância:** "Até 5%, fixado antes". O motor na CPU pode ficar até 5% mais lento no benchmark JMH; os números da
  simulação têm que sair iguais bit a bit.

## O plano

| Fase | O que é |
|---|---|
| 33 | Baixo nível na carga e na memória (PR #34) |
| **34** | **O corte da memória fora do heap (esta)** |

A fila depois desta está vazia: as fases propostas para o governo só entram quando o usuário escolher.

## O problema

Pela medida da fase 33 (janela de novembro de 2026, sem a fumaça e sem os painéis, 1.500 quadros, depois do GC):

| Motor | Heap vivo | Buffers diretos | Processo | NMT comprometido | Fora do NMT |
|---|---:|---:|---:|---:|---:|
| GPU | 134 MB | 56 MB | 635 MB | 381 MiB | uns 254 MiB |
| CPU | 142 MB | 0 MB | 493 MB | 327 MiB | uns 167 MiB |

Pelo código, com o quadro de 2048 × 2048:

- **o terreno aparece três vezes com a GPU:** no heap, o `Landscape` (relevo, combustível e umidade em `float[]`,
  3 × 16 MiB, e as barreiras em `boolean[]`, 4 MiB); fora do heap, a cópia dos três nos `FloatArray` do TornadoVM
  (`FloatArray.fromArray`, 48 MiB, mais 8 MiB do estado das células); e no driver OpenCL, a cópia do dispositivo, que na
  Intel UHD fica na RAM do sistema;
- **o G1 usa 53 MiB fora do heap** (a linha "GC" do NMT) para um heap comprometido de uns 200 MiB;
- **o que o NMT não vê** inclui a memória que o Vulkan pede ao driver (as malhas, as imagens, o estado), a do runtime
  OpenCL e do TornadoVM, e as bibliotecas nativas. Os staging buffers já saem depois do upload.

O TornadoVM 8.1 tem `FloatArray.fromSegmentShallow(MemorySegment)`: o array passa a usar um segmento que já existe,
com o cabeçalho do TornadoVM (`ARRAY_HEADER` bytes, 16 ou 24 conforme a JVM) antes dos dados, sem copiar.

## Especificação

**Entra:**

- **A medida, antes de cortar:**
  - o processo em cada etapa da abertura, com `--memory`: o cenário, a janela e o Vulkan, as malhas na GPU, o motor
    criado, o primeiro passo, os anéis e os quadros;
  - o que o Vulkan pede ao driver: a soma das alocações de memória (`vkAllocateMemory`) menos as liberadas, por tipo
    (buffers e imagens), num contador do `VulkanContext`;
  - o que segura o heap vivo: o histograma de classes da JVM (`jcmd GC.class_histogram`) no fim da janela;
  - o NMT e os contadores do Windows, como na fase 33, com a GPU e a CPU.
- **O terreno numa cópia só** (`Landscape`, no core):
  - o relevo, o combustível e a umidade passam a viver em `MemorySegment` fora do heap, numa arena automática, com uma
    folga fixa antes dos dados para o cabeçalho de quem quiser usá-los sem copiar;
  - a leitura e a escrita passam a ser por célula (`elevation(i)`, `fuel(i)`, `moisture(i)`), e os `float[]` saem da
    API;
  - o `GpuFireEngine` cria os `FloatArray` sobre esses segmentos (`fromSegmentShallow`), sem cópia;
  - o motor na CPU (`SpreadRule`) lê os segmentos;
  - as barreiras continuam em `boolean[]`.
- **O GC da janela:** o `SerialGC` no lugar do G1 na tarefa `viewer`, se passar nos critérios abaixo; senão, fica o G1 e
  o motivo vai para o documento.
- **A comparação na mesma versão e entre versões:**
  - `-PviewerJvmArgs="..."` acrescenta opções à JVM da janela, para alternar os coletores;
  - a fase 33 numa worktree, para alternar o benchmark, as capturas e os cenários entre as duas versões.

**Fica de fora:**

- mudar o formato dos dados (combustível em bytes, relevo em meia precisão): mudaria os números;
- as malhas mais leves no Vulkan (vértices menores): mudaria a imagem;
- a cópia do dispositivo no OpenCL: o TornadoVM não expõe memória compartilhada com o host;
- as barreiras fora do heap (4 MiB).

**Tolerâncias, fixadas antes das rodadas:**

- **o motor na CPU:** no `StepBenchmark` (1 núcleo e paralelo, 1024 e 2048), a mediana de 3 rodadas alternadas com a
  fase 33 não fica mais que 5% mais lenta em nenhum dos quatro casos; acima disso, o terreno fora do heap fica de fora;
- **os números:** o cenário real e as capturas saem iguais bit a bit aos da fase 33, com a CPU e com a GPU;
- **o GC:** com o Serial, a linha "GC" do NMT e o processo depois do GC caem; nos 1.500 quadros depois da abertura,
  nenhuma pausa do GC passa de 16 ms (um quadro a 60 Hz); e o primeiro quadro, na mediana de 5 pares alternados com o
  G1, não fica mais que 10% mais tarde.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-core` | `Landscape` (muda) | as três camadas em `MemorySegment` fora do heap, com a folga do cabeçalho; leitura e escrita por célula; o segmento com a folga para quem usa sem copiar | FFM do Java 25 |
| `pyrosim-core` | `SpreadRule` (muda) | o passo na CPU lendo os segmentos | `Landscape` |
| `pyrosim-gpu` | `GpuFireEngine` (muda) | os `FloatArray` sobre os segmentos do `Landscape` (`fromSegmentShallow`) | TornadoVM |
| `pyrosim-vulkan` | `MemoryLedger` (nova) | a soma do que foi alocado e liberado no driver, por tipo | — |
| `pyrosim-vulkan` | `VulkanContext` (muda) | conta cada `vkAllocateMemory` e `vkFreeMemory` no `MemoryLedger` | `MemoryLedger` |
| `pyrosim-vulkan`, `pyrosim-export`, `pyrosim-geo`, `pyrosim-app` | quem lia os `float[]` | passam a ler por célula | `Landscape` |
| `pyrosim-app` | `FireViewer` (muda) | as etapas novas do `--memory` e a memória do Vulkan | `MemoryProbe`, `MemoryLedger` |
| `pyrosim-app` | `build.gradle.kts` (muda) | `-PviewerJvmArgs` (o coletor ficou o G1, pela medida) | — |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | O `Landscape` devolve o que foi escrito em cada célula, nas três camadas, e recusa a leitura fora da grade; `withBarriers` copia as camadas (mudou depois da medida, declarado: o histograma mostrou um terreno só vivo, então compartilhar não economizaria nada na janela); o segmento com a folga está fora do heap e tem os dados depois dela | `LandscapeTest` |
| A02 | O motor na CPU sobre o `Landscape` novo segue igual: os testes de hoje do `CpuFireEngine`, do `SpreadRule` e da equivalência CPU × GPU passam sem mudança de números | testes do core, do cpu e do gpu |
| A03 | O motor na GPU usa a memória do `Landscape` sem cópia: os dados dos `FloatArray` começam no mesmo endereço que as camadas | `GpuFireEngineTest` |
| A04 | O cenário real (`scenario`) sai igual bit a bit ao da fase 33, com a CPU e com a GPU | rodadas nas duas versões |
| A05 | No `StepBenchmark`, o motor na CPU fica dentro dos 5% | JMH, rodadas alternadas com a fase 33 |
| A06 | A captura sem painéis sai igual pixel a pixel à da fase 33, com a GPU e com a CPU | pares de capturas |
| A07 | Com a GPU, o heap vivo cai uns 48 MiB, e os buffers diretos e o "Other" do NMT não sobem por isso; com a CPU, o terreno só muda de lugar | `--memory`, NMT |
| A08 | O `MemoryLedger` soma as alocações, tira as liberadas e separa buffers e imagens | `MemoryLedgerTest` |
| A09 | Uma tabela separa o processo por etapa da abertura e mostra o que o Vulkan pediu ao driver, com a GPU e a CPU; o histograma diz o que segura o heap vivo | rodadas com `--memory`, NMT e `jcmd` |
| A10 | `-PviewerJvmArgs` chega à JVM da janela | rodada com uma opção que aparece no NMT |
| A11 | O Serial entra só se passar nas três tolerâncias do GC; o documento traz a tabela de cada coletor | rodadas alternadas |

## Riscos

- **O cabeçalho do TornadoVM muda com a JVM** (16 ou 24 bytes): a folga é fixa e maior que os dois, e o motor confere
  o tamanho antes de usar.
- **A arena automática libera o segmento quando ninguém mais o alcança:** o `FloatArray` raso guarda o segmento, e o
  `Landscape` também; o TornadoVM só lê a memória enquanto o plano existe.
- **O laço do motor na CPU pode ficar mais lento** lendo `MemorySegment`: o JMH decide (5%).
- **O ruído da máquina** (fases 32 e 33): só valem as comparações alternadas.
- **O Serial pode dar pausas longas na abertura**, que aloca muito: a abertura entra na tolerância.

## Medida antes de mudar

O gate de base passou (`PASSED`, saída 0), sem nada a refazer desde a fase 33.

A medida usa o código da fase 33 com as sondas novas do `--memory` (sem o corte): janela de novembro de 2026, sem a
fumaça e sem os painéis, 3.000 quadros, o NMT ligado por `-PviewerJvmArgs`, e aos 40 s de cada abertura o NMT
(`jcmd VM.native_memory`), o histograma do heap (`jcmd GC.class_histogram`) e os bytes privados do processo. GPU e CPU
alternadas, duas vezes cada, em 30/11/2026, das 14:55 às 15:00.

**Aos 40 s:**

| Abertura | Bytes privados | NMT comprometido | Fora do NMT | Vulkan pediu ao driver |
|---|---:|---:|---:|---:|
| GPU 1 | 619 MB | 376 MiB | 243 MiB | 65,9 MiB |
| GPU 2 | 617 MB | 373 MiB | 244 MiB | 65,9 MiB |
| CPU 1 | 474 MB | 321 MiB | 153 MiB | 65,9 MiB |
| CPU 2 | 468 MB | 317 MiB | 151 MiB | 65,9 MiB |

(O `--memory` e o NMT contam o MB como 1024 × 1024 bytes; os bytes privados vêm do `Get-Process`, na mesma unidade.)

**O processo em cada etapa da abertura** (memória comprometida, depois de um GC; a 2ª abertura de cada motor):

| Etapa | GPU | CPU | O que entra |
|---|---:|---:|---|
| janela do GLFW | 416 MB | 362 MB | a JVM, o GLFW e, com a GPU, o runtime do TornadoVM e do OpenCL (já carregado para conferir a GPU) |
| motor criado (o quadro carregado) | 425 MB | 296 MB | o terreno, os focos, o tempo; com a GPU, os 56 MB do TornadoVM no host |
| Vulkan pronto (instância, dispositivo, fila) | 622 MB | 547 MB | o driver Vulkan: um pico de uns 200 a 250 MB, que cai em parte nas etapas seguintes |
| malha do quadro na GPU | 572 MB | 477 MB | 38,7 MiB pedidos ao driver (malha, estado, imagens) |
| anéis prontos | 609 MB | 521 MB | 65,9 MiB pedidos ao driver (mais 27,2 MiB das malhas dos anéis) |
| primeiro passo | 671 MB | 523 MB | com a GPU, o TornadoVM aloca a cópia do dispositivo e compila o kernel: +62 MB |
| 3.000 quadros, depois do GC | 632 MB | 476 MB | |

**Do NMT da GPU, aos 40 s** (a 1ª abertura): o heap comprometido 196 MiB, o GC 53, o "Other" 57 (os arrays do TornadoVM
no host), a metaspace 24, o código compilado 18 e o espaço de classes compartilhado 14. Com a CPU, o "Other" cai a
1 MiB, e o resto fica parecido.

**O que segura o heap vivo** (histograma aos 40 s, GPU, 124 MB no total):

| Classe | MB | O que é |
|---|---:|---|
| `float[]` (52 arrays) | 54 | o terreno (3 × 16 MiB) e uns 6 MB de outros |
| `byte[]` | 20 | a superfície, as classes, o estado |
| focos (`FireDetection`, `Float`, `LocalDateTime`, `LocalDate`, `LocalTime`) | uns 30 | os 176.930 focos do anel de 2.000 km, em objetos |
| `boolean[]` | 8 | as barreiras e a máscara dos aceiros |

- **Um terreno só está vivo:** o `withBarriers` copia as camadas, mas o terreno sem os aceiros não fica alcançável
  depois da carga. Por isso a cópia continua (A01).
- **Fora do NMT, com a GPU, uns 244 MiB:** uns 66 MiB pedidos pelo Vulkan ao driver (contados), uns 56 MiB da cópia do
  dispositivo do TornadoVM (pelo código e pelo salto do primeiro passo) e uns 120 MiB do resto: o driver Vulkan e o
  OpenCL por dentro, as bibliotecas nativas e o Windows. Com a CPU, uns 152 MiB: os mesmos 66 MiB do Vulkan e uns
  86 MiB do resto.
- **Os focos em objetos são o segundo maior bloco do heap** (uns 30 MB). Ficam de fora desta fase; entram nos limites.

## Resultados

### O terreno numa cópia só: os números iguais (A04, A06)

A fase 33 numa worktree e a fase 34, alternadas, em 30/11/2026, das 15:05 às 15:15:

- **O cenário de Careiro** (`:pyrosim-app:scenario`, outubro de 2023, replay e previsão, com a CPU e com a GPU): os
  52 arquivos (as imagens de cada dia, o CSV e a previsão) saíram iguais byte a byte nas duas versões.
- **As capturas da janela sem painéis** (novembro de 2026, sem fumaça, 200 quadros): três dos quatro pares saíram
  iguais byte a byte (GPU 2, CPU 1, CPU 2). No outro, a câmera da fase 33 saiu do lugar (978.174 triângulos na vista,
  contra 681.644), como nas capturas que ficaram de fora nas fases 32 e 33.
- **A fonte das igualdades:** `comparacao-hash.txt`, na pasta das rodadas, traz o SHA-256 dos arquivos com a contagem
  dos que saíram iguais nas duas versões: os quatro conjuntos de cenário (23, 3, 23 e 3 arquivos) e as sete capturas
  válidas, com o mesmo hash (a da GPU e a da CPU também são iguais entre si).

### O motor na CPU (A05)

`StepBenchmark` (JMH 1.37, 1 fork, 3 × 1 s de aquecimento, 5 × 2 s de medida), o jar de cada versão, 3 rodadas
alternadas, das 15:06 às 15:12. Tempo de um passo, em ms:

| Caso | Fase 33 (3 rodadas) | Fase 34 (3 rodadas) | Mediana 33 | Mediana 34 | Diferença |
|---|---|---|---:|---:|---:|
| 1 núcleo, 1024 | 37,67 · 34,49 · 35,57 | 35,03 · 42,62 · 35,19 | 35,57 | 35,19 | −1,1% |
| 1 núcleo, 2048 | 144,96 · 133,07 · 138,80 | 134,82 · 150,20 · 145,52 | 138,80 | 145,52 | +4,8% |
| paralelo, 1024 | 10,97 · 13,45 · 11,61 | 11,86 · 11,02 · 12,12 | 11,61 | 11,86 | +2,1% |
| paralelo, 2048 | 42,36 · 52,15 · 48,31 | 43,60 · 44,76 · 42,55 | 48,31 | 43,60 | −9,8% |

- **Os quatro casos ficam dentro dos 5%** fixados antes. O de 1 núcleo com 2048 fica perto do limite (+4,8%).
- **O ruído é maior que a diferença:** no caso de 1 núcleo com 2048, as rodadas de uma mesma versão variam de 133 a
  150 ms, e o erro de cada rodada que o JMH dá (99,9%) vai de 8 a 34 ms. Nos pares, a fase 34 saiu mais rápida em
  uma rodada e mais lenta em duas.

### A memória depois do corte (A07)

A mesma medida de antes, com o terreno fora do heap (e o G1), em 30/11/2026, das 15:16 às 15:20. No fim dos 3.000
quadros, depois do GC:

| Abertura | Heap vivo | Buffers diretos | Processo | "Other" do NMT, aos 40 s |
|---|---:|---:|---:|---:|
| GPU, antes (2 aberturas) | 134 e 134 MB | 56 e 56 MB | 635 e 632 MB | 57 e 57 MiB |
| GPU, depois | 77 e 77 MB | 62 e 62 MB | 554 e 557 MB | 63 e 63 MiB |
| CPU, antes | 142 e 142 MB | 0 e 0 MB | 486 e 476 MB | 1 e 1 MiB |
| CPU, depois | 85 e 85 MB | 54 e 54 MB | 459 e 458 MB | 56 e 55 MiB |

- **Com a GPU, o processo cai uns 78 MB** (de 632–635 para 554–557 MB), e o heap vivo, 57 MB. O terreno do quadro
  existia no heap e nos arrays do TornadoVM; agora existe uma vez, fora do heap, e o TornadoVM usa essa memória.
- **Os buffers diretos com a GPU sobem 6 MB:** são as camadas dos dois anéis (500 × 500 células, 3 camadas, 2 anéis), que
  também saíram do heap. A memória do `Arena` entra na conta dos buffers diretos e no "Other" do NMT.
- **Com a CPU, o terreno só muda de lugar:** 57 MB a menos no heap e 54 MB a mais nos buffers diretos. O processo caiu
  de 476–486 para 458–459 MB, porque o heap comprometido encolhe junto.
- **O heap vivo caiu 57 MB, mais que os 48 MiB do terreno do quadro:** entram também os 6 MiB dos anéis, e o resto não
  foi separado.
- **Os bytes privados aos 40 s não servem de comparação nesta rodada:** em duas aberturas, o G1 estava com o heap
  expandido naquele instante (336 e 369 MiB comprometidos, contra 113 e 125 nas outras), e os bytes privados foram a
  770 e 702 MB. A comparação fica com o fim, depois do GC.

### O GC da janela (A09 a A11)

O código da fase 34, GPU, novembro de 2026, sem fumaça e sem painéis, com `-PviewerJvmArgs` (o NMT, o log do GC e, no
Serial, `-XX:+UseSerialGC`), 5 pares alternados, das 15:20 às 15:49. As aberturas não terminam sozinhas sem `--capture`
(o `--frames` só vale com a captura); o vigia as encerrou 2 minutos depois da amostra dos 40 s, e as pausas contam até
ali.

| Abertura | Bytes privados aos 40 s | Heap comprometido | GC do NMT | Pausas depois do `System.gc()` da janela | A maior | Primeiro quadro |
|---|---:|---:|---:|---:|---:|---:|
| G1 1 | 555 MB | 125 MiB | 52 MiB | 84 | 11,0 ms | 3,3 s |
| Serial 1 | 759 MB | 380 MiB | 1 MiB | 1 | 8,1 ms | 5,7 s |
| G1 2 | 558 MB | 130 MiB | 52 MiB | 14 | 22,8 ms | 10,3 s |
| Serial 2 | 759 MB | 380 MiB | 1 MiB | 2 | 12,3 ms | 4,3 s |
| G1 3 | 560 MB | 129 MiB | 52 MiB | 14 | 11,3 ms | 3,8 s |
| Serial 3 | 760 MB | 380 MiB | 1 MiB | 1 | 5,1 ms | 3,0 s |
| G1 4 | 559 MB | 128 MiB | 52 MiB | 14 | 8,5 ms | 3,0 s |
| Serial 4 | 761 MB | 380 MiB | 1 MiB | 1 | 5,6 ms | 3,1 s |
| G1 5 | 561 MB | 130 MiB | 52 MiB | 14 | 7,9 ms | 3,1 s |
| Serial 5 | 760 MB | 380 MiB | 1 MiB | 1 | 5,9 ms | 3,1 s |

- **O Serial tira os 51 MiB do GC, mas fica com o heap grande:** 380 MiB comprometidos em todas as aberturas, contra
  125 a 130 no G1. O processo sobe uns 200 MB. Ele falha na primeira tolerância (o processo cair), e **o G1 fica**.
- **O processo depois do GC, como a tolerância foi escrita:** a tabela acima usa os bytes privados aos 40 s (sem o
  `--memory`, que chama `System.gc()` nas etapas e sujaria as pausas). Depois da revisão, a medida foi refeita com o
  `--memory`, 2 pares alternados com a GPU, das 16:00 às 16:05. No fim dos 3.000 quadros, depois do GC:

| Abertura | Heap vivo | Heap reservado | Processo | GC do NMT, aos 40 s |
|---|---:|---:|---:|---:|
| G1 1 | 77 MB | 113 MB | 553 MB | 51 MiB |
| Serial 1 | 71 MB | 368 MB | 767 MB | 1 MiB |
| G1 2 | 77 MB | 112 MB | 555 MB | 51 MiB |
| Serial 2 | 71 MB | 368 MB | 768 MB | 1 MiB |

  Com o Serial, o processo depois do GC fica uns 213 MB acima: a mesma conclusão.
- **As pausas favorecem o Serial:** 1 ou 2 nos quadros, a maior de 5,1 a 12,3 ms; o G1 fez 14 (84 numa abertura), e numa
  delas uma pausa de 22,8 ms, acima de um quadro a 60 Hz. O primeiro quadro, na mediana, saiu em 3,1 s com o Serial e
  3,3 s com o G1.
- **Ajustar o Serial para devolver o heap** (um heap inicial ou um tamanho de geração jovem fixos) seria uma escolha
  depois de ver o teste; fica como possibilidade, com a medida feita aqui.

## Decisões

- **As camadas numa arena automática:** o segmento vive enquanto o `Landscape` ou o `FloatArray` raso do TornadoVM o
  alcançam, e a memória volta sozinha depois. Uma arena com fechamento explícito pediria um `close()` no terreno, que
  hoje ninguém chama.
- **A folga de 64 bytes, fixa, no core:** o core não conhece o TornadoVM; a folga cabe nos dois tamanhos do cabeçalho
  (16 e 24) e alinha os dados em 64 bytes. O motor confere o tamanho e recusa um cabeçalho maior.
- **A leitura por célula, com os limites conferidos dos dois lados:** a fatia só com os dados faz `elevation(-1)` lançar
  exceção, como o `float[]` fazia; ler na folga daria um número errado em silêncio (mutante M05).
- **O `withBarriers` continua copiando:** pelo histograma, o terreno sem os aceiros não fica vivo depois da carga.
- **As barreiras ficaram em `boolean[]`** (4 MiB): o motor na GPU não as lê (vão no estado inicial).
- **O G1 ficou:** o Serial falhou no processo, que subiu uns 200 MB com o heap de 380 MiB comprometido.
- **A comparação entre versões numa worktree da fase 33:** o JMH, os cenários e as capturas rodaram alternados com o
  jar e as classes de cada versão.


## Verificação

- **Gate de base:** `PASSED`, sem nada a refazer desde a fase 33.
- **Gate da fase:** `PASSED` na primeira rodada, com 727 testes (6 novos: 3 do `MemoryLedger`, 2 do `Landscape` e 1 do
  motor na GPU), sem falha nem teste pulado (os da GPU rodaram, não foram pulados), e os mesmos achados do SpotBugs. A
  contagem é a soma dos XMLs de `*/build/test-results/test`. Nenhum limite foi baixado; a catraca do vulkan subiu para
  32% de linhas e 46% de branches (medidos 32,35% e 46,26%).
- **TDD:** os testes do `MemoryLedger` falharam antes do código (não compilavam). Os testes novos do `Landscape`
  (a leitura fora da grade, as camadas fora do heap com a folga) e o do motor na GPU sem cópia foram escritos antes do
  código e não compilavam, mas não chegaram a rodar no vermelho, porque a medida de antes ocupava a máquina; foram para
  os mutantes. Os testes que liam os `float[]` (`LandscapeTest`, `RealLandscapeTest`, `GpuKernelsTest`) passaram a ler
  por célula, sem mudar os números esperados.
- **Mutantes:** 9, todos mortos, com o teste que matou cada um tirado dos relatórios:

| ID | Mutação | Morto por |
|---|---|---|
| M01 | o combustível lido da umidade | `settersGravamNaCelulaCerta`, `terrenoPlanoPreencheCombustivelEUmidade` e 8 do `SpreadRuleTest` |
| M02 | o relevo gravado na folga | `asCamadasFicamForaDoHeapComAFolgaDoCabecalhoAntesDosDados` |
| M03 | a cópia com aceiros sem o combustível | `comBarreirasDaUmaCopiaComAsBarreirasNovasEDeixaOOriginalComoEstava` |
| M04 | as camadas no heap | `asCamadasFicamForaDoHeapComAFolgaDoCabecalhoAntesDosDados` e quase todos os testes do `Landscape` e do `SpreadRule` |
| M05 | a leitura do relevo sem conferir o começo | `leituraForaDaGradeLancaExcecao` |
| M06 | o cabeçalho do TornadoVM no começo da folga | `oMotorUsaAsCamadasDoTerrenoSemCopiar` e os de equivalência CPU × GPU |
| M07 | o combustível copiado para outra memória | `oMotorUsaAsCamadasDoTerrenoSemCopiar` |
| M08 | a memória liberada continua contada | os dois testes de soma do `MemoryLedger` |
| M09 | a liberação não tira os bytes | os dois testes de soma do `MemoryLedger` |

- **Sem teste de unidade** (precisam da janela ou do driver): as etapas novas do `--memory`, a contagem no
  `VulkanContext` e o `-PviewerJvmArgs`. Foram conferidos nas rodadas: o NMT respondeu ao `jcmd` em todas as aberturas
  com a opção (A10), e o Vulkan contou 38,7, 65,9 e 69,6 MiB nas etapas, iguais nas oito aberturas.
- **Revisão independente** (um agente só de leitura, com as regras de `.claude/agents/code-reviewer.md`; o agente do
  projeto não aparecia na sessão): `APPROVED`, sem `CRITICAL` nem `HIGH`. Ele conferiu o ciclo de vida da memória (a
  arena automática é compartilhada; os `FloatArray` rasos e o motor seguram o segmento; o `close()` do motor não
  libera o terreno), os limites da leitura, que toda alocação do Vulkan é contada e toda liberação passa pelo contexto,
  as medianas do JMH e as tabelas de memória contra as saídas. O que mudou:
  - (`MEDIUM`) a tolerância do GC dizia "o processo depois do GC", e a medida usou os bytes privados aos 40 s, sem
    declarar a troca. A medida foi refeita com o `--memory` (a tabela na seção do GC): o Serial ficou uns 213 MB acima,
    a mesma conclusão.
  - (`LOW`) as igualdades byte a byte só existiam na sessão: os SHA-256 dos dois lados ficaram em
    `comparacao-hash.txt`.
  - (`LOW`) o `-PviewerJvmArgs` vazio virava um argumento vazio da JVM; agora os vazios saem, e o comentário diz que não
    há aspas (um caminho com espaço não cabe).
  - (`INFO`, sem mudança) os 6 MB a mais nos buffers diretos com a GPU são as camadas dos anéis, pela conta, sem uma
    rodada que os isole; a sonda do primeiro passo repetiria depois de um `reset`, só com o `--memory`.
- **Revisão, segundo ciclo** (sobre o commit das correções e o documento): `APPROVED`, os três achados fechados. Uma
  observação aplicada sem um terceiro ciclo: o texto da fonte das igualdades dizia "os hashes dos dois lados", e o
  arquivo traz uma coluna com a contagem dos iguais; o texto foi ajustado.

## Limites

- **O motor na CPU ficou perto do limite num caso** (+4,8% com 1 núcleo e 2048), com um ruído entre rodadas maior que a
  diferença. A conclusão é "dentro de 5%", não "igual".
- **A cópia do dispositivo continua:** o TornadoVM copia as camadas para o OpenCL no primeiro passo (uns 56 MiB na RAM
  do sistema, na Intel UHD). Ele não expõe memória compartilhada com o host.
- **Os cerca de 120 MiB do resto, fora do NMT com a GPU** (uns 86 MiB com a CPU), não foram separados por biblioteca: o
  driver Vulkan e o OpenCL por dentro, a LWJGL, o GLFW, o Windows. A medida por etapa mostra um pico de uns 200 a
  250 MB na criação do contexto do Vulkan, que cai em parte depois; os contadores de memória de GPU do Windows não
  respondem nesta máquina (fase 33).
- **Os focos em objetos** (uns 30 MB do heap, os 176.930 do anel de 2.000 km) ficaram de fora; guardá-los em colunas,
  como no cache da fase 33, é a próxima redução do heap.
- **Os bytes privados num instante fixo** variam com o tamanho do heap do G1 naquele momento; a comparação usa o fim,
  depois do GC.
- **O G1 fez uma pausa de 22,8 ms** numa das 5 aberturas, acima de um quadro a 60 Hz; o Serial pausa menos, mas não
  devolve o heap.
- **O `--frames` sem `--capture` não encerra a janela:** as rodadas do GC terminaram pelo vigia do script.
- **A sessão interrompeu uma rodada:** a primeira medida de antes ficou com a abertura da CPU parada 30 minutos (a
  captura esperando com a janela escondida, o limite da fase 20) e foi refeita do zero, com um vigia.

## Como reproduzir

```powershell
# a memória por etapa, com o NMT só na JVM da janela; aos 40 s: jcmd <pid> VM.native_memory summary e GC.class_histogram
.\gradlew.bat :pyrosim-app:viewer -PviewerJvmArgs="-XX:NativeMemoryTracking=summary" `
    --args="--month=2026-11 --engine=gpu --memory --smoke=off --panels=off --frames=3000 --capture=cap.png"
# o mesmo com o Serial e o log do GC
.\gradlew.bat :pyrosim-app:viewer -PviewerJvmArgs="-XX:+UseSerialGC -Xlog:gc:file=gc.log" `
    --args="--month=2026-11 --engine=gpu --smoke=off --panels=off"
# o motor na CPU (rodar o jar de cada versão, alternando)
.\gradlew.bat :pyrosim-benchmark:jmhJar
java -jar pyrosim-benchmark\build\libs\pyrosim-benchmark-0.1.0-SNAPSHOT-jmh.jar StepBenchmark `
    -p side=1024,2048 -p engine=cpu-1-thread,cpu-parallel -f 1 -wi 3 -w 1s -i 5 -r 2s
# o cenário de Careiro, para comparar os arquivos com os de outra versão
.\gradlew.bat :pyrosim-app:scenario --args="--output=saida --mode=forecast --engine=gpu"
```
