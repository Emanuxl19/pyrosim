# Fase 15 — Sem o tempo do mês: quanto do nível D sobra

O nível D da fase 14 previa os focos de Careiro com o tempo do ERA5 do próprio mês, como se a previsão do tempo fosse
perfeita. Esta fase mede quanto desse ganho sobra só com o que se sabe no último dia do mês anterior.

## Por que não uma previsão sazonal de verdade

A API sazonal do Open-Meteo só aceita datas a partir de setembro de 2025 e não informa quando cada previsão foi feita.
Sem essa data, a "previsão" de setembro de 2026 pode ter sido emitida já dentro de setembro, o que vazaria o tempo do
mês. As previsões retrospectivas do ECMWF (SEAS5) exigem uma conta no Copernicus. Por isso, a fase compara previsões
simples, feitas só com dados anteriores ao mês.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `LocalCounts`: constante, climatologia do mês e fator dos 30 dias antes, com 5 testes | feito |
| 2 | Parte nova na `LocalCountRun`, com a mesma validação da fase 14 | feito |
| 3 | Nível E no `ForecastRun`: a contagem sem o tempo do mês, igual em todos os dias | feito |

Os testes passaram por 8 mutantes. Um deles, que ajustava a persistência só com setembro, sobreviveu ao primeiro
teste, porque os dados sem ruído davam o mesmo ajuste com um mês ou com os dois. Um teste com contagens ruidosas, que
confere as equações de escore nos dois meses, passou a pegá-lo.

## As previsões

- **Constante da série longa:** a mesma taxa diária de focos de agosto a outubro em todos os anos. É o "só intercepto"
  da fase 14.
- **Climatologia do mês:** a média dos focos do mesmo mês nos outros anos.
- **Fator dos 30 dias antes:** uma regressão de Poisson dos focos de setembro e outubro contra o fator de umidade
  regional médio dos 30 dias antes do mês. Ajustada em 2004–2025: `focos = exp(4,328 − 1,633 × fator)`.

Todas deixam o ano previsto de fora, e 2026 fica sempre de fora. O erro é o da fase 14: a média de
|log(1 + previsto) − log(1 + observado)| nos setembros e outubros de 2004 a 2025.

## A contagem

Focos do AQUA em Careiro:

| Previsão | Erro, 2004–2025 | Set/2024 (obs. 1) | Out/2024 (obs. 3) | Set/2026 (obs. 42) | Out/2026 (obs. 8) |
|---|---:|---:|---:|---:|---:|
| Tempo do mês (nível D, fase 14) | **0,77** | 10,4 | 5,8 | 8,6 | 7,6 |
| Constante da série longa | 1,01 | 5,5 | 5,7 | 5,4 | 5,5 |
| Fator dos 30 dias antes | 1,09 | 10,8 | 14,6 | 16,2 | 11,5 |
| Climatologia do mês | 1,16 | 7,6 | 8,2 | 7,3 | 8,0 |

A constante entrou na comparação depois de ver as outras duas perderem dela. O número dela já estava no relatório da
fase 14 (erro 1,01), mas eu não a tinha pensado como previsão.

- **Sem o tempo do mês, o ganho do nível D some.** Nenhuma previsão feita no fim do mês anterior bate a constante.
- **O fator dos 30 dias antes acerta a direção em setembro.** Os 30 dias antes de setembro de 2026 foram os mais secos
  dos meses mostrados (fator 0,94, contra 1,23 antes de setembro de 2024), e a previsão de setembro de 2026 é a maior
  delas (16,2). Mas setembro de 2024 foi seco (1,06), e a previsão de outubro de 2024 é de 14,6, contra 3 observados.
- **A climatologia do mês erra mais que a constante.** A média é puxada pelos anos extremos (2015 e 2023), e na
  maioria dos anos Careiro tem poucos focos. Com o erro em log, prever pouco erra menos.

## Nível E na previsão

O nível E usa a previsão escolhida, a constante da série longa, convertida para o VIIRS pelos mesmos 11,9 da fase 14 e
repartida igualmente entre os dias do mês. Os mapas, o κ e a propagação não mudam, e as linhas A a D dos relatórios
saíram idênticas às da fase 14 nos três modos.

### A contagem

Focos VIIRS esperados no mês:

| Mês | Observado | B | C | D (tempo do mês) | E (sem o tempo do mês) |
|---|---:|---:|---:|---:|---:|
| set/2026 | 374 | 140 | 134 | 103 | 64 |
| out/2026 | 132 | 114 | 156 | 91 | 66 |
| set/2024 | 6 | 260 | 78 | 124 | 66 |
| out/2024 | 19 | 214 | 90 | 70 | 68 |
| set/2025 | 24 | 140 | 102 | 53 | 66 |
| out/2025 | 12 | 104 | 120 | 21 | 68 |
| Erro médio do log | | 1,87 | 1,51 | **1,22** | 1,48 |

