# Fase 11 — Por que a calibração de 2023 queima pouco em 2026

Desde a fase 5, a propagação calibrada em ago-nov/2023 queima pouco em 2026. Em setembro, o replay com os focos
observados queimou 22% da área do AQ1km (IoU 0,412), e em outubro, 10% (IoU 0,095). Três pistas apontavam para o tempo
diário do ERA5:

- **Fase 4:** com umidade fixa, o modelo acertou mais 2026 (IoU 0,538);
- **Fase 5:** 70% dos focos de setembro de 2026 caíram em dias que o modelo considerava úmidos;
- **Fase 10:** na média da região, o tempo de 2026 foi seco.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `FuelMoistureModel.meanDailyFactors`: fator de uma área como média dos fatores de cada ponto | feito |
| 2 | `MonthScenario` com os 9 pontos do ERA5 em volta de Careiro (3 × 3, a 0,25°) | feito |
| 3 | `TransferRun`: diagnóstico mês a mês e recalibração em 2023 com três fontes de tempo | feito |

## Mês a mês

Os focos são só os de NPP e NOAA-20, e a área queimada é a do AQ1km na grade de Careiro:

| Mês | Focos | Área observada | ha por foco | Área queimada: floresta / pasto | Focos: floresta / pasto |
|---|---:|---:|---:|---|---|
| 2023-08 | 31 | 583 ha | 18,8 | 58% / 38% | 58% / 39% |
| 2023-09 | 287 | 3.776 ha | 13,2 | 67% / 33% | 76% / 24% |
| 2023-10 | 659 | 4.529 ha | **6,9** | 71% / 28% | 74% / 26% |
| 2023-11 | 21 | 493 ha | 23,5 | 54% / 44% | 81% / 19% |
| 2026-09 | 374 | 7.808 ha | **20,9** | 64% / 35% | 86% / 14% |
| 2026-10 | 132 | 2.274 ha | 17,2 | 79% / 20% | 85% / 14% |

Setembro de 2026 queimou três vezes mais por foco que outubro de 2023, o mês que domina a calibração. A mistura de
floresta e pasto da área queimada é parecida nos dois anos.

O fator de umidade dos dias de fogo, pelo ponto do ERA5 em Careiro e pela média dos 9 pontos:

| Mês | Focos em dia "úmido" (ponto) | Fator nos dias de foco (ponto) | Focos em dia "úmido" (3 × 3) | Fator nos dias de foco (3 × 3) |
|---|---:|---:|---:|---:|
| 2023-08 | 26% | 0,78 | 13% | 0,84 |
| 2023-09 | 43% | 0,79 | 13% | 0,80 |
| 2023-10 | 11% | 0,55 | 1% | 0,58 |
| 2023-11 | 33% | 0,75 | 10% | 0,75 |
| 2026-09 | **70%** | 1,03 | **57%** | 1,01 |
| 2026-10 | **93%** | 1,38 | **56%** | 1,22 |

Um dia é "úmido" quando o fator passa de 1, ou seja, quando o combustível está mais úmido que no dia de referência.
Em 2023, os focos caíram em dias secos. Em 2026, o tempo do ERA5 diz que a maior parte dos dias de fogo era úmida,
mesmo na média de 9 pontos.

### O mecanismo: chuva fraca em quase todos os dias

No ponto do ERA5 em Careiro, a umidade mínima do ar foi a mesma nos dois anos. O que mudou foi a frequência da chuva:

| Mês | Dias sem chuva | 0–1 mm | 1–5 mm | 5 mm ou mais | Total | Umidade mínima média |
|---|---:|---:|---:|---:|---:|---:|
| 2023-09 | 17 | 8 | 3 | 2 | 23 mm | 43% |
| 2023-10 | 18 | 8 | 1 | 4 | 39 mm | 42% |
| 2026-09 | **4** | 13 | 8 | 5 | 70 mm | 42% |
| 2026-10 | **1** | 13 | 7 | 10 | 137 mm | 48% |

