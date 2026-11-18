# Fase 5 — Calibração, tempo variável e ignições

Calibrar a propagação em Careiro (AM) contra área queimada observada, com vento e umidade variando dia a dia, e
medir onde ocorrem novos focos. A busca final usa agosto a novembro de 2023. A avaliação temporal usa setembro e
outubro de 2026.

## Dados novos

| Dado | Fonte | Observação |
|---|---|---|
| Área queimada | INPE AQ1km, Coleção 2 (MODIS), mensal | GeoTIFF de 0,01° (~1,1 km), 1 = queimado; vai até out/2026 |
| Focos 2026 | INPE BDQueimadas, mensal | em 2026 os arquivos vêm em CSV direto, não em ZIP |
| Tempo diário | Open-Meteo (ERA5) | vento, umidade relativa, temperatura e chuva |

As cicatrizes de 30 m do INPE (AQ30m) só cobrem o Cerrado (paths Landsat 217 a 230): nada perto de Careiro.

## O ano de 2026

| Mês | Focos VIIRS a até 150 km de Manaus | Na grade de Careiro | Maior aglomerado |
|---|---|---|---|
| out/2023 | 13.351 | 659 | Careiro (625) |
| ago/2026 | 5.883 | 5 | Manacapuru (713) |
| set/2026 | 19.876 | 608 | Manaquiri (1.467) |
| out/2026 | 19.834 | 195 | Careiro da Várzea (1.351) |

Área queimada real (AQ1km) na grade de Careiro:

| Mês | Área queimada | Fração da grade | Focos VIIRS em pixel queimado |
|---|---|---|---|
| out/2023 | 4.529 ha | 19,2% | 374 de 659 (57%) |
| set/2026 | 7.808 ha | 33,1% | 579 de 608 (95%) |

O replay da fase 4 simulou 11.740 ha em outubro de 2023: 2,6 vezes o real. Com pixel de 1 km, o AQ1km marca o
quilômetro inteiro mesmo quando só parte queimou, então a comparação também é feita no padrão espacial a 1 km.

## Quadro

| # | Tarefa | Status |
|---|---|---|
| 1 | Dados: focos 2026 (CSV), área queimada AQ1km, tempo diário ERA5 | feito |
| 2 | Motor: tempo variável (`setWeather`) e fator de umidade no `Weather`, na CPU e na GPU | feito |
| 3 | Umidade do combustível a partir da umidade do ar, temperatura e chuva | feito |
| 4 | Calibração em 2023: busca de parâmetros contra o AQ1km | feita |
| 5 | Avaliação em 2026 com os parâmetros de 2023 | feita |
| 6 | Modelo espacial de focos treinado em 2023 e testado em 2026 | feita |

## O tempo explica a linha do tempo dos focos (tarefa 1)

ERA5 diário em Careiro (temperatura máxima, umidade relativa mínima, chuva):

| Período em out/2023 | Umidade mínima | Chuva | Focos VIIRS na grade |
|---|---|---|---|
| 1 a 13/10 | 28–37% | 0 mm | 617 |
| 14 a 26/10 | até 71% | 11, 9, 10 e 6 mm em 15, 18, 22 e 23/10 | 10 |
| 27 a 29/10 | 30–36% | 0 mm | 30 |

Setembro de 2026 tem a mesma temperatura (máxima média de 35,6 °C) e umidade (mínima média de 42%), com 70 mm de
chuva espalhados em 5 dias de 5 mm ou mais (9 a 11, 16 e 28/09).

## Umidade do combustível (tarefa 3)

