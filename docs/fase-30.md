# Fase 30 — Episódios fortes

Pedido: "continuemos", e depois a escolha "Episódios fortes" entre as opções de fase de uso prático. A proposta que
eu fiz estava errada: dizia para pesar a fumaça de cada foco pela potência do fogo (FRP), e isso o modelo já faz desde
a fase 23 (`SmokeSources`: 0,368 × 9,1 g de PM2.5 por MJ, vezes o FRP, vezes 3.600 s). O objetivo ficou, e o usuário
escolheu o caminho novo: testar três causas no passado.

## O plano

| Fase | O que é |
|---|---|
| 29 | Boletim diário de fumaça em Manaus (PR #30) |
| **30** | **Episódios fortes: três causas testadas no passado contra os sensores (esta)** |
| 31 | Saltos das brasas em 30 m com o MapBiomas Fogo (empurrada da 30; depende de uma conta no Google Earth Engine) |

## O problema

Nos dias de muita fumaça, o modelo da fase 23 fica bem abaixo dos sensores: em 26/11/2026, 30 contra 124 µg/m³. No
teste do passado da fase 28 (2026), o modelo com o que de fato aconteceu (o "agora") acertou 11 dos 33 dias de fumaça
(mediana dos sensores de 35,5 µg/m³ ou mais), com viés de −3,7 µg/m³ em todos os dias. Os candidatos abaixo foram
escolhidos depois de ver isso.

## Especificação

**Pergunta:** alguma destas três mudanças deixa o modelo menos abaixo dos sensores nos dias de fumaça de 2026, sem
piorar o resto?

**Os candidatos:**

- **(a) A camada de mistura do dia.** Hoje a fumaça se mistura numa camada fixa de 1.500 m. No candidato, a
  concentração do dia em Manaus é multiplicada por 1.500 m dividido pela altura máxima da camada limite em Manaus
  naquele dia (UTC), a da reanálise ERA5 pelo Open-Meteo. Um dia de camada rasa concentra a fumaça; um de camada alta,
  dilui. É uma aproximação de primeira ordem: a camada é a do ponto de Manaus, não a do caminho da fumaça.
- **(b) Uma calibração que não encolhe os dias fortes.** Hoje o PM2.5 é o fundo mais a escala vezes a fumaça do
  modelo, ajustados por mínimos quadrados, que puxam os extremos para a média quando a correlação é baixa. No
  candidato, a escala é a do eixo maior reduzido: o desvio-padrão dos sensores dividido pelo do modelo, e o fundo põe
  as médias iguais. Os dois ajustes usam os mesmos dias de 2023–2025.
- **(c) A queima pelo ciclo do dia.** Hoje cada foco solta a fumaça de 1 hora de queima no FRP medido, na hora da
  passagem do satélite. No candidato, o foco mede a queima naquela hora, e o fogo segue um ciclo do dia: peso
  w(h) = 0,1 + exp(−(h − 15)² / 18), com h a hora local de Manaus (pico às 15 h, largura de 3 h, piso de 0,1). Cada
  foco solta 4 puffs, na hora da passagem e 6, 12 e 18 h depois, cada um com a massa de 6 horas de queima vezes
  w(hora do puff) / w(hora da passagem). A forma foi fixada antes de rodar, sem ajuste.

**As linhas da tabela:** os três modelos (a base, (a) e (c)), cada um com as duas calibrações (mínimos quadrados e
(b)): seis linhas. A base com mínimos quadrados é a da fase 23, a do boletim.

**A conta:**
- os meses de agosto a novembro de 2023 a 2026, com o mesmo carregamento da fase 23 (focos VIIRS, vento do GFS em
  925/850 hPa, 10 dias de aquecimento);
- a mediana diária dos 16 sensores PurpleAir de Manaus;
- ajuste em 2023–2025, teste em 2026;
- a mesma amostra em todas as linhas: os dias com sensores e com a camada limite, sem o primeiro dia de cada mês (como
  na fase 23, para a base com mínimos quadrados reproduzir o fundo e a escala dela).

**As medidas em 2026:** erro (raiz do erro quadrático médio), viés, correlação e, nos dias de fumaça (mediana dos
sensores de 35,5 µg/m³ ou mais), o viés, os acertos (previsto de 35,5 ou mais) e os alarmes falsos nos outros dias.

**A regra de escolha (fixada antes de rodar):**
1. Fica de fora a linha que, em 2026, tiver erro mais de 10% acima do da base com mínimos quadrados, ou correlação
   mais de 0,05 abaixo.
2. Entre as que sobram, ganha a de menor viés em valor absoluto nos dias de fumaça de 2026; no empate a 0,1 µg/m³,
   a mais simples (a base antes de (a), (a) antes de (c), mínimos quadrados antes de (b)).
3. Se a ganhadora não tiver viés menor que o da base nos dias de fumaça, fica a base.

**Se houver ganhadora:** ela passa a valer na previsão e no boletim (o fundo e a escala novos, e o que o candidato
pedir ao vivo), e o teste do passado da fase 28 roda de novo para os erros do boletim.

**Fica de fora:**
- chuva lavando a fumaça;
- a camada limite ao longo do caminho da fumaça;
- outros ciclos do dia;
- ajustar a forma do ciclo ou a definição da camada pelos dados.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-geo` | `BoundaryLayer` | a altura da camada limite hora a hora num ponto (ERA5 pelo Open-Meteo, com cache) e o máximo de cada dia UTC | — |
| `pyrosim-app` | `SmokeSources` | os puffs do ciclo do dia a partir dos puffs da fase 23 | — |
| `pyrosim-app` | `SmokeCalibration` | os dois ajustes (mínimos quadrados e eixo maior reduzido) | — |
| `pyrosim-app` | `EpisodeSkill` | as medidas nos dias de fumaça e a regra de escolha | `SmokeSkill` |
| `pyrosim-app` | `EpisodeRun` (`:pyrosim-app:episodes`) | as seis linhas, a regra e o relatório | todos |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | A camada limite sai do JSON do ERA5 hora a hora, sem as horas nulas, e o máximo de cada dia UTC fica certo | teste do `BoundaryLayer` |
| A02 | O candidato (a) multiplica cada dia por 1.500 m sobre a camada do dia, e um dia sem camada sai da amostra | teste do `EpisodeRun` |
| A03 | Os puffs do ciclo do dia: 4 por foco, nas horas certas, com as massas da fórmula, em ordem de hora | teste do `SmokeSources` |
| A04 | O eixo maior reduzido tem a escala igual à razão dos desvios-padrão e as médias iguais; os mínimos quadrados, os da fase 23 | teste do `SmokeCalibration` |
| A05 | As medidas nos dias de fumaça e a regra de escolha seguem a especificação, inclusive o empate e "fica a base" | teste do `EpisodeSkill` |
| A06 | A base com mínimos quadrados reproduz o fundo e a escala da fase 23 (15,6 e 15,04) | rodada `:pyrosim-app:episodes` |
| A07 | Se houver ganhadora, a previsão e o boletim passam a usá-la, e o teste do passado roda de novo | rodadas `smokehindcast` e `bulletin` |
| A08 | Gate `PASSED`, mutantes mortos e revisão `APPROVED` | `scripts/quality-gate.ps1 -Rerun`, script de mutantes, revisor |

## Riscos e decisões

- **Os candidatos vieram depois de ver o problema** (o modelo abaixo nos dias fortes de 2026); a regra de escolha e as
  formas dos candidatos ficaram fixadas antes de rodar.
- **A camada limite do teste (ERA5) não é a da previsão ao vivo (GFS):** se (a) ganhar, a previsão usa a do GFS, e a
  diferença entre as duas não foi medida.
- **O (c) multiplica os puffs por 4:** a rodada fica mais lenta e usa mais memória, numa máquina que já parou o gate por
  falta de memória.
- **Um ano só de teste** (agosto a novembro de 2026), com 33 dias de fumaça na amostra da fase 28 (34 com 27/11).

## Os resultados

Rodada `:pyrosim-app:episodes`, duas vezes (737 s e 1.648 s), com os mesmos números de 2026 nas duas; a segunda
acrescentou as medidas do ajuste. 16 meses, 469 dias na amostra (354 no ajuste, 115 no teste); a camada limite do ERA5
existiu em todos os dias. Dia de fumaça: mediana dos sensores de 35,5 µg/m³ ou mais.

**2026 (o teste; 115 dias, 34 de fumaça):**

| Modelo | Calibração | Fundo | Escala | Erro | Viés | r | Viés nos dias de fumaça | Acertos | Alarmes falsos |
|---|---|---|---|---|---|---|---|---|---|
| base (fase 23) | mínimos quadrados | 15,58 | 15,036 | 22,0 | −4,5 | 0,63 | −28,6 | 12 | 7 |
| base | (b) eixo maior | 7,18 | 31,763 | 20,7 | −1,3 | 0,63 | −17,4 | 21 | 15 |
| (a) camada do dia | mínimos quadrados | 17,36 | 10,768 | 24,3 | −5,1 | 0,43 | −32,4 | 6 | 6 |
| (a) camada do dia | (b) eixo maior | 8,50 | 27,284 | 26,0 | −1,4 | 0,43 | −23,0 | 18 | 16 |
| (c) ciclo do dia | mínimos quadrados | 16,87 | 0,699 | 20,5 | −4,2 | 0,75 | −27,1 | 14 | 5 |
| **(c) ciclo do dia** | **(b) eixo maior** | **9,98** | **1,470** | **17,2** | **−0,7** | **0,75** | **−14,4** | **22** | **15** |

**2023–2025 (o ajuste; 354 dias, 57 de fumaça):**

| Modelo | Calibração | Erro | r | Viés nos dias de fumaça | Acertos | Alarmes falsos |
|---|---|---|---|---|---|---|
| base (fase 23) | mínimos quadrados | 21,6 | 0,47 | −28,6 | 13 | 4 |
| base | (b) eixo maior | 25,2 | 0,47 | −15,1 | 23 | 16 |
| (a) camada do dia | mínimos quadrados | 22,5 | 0,39 | −32,1 | 10 | 4 |
| (a) camada do dia | (b) eixo maior | 27,0 | 0,39 | −18,9 | 17 | 23 |
| (c) ciclo do dia | mínimos quadrados | 21,6 | 0,48 | −28,2 | 11 | 5 |
| (c) ciclo do dia | (b) eixo maior | 25,1 | 0,48 | −14,4 | 22 | 12 |

**A regra:**
1. A guarda tira as duas linhas de (a): erro de 24,3 e 26,0, acima de 24,2 (10% sobre os 22,0 da base), e correlação
   de 0,43, abaixo de 0,58.
2. Entre as outras, o menor viés nos dias de fumaça é o de (c) com (b), −14,4 contra −28,6 da base.
3. Ganha (c) com (b).

**Como ler:**
- **A base com mínimos quadrados repete a fase 23** (fundo 15,58 e escala 15,036, os 15,6 e 15,04 de lá; A06).
- **(a) A camada de mistura do dia piora** a correlação nos dois períodos (0,39 e 0,43). Uma explicação possível: a
  camada no ponto de Manaus não diz como se mistura a fumaça que chega de longe; ela não foi testada.
- **(b) O eixo maior reduzido faz o que promete nos dois períodos:** o viés nos dias de fumaça cai quase pela metade,
  e os acertos quase dobram. O preço são os alarmes falsos, de 4 para 16 no ajuste e de 7 para 15 no teste. O erro
  médio sobe no ajuste (21,6 para 25,2), como tem de ser, porque os mínimos quadrados minimizam esse erro ali. No teste
  ele caiu (22,0 para 20,7): 2026 teve mais dias de fumaça (34 de 115, contra 57 de 354 no ajuste).
- **(c) A queima pelo ciclo do dia** subiu a correlação de 2026 de 0,63 para 0,75, mas no ajuste quase nada mudou
  (0,47 para 0,48). O ganho de (c) só aparece num ano, e pode ser do ano. Pela forma fixada, um foco da passagem da
  madrugada (1h30, peso 0,10) vira, no puff das 13h30, umas 59 horas de queima no FRP medido (6 × 0,98 / 0,10):
  as passagens noturnas passam a pesar muito mais que na base, e isso pode ser parte do que muda em 2026.
- **A ganhadora, (c) com (b),** reúne as duas coisas. Em 2026, o erro cai de 22,0 para 17,2, o viés nos dias de fumaça
  de −28,6 para −14,4, e os acertos sobem de 12 para 22, com 15 alarmes falsos contra 7. Em 2023–2025, com o mesmo
  ajuste, o erro seria 25,1 contra 21,6, com 22 acertos contra 13 e 12 alarmes falsos contra 4.

## Decisões tomadas depois de ver

- **As medidas do ajuste no relatório** entraram depois da primeira rodada, para mostrar se o que ganhou em 2026 também
  ganhava em 2023–2025. A regra continuou a mesma, só com o teste.
- **O fundo e a escala novos** vão com as casas que a segunda rodada imprime (16,87 e 0,699 para (c) com mínimos
  quadrados; 9,98 e 1,470 para a ganhadora, enquanto ela esteve no modelo), como na fase 23.
- **A ganhadora piorou a previsão, e o usuário decidiu testar outra linha.** Com (c) e (b) no modelo, o teste do
  passado da fase 28 rodou de novo (4.742 s). Os números estão em "A previsão com cada modelo", abaixo. O "agora" de
  2026 melhorou, mas a previsão de 2 e 3 dias e a híbrida pioraram, e o boletim passaria a mostrar só a persistência.
  Mostrei isso ao usuário, que escolheu testar (c) com os mínimos quadrados, que não dobram a escala. **O critério,
  fixado antes desta rodada:** o erro do número em destaque do boletim em 2026, com 2 e 3 dias, não pode passar o da
  fase 28 (21,6 e 23,4 µg/m³). Se passar, o boletim volta ao modelo da fase 28.
- **A comparação nos mesmos dias.** Com (c) e mínimos quadrados, o teste do passado rodou de novo (4.559 s; uma rodada
  antes dela foi parada pelo Claude Code por falta de memória na máquina, e só correu de novo com o OK do usuário). O
  destaque deu 22,2 e 24,4, acima dos 21,6 e 23,4 do critério, e o boletim voltou ao modelo da fase 28. Logo depois vi
  que a comparação não era justa: o INPE publicou 27/11 durante as rodadas da fase 30, e elas contaram um dia a mais
  (115, 111 e 107 dias contra 114, 110 e 106 da fase 28). Esse dia foi forte (127 µg/m³), e sozinho subiu o erro da
  persistência com 2 e 3 dias em 0,5 e 0,4 (com 1 dia, ele caiu 0,1). Rodei então o modelo da fase 28 com os dados de
  hoje (4.048 s), avisando antes de rodar que compararia nos mesmos dias. Nos mesmos dias, o destaque do modelo da
  fase 28 é 22,9 e 24,5, contra 22,2 e 24,4 de (c) com mínimos quadrados, que entrou no boletim. **O que foi decidido
  depois de ver:** a ideia de "não piorar contra a fase 28" veio da escolha do usuário antes da rodada; trocar a
  referência dos números fixos pelo modelo da fase 28 nos mesmos dias foi decidido já conhecendo os 22,2 e 24,4. A
  entrada é por não piorar, não por ganho comprovado: as diferenças são de 0,7 e 0,1 µg/m³. **O que entrou no produto
  não é a ganhadora da regra** (que era (c) com o eixo maior reduzido).

## A previsão com cada modelo

Rodadas de `:pyrosim-app:smokehindcast` desta fase. A da fase 28 contava 114, 110 e 106 dias em 2026; as daqui contam
115, 111 e 107 (com 27/11). Erro (raiz do erro quadrático médio, µg/m³) em 2026, o teste:

| Previsão | Fase 28, dias de lá | Fase 28, dias de hoje | Ganhadora, (c) e (b) | **(c) e mínimos quadrados** |
|---|---|---|---|---|
| "agora" (o que aconteceu), 1 dia | 20,4 | 22,0 | 17,2 | **20,5** |
| modelo, vento previsto a 100 m, 1 / 2 / 3 dias | 18,7 / 18,8 / 21,6 | 20,5 / 20,3 / 21,9 | 20,3 / 29,6 / 35,9 | **19,8 / 19,0 / 19,7** |
| modelo, vento analisado 925/850, 1 / 2 / 3 dias | 20,1 / 21,6 / 23,4 | 21,7 / 22,9 / 24,5 | 17,7 / 21,8 / 27,1 | **20,6 / 22,2 / 24,4** |
| híbrida, 1 / 2 / 3 dias | 17,5 / 25,5 / 30,5 | 17,4 / 25,9 / 30,3 | 21,9 / 36,7 / 44,4 | **18,1 / 26,6 / 30,2** |
| persistência, 1 / 2 / 3 dias | 17,4 / 24,2 / 27,4 | 17,3 / 24,7 / 27,8 | 17,3 / 24,7 / 27,8 | **17,3 / 24,7 / 27,8** |
| **destaque do boletim, 1 / 2 / 3 dias** | 17,4 / 21,6 / 23,4 | 17,3 / 22,9 / 24,5 | 17,3 / 24,7 / 27,8 | **17,3 / 22,2 / 24,4** |

Em 2024–2025 (dentro do ajuste), o modelo da fase 28 nos dias de hoje e (c) com mínimos quadrados:

| Previsão | Fase 28, dias de hoje | (c) e mínimos quadrados |
|---|---|---|
| "agora", 1 dia | 11,0 | 11,1 |
| vento previsto a 100 m, 1 / 2 / 3 dias | 11,8 / 13,5 / 14,8 | 11,4 / 12,5 / 13,4 |
| vento analisado 925/850, 1 / 2 / 3 dias | 11,0 / 11,3 / 11,9 | 11,2 / 11,2 / 12,3 |
| híbrida, 1 / 2 / 3 dias | 8,5 / 12,2 / 14,8 | 8,6 / 11,8 / 13,9 |

**Como ler:**
- **A ganhadora pelo "agora" piora a previsão.** Com a escala do eixo maior (o dobro da dos mínimos quadrados), o
  viés positivo da previsão com o vento a 100 m também dobra (+14 e +19 µg/m³ com 2 e 3 dias), e a híbrida, que soma
  a mudança prevista vezes a escala, erra muito mais. O boletim passaria a destacar só a persistência.
- **(c) com mínimos quadrados melhora pouco o "agora" de 2026** (20,5 contra 22,0) e fica igual em 2024–2025 (11,1
  contra 11,0). Melhora a previsão com o vento a 100 m nos dois períodos (com 3 dias, 19,7 contra 21,9 e 13,4 contra
  14,8). Com o vento analisado em 925/850 hPa, a diferença vai até 1,1: menor em 2026, até 0,4 maior em 2024–2025.
- **Os episódios fortes,** o problema da fase, melhoram pouco com o que entrou: com o vento analisado em 925/850 hPa e
  1 dia, 17 dias de fumaça acertados de 34 em 2026, contra 13 do modelo da fase 28 nos mesmos dias. O que mais
  ajudava nos dias fortes, o eixo maior reduzido, piorou a previsão e ficou de fora.

## A primeira página com o modelo novo

Rodada `:pyrosim-app:bulletin` em 28/11/2026, já com os focos até 27/11 (o INPE publicou o dia durante a fase). Página
de 354 KB, 91 s.

| | 28/11 (1 dia) | 29/11 (2 dias) | 30/11 (3 dias) |
|---|---|---|---|
| em destaque | **127** (persistência; erro 17,3) | **32** (modelo; erro 22,2) | **24** (modelo; erro 24,4) |
| modelo | 65 | 32 | 24 |
| sem focos novos | 64 | 31 | 17 |
| híbrida | 141 | 108 | 100 |

Em 27/11, os sensores marcaram 127 µg/m³ e o modelo, 51 (o da fase 28 dava 36 no mesmo dia); o aviso sai no topo. A
`smokeforecast` rodada logo depois deu os mesmos números (A08).

## Verificação

- **Gate:** `PASSED` (`BUILD SUCCESSFUL`) de primeira, com 612 testes e nenhuma falha (588 na fase 29), em 2 min 19 s.
  Depois dos achados da revisão, passou de novo com 613 (25 novos na fase), em 2 min 11 s. SpotBugs com os mesmos 47
  achados. A catraca subiu: app 32% de linhas e 31% de branches, geo 83% de linhas. Nenhum limite baixado.
- **Mutantes:** 26. 25 morreram de primeira. O que sobreviveu (as duas calibrações trocadas no `EpisodeRun`) mostrou
  um teste fraco: os dados dele estavam numa reta, e numa reta os mínimos quadrados e o eixo maior dão o mesmo
  ajuste. Com ruído nos dados, o teste confere cada linha contra o ajuste dela, e o mutante morreu. Os 2 mutantes do
  que entrou no produto (o número mágico do cache e a escala) e o do teste da janela da persistência morreram.
- **A01 a A08:**
  - A01 a A05 têm testes: `BoundaryLayerTest`, `EpisodeRunTest`, `SmokeSourcesTest`, `SmokeCalibrationTest` e
    `EpisodeSkillTest`.
  - A06: a base com mínimos quadrados repetiu 15,58 e 15,036.
  - A07: a ganhadora da regra, (c) com o eixo maior, piorou a previsão e não entrou. Por escolha do usuário, (c) com
    mínimos quadrados foi testada na previsão e entrou no boletim por não piorar nos mesmos dias (ver as decisões).
  - A08: este gate, os mutantes e a revisão abaixo.
- **Revisão, primeiro ciclo:** `APPROVED`, sem bloqueante. Ela conferiu as tabelas contra os relatórios, a regra de
  escolha, o candidato (c), a camada limite, o eixo maior e os chamadores de `load` e `loadBase`. Os achados e o que
  mudou:
  - (`MEDIUM`) o texto suavizava a troca de critério e não dizia que o produto não é a ganhadora da regra → a decisão
    foi reescrita: a troca da referência foi feita já conhecendo os números, a entrada é por não piorar, e o produto
    não é a ganhadora;
  - (`MEDIUM`) a persistência dos focos no galho, com os puffs espalhados, mudou de sentido sem teste nem menção →
    teste da janela e um item em "Limites";
  - (`MEDIUM`) o dia a mais subia o erro da persistência só com 2 e 3 dias, não com 1 → corrigido;
  - (`LOW`/`INFO`) 33 e 34 dias de fumaça, o javadoc do `Bulletin`, o peso das passagens noturnas em (c), o
    `SmokeRun.load` sem teste e o cache da camada limite de mês fechado → corrigidos ou postos em "Limites".
- **Revisão, segundo ciclo** (só as correções): `APPROVED`, os achados resolvidos; uma ressalva de texto no README
  ("ganho pequeno" no lugar de "sem piora"), corrigida.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão. Nesta, os ciclos foram feitos
  por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.

## Limites

- **Um ano só de teste,** e a diferença de (c) com mínimos quadrados para o modelo da fase 28 é pequena: entre 0,1 e
  2,2 µg/m³ nos erros do boletim e das previsões, para os dois lados.
- **Os episódios fortes continuam abaixo:** em 27/11, 51 contra 127 µg/m³. O eixo maior reduzido resolvia boa parte
  disso no "agora" e piorava a previsão; ele não entrou.
- **A camada limite do ERA5** foi testada só no ponto de Manaus e piorou. A do caminho da fumaça não foi testada.
- **A forma do ciclo do dia** foi fixada antes, sem ajuste; não se testou outra.
- **O (c) multiplica os puffs por 4:** o teste do passado foi de 1.355 s (fase 29) para 4.559 s, e o boletim de uns
  30 s para uns 90 s. Numa máquina com pouca memória livre, uma rodada longa desta fase foi parada.
- **Com a queima pelo ciclo do dia, a persistência dos focos no galho da previsão** repete a janela do último dia, que
  tem as caudas (+6, +12 e +18 h) dos focos da véspera e não tem as dos focos do próprio último dia. Num dia
  estacionário isso dá os mesmos 4 puffs por foco por dia. "Sem focos novos" deixa de fora também as caudas dos focos
  já detectados no último dia. Há teste da janela (`SmokeForecastTest`).
- **`SmokeRun.load` (precisa de rede) não tem teste;** só o `spread`, que ele usa, tem.
- **O cache da camada limite de um mês fechado** é guardado com as horas que o ERA5 tinha no dia da rodada; se o ERA5
  ainda não tinha os últimos dias, eles ficam sem camada até o arquivo ser apagado.
- **A janela 3D passa a refazer os meses** de fumaça na primeira vez que abrir cada um (o cache ganhou outro número
  mágico).

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:episodes        # as seis linhas e a regra (uns 12 a 28 min)
.\gradlew.bat :pyrosim-app:smokehindcast   # o teste do passado da previsão, com o modelo em uso (uns 75 min)
.\scripts\boletim.ps1 -Open                # o boletim do dia
```