### A área em setembro de 2026

IoU médio de 10 rodadas, com o melhor mapa de cada nível:

| Modo de propagação | B | D (tempo do mês) | E (sem o tempo do mês) |
|---|---:|---:|---:|
| Tempo diário | 0,067 | 0,059 | 0,034 |
| Umidade constante | **0,210** | 0,202 | 0,148 |
| Chuva efetiva | 0,130 | 0,134 | 0,053 |

![nível E, umidade constante](img/careiro-previsao-nivel-E-2026-09.png)

Frequência de queima nas 10 rodadas do nível E com a persistência de 2023 e umidade constante (IoU 0,148): só 13
ignições no mês. Parte do fogo cai na mancha certa, a nordeste; o resto vai para onde 2023 queimou e 2026 não. Em
ciano, o contorno da área queimada do AQ1km.

### A área nos meses calmos

Razão entre a área simulada e a observada, com o mapa de persistência de 2023:

| Mês (área observada) | Modo | B | D | E |
|---|---|---:|---:|---:|
| set/2024 (310 ha) | diário | ×15,1 | ×9,8 | ×4,1 |
| | constante | ×12,5 | ×7,2 | ×4,0 |
| | chuva efetiva | ×10,5 | ×4,9 | ×2,2 |
| out/2024 (370 ha) | diário | ×3,9 | ×1,1 | ×0,87 |
| | constante | ×9,4 | ×2,9 | ×3,8 |
| | chuva efetiva | ×2,8 | ×0,60 | ×0,82 |
| set/2025 (493 ha) | diário | ×0,75 | ×0,32 | ×0,35 |
| | constante | ×4,7 | ×1,8 | ×3,0 |
| | chuva efetiva | ×0,45 | ×0,38 | ×0,35 |
| out/2025 (nada queimado, área em ha) | diário | 82 | 21 | 45 |
| | constante | 1.607 | 277 | 1.391 |
| | chuva efetiva | 41 | 17 | 48 |

## Leitura

- **O tempo do mês vale bastante no ano de fogo grande.** Sem ele, setembro de 2026 cai de 0,202 para 0,148 com
  umidade constante, e de 0,134 para 0,053 com chuva efetiva. A contagem fixa põe só 64 focos num mês que teve 374.
- **Nos meses calmos, o tempo do mês ajuda e atrapalha.** Com umidade constante, o D tem menos área falsa que o E em
  outubro de 2024, setembro de 2025 e outubro de 2025. Em setembro de 2024, o tempo indicava fogo e o fogo não veio,
  e a contagem fixa erra menos que o D nos três modos.
- **Mesmo sem o tempo do mês, a série longa ainda vence o nível B nos meses calmos.** O E tem área menor que o B em 11
  das 12 combinações de mês calmo e modo; a exceção é outubro de 2025 com chuva efetiva (48 contra 41 ha).
- **Para uma previsão de verdade, falta a previsão do tempo.** O ganho do D depende de saber o tempo do mês, e nada
  que se sabe no fim do mês anterior o substitui. O passo natural é testar previsões sazonais com data de emissão
  conhecida.

## Limites

- **Previsões simples:** a comparação não inclui um modelo sazonal de verdade, só a constante, a climatologia e o
  fator dos 30 dias antes.
- **Métrica em log:** o erro em log favorece previsões baixas. Num ano de fogo grande, a constante erra muito
  (64 contra 374 focos), mas na maioria dos anos Careiro tem pouco fogo.
- **Propagação com o tempo do mês:** nos modos diário e chuva efetiva, a propagação ainda usa o tempo do ERA5 do mês.
  Só no modo de umidade constante o nível E fica quase sem o tempo do mês: resta o vento diário.
- **Os limites da fase 14 continuam:** a conversão AQUA → VIIRS de um ano só, três anos grandes em 23 e a validação
  que treina com anos posteriores ao previsto.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:localcount
.\gradlew.bat :pyrosim-app:forecast --args="--moisture=constant"
```

O `localcount` leva menos de um minuto (de 17 a 41 s com o cache cheio) e escreve a parte "sem o tempo do mês" no
relatório de `pyrosim-app/results/contagem-local/`. O `forecast` leva de 9 a 17 minutos em cada modo, conforme a carga
da máquina (`daily`, `constant` ou `effective`), e escreve o nível E no mesmo relatório das fases 12 a 14.
