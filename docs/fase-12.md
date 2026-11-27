# Fase 12 — Previsão sem os focos do mês, com umidade constante

A fase 11 mostrou que o tempo diário do ERA5 atrapalhava a propagação em 2026. Com chuva fraca em quase todo dia, o
combustível nunca secava no modelo. Com umidade constante e p0 de 0,7, o replay de setembro de 2026 subiu de IoU
0,412 para 0,644. A previsão das fases 7 e 8 usava aquele mesmo tempo diário. Esta fase a refaz com a propagação da
fase 11.

## Tarefa

| # | Tarefa | Status |
|---|---|---|
| 1 | `ForecastRun --moisture=constant`: propagação com umidade constante e p0 0,7, com o κ recalibrado em 2023 | feito |

O padrão do `ForecastRun` continua sendo o tempo diário com p0 0,6, e os resultados das fases 7 e 8 se reproduzem
iguais. O tempo diário continua definindo os "dias secos" que dão a quantidade do nível B, porque isso é parte do
modelo de contagem da fase 7, e não da propagação. Os mapas, o γ da persistência concentrada e a contagem do nível C
não mudam.

## O κ recalibrado

O κ (ignições por foco) é escolhido em ago-nov/2023, para cada mapa, pela menor média de
`|ln(área simulada / área observada)|`. Com a propagação nova, cada ignição queima mais, e o κ caiu:

| Mapa | κ com tempo diário | Erro de área | κ com umidade constante | Erro de área |
|---|---:|---:|---:|---:|
| Persistência de 2023 | 0,5 | 0,57 | 0,2 | **0,27** |
| Persistência concentrada (γ 2,3) | 0,5 | 0,64 | 0,2 | 0,67 |
| Classe de cobertura | 0,5 | 0,66 | 0,1 | 0,45 |
| Uniforme | 0,5 | 0,59 | 0,2 | 0,40 |

Com umidade constante, a área de 2023 fica mais perto da observada, exceto na persistência concentrada.

## Resultados em setembro de 2026

Dez rodadas por variante. As colunas "antes" repetem as fases 7 e 8, já com a correção do NOAA-21.

| Nível e mapa | Ignições (antes → agora) | IoU antes | IoU agora | Área agora | AUC por pixel agora |
|---|---|---:|---:|---:|---:|
| Replay com os focos observados | — | 0,412 | **0,644** | ×0,46 | — |
| A, persistência concentrada | 187 → 75 | 0,210 | **0,285 ± 0,039** | ×0,42 | 0,706 |
| A, persistência | 187 → 75 | 0,137 | 0,246 ± 0,058 | ×0,52 | 0,608 |
| A, uniforme | 187 → 75 | 0,146 | 0,228 ± 0,042 | ×0,54 | 0,586 |
| A, classe de cobertura | 187 → 37 | 0,143 | 0,131 ± 0,059 | ×0,25 | 0,561 |
| B, persistência | 70 → 28 | 0,061 | **0,210 ± 0,062** | ×0,30 | 0,636 |
| B, persistência concentrada | 70 → 28 | 0,067 | 0,183 ± 0,075 | ×0,24 | 0,650 |
| B, uniforme | 70 → 28 | 0,060 | 0,167 ± 0,078 | ×0,32 | 0,581 |
| C, persistência | 67 → 27 | 0,044 | **0,188 ± 0,100** | ×0,27 | 0,615 |
| C, persistência concentrada | 67 → 27 | 0,070 | 0,167 ± 0,101 | ×0,22 | 0,638 |
| C, uniforme | 67 → 27 | 0,037 | 0,167 ± 0,086 | ×0,27 | 0,580 |

A referência dos pixels com foco continua em 0,595.

![previsão completa de setembro de 2026](img/careiro-previsao-completa-2026-09.png)

Frequência de queima nas 10 rodadas do nível C com a persistência de 2023: a quantidade vem da perda de floresta e
o lugar, dos focos de 2023. Nenhum dado de fogo de 2026 entra. Em ciano, o contorno da área queimada do AQ1km.

## Outubro de 2026 e anos calmos

Em outubro de 2026, nenhuma variante passou de IoU 0,050, e as AUCs por pixel ficaram entre 0,32 e 0,46, abaixo do
acaso. O fogo foi para áreas novas (fase 6), e a propagação maior só espalha mais fogo nos lugares errados.

Nos anos calmos, com o mapa de persistência de 2023:

| Mês | Área observada | A: área | B: área antes → agora | C: área antes → agora |
|---|---:|---:|---|---|
| set/2024 | 310 ha | ×0,97 | ×15,1 → ×12,5 | ×5,2 → ×4,9 |
| out/2024 | 370 ha | ×1,10 | ×3,9 → ×9,4 | ×1,3 → ×4,5 |
| set/2025 | 493 ha | ×0,68 | ×0,75 → ×4,7 | ×0,62 → ×3,1 |

No nível A, a área dos anos calmos fica certa (×0,68 a ×1,10). Nos níveis B e C, os alarmes falsos de área cresceram.
Com umidade constante, cada ignição queima a mesma coisa em dia seco e úmido. O tempo diário, mesmo errado, reduzia
um pouco as queimadas em meses chuvosos.

## Leitura

- **A previsão completa triplicou.** Sem nenhum dado de fogo de 2026, setembro foi de IoU 0,06–0,07 para 0,19–0,21
  nos níveis B e C. Ainda fica abaixo da referência dos pixels com foco (0,595), que conhece os focos do mês.
- **Com a quantidade certa, o mapa concentrado é o melhor.** No nível A, ele vai a 0,285. Nos níveis B e C, as
  diferenças entre mapas ficam dentro do desvio entre rodadas (0,06 a 0,10).
- **Erro de quantidade agora custa mais área.** O tempo diário freava as ignições em meses chuvosos; sem ele, uma
  contagem alta demais vira área falsa, como em 2024 e 2025.
- **A propagação deixou de ser o gargalo de setembro.** O replay com os focos observados chega a 0,644. O que falta
  é a quantidade e o lugar das ignições, como nas fases 7 a 9.

## Limites

- **Um mês de teste:** setembro de 2026 concentra a área queimada; outubro é pequeno e ruidoso.
- **κ e p0 escolhidos em 2023:** o p0 de 0,7 vem da fase 11, escolhido em 2023 depois de ela ver 2026 com as outras
  fontes de tempo. A escolha em si usou só 2023, mas a decisão de trocar a fonte de tempo veio do resultado de 2026.
- **Umidade constante é uma simplificação:** ela ignora as chuvas fortes que de fato apagam o fogo, como as de 15 a
  23 de outubro de 2023 (fase 5). A chuva efetiva do FFMC (fase 11) é um meio-termo a testar.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:forecast --args="--moisture=constant"
```

O relatório e os mapas ficam em `pyrosim-app/results/previsao-constante/`. A rodada leva cerca de 10 minutos com o
cache cheio. Sem a opção, o `forecast` repete as fases 7 e 8.
