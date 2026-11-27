# Fase 10 — Seca acumulada: o déficit hídrico ajuda?

A fase 9 levantou uma hipótese: o modelo de umidade da simulação reage à umidade do ar do dia, não guarda a seca de
meses e por isso viu só 4 dias secos em setembro de 2026, um dos períodos mais secos da série. Esta fase testa essa
hipótese de dois jeitos. Primeiro, se o déficit hídrico acumulado explica os focos diários. Depois, se um termo de
seca no modelo de umidade melhora o replay de Careiro.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `WaterDeficit` (déficit diário) e escala de seca opcional no `FuelMoistureModel` | feito |
| 2 | Déficit de Careiro desde janeiro no `MonthScenario`; focos AQUA por dia e pontos do ERA5 na `RegionalCounts` | feito |
| 3 | `DroughtRun`: focos diários de 2004 a 2026 (parte A) e replay com seca, calibrado em 2023 (parte B) | feito |

## O déficit hídrico

É a versão diária do MCWD (*maximum cumulative water deficit*, Aragão et al., 2007), a medida de seca mais usada
nos estudos de fogo na Amazônia. A evapotranspiração é fixa em 100 mm por mês, o valor típico da floresta:

```
D[d] = max(0, D[d − 1] + 3,29 mm − chuva[d])
```

Sem chuva, o déficit cresce 3,29 mm por dia. Uma chuva maior que o déficit acumulado enche o solo e o zera. Na
estação chuvosa ele fica em zero, e por isso a conta começa em 1º de janeiro, com o déficit em zero.

Exemplo do teste: três dias secos (déficit 9,9 mm), um dia com 5 mm (13,1 − 5 = 8,1 mm) e um dia com 50 mm (zera).

No modelo de umidade, o termo de seca multiplica o fator do dia por `exp(−D / escala)`. Com escala de 200 mm, um
déficit de 100 mm multiplica o fator por 0,61, e um de 300 mm, por 0,22: o combustível fica mais seco do que a
umidade do ar do dia indica. Com escala infinita, que é o padrão, o modelo fica idêntico ao das fases 5 a 9.

## Parte A: focos diários da região

Os focos do AQUA (satélite de referência) em cada dia de agosto a outubro, de 2004 a 2026, na região da fase 8,
contra duas variáveis do mesmo dia, médias dos 5 pontos do ERA5:

- o **fator de umidade do dia** da fase 5 (EMC de referência 12%, chuva 5 mm, atraso 0,5 dia);
- o **déficit hídrico**, acumulado continuamente desde 2003.

A regressão é de Poisson nos focos diários (2.024 dias de treino). A validação deixa um ano inteiro de fora. O
total previsto do ano é a soma dos dias e é comparado pelo mesmo ganho sobre a média da fase 9.

| Modelo | Ganho no total do ano | Spearman dos dias | Erro na fração do mês | 2026 previsto (2.613) | 2026 por mês, ago/set/out |
|---|---:|---:|---:|---:|---|
| Só intercepto | −0,04 | — | 0,111 | 1.527 | 0,34 / 0,33 / 0,34 |
| **Fator de umidade do dia** | **+0,44** | **+0,44** | 0,121 | 2.102 | 0,37 / 0,32 / 0,31 |
| Déficit hídrico | +0,24 | +0,16 | 0,107 | 2.618 | 0,23 / 0,33 / 0,44 |
| Déficit + fator | +0,37 | +0,43 | 0,118 | 2.504 | 0,33 / 0,32 / 0,35 |

O observado em 2026 foi 0,11 / 0,46 / 0,43.

A tabela anual do relatório mostra o déficit médio de cada mês. Os quatro anos de mais fogo tiveram déficit alto em
setembro: 2023 (203 mm), 2026 (202 mm), 2015 (157 mm) e 2009 (130 mm). Mas 2020 e 2024 tiveram déficit parecido
(169 e 172 mm) e cerca de 1.700 focos, perto da média. Os anos de déficit baixo, como 2004 (3 mm), 2013 (9 mm) e 2021
(34 mm), tiveram de cerca de 1.000 a 1.400 focos.

