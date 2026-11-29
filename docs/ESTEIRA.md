# Esteira da PyroSim

Adaptada da esteira do NEXUS (o harness de quality gates em `Java_Engineering_Harness_Claude_Quality_Gates.md`) na
fase 23, em 27/11/2026. A esteira de uma fase, passo a passo, está na skill `esteira-fase`; as regras do repositório,
no `CLAUDE.md`.

## Como rodar o gate

```powershell
.\scripts\quality-gate.ps1          # build inteiro
.\scripts\quality-gate.ps1 -Rerun   # força todas as tarefas, para contar os testes
```

No Linux, `./scripts/quality-gate.sh [--rerun]`. O script devolve o código de saída do Gradle; todos os gates estão
ligados ao `build` (pela tarefa `check`).

## Gates ligados ao build

| Gate | Ferramenta | Regra | Estado na linha de base |
|---|---|---|---|
| Compilação | javac do Java 25 | `-Xlint:all,-classfile` | PASSED |
| Testes | JUnit 6.1.3 + AssertJ | zero falhas | PASSED, 367 testes |
| Cobertura de linhas | JaCoCo 0.8.16 | mínimo por módulo (`coverage.line.minimum`) | PASSED |
| Cobertura de branches | JaCoCo 0.8.16 | mínimo por módulo (`coverage.branch.minimum`) | PASSED |
| Bugs | SpotBugs 4.10.5 (plugin Gradle 6.5.13) | esforço máximo, confiança média; no máximo `spotbugs.max.findings` achados por módulo | PASSED, 47 achados |

Os limites ficam no `gradle.properties` de cada módulo. São uma catraca: ficaram logo abaixo do valor medido; a
cobertura só pode subir, e o número de achados do SpotBugs só pode descer. Para provar que o gate barra, o mínimo de
linhas do core foi posto em 0,99: o build falhou com "lines covered ratio is 0.96, but expected minimum is 0.99". Um
módulo com código de produção sem relatório do SpotBugs também falha; só o de benchmark, sem código, passa sem ele.

### Linha de base (27/11/2026, antes do código da fase 23)

| Módulo | Linhas | Branches | Achados do SpotBugs |
|---|---:|---:|---:|
| `pyrosim-core` | 96,3% (180 de 187) | 90,9% (110 de 121) | 3 |
| `pyrosim-cpu` | 100% (57 de 57) | 100% (22 de 22) | 0 |
| `pyrosim-geo` | 81,4% (802 de 985) | 73,9% (462 de 625) | 25 |
| `pyrosim-export` | 98,3% (57 de 58) | 81,8% (18 de 22) | 0 |
| `pyrosim-vulkan` | 29,1% (421 de 1.449) | 41,1% (151 de 367) | 8 |
| `pyrosim-app` | 20,8% (940 de 4.526) | 22,0% (548 de 2.488) | 7 |
| `pyrosim-gpu` | fora da cobertura | fora da cobertura | 4 |

- **`pyrosim-app` e `pyrosim-vulkan` baixos:** as rodadas (`main` de cada `*Run`), a janela e o renderizador não têm
  teste; precisam de dados reais ou de uma GPU. As contas que eles usam ficam em classes testadas.
- **`pyrosim-gpu` fora da cobertura:** o agente do JaCoCo põe sondas no bytecode, e o TornadoVM compila esse bytecode
  para a GPU. O módulo continua com os testes de contrato contra a CPU.
- **Os 47 achados do SpotBugs:**
  - 23 são exposição de arrays e listas (`EI_EXPOSE_REP` e `EI_EXPOSE_REP2`) em `Landscape`, `TerrainMesh`, nos pixels
    da comparação com o AQ1km e nas vias do OSM, que a PyroSim faz de propósito para não copiar grades de milhões de
    células.
  - 9 são `NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE`; 7 deles vêm de `Path.getParent()` ou `Path.getFileName()`, que só
    devolvem nulo para a raiz do disco.
  - 3 são divisões inteiras convertidas em `double`, que conferi uma a uma e são intencionais (índice da linha da grade
    e linhas da legenda).

  Ficam como linha de base; o gate impede achado novo.

### O gate na fase 23

O gate barrou três vezes no código da fase 23, e nenhum limite foi baixado:

| Vez | O que barrou | O que mudou |
|---|---|---|
| 1 | cobertura do core em 95% de linhas e 88% de branches (limites 96% e 90%) | testes da validação dos parâmetros do puff, do crescimento dos arrays e dos tamanhos errados da grade de vento |
| 2 | SpotBugs no app: 8 achados (limite 7), um ternário que misturava `Float` e `double` em `SmokeSources` | desconversão explícita |
| 3 | SpotBugs no geo: 27 achados (limite 25), dois `getParent()` sem checagem de nulo em `InpeFocos.subset` | checagem do nulo |

