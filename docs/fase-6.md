# Fase 6 — Onde o fogo começa: persistência espacial dos focos

Na fase 5, o modelo de focos por classe de cobertura e borda ficou perto do acaso em 2026, com AUC de 0,577 só
com a classe e de 0,481 com a borda. Esta fase testa uma hipótese mais simples: o fogo volta aonde já queimou.
O desmatamento avança em frentes, e o pasto é queimado de novo a cada seca. A nota de cada célula é a densidade
dos focos VIIRS de um período passado. Nenhum dado de 2026 entra na escolha do modelo.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | Avaliação com nota contínua por célula (AUC e lift com empates), compartilhada com o modelo por classe | feito |
| 2 | Densidade de focos com núcleo gaussiano separável, com margem para os focos de fora da grade | feito |
| 3 | Experimento em Careiro: desvio escolhido em 2024 e teste em setembro e outubro de 2026 | feito |

## Densidade de focos

Cada foco soma uma gaussiana 2D centrada na sua célula. Numa grade sem bordas, cada gaussiana soma 1:

```
D(x, y) = Σ_focos G(x − x_f) · G(y − y_f)
G(d)    = exp(−d² / 2σ²) / Z,   Z = Σ_{|d| ≤ 8σ} exp(−d² / 2σ²)
```

A gaussiana 2D é o produto de duas gaussianas 1D. Por isso, a conta é feita em duas passadas: primeiro nas
linhas e depois nas colunas. O desvio `σ` é dado em metros e convertido para células de 30 m. Ele também
absorve a imprecisão do VIIRS, cujo pixel de 375 m tem mais de 12 vezes o lado da célula.

Perto da borda, a densidade perderia os focos que caem logo fora da grade. A conta usa uma grade com margem de
480 células (14,4 km) de cada lado. Ela tem o mesmo centro e a mesma célula, então a célula `(x, y)` da grade é
a `(x + 480, y + 480)` da grade com margem. Depois, a densidade é recortada. Os 998 focos de ago-nov/2023 na
grade são os mesmos da fase 5, o que confirma o alinhamento.

## Avaliação com nota contínua

A AUC e o lift dos 20% da fase 5 passam a aceitar qualquer nota por célula. Cada foco de teste conta as células
de nota menor e metade das células de nota igual, inclusive a sua. Quando o corte dos 20% atravessa um grupo de
células empatadas, o foco recebe a fração do grupo que está acima do corte. O modelo por classe usa o mesmo
código, com a taxa da categoria como nota. O resultado da fase 5 se repete: AUC 0,577 e lift 1,22.

Exemplo do teste `notaContinuaPorCelulaTambemEhAvaliada`: notas `{0,1; 0,2; 0,3; 0,4}` e foco na última célula.
Há 3 células abaixo, e a do foco conta pela metade, então AUC = (3 + 0,5) / 4 = 0,875. O topo de 20% equivale a
0,8 célula, toda dentro da célula do foco. O lift é 0,8 / 0,2 = 4.

O lift máximo é 5, quando todos os focos caem nos 20% de células de nota mais alta. Um lift de 3,95 significa que
79% dos focos caíram nesses 20%.

## Protocolo

Os focos usados são os VIIRS da grade de Careiro:

| Período | Focos | Uso |
|---|---:|---|
| ago-nov/2023 | 998 | densidade e treino do modelo por classe |
| ago-nov/2024 | 59 | validação: escolhe o desvio |
| ago-nov/2025 | 70 | densidade do ano anterior |
| ago/2026 | 5 | densidade do mês anterior a setembro |
| set/2026 | 608 | teste |
| out/2026 | 195 | teste |

O desvio é escolhido pela AUC em 2024, sem olhar 2026, com dois critérios:

- **Um ano de distância:** a densidade de ago-nov/2023 contra os focos de ago-nov/2024.
- **Um mês de distância:** a densidade de cada mês de 2024 contra o mês seguinte (agosto prevê setembro, e assim
  até novembro).

| Desvio | 2023 → 2024 | Mês anterior (set-nov/2024) |
|---:|---|---|
| 150 m | AUC 0,441, lift 0,42 | AUC 0,508, lift 1,11 |
| 300 m | AUC 0,438, lift 0,25 | AUC 0,576, lift 1,60 |
| 600 m | AUC 0,455, lift 0,25 | AUC 0,577, lift 1,60 |
| 1.200 m | AUC 0,508, lift 0,17 | AUC 0,581, lift 1,89 |
| **2.400 m** | **AUC 0,555, lift 0,42** | AUC 0,580, lift 2,08 |
| **4.800 m** | AUC 0,494, lift 0,25 | **AUC 0,621, lift 2,36** |