## Parte B: seca no replay de Careiro

O replay da fase 5 acende os focos observados e propaga com o tempo diário. O termo de seca usa o déficit de Careiro
(ERA5 no centro da grade). Em ago-nov/2023, o déficit médio foi de 99, 186, 257 e 299 mm. Em setembro e outubro de
2026, foi de 133 e 137 mm.

O p0 e a escala foram escolhidos juntos em ago-nov/2023, pelo IoU médio:

| p0 | Sem seca | 800 mm | 400 mm | 200 mm | 100 mm |
|---:|---:|---:|---:|---:|---:|
| 0,3 | 0,000 | 0,000 | 0,006 | 0,012 | 0,023 |
| 0,4 | 0,060 | 0,108 | 0,125 | 0,171 | 0,190 |
| **0,6** | **0,275** | 0,261 | 0,181 | 0,122 | 0,111 |
| 0,8 | 0,185 | 0,146 | 0,122 | 0,103 | 0,101 |

A escolha foi p0 0,6 e sem seca, a mesma da fase 5. No teste de 2026, o IoU fica em 0,412 em setembro e 0,095 em
outubro.

A primeira rodada fixou o p0 em 0,6 e variou só a escala, e 2026 melhorou muito com a seca. A busca conjunta foi
feita depois de ver isso. A tabela de diagnóstico abaixo também olha 2026 e não escolhe nada:

| p0 0,6 | Set/2026: IoU | Set/2026: área | Out/2026: IoU | Out/2026: área |
|---|---:|---:|---:|---:|
| Sem seca | 0,412 | ×0,22 | 0,095 | ×0,10 |
| 800 mm | 0,486 | ×0,32 | 0,179 | ×0,30 |
| 400 mm | 0,600 | ×0,44 | 0,226 | ×0,36 |
| 200 mm | 0,590 | ×0,58 | 0,234 | ×0,94 |
| 100 mm | 0,525 | ×1,29 | 0,176 | ×2,81 |

## Leitura

- **A hipótese da fase 9 não se confirmou.** Na média da região, o fator de umidade do dia explica 44% do erro do
  total anual, mais que o déficit (24%) e mais que a chuva de agosto a outubro da fase 9 (38%). Ele vem da umidade
  mínima do ar, que já fica mais baixa nos anos de seca. O que falhou na fase 7 foi o corte binário "dia seco =
  fator até 1", aplicado a um ponto só. A falta de memória não era o problema.
- **O déficit não acrescenta nada ao fator.** Juntos, os dois ganham 37%, menos que o fator sozinho, porque
  carregam quase a mesma informação. O déficit acertou o total de 2026 (2.618 contra 2.613), mas num ano só.
- **A época do fogo continua sem explicação.** Nenhum modelo reduz o erro na fração de cada mês, que fica em torno
  de 0,11, nem reproduz o pico de setembro de 2026.
- **No replay, a seca não passa na calibração.** Em 2023, ela piora o IoU com qualquer p0 bom. A melhora em 2026 não
  vem da seca, porque Careiro teve menos déficit em 2026 do que em 2023. Vem de espalhar mais o fogo num ano em que
  o modelo da fase 5 já espalhava pouco (área ×0,22). É o mesmo problema de transferência entre anos da fase 5.

## Limites

- **Evapotranspiração fixa:** 100 mm por mês é o valor típico; na estação seca e quente ela é maior.
- **Um ponto para Careiro:** o déficit do replay vem do ERA5 no centro da grade, com células de ~25 km.
- **Um parâmetro de cada vez:** a busca conjunta variou o p0 e a escala, mas deixou fixos a EMC de referência e os
  passos por dia.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:drought
```

Usa o cache das fases 8 e 9 (focos de referência e chuva diária dos 5 pontos). A primeira execução baixa o tempo
diário de Careiro desde janeiro para cada mês do replay. O relatório fica em `pyrosim-app/results/seca/`.