Depois do código da fase, a catraca subiu: core 97% e 93%, geo 81% e 75%, app 21% e 22%.

Na fase 24, o gate barrou uma vez, nas duas frentes, e nenhum limite foi baixado:

| Vez | O que barrou | O que mudou |
|---|---|---|
| 1 | cobertura de branches do core em 90% (limite 93%); SpotBugs no app: 8 achados (limite 7), uma igualdade de `double` no relatório do `RothermelRun` | testes dos modelos de Anderson, da copa baixa, do leito sem profundidade, do fogo para oeste e do leito só de lenha viva; saíram dois branches mortos do `SurfaceFire`, uma proteção equivalente do fator de vento e um método sem uso; o dia encharcado passou a ser contado pela chuva |

Depois, a catraca subiu: core 98% e 94%, app 22% e 23%.

Na fase 25, o gate rodou três vezes:

| Vez | O que aconteceu | O que mudou |
|---|---|---|
| 1 | o Claude Code parou o gate por falta de memória no sistema (não é veredito do gate) | nada no código; os daemons ociosos do Gradle foram desligados, e o gate só voltou com o pedido do usuário |
| 2 | cobertura de branches do core em 93% (limite 94%) | testes da cura dinâmica (tudo curado abaixo de 30%, nada acima de 120%) e da brasa que cai fora da grade nos quatro lados |
| 3 | `PASSED` | — |

Depois, a catraca subiu: core 98% e 95%.

Na fase 26, o gate barrou uma vez, e nenhum limite foi baixado:

| Vez | O que barrou | O que mudou |
|---|---|---|
| 1 | cobertura de branches do app em 22% (limite 23%): o `main` da `AfternoonWindRun` sem teste | as contas do relatório (escolha de `B`, soma dos saltos, meses em que a brasa passa a via, média das sementes, colunas de `B` e busca na grade) saíram do `main` para funções testadas; a rodada repetida deu o relatório idêntico |
| 2 | `PASSED` | — |

Depois, a catraca subiu: geo 82% e 76%.

Na fase 27, o gate barrou uma vez, e nenhum limite foi baixado:

| Vez | O que barrou | O que mudou |
|---|---|---|
| 1 | SpotBugs no app: 8 achados (limite 7), um `getParent()` sem checagem de nulo em `SmokeMonth.write` | checagem do nulo, e o arquivo temporário sem `getFileName()` |
| 2 | `PASSED` | — |

O módulo vulkan entrou na fase com 29,05% de linhas para um limite de 29%: o `TerrainRenderer` não tem teste com GPU,
então a lógica nova do véu foi para o `LayerConstants`, testado, e o renderizador ficou só com a ligação. Depois, a
catraca subiu: app 24% de linhas e 24% de branches, branches do vulkan 42%; depois da correção da revisão, os branches do
app foram para 25%.

Na fase 28, o gate barrou uma vez, e nenhum limite foi baixado:

| Vez | O que barrou | O que mudou |
|---|---|---|
| 1 | cobertura de linhas do geo em 81% (limite 82%): as funções do `ForecastWind` que leem o cache, sem teste | teste com o cache apontado para uma pasta temporária (`pyrosim.cache`), sem rede |
| 2 | `PASSED` | — |

Depois, a catraca subiu: app 26% e 27%.

Na fase 29, o gate barrou uma vez, e nenhum limite foi baixado:

| Vez | O que barrou | O que mudou |
|---|---|---|
| 1 | não terminou: o Claude Code parou a tarefa por falta de memória na máquina | com o OK do usuário, os daemons do Gradle foram parados e o gate rodou de novo |
| 2 | SpotBugs no app: 8 achados (limite 7), um `getParent()` sem checagem de nulo em `ForecastErrors.write`, o mesmo da fase 27 | checagem do nulo |
| 3 | `PASSED` (584 testes, 3 min 40 s) | — |

Depois, a catraca subiu: app 31% de linhas e 30% de branches (medidos 31,2% e 30,7%).

## Revisão independente

O agente `.claude/agents/code-reviewer.md` lê o diff, o documento da fase e os relatórios, sem editar nem executar.
Veredito `APPROVED`, `CHANGES_REQUIRED` ou `INCONCLUSIVE`; achado confirmado é corrigido com teste, e a correção
invalida o gate e a revisão (no máximo três ciclos).

## Skills

### Próprias

| Skill | Uso |
|---|---|
| `esteira-fase` | Uma fase do roteiro, da especificação ao PR |

### De terceiros

Origem: [decebals/claude-code-java](https://github.com/decebals/claude-code-java), licença MIT (cópia em
`.claude/skills/LICENSE-claude-code-java`), a mesma cópia auditada no NEXUS em 26/11/2026 (commit
`049043449da59b04dc8fa9967466b171be5e49a7`). Só o `SKILL.md`, sem alteração; os hashes conferem com o catálogo do
NEXUS. São os hashes dos arquivos no disco, com fim de linha CRLF; o Git guarda os arquivos com LF, então quem clonar o
repositório e calcular o hash direto do arquivo vai ver outro número.