Em 2024, o modelo por classe ficou em AUC 0,485 e lift 0,95. Foram escolhidos 2.400 m para um ano de distância
e 4.800 m para um mês. Com só 59 focos, essa escolha é frágil. A seção de sensibilidade mostra o quanto o
resultado depende dela.

## Teste em 2026

| Nota (escolhida antes do teste) | AUC set | AUC out | AUC juntos | Lift set | Lift out | Lift juntos |
|---|---:|---:|---:|---:|---:|---:|
| Classe de cobertura (focos de 2023) | 0,578 | 0,573 | 0,577 | 1,22 | 1,21 | 1,22 |
| Persistência de ago-nov/2023 | **0,858** | 0,475 | **0,765** | **3,95** | 0,77 | **3,18** |
| Persistência de ago-nov/2025 | 0,710 | 0,553 | 0,672 | 1,99 | 1,28 | 1,82 |
| Persistência de ago-nov/2023 a 2025 | 0,846 | 0,475 | 0,756 | 3,74 | 0,95 | 3,06 |
| Persistência do mês anterior | 0,332 | 0,509 | 0,375 | 0,34 | 1,64 | 0,65 |

"Juntos" é a média por foco dos dois meses. Para uma nota única, ela é igual a avaliar os 803 focos de uma vez.

### Sensibilidade ao desvio (diagnóstico)

Esta tabela olha 2026 e não escolhe nada. Ela mostra se a conclusão dependeu do desvio escolhido com os 59 focos
de 2024.

| Persistência de 2023 | AUC set | AUC out | AUC juntos | Lift juntos |
|---:|---:|---:|---:|---:|
| 150 m | 0,725 | 0,573 | 0,688 | 2,12 |
| 300 m | 0,746 | 0,567 | 0,702 | 2,35 |
| 600 m | 0,790 | 0,555 | 0,733 | 2,71 |
| 1.200 m | 0,843 | 0,534 | 0,768 | 3,01 |
| 2.400 m | 0,858 | 0,475 | 0,765 | 3,18 |
| 4.800 m | 0,736 | 0,330 | 0,638 | 1,69 |

Com qualquer desvio, a persistência de 2023 supera a classe de cobertura em setembro e no conjunto dos dois
meses. Em outubro, nenhum desvio supera a classe.

## Leitura

![densidade de 2023 com os focos de 2026](img/careiro-persistencia-2023.png)

Densidade de ago-nov/2023 (2.400 m), do escuro ao laranja, com norte para cima. Ciano: focos de setembro de
2026. Magenta: focos de outubro de 2026.

- **Setembro de 2026 queimou onde 2023 queimou.** A maior parte dos focos caiu na mancha do norte da grade, e
  79% deles ficaram nos 20% de células com maior densidade de 2023.
- **Outubro de 2026 foi para áreas novas.** Os focos se concentraram num aglomerado no sul, na borda oeste e no
  topo da grade, fora da mancha de 2023. A persistência ficou abaixo do acaso nesse mês.
- **O ano mais recente não é o melhor.** Na grade, 2024 e 2025 tiveram poucos focos (59 e 70). A densidade de
  2025 indica menos que a de 2023, e somar 2023 a 2025 dá praticamente o resultado de 2023 sozinho. O que pesa é
  o último ano de fogo grande, e não o ano anterior.
- **O mês anterior falha quando o fogo começa.** Agosto de 2026 teve 5 focos, e uma densidade feita com eles
  piorou setembro. De setembro para outubro, a AUC ficou em 0,509, com lift de 1,64.

A persistência responde onde o fogo recorrente volta. Ela não antecipa frentes novas, como as de outubro de 2026.

## Limites

- **Duas secas grandes:** as conclusões vêm da comparação entre 2023 e 2026, numa única grade de 15 km.
- **Validação com poucos focos:** os 59 focos de 2024 escolheram o desvio. A tabela de sensibilidade mostra que
  a ordem entre os modelos não muda com o desvio.
- **Detecções, e não incêndios:** o alvo são detecções VIIRS de fogo ativo. Um incêndio grande gera muitas
  detecções e pesa mais que vários pequenos.
- **Composição de satélites:** em out/2023, os arquivos do INPE não trazem o NOAA-21. Em set/2025 e set/2026,
  ele responde por cerca de um terço das detecções VIIRS do Brasil. A ordenação das células não depende da
  escala da densidade, mas a contagem de focos de anos diferentes não é comparável.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:persistence
```

O relatório e o mapa ficam em `pyrosim-app/results/persistencia/`. Os CSVs mensais do INPE de 2023 a 2026 são
baixados uma vez para `~/.pyrosim/cache/inpe`. A rodada leva cerca de 1,5 minuto com o cache cheio.
