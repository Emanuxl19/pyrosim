# Fase 14 — Quantas ignições: a série longa do AQUA

Desde a fase 7, o gargalo da previsão é a quantidade de ignições. O nível B conta os focos por dia seco e por dia
úmido de 2023, e o nível C usa a perda de floresta. Em setembro de 2024, o nível B esperava 52 ignições (16 dias
secos) e Careiro teve 7 focos VIIRS: a área simulada foi 10 vezes a observada. A fase 10 mostrou que o fator de
umidade médio da região explica 44% da variação do total de focos da região entre anos. Esta fase testa se o tempo
também prevê os focos de Careiro, numa série de 23 anos.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `SeasonTable`: focos diários por ano, regressão de Poisson deixando anos de fora e média móvel, com testes | feito |
| 2 | `LocalCounts` e `LocalCountRun`: focos do AQUA na grade de Careiro, de 2004 a 2026, contra cinco variáveis de tempo | feito |
| 3 | Nível D no `ForecastRun`: a contagem prevista pelo modelo escolhido, convertida para o VIIRS | feito |

## A série do AQUA em Careiro

No projeto, os focos VIIRS comparáveis entre anos (NPP e NOAA-20) só cobrem 2022 a 2026: cinco estações, pouco para
treinar um modelo. O AQUA, o satélite de referência do INPE, tem a mesma série desde 2003. Ele vê bem menos focos que o
VIIRS, mas no mesmo lugar e com o mesmo sensor em todos os anos.

Focos do AQUA na grade de Careiro (15,36 km), de agosto a outubro:

| Ano | Focos |
|---|---:|
| 2015 | 85 |
| **2023** | **82** |
| 2026 | 56 |
| 2018 | 29 |
| 2012 | 23 |
| mediana de 2004 a 2026 | 8 |
| 2024 | 6 |
| 2025 | 5 |

2023, o ano em que o nível B e o κ foram calibrados, é o segundo de mais fogo em 23 anos. Em 20 dos 23 anos, Careiro
teve 29 focos do AQUA ou menos. Em ago-out/2023, foram 977 focos VIIRS (NPP e NOAA-20) para 82 do AQUA, 11,9 por
foco: essa é a conversão do nível D.

## Que variável de tempo prevê a contagem

A regressão de Poisson dos focos diários do AQUA em Careiro usa 22 anos de treino (2.024 dias), com uma variável de
cada vez, todas tiradas do ERA5. A validação deixa um ano inteiro de fora, e 2026 fica sempre de fora. O ganho é o
mesmo da fase 9: o log do total da estação, comparado com a média dos outros anos. O erro dos meses é a média de
|log(1 + previsto) − log(1 + observado)| em setembro e outubro.

| Variável | Ganho no total | Spearman dos anos | Erro nos meses | Set/2024 (obs. 1) | Set/2026 (obs. 42) | Out/2026 (obs. 8) |
|---|---:|---:|---:|---:|---:|---:|
| Só intercepto | −0,33 | −1,00 | 1,01 | 5,5 | 5,4 | 5,5 |
| **Fator de umidade regional (fase 10)** | **+0,17** | +0,40 | **0,77** | 10,4 | 8,6 | 7,6 |
| Fator regional, média de 30 dias | −0,08 | +0,28 | 0,93 | 13,5 | 15,2 | 9,7 |
| Déficit hídrico regional | +0,03 | +0,21 | 0,95 | 13,2 | 16,3 | 32,3 |
| Fator de umidade em Careiro | +0,10 | +0,41 | 0,80 | 12,8 | 5,7 | 3,5 |
| Dia seco em Careiro (o corte do nível B) | +0,02 | +0,40 | 0,84 | 10,4 | 4,5 | 3,3 |

O fator regional é a média dos 5 pontos do ERA5 da fase 10. No só intercepto, o Spearman de −1 é efeito da validação:
tirar um ano de muito fogo baixa a média dos outros, e a previsão desse ano fica menor justamente quando ele é grande.
A média de 30 dias entrou depois de olhar 2024 e 2026 (agosto de 2026 foi mais seco que agosto de 2024) e perdeu do
fator do dia.

O fator regional foi o escolhido para o nível D, pelo ganho no total. Ele vence, mas explica só 17% da variação de
Careiro, contra 44% da região na fase 10. Nenhuma variável separa setembro de 2026 de setembro de 2024: a maior razão
prevista entre os dois é 1,2 (déficit), e a observada é 42. A região estava até mais seca em setembro de 2024 (fator
1,06 contra 1,15). Os anos de seca 2020 e 2024 tiveram poucos focos em Careiro (8 e 6).

## Nível D na previsão

O nível D troca só a contagem. Em cada dia do mês, usa os focos do AQUA previstos pelo fator regional, com o modelo
ajustado sem o ano do mês (e sempre sem 2026), vezes 11,9. Os mapas, o κ de cada mapa e a propagação não mudam, e as
linhas A, B e C dos relatórios saíram idênticas às dos relatórios anteriores nos três modos.

### A contagem

Focos VIIRS esperados no mês. As contagens dos níveis B, C e D não dependem do modo de propagação (para B e C, são as
ignições do modo diário divididas pelo κ de 0,5):

