# Fase 35 — A abertura da janela

Pedido, em 30/11/2026, depois da pergunta "qual o gargalo hoje?": "vamos primeiro tratar a abertura de janela, depois a
memoria e por ultimo a fumaça". Os três entraram no fim da fila, nessa ordem; a fila estava vazia, e nada foi empurrado.

## O plano

| Fase | O que é |
|---|---|
| 34 | O corte da memória fora do heap (PR #35) |
| **35** | **A abertura da janela (esta)** |
| 36 | A memória do heap: os focos em colunas e o que mais a medida apontar |
| 37 | A fumaça calculada do zero: a grade, com tolerância fixada antes |

## O problema

Pela fase 34 (cache quente, GPU, novembro de 2026, sem fumaça e sem painéis), o primeiro quadro sai em 3,0 a 4,8 s
depois do começo do `main` em 6 de 7 aberturas (uma levou 10,3 s, com a máquina pesada). Nenhuma etapa domina:

| Etapa | Tempo | O que junta, pelo código |
|---|---|---|
| janela | 0,6 a 0,7 s | as opções, o atlas da fonte (`FontAtlas.system()`, pelo AWT), o GLFW e a janela |
| quadro | 0,4 a 0,6 s | o relevo, a cobertura, os focos e o tempo, pelo cache binário |
| aceiro, motor | 0,3 a 0,4 s | os aceiros; o motor (com a GPU, o plano do TornadoVM) |
| vulkan e painéis | 0,2 a 0,4 s | o contexto do Vulkan e o HUD |
| malha do quadro | 0,8 a 1,4 s | a malha (`TerrainMesh.build`) e o renderizador: 4 shaders compilados do GLSL a cada abertura (shaderc), os pipelines sem cache, a swapchain, os buffers e o atlas na GPU |
| primeiro quadro | 0,6 a 1,1 s | do `System.gc()` antes do laço até o primeiro quadro apresentado |

Fora dessa conta ficam a JVM antes do `main` e o Gradle (a tarefa `viewer`).

## Especificação

**Entra:**

- **A medida por dentro, antes de cortar:**
  - a JVM até o `main` (o tempo de vida da JVM quando o `main` começa) e, no primeiro quadro, o tempo desde o começo da
    JVM;
  - a etapa "janela" dividida em o atlas da fonte e o GLFW;
  - o renderizador dividido em os shaders (compilar e criar os módulos), os pipelines, a swapchain, os buffers e o
    atlas na GPU;
  - a malha separada do renderizador;
  - o primeiro quadro dividido no que ele faz (o HUD, o desenho, a espera da apresentação).
- **Os cortes, escolhidos pela medida** (a regra, fixada antes: só entra o corte de uma parte de pelo menos 0,2 s na
  mediana das aberturas, e só fica se o primeiro quadro sair mais cedo nos pares alternados):
  - os shaders em SPIR-V prontos, sem o shaderc na abertura;
  - um cache de pipelines do Vulkan no disco;
  - a malha do quadro no cache binário da fase 33;
  - o atlas da fonte no cache;
  - a carga do quadro em paralelo com a janela e o Vulkan;
  - o cache AOT do Java 25 para a JVM antes do `main`.
- **A comparação na mesma versão**, como nas fases 32 e 33: uma opção para cada corte que refaz o jeito antigo, pares
  alternados e uma etapa que não muda como controle.

**Fica de fora:**

- o Gradle antes da JVM (uma distribuição sem o Gradle é outra decisão);
- os anéis, que já chegam em segundo plano (fase 32);
- a fumaça (fase 37).

**Tolerância, fixada antes:** a captura sem painéis sai igual pixel a pixel com e sem cada corte.

## A virada do mês (defeito achado na fase)

Na primeira rodada, já em 1º/12 em UTC, a janela de novembro caiu com `HTTP 404` ao baixar a área queimada do INPE
(`2026_11_AQM_modis.tif`). Para o código, o mês "corrente" era só o do dia de hoje em UTC: na virada, novembro virou
mês fechado e passou a exigir os 30 dias do ERA5 (que tinha até o dia 29) e o AQ1km (que o INPE publica semanas
depois). E o cache do ERA5 guardaria para sempre um período baixado incompleto. Em 30/11/2026, o usuário escolheu
"Corrigir dentro da fase 35": a janela que não abre é o pior caso da abertura.

- **O mês fica parcial enquanto o ERA5 não tem todos os dias** (`MonthScenario.lastRequested`, `complete`), no mês
  corrente e no que acabou há poucos dias; um mês que acabou há mais de 10 dias e ainda tem dia faltando continua sendo
  erro (`overdue`).
- **O AQ1km que ainda não saiu vira nulo** (`InpeBurnedArea.forGridIfPublished`): o `Downloads` passa a lançar
  `NotFoundException` no 404, e a janela segue com o aviso "o AQ1km de 2026-11 ainda nao saiu".
- **O cache do ERA5 de um período recente leva o dia de hoje no nome** (`OpenMeteoJson.cacheName`): um período que
  termina nos últimos 10 dias é baixado de novo a cada dia, até ficar completo.
- Conferido com a janela de novembro aberta de novo em 1º/12: "fim do periodo com tempo do ERA5 (ate 2026-11-30); o
  AQ1km de 2026-11 ainda nao saiu".

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-vulkan` | `OpeningClock` (nova) | soma o tempo da abertura dentro do Vulkan por categoria (shaderc, módulos, pipelines, swapchain, uploads, atlas) | — |
| `pyrosim-vulkan` | `ShaderCompiler` (muda) | o SPIR-V guardado numa pasta, com o nome pelo SHA-256 do texto, do caminho e do alvo; arquivo sem a marca do SPIR-V é compilado de novo | — |
| `pyrosim-vulkan` | `VulkanContext`, `TerrainRenderer`, `OverlayRenderer` (mudam) | a pasta do SPIR-V; o relógio por categoria | `OpeningClock`, `ShaderCompiler` |
| `pyrosim-core` | `FireSimulation` (muda) | `prepareInBackground()`, que por padrão não faz nada | — |
| `pyrosim-gpu` | `GpuFireEngine` (muda) | o kernel compilado numa linha de fundo (`withPreCompilation`); o primeiro passo e o `close()` esperam | TornadoVM |
| `pyrosim-geo` | `Downloads`, `OpenMeteoJson`, `OpenMeteoDaily`, `OpenMeteoWind`, `InpeBurnedArea` (mudam) | o 404 tipado; o cache do ERA5 recente com o dia no nome; o AQ1km que ainda não saiu vira nulo | — |
| `pyrosim-app` | `MonthScenario` (muda) | o mês parcial enquanto o ERA5 não tem todos os dias | `pyrosim-geo` |
| `pyrosim-app` | `LoadTimer` (muda) | a JVM até o `main` e o tempo desde a JVM | — |
| `pyrosim-app` | `FireViewer` (muda) | as etapas por dentro; `--abertura=antiga`; o SPIR-V guardado; o motor preparado em segundo plano; o primeiro quadro antes dos passos e dos anéis | todos acima |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | A linha `carga:` traz a JVM até o `main` e o tempo desde a JVM no primeiro quadro | rodada |
| A02 | As etapas "janela", "malha do quadro" e "primeiro quadro" saem divididas por dentro | rodada |
| A03 | Cada corte que entrar tem teste do que ele guarda ou lê, e o jeito antigo continua por uma opção | testes, rodada |
| A04 | Com os cortes, o primeiro quadro sai mais cedo em pares alternados na mesma versão, com uma etapa de controle | rodadas |
| A05 | A captura sem painéis sai igual pixel a pixel com e sem os cortes | pares de capturas |

## Riscos

- **O ruído da máquina** (fases 32 a 34): só valem as comparações alternadas.
- **Um cache errado é pior que um lento:** os shaders e a malha entram na chave pela origem (o texto do shader, a grade,
  o exagero).
- **O cache de pipelines é do driver:** um driver novo pode recusá-lo; nesse caso, ele é refeito.

## Medida antes de mudar

O gate de base passou (`BUILD SUCCESSFUL`, os achados do SpotBugs nos limites; o código de saída não foi gravado,
porque o Gradle daemon aberto pelo gate prendeu a saída da tarefa). A primeira série foi interrompida pelo Claude Code
por falta de memória no sistema (um teste de mutação de outro projeto rodava ao mesmo tempo), e cada abertura dela caía
pela virada do mês (acima); o usuário autorizou voltar às rodadas.

A medida de antes (com as etapas divididas, depois da correção da virada): janela de novembro de 2026, sem a fumaça e sem
os painéis, cache quente, 5 aberturas com a GPU e 5 com a CPU, alternadas, em 30/11/2026, das 23:49 às 23:51 (uma
abertura antes aqueceu). Medianas até o primeiro quadro:

| Etapa | GPU | CPU | O que é |
|---|---:|---:|---|
| jvm até o main | 0,1 s | 0,1 s | |
| fonte (com a verificação da GPU) | 0,7 s | 0,2 s | com a GPU, ligar o TornadoVM leva uns 0,5 s |
| janela | 0,4 s | 0,4 s | o GLFW |
| quadro | 1,4 s | 1,2 s | relevo, cobertura, focos, tempo |
| aceiro + motor | 0,5 s | 0,2 s | |
| vulkan e painéis | 0,5 s | 0,4 s | |
| malha | 0,9 s | 0,9 s | `TerrainMesh.build` |
| renderizador | 1,5 s | 1,3 s | o shaderc sozinho: 1,21 s e 1,06 s |
| primeiros passos | 1,5 s | 0,9 s | |
| painel e desenho | 0,3 s | 0,3 s | |
| **total** | **7,7 s** | **6,0 s** | |

A máquina estava carregada nessa série (o teste de mutação do outro projeto): o total foi de 7,2 a 9,2 s com a GPU e de
5,0 a 7,0 s com a CPU, contra 3,0 a 4,8 s na fase 34. Só as comparações alternadas contam.

**A escolha dos cortes.** Seis partes passavam da regra dos 0,2 s. Em 1º/12/2026, o usuário escolheu três: os shaders em
SPIR-V guardados, o kernel da GPU em segundo plano e o primeiro quadro antes dos passos. A malha pronta no cache ficou
de fora. **Uma mudança declarada:** a especificação previa uma opção por corte para refazer o jeito antigo; ficou uma
só, `--abertura=antiga`, para os três, porque a divisão por etapa já mostra o ganho de cada um.

## Resultados

### O primeiro quadro, a abertura nova contra a antiga (A04)

A mesma versão, `--abertura=antiga` alternada com a abertura nova, 5 pares com cada motor, depois de uma abertura de
cada forma para aquecer, em 1º/12/2026, das 00:19 às 00:26 (a máquina já sem o teste de mutação):

| Motor | Antiga (5 aberturas) | Nova (5 aberturas) | Mediana antiga | Mediana nova | Pares mais cedo | Mediana da diferença |
|---|---|---|---:|---:|---:|---:|
| GPU | 9,8 · 5,3 · 5,5 · 5,9 · 5,7 | 8,9 · 3,9 · 4,1 · 3,7 · 5,2 | 5,7 s | 4,1 s | 5 de 5 | −1,4 s |
| CPU | 5,4 · 4,6 · 6,2 · 4,3 · 4,5 | 4,0 · 3,5 · 3,2 · 3,9 · 2,8 | 4,6 s | 3,5 s | 5 de 5 | −1,4 s |

- **O controle não mudou:** a etapa "quadro", que os cortes não tocam, ficou com mediana de 1,0 s nas duas formas com a
  GPU, e de 1,1 s (nova) e 1,0 s (antiga) com a CPU.
- **Onde foi o ganho**, pelas etapas (uma série anterior, das 00:03 às 00:10, com os mesmos pares):
  - o shaderc foi de 0,89–1,38 s para 0,01–0,07 s, com o SPIR-V guardado;
  - os primeiros passos saíram da frente do primeiro quadro; com a GPU, depois dele, levam 0,1 s, porque o kernel já
    compilou em segundo plano (antes: 1,4 a 1,8 s, com a compilação);
  - com a GPU, a compilação em segundo plano disputa a CPU com a malha: a etapa "malha" foi de 0,8 para 1,1 s (medianas).
- **Um achado da medida:** depois dos três cortes, a primeira volta do laço ainda levava uns 0,8 s antes do painel.
  Dividida (eventos, estado, painel), era a subida dos anéis para a GPU: com o cache da fase 33, os anéis ficam prontos
  antes do laço e entravam no quadro 0. Agora entram no quadro 1 (com `--abertura=antiga`, como antes). É uma extensão
  do terceiro corte, declarada: o primeiro quadro sai antes dos passos **e** dos anéis. Os números da tabela acima já
  são com ela.
- **O fogo começa um pouco depois do primeiro quadro:** os passos do quadro 0 levam de 0,1 a 0,3 s depois dele.

### A imagem (A05)

As capturas sem painéis, com `--frames=300` (o mês da simulação termina antes da captura), 2 pares nova × antiga com cada
motor, com o código final: as 8 saíram iguais byte a byte, com o mesmo hash das capturas da fase 34.

Uma primeira tentativa, com `--frames=60`, deu 21 capturas todas diferentes entre si, inclusive duas da mesma forma: no
quadro 60, o mês ainda roda, e o brilho do fogo aceso varia com o tempo de relógio que vai para o shader. Por isso as
capturas desta fase, como as das fases 32 a 34, esperam o fim do mês.

## Decisões

- **O SPIR-V num arquivo por shader, com o nome pelo SHA-256 do texto, do caminho e do alvo:** um shader mudado ganha
  outro arquivo, sem chave a conferir; um arquivo sem a marca do SPIR-V (ou cortado) é compilado de novo. O vulkan não
  depende do geo, então não usa o `BinaryCache` da fase 33.
- **O kernel em segundo plano usa a linha comum do Java** (`CompletableFuture.runAsync`); se a compilação falhar, o
  primeiro passo compila como antes, com um aviso.
- **O primeiro quadro antes dos passos e dos anéis só no quadro 0:** a partir do quadro 1, a ordem é a de antes, e a
  captura não muda.
- **A virada do mês dentro da fase**, pela escolha do usuário.

## Verificação

- **Gate de base:** `BUILD SUCCESSFUL`, os achados do SpotBugs nos limites (o código de saída não foi gravado; ver acima).
- **Gate da fase:** barrou duas vezes, pelo SpotBugs:
  - no gpu, 5 achados contra 4: o `synchronized` do `prepareInBackground` usava o próprio motor como trava
    (`USO_UNSAFE_METHOD_SYNCHRONIZATION`); agora é uma trava privada;
  - no vulkan, 11 contra 8: o nome do temporário do SPIR-V a partir de um `getFileName()` que pode ser nulo, o
    resultado do shaderc sem conferir o nulo (código de antes da fase, que o SpotBugs passou a apontar) e o
    `openingClock()` entregando o relógio interno (`EI_EXPOSE_REP`); agora o temporário tem um prefixo fixo, o
    resultado passa por `requireNonNull` com mensagem e o contexto oferece métodos que delegam ao relógio.
  - Depois, `PASSED` com 740 testes (13 novos) e, com as correções da revisão, com 746 (19 novos na fase), sem falha nem
    teste pulado, somados dos XMLs de
    `*/build/test-results/test`. Nenhum limite foi baixado; a catraca do vulkan subiu para 33% de linhas e 48% de
    branches (medidos 33,55% e 48,16%).
- **TDD:** os testes novos falharam antes do código (não compilavam): o `LoadTimer` com a JVM, o `OpeningClock`, os
  quatro da virada do mês, os do cache de SPIR-V e o do motor preparado em segundo plano. Dois foram escritos ou
  reforçados depois do código e foram para os mutantes: `oMesmoNomeComOutroTextoGanhaOutroArquivo` (M04) e o do SPIR-V
  estragado, que gravava 8 bytes e passou a gravar 24 sem a marca, porque o tamanho já recusava o arquivo antes da marca
  (M03).
- **Mutantes:** 12, todos mortos:

| ID | Mutação | Morto por |
|---|---|---|
| M01 | "desde a JVM" sem a JVM | `comOTempoDeVidaDaJvmORelatorioDizAJvmAteOMainEOTempoDesdeAJvm` |
| M02 | a categoria do relógio sem somar as vezes | `somaOTempoDeCadaCategoriaNaOrdemEmQueApareceu` |
| M03 | o cache sem conferir a marca do SPIR-V | `spirvEstragadoNoCacheECompiladoDeNovo` |
| M04 | o nome do arquivo sem o texto do shader | `oMesmoNomeComOutroTextoGanhaOutroArquivo` |
| M05 | o SPIR-V compilado nunca guardado | os testes do cache |
| M06 | o passo sem esperar a compilação em segundo plano | `prepararEmSegundoPlanoNaoMudaOResultado` (o resultado muda) |
| M07 | o ERA5 pedido até o fim do mês, mesmo no futuro | `naViradaDoMesOMesQueAcabouVaiAteOntemEFicaParcialSemTodosOsDias` |
| M08 | o mês completo com um dia só | o mesmo |
| M09 | o atraso do ERA5 esquecido | o mesmo |
| M10 | o período recente com o nome fixo no cache | `periodoRecenteLevaODiaDeHojeNoNomeDoCacheEOAntigoNao` |
| M11 | qualquer erro do AQ1km vira nulo | `mosaicoQueAindaNaoSaiuViraNuloEOutroErroSobe` |
| M12 | o 404 sem o tipo próprio | `http404DaNaoEncontradoESemArquivo` |

- **Sem teste de unidade** (precisam da janela): a ordem do primeiro quadro, os anéis no quadro 1, o
  `--abertura=antiga`, as marcas das etapas e a pasta do SPIR-V no contexto. Foram conferidos nas rodadas: as etapas, os
  pares alternados e as capturas iguais byte a byte.
- **Revisão independente** (um agente só de leitura, com as regras de `.claude/agents/code-reviewer.md`): `APPROVED`,
  sem `CRITICAL` nem `HIGH`. Ela conferiu a ordem dos quadros, os anéis no quadro 1, o `--abertura=antiga`, a compilação
  em segundo plano, as datas em UTC e as medianas e os pares do documento contra as saídas. O que mudou, cada um com um
  teste que falhou antes:
  - (`MEDIUM`) com `--frames=0`, a captura sairia no quadro 0 antes dos passos dele; agora, com a captura no quadro 0,
    os passos vêm antes, como antes da fase (`FireViewer.stepsAfterFirstFrame`, `FireViewerOpeningTest`).
  - (`LOW`) as rodadas de calibração liam o AQ1km sem conferir o nulo: com o 404 virando nulo, dariam um
    `NullPointerException` sem mensagem; agora a comparação com o observado para com uma mensagem
    (`semOAq1kmAComparacaoFalhaComMensagem`).
  - (`LOW`) a série do ERA5 desde janeiro mais curta que o mês dava um índice negativo antes da mensagem; agora a
    conferência vem antes (`MonthScenario.sinceJanuaryCovers`).
  - (`LOW`) no dia 1 do mês, em UTC, o pedido ao ERA5 iria à rede com o fim antes do começo; agora o erro "ainda não tem
    nenhum dia" sai antes (`MonthScenario.noDayToRequest`).
  - (`MEDIUM`, hipótese) os arquivos do ERA5 de antes da fase, com o nome fixo, podiam ter guardado um período recente
    incompleto (o da primeira rodada desta fase, em 1º/12, é um deles); o nome ganhou uma versão (`v2`), e esses
    arquivos ficam de lado.
  - (`LOW`, hipótese) a chave do SPIR-V não tinha a versão do shaderc; agora tem a da LWJGL, que traz o shaderc.
  - (`INFO`, sem mudança) o `withPreCompilation` numa linha comum só é seguro no uso em sequência que o motor faz (o
    passo e o `close()` esperam).
- **Revisão, segundo ciclo** (sobre o commit das correções): `APPROVED`, os seis achados fechados. Um `LOW` aplicado sem
  um terceiro ciclo: duas rodadas de calibração pedem os pixels com focos antes da comparação, e esse método lia o AQ1km
  direto; agora ele para com mensagem (`MonthScenario.requireBurned`, `semOAq1kmOsPixelsComFocosParamComMensagem`).
## Limites

- **O ganho medido é com a máquina livre;** com outro processo pesado, os totais sobem (7,2 a 9,2 s com a GPU na medida
  de antes).
- **A malha (0,9 s), o quadro (1,0–1,4 s) e a verificação da GPU (uns 0,5 s)** continuam no caminho do primeiro quadro.
  A malha pronta no cache ficou de fora pela escolha do usuário; carregar o quadro e verificar a GPU em paralelo com a
  janela e o Vulkan é a próxima possibilidade, com a medida feita aqui.
- **O primeiro SPIR-V de cada shader** ainda passa pelo shaderc (a abertura que aqueceu levou 1,77 s nele); depois, fica
  na pasta `~/.pyrosim/cache/spirv`.
- **A virada do mês na fumaça não foi tratada:** um mês que acabou há pouco é calculado como fechado e guardado com os
  focos que o INPE tinha naquele dia.
- **Os arquivos do ERA5 de períodos recentes** ganham um por dia (o dia de hoje no nome) e ficam no cache; com o `v2` no
  nome, todo o ERA5 já baixado é baixado de novo uma vez, na primeira abertura de cada mês. O SPIR-V também é compilado
  de novo uma vez, com a versão da LWJGL na chave.
- **O código de saída do gate de base não foi gravado** (o daemon do Gradle prendeu a saída da tarefa); o
  `BUILD SUCCESSFUL` e os limites do SpotBugs estão no arquivo.

## Como reproduzir

```powershell
# a abertura nova e a antiga; a linha carga: e a linha "vulkan por dentro:" saem no primeiro quadro
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --smoke=off --panels=off --frames=300 --capture=nova.png"
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --engine=gpu --smoke=off --panels=off --frames=300 --capture=antiga.png --abertura=antiga"
```