`FuelMoistureModel`: umidade de equilíbrio (EMC) de Simard (1968), a do NFDRS, na hora mais quente do dia
(temperatura máxima, umidade mínima), dividida por uma EMC de referência. A chuva molha na hora (fator de pelo menos
1 + chuva/5 mm), com atraso de secagem configurável. No exemplo inicial, com atraso de 2 dias e referência de 8,1%
(33 °C, 45%), outubro de 2023 deu fatores de 0,67–0,81 de 1 a 11/10, 1,4–3,1 de 15 a 26/10 e 0,97–1,16 de 27 a
31/10. A referência é parâmetro da calibração. [Open-Meteo, arquivo meteorológico](https://open-meteo.com/en/docs/historical-weather-api)

## Calibração e avaliação temporal

O replay acende os focos VIIRS observados a cada dia e aplica o vento diário e o fator de umidade do combustível.
A busca avalia 60 combinações de `p0`, EMC de referência e passos por dia. Um pixel do AQ1km é considerado
queimado na simulação quando pelo menos 20% das células de 30 m do recorte estão queimadas. O IoU mede a área
de interseção dividida pela união, em pixels. As áreas em hectares são calculadas na grade de 30 m. [INPE AQ1km](https://data.inpe.br/queimadas/aq1km/)

Na primeira rodada, o ajuste em outubro de 2023 atingiu IoU 0,429 e caiu para 0,191 em setembro de 2026. Alterar o
atraso de secagem de 2 para 0,5 dia elevou esses valores para 0,448 e 0,294. Setembro de 2026 participou desse
diagnóstico exploratório. A busca final manteve o atraso em 0,5 dia e escolheu os demais parâmetros pela média
dos quatro meses de 2023, antes de avaliar setembro e outubro de 2026.

Melhor combinação na busca final: `p0=0,6`, EMC de referência `12%` e `6` passos por dia. IoU médio de `0,275`
no treino.

| Mês de avaliação | Focos VIIRS | Área observada | Área simulada | IoU calibrado | IoU só pelos focos | IoU com parâmetros da fase 4 |
|---|---:|---:|---:|---:|---:|---:|
| Set/2026 | 608 | 7.808 ha | 1.741 ha | 0,412 | 0,595 | 0,538 |
| Out/2026 | 195 | 2.274 ha | 223 ha | 0,095 | 0,267 | 0,167 |

A referência de focos marca todo pixel do AQ1km que contém ao menos uma detecção VIIRS. A referência da fase 4
usa os parâmetros de propagação daquela fase, umidade fixa e vento diário deste cenário. O ajuste espacial
subestimou a área queimada em ambos os meses e ficou abaixo das duas referências em IoU. A avaliação usa
focos observados como entrada do replay.

## Modelo espacial de focos

O modelo usa classe de cobertura do solo e proximidade da borda entre floresta e outra vegetação. Ele aprende
o número de focos por célula em cada categoria com os dados de agosto a novembro de 2023. A avaliação de 2026
compara a nota dos locais de detecção à nota de todas as células da grade. O lift mede a concentração de focos
nos 20% de células mais bem classificadas. Empates recebem peso proporcional ao número de células no grupo.
O alvo é a posição registrada pelo VIIRS, que detecta fogo ativo. A avaliação mede localização espacial de
detecções. [NASA FIRMS VIIRS](https://firms.modaps.eosdis.nasa.gov/content/descriptions/FIRMS_VIIRS_Firehotspots.html)

O treino usou 998 detecções de 2023. A avaliação usou 803 detecções de 2026, das quais 608 em setembro e 195 em
outubro.

| Modelo avaliado em 2026 | AUC | Lift no topo de 20% |
|---|---:|---:|
| Classe de cobertura e borda | 0,481 | 1,01 |
| Classe de cobertura | 0,577 | 1,22 |
| Acaso | 0,500 | 1,00 |

Adicionar a borda reduziu o desempenho no teste temporal porque a distribuição dos focos entre as categorias
mudou de 2023 para 2026. O multiplicador é a fatia dos focos dividida pela fatia das células. Acima de 1 indica
mais focos do que a área da categoria explicaria.

| Categoria | Células | Focos 2023 | Focos 2026 |
|---|---:|---:|---:|
| Floresta, interior | 22,3% | 21,2% (×0,95) | 37,0% (×1,66) |
| Floresta, borda | 47,2% | 53,1% (×1,13) | 47,7% (×1,01) |
| Pasto, borda | 24,3% | 23,3% (×0,96) | 13,0% (×0,53) |
| Pasto, interior | 5,0% | 2,2% (×0,44) | 2,2% (×0,45) |

Em 2023, a borda da floresta concentrou mais focos. Em 2026, o interior da floresta concentrou mais focos, mas o
modelo o deixou atrás da borda do pasto (taxa 0,00365 contra 0,00367). As categorias raras que a suavização pôs
no topo somam cerca de 0,1% das células e quase não alteram a AUC. Duas hipóteses ainda não foram testadas:
áreas desmatadas depois de 2021 que o WorldCover ainda mostra como floresta, e o pixel de 375 m do VIIRS, maior
que a célula de 30 m usada para classificar o foco. O mapa exportado representa a variante com borda e marca em
ciano as detecções de 2026. Elas se concentram no terço norte da grade, o que indica um sinal espacial mais forte
que a classe de cobertura.

## Como reproduzir

No PowerShell, na raiz do repositório, execute a busca multimensal e a avaliação espacial.

```powershell
.\gradlew.bat :pyrosim-app:calibrate '--args=--lag=0.5 --train=2023-08,2023-09,2023-10,2023-11 --test=2026-09,2026-10 --output=results/calibracao-multimes'
.\gradlew.bat :pyrosim-app:ignition
```

Resultados em `pyrosim-app/results/calibracao-multimes/calibracao.txt` e `pyrosim-app/results/ignicao/`.
O comando `:pyrosim-app:calibrationDiagnostics` compara combinações em outubro de 2023 e setembro de 2026
para diagnóstico. A busca final usa apenas os meses passados em `--train` para escolher a combinação.