| Skill | SHA-256 do `SKILL.md` | Por que aqui |
|---|---|---|
| `java-code-review` | `ed3845faf5356d3b47f88f54676b1dc230b7507056774fd28a4c71aa38166fbb` | lista da revisão |
| `test-quality` | `de26a9aac723e18c7ae6cf584d48cd1f106480f5e0bea465335f2cd02b1a5be9` | a PyroSim já usa JUnit e AssertJ, como a skill recomenda |
| `performance-smell-detection` | `30609ae4572c2cb89c1cbf341b240e50390a4c2c315dd4256bb8bfc4b865634c` | grades grandes, laços por célula, memória medida desde a fase 18 |

Os arquivos são Markdown puro, com `name`, `description` e `license` no cabeçalho; não concedem ferramentas, não
declaram hooks nem configuram MCP.

## O que não veio da esteira do NEXUS, e por quê

| Item | Motivo |
|---|---|
| ArchUnit | os módulos do Gradle já impedem dependência proibida na compilação (o core não enxerga nenhum outro módulo) |
| Spotless | o estilo é estável desde a fase 1; fica para quando houver mais de uma pessoa escrevendo código |
| PIT (mutação automática) | os mutantes são escolhidos a mão em cada fase, pelos testes que passaram de primeira; o PIT com o JUnit 6 e o TornadoVM não foi testado |
| Testes de integração (Failsafe) | as rodadas com dados reais são as integrações; são longas demais para o build |
| OWASP Dependency-Check | baixa a base do NVD (centenas de MB); fica pendente de decisão |

Na fase 30, o gate passou de primeira (612 testes, 2 min 19 s), e nenhum limite foi baixado. Depois, a catraca subiu:
app 32% de linhas e 31% de branches (medidos 32,1% e 32,0%), geo 83% de linhas (medido 83,1%; branches 76,9%, o
limite fica em 76%).

Na fase 31, o gate barrou duas vezes, e nenhum limite foi baixado:

| Vez | O que barrou | O que mudou |
|---|---|---|
| 1 | cobertura de linhas do app em 31,6% (limite 32%): o `ScarRun.main`, que precisa do Earth Engine, sem teste | a escolha de `n`, as áreas, as travessias somadas e a leitura do raster saíram do `main` para funções com teste |
| 2 | SpotBugs no app: 8 achados (limite 7), uma lista do `main` que só recebia dados; e cobertura do geo em 81,1% e 75,9% (limites 83% e 76%), o token e o `getPixels` sem teste | a lista saiu; o endereço da API passou a aceitar outro (`pyrosim.earthengine.api`), e um servidor local no teste faz o papel do Google |
| 3 | `PASSED` (642 testes, 2 min 22 s) | — |

Depois, a catraca subiu: app 32% de branches (medido 32,8%; linhas 32,2%, o limite fica em 32%), geo 77% de branches
(medido 77,3%; linhas 83,8%, o limite fica em 83%).

Na fase 32, o gate de base passou (sem nada a refazer desde a fase 31), e o gate da fase barrou uma vez, sem nenhum
limite baixado:

| Vez | O que barrou | O que mudou |
|---|---|---|
| 1 | cobertura de branches do vulkan em 41% (limite 42%): juntar os blocos vizinhos em trechos ficou no `TerrainRenderer`, que precisa da GPU, sem teste (660 testes, nenhuma falha) | a junção saiu para `TileCulling.visibleRuns`, com teste |
| 2 | `PASSED` (663 testes, 2 min 45 s) | — |
| 3 | `PASSED` (664 testes, 2 min 59 s), com o teste que matou o mutante K05 e a catraca nova | — |
| 4 | `PASSED` (669 testes, 2 min 11 s), com as correções da revisão (a trava por arquivo do cache e a escolha do modo de apresentação, com teste) | — |
| 5 | `PASSED` (671 testes, 5 min 20 s, com um teste Maven de outro projeto ocupando a máquina), com as correções do segundo ciclo da revisão e a captura gravada antes da apresentação | — |
| 6 | `PASSED` (671 testes, 2 min 46 s), com os três `LOW` do terceiro ciclo (a folga do teste de duas linhas, a mensagem dos anéis com `--rings=sync`) e a catraca 31/45 | — |

Depois, a catraca subiu: vulkan 30% de linhas e 44% de branches (medidos 31,0% e 44,1%) e, depois da vez 5, 31% e 45%
(medidos 31,3% e 45,5%). O app ficou em 32% e 32% (medidos 32,7% e 32,8%).