| Mês | Observado | B: dias secos de 2023 | C: perda de floresta | D: fator regional, série do AQUA |
|---|---:|---:|---:|---:|
| set/2026 | 374 | 140 | 134 | 103 |
| out/2026 | 132 | 114 | 156 | 91 |
| set/2024 | 6 | 260 | 78 | 124 |
| out/2024 | 19 | 214 | 90 | 70 |
| set/2025 | 24 | 140 | 102 | 53 |
| out/2025 | 12 | 104 | 120 | 21 |
| Erro médio do log | | 1,87 | 1,51 | **1,22** |

O D erra menos porque a série longa mostra que Careiro costuma ter pouco fogo. Ainda assim, subestima setembro de 2026
(103 contra 374) e superestima setembro de 2024 (124 contra 6). O C dos meses de 2024 e 2025 está dentro da amostra,
porque o modelo de perda foi treinado nas estações de 2023 a 2025.

### A área em setembro de 2026

IoU médio de 10 rodadas, com o melhor mapa de cada nível:

| Modo de propagação | B | C | D |
|---|---:|---:|---:|
| Tempo diário | 0,067 | 0,070 | 0,059 |
| Umidade constante | **0,210** | 0,188 | 0,202 |
| Chuva efetiva | 0,130 | 0,125 | 0,134 |

O desvio entre rodadas fica entre 0,03 e 0,10, então as diferenças entre B e D, de no máximo 0,008, estão dentro do
ruído. Em outubro de 2026, nenhum nível passa de IoU 0,05.

![nível D, chuva efetiva](img/careiro-previsao-nivel-D-2026-09.png)

Frequência de queima nas 10 rodadas do nível D com a persistência concentrada e chuva efetiva (IoU 0,134). Em ciano,
o contorno da área queimada do AQ1km.

### A área nos meses calmos

Razão entre a área simulada e a observada, com o mapa de persistência de 2023:

| Mês (área observada) | Modo | B | C | D |
|---|---|---:|---:|---:|
| set/2024 (310 ha) | diário | ×15,1 | ×5,2 | ×9,8 |
| | constante | ×12,5 | ×4,9 | ×7,2 |
| | chuva efetiva | ×10,5 | ×2,8 | ×4,9 |
| out/2024 (370 ha) | diário | ×3,9 | ×1,3 | ×1,1 |
| | constante | ×9,4 | ×4,5 | ×2,9 |
| | chuva efetiva | ×2,8 | ×0,84 | ×0,60 |
| set/2025 (493 ha) | diário | ×0,75 | ×0,62 | ×0,32 |
| | constante | ×4,7 | ×3,1 | ×1,8 |
| | chuva efetiva | ×0,45 | ×0,53 | ×0,38 |
| out/2025 (nada queimado, área em ha) | diário | 82 | 93 | 21 |
| | constante | 1.607 | 1.671 | 277 |
| | chuva efetiva | 41 | 61 | 17 |

O D tem área menor que o B nas 12 combinações de mês e modo. Em setembro de 2025, nos modos diário e chuva efetiva,
ele fica abaixo da área observada, como o B e o C.

## Leitura

- **O tempo explica pouco da quantidade de fogo num lugar de 15 km.** Na região, o fator de umidade explica 44% da
  variação entre anos; em Careiro, 17%. Setembro de 2024 foi seco e quase não teve fogo, e setembro de 2026 foi
  menos seco e teve muito.
- **O ganho do nível D vem sobretudo da escala.** O B foi calibrado em 2023, um ano extremo, e espera fogo demais nos
  anos comuns. A série longa corrige isso: o erro da contagem cai de 1,87 para 1,22 no log.
- **O D corta os alarmes falsos sem perder setembro de 2026.** A área dos meses calmos cai em todos os modos, e o IoU
  de setembro de 2026 fica dentro do ruído do B.
- **Umidade constante com o nível D é o melhor compromisso até agora.** Setembro de 2026 fica em 0,202, perto dos
  0,210 do B, e os alarmes falsos caem para ×7,2, ×2,9 e ×1,8 (eram ×12,5, ×9,4 e ×4,7). A chuva efetiva com o D dá
  os menores alarmes falsos, mas setembro de 2026 fica em 0,134.

## Limites

- **Tempo conhecido:** o D usa o tempo do ERA5 do próprio mês, como o B. Numa previsão de verdade, ele viria de uma
  previsão do tempo, com erro.
- **Conversão de um ano só:** os 11,9 focos VIIRS por foco do AQUA foram medidos em 2023. Nos outros anos, a razão em
  Careiro foi 2,5 (2022), 5,2 (2024), 10,0 (2025) e 9,1 (2026).
- **Três anos grandes em 23:** 2015, 2023 e 2026 decidem boa parte do ajuste.
- **Validação com o futuro:** para prever 2024, o modelo treina com 2025, o que uma previsão de verdade não teria.
- **Uma variável de cada vez:** os modelos não combinam variáveis. A fase 10 mostrou que o déficit não acrescenta ao
  fator na região.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:localcount
.\gradlew.bat :pyrosim-app:forecast --args="--moisture=constant"
```

O `localcount` leva menos de um minuto (17 s com o cache cheio), e o relatório fica em `pyrosim-app/results/contagem-local/`. Na primeira
execução, ele baixa o tempo diário de Careiro de 2003 a 2026. O `forecast` leva de 11 a 17 minutos em cada modo
(`daily`, `constant` ou `effective`) e escreve o nível D no mesmo relatório das fases 12 e 13.
