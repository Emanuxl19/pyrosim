# Fase 29 — Boletim diário de fumaça

Pedido: "sim", à oferta da fase 29 da fila, depois de o usuário rodar ele mesmo a previsão de hoje
(`:pyrosim-app:smokeforecast`, 13 s, os mesmos números da fase 28).

## O plano

| Fase | O que é |
|---|---|
| 28 | Previsão de fumaça em Manaus para 1 a 3 dias, testada contra os sensores (PR #29) |
| **29** | **Boletim diário: a previsão, os focos e de onde vem a fumaça num relatório gerado todo dia (esta)** |
| 30 | Saltos das brasas em 30 m com o MapBiomas Fogo (depende de uma conta no Google Earth Engine) |

## Especificação

**Pergunta:** uma pessoa em Manaus abre uma página por dia e entende quanta fumaça teve, quanta deve ter nos próximos
3 dias, quanto confiar nisso e de onde ela vem?

**Entra:**

- **Uma página HTML por dia,** sem nada de fora:
  - estilo, gráfico em SVG e mapas em PNG embutidos;
  - legível no celular;
  - gravada como `results/boletim/boletim-AAAA-MM-DD.html` e como `boletim.html` (o último).
- **O medido:** a mediana dos 16 sensores PurpleAir de Manaus nos últimos 7 dias do mês, contra o modelo da fase 23
  (o "agora"), num gráfico, e a do último dia em destaque.
- **A previsão dos 3 dias depois do último dia com focos publicados:**
  - **O número em destaque de cada dia** é a previsão que errou menos no teste de 2026 da fase 28 naquela
    antecedência, entre a persistência, o modelo e a híbrida (no empate, a persistência). Pelo teste atual: a
    persistência para 1 dia e o modelo para 2 e 3 dias.
  - **O erro típico:** a raiz do erro quadrático médio daquela previsão no teste de 2026, lido de um arquivo que a
    rodada da fase 28 passa a gravar (`previsao-fumaca-erros.csv`). O do modelo é o maior entre o vento previsto a
    100 m e o analisado em 925/850 hPa: o vento da previsão ao vivo (previsto em 925/850 hPa) não foi testado
    (decisão tomada já conhecendo a tabela da fase 28; com o vento a 100 m sozinho, os destaques seriam os mesmos).
    O da híbrida é o do teste com o vento previsto a 100 m: ela não foi testada com o vento de 925/850 hPa, e isso
    vai dito na página.
  - **A tabela completa:** o modelo, sem focos novos e a híbrida.
- **As faixas de qualidade do ar (PM2.5 em 24 h):**
  - as do índice da EPA de 2024 confirmadas: até 9,0 µg/m³ boa, de 9,1 a 35,4 moderada, de 35,5 a 55,4 ruim para
    grupos sensíveis, e de 55,5 em diante insalubre ou pior;
  - a marca do padrão brasileiro de 24 h em vigor desde 2025, 50 µg/m³ (PI-2, Resolução CONAMA 506/2024);
  - as faixas do IQAr brasileiro do Guia Técnico de 2025 não puderam ser lidas (o PDF não sai como texto) e ficam de
    fora;
  - as faixas acima de 55,5 µg/m³ não puderam ser confirmadas e não são separadas.
- **O aviso:** quando o modelo do último dia fica abaixo do medido por mais que o erro típico dele com 1 dia, o
  boletim avisa que as previsões do modelo devem ficar baixas também, porque partem da mesma fumaça (em 26/11/2026,
  30 contra 124 µg/m³). Esta regra e a do destaque foram fixadas antes da primeira rodada do boletim, mas depois de
  ver a tabela da fase 28 e a previsão de hoje.
- **De onde vem:**
  - os focos VIIRS do último dia no quadrado de 2.000 km, por setor visto de Manaus (o que se viu);
  - a fumaça prevista por setor e por distância, supondo que esses focos se repitam (o modelo).
- **Os mapas:** a fumaça prevista de cada um dos 3 dias na grade de 16 km da fase 27, com os focos do último dia,
  Manaus e cinco cidades de referência marcados, sobre a cobertura do solo do ESA WorldCover. A média do dia vem de 4
  horas (0, 6, 12 e 18 h UTC), como o véu da fase 27.
- **O método e os limites,** em poucas linhas, com o caminho para os documentos das fases 23 e 28.
- **Para gerar todo dia:**
  - `scripts/boletim.ps1` roda a tarefa e diz onde ficou a página;
  - o documento traz o comando do Agendador de Tarefas do Windows;
  - registrar a tarefa na máquina fica para o usuário decidir.

**Fica de fora:**
- publicar a página na internet;
- mandar alerta por e-mail ou mensagem;
- outras cidades;
- mudar o modelo ou a previsão da fase 28.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-app` | `SmokeForecast` | o galho do último dia pode também guardar a grade média de cada dia (4 horas) | core |
| `pyrosim-app` | `SmokeHindcastRun` | grava os erros do teste de 2026 em CSV | `SmokeSkill` |
| `pyrosim-app` | `ForecastErrors` | lê e grava o CSV dos erros; escolhe a previsão em destaque de cada antecedência | — |
| `pyrosim-app` | `AirQuality` | a faixa de um valor de PM2.5 e a marca do padrão brasileiro | — |
| `pyrosim-app` | `BulletinMap` | o PNG de uma grade de fumaça com os focos e Manaus | geo |
| `pyrosim-app` | `Bulletin` | o HTML da página a partir dos dados do dia | `AirQuality`, `ForecastErrors` |
| `pyrosim-app` | `BulletinRun` (`:pyrosim-app:bulletin`) | junta os dados do dia, grava a página | todos |
| `scripts` | `boletim.ps1` | roda a tarefa | — |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | As faixas e a marca de 50 µg/m³ seguem os limites acima, com o limite de baixo de cada faixa dentro dela | teste do `AirQuality` |
| A02 | A previsão em destaque de cada antecedência é a de menor erro no teste de 2026 entre persistência, modelo e híbrida; no empate, a persistência | teste do `ForecastErrors` |
| A03 | O CSV dos erros volta igual ao que foi gravado | teste do `ForecastErrors` |
| A04 | O aviso aparece quando o modelo do último dia fica abaixo do medido por mais que o erro típico do modelo com 1 dia, e só então | teste do `Bulletin` |
| A05 | A grade de cada dia previsto é a média das 4 horas, e o galho com grade dá a mesma fumaça em Manaus que sem | teste do `SmokeForecast` |
| A06 | O mapa pinta a fumaça pela opacidade da fase 27, com o norte para cima, e marca os focos, Manaus e as cidades | teste do `BulletinMap` |
| A07 | A página não carrega nada de fora, escapa o texto e traz as datas, os números, os erros e as faixas | teste do `Bulletin` |
| A08 | A rodada gera a página do dia com os mesmos números da `smokeforecast` rodada na mesma hora | `:pyrosim-app:bulletin` e `:pyrosim-app:smokeforecast` |
| A09 | O script gera a página e diz onde ela ficou | `scripts/boletim.ps1` |
| A10 | Gate `PASSED`, mutantes mortos e revisão `APPROVED` | `scripts/quality-gate.ps1 -Rerun`, script de mutantes, agente revisor |

## Riscos e decisões

- **Registrar a tarefa diária no Windows** muda a máquina do usuário e fica para ele decidir. O documento traz o
  comando; o boletim também roda à mão.
- **Os erros típicos vêm de um ano só de teste (2026)** e ficam como estão até a próxima rodada do teste do passado.
- **O PurpleAir pede a chave do usuário:** sem ela, o boletim sai sem o medido, sem a persistência e sem a híbrida, e
  diz isso.

## Para gerar todo dia

O boletim roda à mão com `.\scripts\boletim.ps1` (ou `.\scripts\boletim.ps1 -Open`, que abre a página). A página fica
em `pyrosim-app/results/boletim/boletim.html`, e a de cada dia em `boletim-AAAA-MM-DD.html` na mesma pasta.

Para rodar sozinho todo dia, o Agendador de Tarefas do Windows aceita o comando abaixo. Registrar a tarefa muda a
máquina, então isso fica para o usuário decidir. O caminho é o deste repositório, e o horário é só uma sugestão. A hora
em que o INPE publica o dia não foi medida: nesta sessão (28/11, perto da meia-noite de Manaus), o último dia publicado
era 26/11, então uma rodada mais tarde no dia pode pegar um dia a mais de focos.

```powershell
schtasks /Create /TN "PyroSim boletim de fumaca" /SC DAILY /ST 09:00 /TR "powershell -NoProfile -ExecutionPolicy Bypass -File C:\Users\emanuel.martins\IdeaProjects\pyrosim\scripts\boletim.ps1"
```

Para tirar a tarefa: `schtasks /Delete /TN "PyroSim boletim de fumaca"`.

## A primeira página

Rodada `:pyrosim-app:bulletin` (por `scripts/boletim.ps1`) em 28/11/2026, com os focos VIIRS até 26/11 (o último dia
publicado pelo INPE), o vento previsto do GFS e os erros da rodada nova do teste do passado. Página de 363 KB
(371.789 bytes); 30 s numa rodada e 55 s noutra.

| | 27/11 (1 dia) | 28/11 (2 dias) | 29/11 (3 dias) |
|---|---|---|---|
| **em destaque** | **124** (persistência; erro 17,4) | **43** (modelo; erro 21,6) | **29** (modelo; erro 23,4) |
| faixa | insalubre ou pior | ruim para grupos sensíveis | moderada |
| modelo (focos de 26/11 repetidos) | 36 | 43 | 29 |
| sem focos novos | 36 | 34 | 18 |
| híbrida | 131 | 138 | 124 |

Em µg/m³. Em 26/11 os 16 sensores marcaram 124 e o modelo, 30: a diferença (94) passa do erro do modelo com 1 dia
(20,1), e o aviso sai no topo da página. Os 8.534 focos de 26/11 ficam 86% a leste de Manaus; a fumaça prevista viria
97% do leste, 44% de 500 a 750 km e 40% de 750 a 1.000 km.

- **Os mesmos números da fase 28:** a `:pyrosim-app:smokeforecast`, rodada logo depois, deu 124 e 30 no dia 26/11,
  36, 43 e 29 no modelo, 36, 34 e 18 sem focos novos e 131, 138 e 124 na híbrida (A08). As duas usam o mesmo
  `SmokeTodayRun.forecast`.
- **O teste do passado de novo:** para gravar o arquivo dos erros, a `:pyrosim-app:smokehindcast` rodou outra vez
  (1.355 s). As linhas de 2026 saíram iguais às da fase 28.
- **O que a página diz, lida como um todo:** amanhã, perto do medido de hoje (124); depois, 43 e 29, com o aviso de que
  o modelo está 4 vezes abaixo do medido. A regra do destaque escolhe pelo erro médio do teste, que não olha a
  situação do dia. Por isso a tabela mostra a híbrida (138 e 124) e a persistência (124) ao lado, com o erro de cada
  uma.
- **A página no navegador:** conferida no Edge sem janela. A primeira versão (sem os erros) no tema escuro com 1.000 px
  e numa moldura de 390 px (largura de celular); a final (com o aviso e os erros) no tema claro com 1.000 px e no escuro
  numa moldura de 390 px. Os cartões se empilham, a tabela rola dentro do cartão e a página não rola de lado.

## Decisões tomadas depois de ver

- **O erro do modelo é o maior entre os dois ventos testados.** Decidido já conhecendo a tabela da fase 28. Com o
  vento a 100 m sozinho, os destaques seriam os mesmos (persistência, modelo, modelo).
- **O fundo dos mapas escurece** (preto com opacidade de 100 em 255; o mapa da `FarMapRun` usa 90), e o nome perto da
  borda da direita vai para o outro lado do ponto. As duas mudanças vieram depois de ver o primeiro mapa: o véu claro
  sumia sobre a floresta, e "Altamira" saía cortado.
- **O texto do gráfico cresce no celular** (abaixo de 520 px), depois de ver a página numa moldura de 390 px: o texto
  do SVG encolhia junto com o desenho e ficava com uns 6 px.

## Verificação

- **Gate:** `PASSED` (`BUILD SUCCESSFUL`) com 588 testes e nenhuma falha; eram 548 na fase 28, então são 40 novos.
  Antes, o gate passou por três tentativas (histórico em `docs/ESTEIRA.md`): a primeira foi parada pelo Claude Code
  por falta de memória na máquina; a segunda barrou no SpotBugs do app (8 achados, limite 7: um `getParent()` sem
  checagem de nulo em `ForecastErrors.write`, o mesmo erro da fase 27); a terceira passou com 584 testes. Depois dos
  achados da revisão, passou de novo com 588. Nenhum limite foi baixado. SpotBugs: os mesmos 47 achados (3, 7, 0, 0,
  25, 4, 8). A catraca do app subiu para 31% de linhas e 30% de branches (medidos 31,3% e 30,9% na última rodada).
- **Mutantes:** 35, um por comportamento novo. 34 morreram. O que sobreviveu (truncar o PM2.5 em uma casa decimal
  antes de achar a faixa) mostrou um código morto: os limites já têm uma casa decimal, então truncar não muda a faixa.
  O truncamento saiu do `AirQuality`.
- **A01 a A10:**
  - A01 a A07 têm testes: `AirQualityTest`, `ForecastErrorsTest`, `BulletinTest`, `BulletinMapTest`,
    `BulletinRunTest`, `SmokeForecastTest` e `SmokeHindcastRunTest`.
  - A08: o boletim e a `smokeforecast` deram os mesmos números na mesma hora.
  - A09: o `scripts/boletim.ps1` gerou a página e disse onde ela ficou.
  - A10: este gate, os mutantes e a revisão abaixo.
- **Revisão, primeiro ciclo:** `APPROVED`, sem bloqueante. Ela conferiu:
  - os números do documento contra as rodadas;
  - a escolha do destaque e o desempate;
  - as unidades da híbrida;
  - a grade do galho contra o `SmokeMonth.compute`;
  - a opacidade do mapa contra o sombreador;
  - o escape do HTML.

  Os achados e o que mudou:
  - (`MEDIUM`) o erro da híbrida é o do vento a 100 m, sem o pior caso do modelo, e isso não estava dito → dito na
    especificação, nos limites e na nota da página;
  - (`MEDIUM`) a opacidade bilinear do mapa não tinha teste que falhasse sem a interpolação → dois testes de
    `BulletinMap.opacityAt` (o ponto entre dois centros, a borda de meia célula);
  - (`MEDIUM`) o teste da grade só conferia o primeiro dia previsto → confere os três, contra um mês de 7 dias;
  - (`LOW`) o documento dizia "como no mapa da `FarMapRun`", que usa opacidade 90, não 100 → corrigido;
  - (`LOW`) com a escala acima de uns 200 µg/m³, os rótulos das marcas de 35,5 e 50 se encostavam → o do 35,5 desce
    para baixo da linha quando as duas ficam a menos de 18 unidades, com teste;
  - (`LOW`) um CSV de erros estragado derrubava o boletim sem dizer por quê → a leitura diz a linha, e o boletim sai
    sem os erros, com o aviso no topo;
  - (`LOW`) a frase sobre a conferência no navegador não dizia que versão da página foi vista → dito.

  Os 6 mutantes dessas correções morreram (entram nos 35 acima).
- **Revisão, segundo ciclo** (só as correções e a seção de verificação): `APPROVED`, os achados resolvidos e nenhum
  novo. O revisor não abriu os resultados de teste, a cobertura nem o tamanho da página. Esses números foram medidos
  nesta sessão, nos relatórios do gate e no arquivo da página.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão. Nesta, os ciclos foram feitos
  por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.

## Limites

- **Os erros vêm de um ano só de teste** (agosto a novembro de 2026) e ficam como estão até a próxima rodada do teste
  do passado. O vento da previsão ao vivo não foi testado; o erro do modelo é o pior dos dois ventos que foram, e o da
  híbrida é o do vento a 100 m (sem o tratamento do pior caso).
- **A regra do destaque não olha o dia.** Num episódio forte com o modelo muito abaixo, o destaque pode cair de 124
  para 43 de um dia para o outro. O aviso e a tabela estão lá para isso; uma regra que dependesse do tamanho do erro
  de hoje precisaria do teste do passado separado por esse tamanho, e ele não foi feito.
- **O gráfico só tem os dias do mês dos focos.** No começo do mês ele tem menos de 7 dias.
- **As faixas da EPA acima de 55,5 µg/m³ ficam juntas,** porque os limites de cima não foram conferidos na fonte. As
  faixas do IQAr brasileiro (Guia Técnico do Ministério do Meio Ambiente, 2025) ficaram de fora: o PDF não saiu como
  texto. O padrão brasileiro de 24 h (50 µg/m³) vem da Resolução CONAMA 506/2024.
- **Os mapas mostram a previsão com os focos repetidos;** sem focos novos não há mapa. As posições das cidades de
  referência são aproximadas.
- **A data do boletim é a de UTC.** Rodado entre 20 h e meia-noite de Manaus, ele já leva a data do dia seguinte.
- **A página é local.** Publicar na internet e mandar alerta ficaram de fora.

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:smokehindcast   # o teste do passado, grava os erros (uns 20 a 35 min)
.\scripts\boletim.ps1 -Open                # o boletim do dia
.\gradlew.bat :pyrosim-app:smokeforecast   # a previsão em texto, para comparar
```

Precisa da chave do PurpleAir em `~/.pyrosim/purpleair.key` ou em `PURPLEAIR_API_KEY`; sem ela, o boletim sai sem o
medido, sem a persistência e sem a híbrida, e diz isso no topo.
