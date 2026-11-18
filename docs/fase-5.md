# Fase 5 — Calibração, tempo variável e ignições

Calibrar o modelo contra área queimada real, com vento e umidade variando dia a dia e as ignições novas como parte
do modelo. **Calibração com Careiro, outubro de 2023; teste com Careiro, setembro de 2026**: mesmo terreno, outro
ano, dado que o ajuste nunca viu.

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
| 4 | Calibração em 2023: busca de parâmetros contra o AQ1km | |
| 5 | Validação em 2026 com os parâmetros de 2023 | |
| 6 | Modelo de ignição: onde surgem focos novos, treinado em 2023 e testado em 2026 | |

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
1 + chuva/5 mm) e o combustível seca com atraso de 2 dias. Com referência de 8,1% (33 °C, 45%), outubro de 2023 dá:
fator 0,67–0,81 de 1 a 11/10 (seco), 1,4–3,1 de 15 a 26/10 (chuvas) e 0,97–1,16 de 27 a 31/10. A referência é
parâmetro da calibração.
