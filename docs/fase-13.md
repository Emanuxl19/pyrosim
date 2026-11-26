# Fase 13 — Chuva efetiva: um meio-termo para a previsão

A fase 12 trocou o tempo diário do ERA5 pela umidade constante na propagação. A previsão completa de setembro de 2026
triplicou, mas os alarmes falsos dos anos calmos cresceram: sem o tempo diário, cada ignição a mais vira área. A fase
11 tinha mostrado o meio-termo. O culpado era a chuva fraca, e a chuva efetiva do FFMC canadense, que desconta os
primeiros 0,5 mm de cada dia, recuperava boa parte da perda sem abandonar o tempo diário.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `FuelMoistureModel.effectiveRain` no núcleo, com teste; o `TransferRun` passa a usá-la | feito |
| 2 | `MonthScenario.effectiveRainFactors` e o modo `--moisture=effective` do `ForecastRun` | feito |

O `ForecastRun` tem agora três modos de propagação, cada um com o p0 escolhido em 2023 na fase 11:

| Modo | Fator de umidade | p0 |
|---|---|---:|
| `daily` (padrão, fases 7 e 8) | tempo diário do ERA5 | 0,6 |
| `constant` (fase 12) | 1 em todos os dias | 0,7 |
| `effective` (fase 13) | tempo diário com chuva efetiva (−0,5 mm) | 0,6 |

Em cada modo, o κ (ignições por foco) é recalibrado em 2023. Os mapas e as quantidades dos níveis A, B e C não mudam.

## O κ escolhido

| Mapa | Diário | Constante | Chuva efetiva |
|---|---:|---:|---:|
| Persistência de 2023 | 0,5 | 0,2 | 0,2 |
| Persistência concentrada (γ 2,3) | 0,5 | 0,2 | 0,5 |
| Classe de cobertura | 0,5 | 0,1 | 0,5 |
| Uniforme | 0,5 | 0,2 | 0,2 |

Com chuva efetiva, os erros de área perto do mínimo ficam próximos entre si. Na persistência concentrada, por
exemplo, κ 0,2 dá 0,75 e κ 0,5 dá 0,71. Por isso, a escolha muda de mapa para mapa e tem ruído.

## Setembro de 2026, os três modos

Melhor mapa de cada nível, IoU médio de 10 rodadas (a referência dos pixels com foco é 0,595):

| Nível | Diário | Constante | Chuva efetiva |
|---|---:|---:|---:|
| Replay com os focos observados | 0,412 | **0,644** | 0,522 |
| A (quantidade observada), persistência concentrada | 0,210 | 0,285 | **0,326** |
| A, persistência | 0,137 | 0,246 | 0,164 |
| B (dias secos de 2023), persistência | 0,061 | **0,210** | 0,044 |
| B, persistência concentrada | 0,067 | 0,183 | 0,130 |
| C (perda de floresta), persistência | 0,044 | **0,188** | 0,041 |
| C, persistência concentrada | 0,070 | 0,167 | 0,125 |

Com chuva efetiva, o mapa concentrado é o melhor em todos os níveis. A persistência simples recebeu κ 0,2 e ficou
com 75 ignições, 40% das 187 do mapa concentrado (κ 0,5). Com isso, quase não queima.

![chuva efetiva, nível A](img/careiro-previsao-chuva-efetiva-2026-09.png)

Frequência de queima nas 10 rodadas do nível A com a persistência concentrada e chuva efetiva (IoU 0,326). Em ciano,
o contorno da área queimada do AQ1km.

Em outubro de 2026, nenhum modo passa de IoU 0,050.

## Anos calmos

Razão entre a área simulada e a observada, com o mapa de persistência de 2023:

| Mês | Área observada | B: diário | B: constante | B: chuva efetiva | C: diário | C: constante | C: chuva efetiva |
|---|---:|---:|---:|---:|---:|---:|---:|
| set/2024 | 310 ha | ×15,1 | ×12,5 | ×10,5 | ×5,2 | ×4,9 | ×2,8 |
| out/2024 | 370 ha | ×3,9 | ×9,4 | ×2,8 | ×1,3 | ×4,5 | ×0,84 |
| set/2025 | 493 ha | ×0,75 | ×4,7 | ×0,45 | ×0,62 | ×3,1 | ×0,53 |

Com chuva efetiva, os alarmes falsos ficam no nível do tempo diário ou abaixo dele. Setembro de 2024 continua alto
porque o erro está na quantidade: 16 dias secos, mas só 7 focos.

## Leitura

- **Não há um modo melhor em tudo.** A umidade constante dá a melhor previsão completa de setembro de 2026 (0,19–0,21)
  e os maiores alarmes falsos. A chuva efetiva corta os alarmes falsos, mas a previsão completa de setembro de
  2026 cai de 0,21 para 0,13.
- **Com a quantidade certa, chuva efetiva e mapa concentrado são a melhor combinação.** O nível A chega a 0,326, o
  maior IoU de uma previsão com ignições sorteadas no projeto.
- **A escolha do modo depende do uso.** Para não errar em anos de fogo grande, a umidade constante. Para não dar
  alarme falso em anos calmos, a chuva efetiva.
- **O gargalo continua sendo a quantidade.** Os alarmes falsos de setembro de 2024 vêm da contagem por dias secos, e
  não da propagação.

## Limites

- **Um ano de fogo grande e dois calmos no teste:** a troca entre os modos aparece em poucos meses.
- **κ com ruído:** com chuva efetiva, κ diferentes dão erros de área parecidos em 2023, e a escolha muda de mapa para
  mapa.
- **Limiar da literatura:** os 0,5 mm vêm do FFMC canadense, feito para combustível de floresta temperada. O valor
  certo para pasto e floresta amazônica pode ser outro.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:forecast --args="--moisture=effective"
```

O relatório e os mapas ficam em `pyrosim-app/results/previsao-chuva-efetiva/`. A rodada leva de 10 a 15 minutos (578 s e 862 s em duas rodadas na mesma máquina).
Os modos `daily` (padrão) e `constant` repetem as fases 7, 8 e 12.