O modelo de umidade da fase 5 molha o combustível com qualquer chuva acima de zero: o fator do dia vai pelo menos a
`1 + chuva / 5 mm`. Com chuva fraca em quase todos os dias de 2026, o combustível nunca seca no modelo. As reanálises
como o ERA5 costumam espalhar chuva fraca por muitos dias, um defeito conhecido como "chuvisco".

## Recalibração com cada fonte de tempo

Para cada fonte, o p0 foi escolhido em ago-nov/2023 pelo IoU médio. A EMC de referência (12%) e os 6 passos por dia
ficaram fixos. Depois, o p0 escolhido foi testado em 2026. As três primeiras fontes foram definidas antes de rodar.

| Fonte do fator de umidade | p0 | IoU 2023 | Set/2026: IoU | Set/2026: área | Out/2026: IoU | Out/2026: área |
|---|---:|---:|---:|---:|---:|---:|
| Ponto do ERA5 (fase 5) | 0,6 | 0,275 | 0,412 | ×0,22 | 0,095 | ×0,10 |
| Média 3 × 3 do ERA5 | 0,6 | 0,267 | 0,456 | ×0,24 | 0,083 | ×0,15 |
| **Umidade constante (1,0)** | 0,7 | 0,268 | **0,644** | ×0,46 | 0,196 | ×0,97 |
| *Ponto com chuva efetiva (−0,5 mm), diagnóstico* | *0,6* | *0,275* | *0,522* | *×0,35* | *0,222* | *×0,34* |

As referências da fase 5 em 2026 são a marcação dos pixels com foco, com IoU 0,595 em setembro e 0,267 em outubro.

A quarta fonte foi decidida depois de ver as outras. Ela usa a chuva efetiva do índice de umidade do combustível fino
(FFMC) do sistema canadense de risco de fogo (Van Wagner, 1987): os primeiros 0,5 mm de chuva do dia ficam na
copa e não molham o combustível. O limiar vem da literatura, e não foi ajustado aqui.

## Leitura

- **O tempo diário do ERA5 não acrescenta nada em 2023 e atrapalha em 2026.** Com umidade constante, o modelo calibra
  2023 quase igual (IoU 0,268 contra 0,275) e transfere muito melhor. Em setembro de 2026, o IoU vai a 0,644. É a
  primeira vez que a simulação supera a referência dos pixels com foco (0,595).
- **O culpado é a chuva fraca.** Tirar os primeiros 0,5 mm de chuva do dia, sem mexer em mais nada, sobe setembro de
  2026 de 0,412 para 0,522 e outubro de 0,095 para 0,222, e mantém 2023 em 0,275. A média de 9 pontos ajuda pouco:
  mesmo nela, 57% dos focos de setembro de 2026 caem em dias úmidos.
- **2026 queima mais por foco que 2023.** O outubro de 2023, com 6,9 ha por foco, puxa a calibração para um fogo que
  se espalha pouco. Mesmo com umidade constante, a área de setembro de 2026 fica em ×0,46.
- **Consequência para as fases 7 e 8:** a previsão sem os focos do mês usou o modelo de umidade diário da fase 5.
  Trocá-lo pela umidade constante deve aumentar a área prevista em 2026.

## Limites

- **Um mês de teste forte:** setembro de 2026 tem a maior parte da área queimada. Outubro, com área menor, é mais
  ruidoso.
- **Diagnóstico depois de ver o teste:** a chuva efetiva veio depois de ver 2026. Ela confirma o mecanismo, mas o
  ganho dela não é uma previsão às cegas.
- **ERA5 pelo Open-Meteo:** a chuva diária vem de uma reanálise com células de ~25 km. Dados de pluviômetro ou de
  satélite (GPM IMERG) poderiam mostrar se a chuva fraca de 2026 é real.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:transfer
```

A primeira execução baixa o tempo diário dos 8 pontos em volta de Careiro para cada mês. O relatório fica em
`pyrosim-app/results/transferencia/`.
