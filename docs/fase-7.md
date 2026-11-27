# Fase 7 — Previsão da área queimada sem os focos do mês

Até a fase 6, a propagação sempre partia dos focos VIIRS observados no próprio mês, o que não é previsão. Esta
fase acende o fogo em células sorteadas de um mapa e deixa o modelo da fase 5 propagar. O resultado é comparado
com a área queimada do INPE (AQ1km) em setembro e outubro de 2026.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | Sorteador de ignições proporcional a um mapa de notas, reproduzível pela semente | feito |
| 2 | Comparação pixel a pixel com o AQ1km e AUC da ROC por soma de postos | feito |
| 3 | Previsão no `MonthScenario`: o laço diário do replay passa a aceitar células sorteadas | feito |
| 4 | Experimento em Careiro: κ escolhido em 2023, persistência concentrada (γ), níveis A e B em 2026 e anos calmos | feito |

## Sorteio das ignições

O peso de cada célula é a nota do mapa vezes a máscara de células que podem queimar (sem barreira e com
combustível). O `IgnitionSampler` guarda a soma acumulada dos pesos e sorteia `u` uniforme entre 0 e o total. A
célula escolhida é a primeira cuja soma acumulada passa de `u`, achada por busca binária.

Exemplo: pesos `{0, 1, 0, 3}` dão somas `{0, 1, 1, 4}`. Com `u` em [0, 1), sai a célula 1; com `u` em [1, 4), sai a
célula 3. As células de peso zero repetem a soma da anterior e nunca são a primeira acima de `u`. A célula 3 sai
em 3/4 das vezes.

A quantidade de ignições do dia é um número esperado `λ`, que vira inteiro por arredondamento aleatório. O
resultado é `⌊λ⌋ + 1` com probabilidade igual à parte fracionária de `λ`, e `⌊λ⌋` no resto. Com `λ = 2,3`, saem 3
ignições em 30% dos dias e 2 nos outros, com média 2,3.

## Avaliação

Cada variante roda várias vezes, com sementes diferentes de sorteio e de propagação. Cada rodada é comparada com o
AQ1km pelo IoU, como na fase 5. O conjunto de rodadas dá a frequência de queima de cada pixel de ~1 km: a fração
das rodadas em que o pixel passou do limiar de 20% de células queimadas.

A AUC da frequência mede se os pixels que queimaram de verdade receberam frequência maior que os que não
queimaram, sem depender da área total. O cálculo é pela soma de postos (Mann-Whitney): as frequências são
ordenadas, cada grupo empatado recebe o posto médio, e

```
AUC = (soma dos postos dos queimados − n₁(n₁ + 1)/2) / (n₁ · n₀)
```

com `n₁` pixels queimados e `n₀` não queimados. Exemplo do teste: notas `{0,1; 0,4; 0,4; 0,8}` com queimados na 2ª
e na 4ª. Os postos são 1; 2,5; 2,5; 4. A soma dos queimados é 6,5, e AUC = (6,5 − 3) / 4 = 0,875.

## Protocolo

A propagação usa os parâmetros escolhidos na fase 5: `p0 = 0,6`, EMC de referência de 12%, 6 passos por dia,
chuva de 5 mm e atraso de secagem de 0,5 dia. Quatro mapas de ignição são comparados:

| Mapa | Peso de cada célula |
|---|---|
| Persistência de 2023 | densidade dos focos de ago-nov/2023, núcleo de 2,4 km (fase 6) |
| Persistência concentrada | a mesma densidade, relativa à máxima, elevada a `γ = 2,3` |
| Classe de cobertura | taxa de focos de 2023 por classe (fase 5) |
| Uniforme | igual para toda célula que pode queimar |

A quantidade de ignições tem dois níveis:

- **Nível A, onde:** o dia tem em média `κ` vezes os focos VIIRS observados nele, contados só nos satélites NPP
  e NOAA-20. A quantidade vem do próprio mês, então este nível mede só o valor do mapa.
- **Nível B, previsão completa:** o dia tem em média `κ` vezes a média de focos por dia de ago-nov/2023, separada
  em dias secos e úmidos. Um dia é seco quando o fator de umidade do combustível é no máximo 1, ou seja, quando a
  EMC do dia não passa da referência de 12%. Em 2023, os 59 dias secos tiveram 13,4 focos por dia, e os 63 úmidos,
  3,3. Nenhum dado de fogo do mês previsto entra.

O `κ` (ignições por foco) é escolhido para cada mapa em ago-nov/2023, entre 0,05 e 2. O critério é a menor média
de `|ln(área simulada / área observada)|` nos quatro meses, com 3 rodadas por mês. Os quatro mapas escolheram
`κ = 0,5`. Para o mapa de persistência, essa escolha é dentro da amostra, porque o mapa vem dos mesmos focos.

Os focos contados para a quantidade, na calibração e nos dois níveis, excluem o NOAA-21. Ele não aparece nos
arquivos de 2023, quando o `κ` foi calibrado, e responde por cerca de um terço das detecções de 2026 (fase 6).
Sem a exclusão, "ignições por foco" mudaria de sentido entre os anos.

### O expoente da persistência concentrada

O `γ` foi escolhido só com 2023. Nos 20% de células de maior densidade de 2023 caíram 53% dos focos de 2023, mas
só 33% do peso de sorteio da persistência simples. A bisseção achou `γ = 2,3`, que leva o peso nesse topo a 53%.

| Fração nos 20% de células de maior densidade de 2023 | Valor |
|---|---:|
| Focos de ago-nov/2023 | 0,53 |
| Focos de set/2026 | 0,79 |
| Focos de out/2026 | 0,15 |
| Peso de sorteio: persistência simples | 0,33 |
| Peso de sorteio: persistência com `γ = 2,3` | 0,53 |
| Peso de sorteio: classe de cobertura ou uniforme | 0,20 |

A variante concentrada foi pensada depois de ver o mapa de setembro de 2026, em que a persistência simples
espalhava fogo pela grade inteira. O `γ` usa apenas os focos de 2023, mas a decisão de testá-lo não é cega em
relação a 2026.

## Resultados em 2026

Dez rodadas por variante, com sementes diferentes de sorteio e de propagação. IoU médio ± desvio entre as
rodadas, área simulada média e AUC da frequência de queima por pixel. Referências da fase 5: o replay com os
focos observados e a marcação de todo pixel com foco.

**Setembro de 2026** (608 focos VIIRS, 374 sem o NOAA-21; 4 dias secos de 30; 7.808 ha observados):

| Variante | Ignições | IoU | Área | AUC por pixel |
|---|---:|---:|---:|---:|
| Replay com os focos observados | — | 0,412 | 1.741 ha (×0,22) | — |
| Pixel com foco = queimado | — | 0,595 | 6.204 ha (×0,79) | — |
| A, persistência concentrada | 187 | **0,210 ± 0,053** | 1.875 ha (×0,24) | **0,702** |
| A, uniforme | 187 | 0,146 ± 0,045 | 2.177 ha (×0,28) | 0,539 |
| A, classe de cobertura | 187 | 0,143 ± 0,043 | 1.977 ha (×0,25) | 0,552 |
| A, persistência | 187 | 0,137 ± 0,023 | 1.944 ha (×0,25) | 0,580 |
| B, persistência concentrada | 70 | 0,067 ± 0,034 | 570 ha (×0,07) | 0,616 |
| B, persistência | 70 | 0,061 ± 0,029 | 653 ha (×0,08) | 0,595 |
| B, uniforme | 70 | 0,060 ± 0,058 | 767 ha (×0,10) | 0,547 |
| B, classe de cobertura | 70 | 0,050 ± 0,046 | 612 ha (×0,08) | 0,559 |

**Outubro de 2026** (195 focos VIIRS, 132 sem o NOAA-21; 1 dia seco de 31; 2.274 ha observados): o replay com
os focos observados deu IoU 0,095 e a marcação dos pixels com foco deu 0,267. Nenhuma variante sorteada passou de
IoU 0,011 nem de AUC 0,499.

![frequência de queima prevista em setembro de 2026](img/careiro-previsao-2026-09.png)

Frequência de queima nas 10 rodadas do nível A com a persistência concentrada, do escuro (nunca) ao laranja
(sempre). Em ciano, o contorno dos pixels que o AQ1km marcou como queimados em setembro de 2026.

### Anos calmos

O mapa de persistência simples também rodou em meses com pouco fogo na grade:

| Mês | Focos (sem NOAA-21) | Dias secos | Área observada | Nível A: ignições, área | Nível B: ignições, área |
|---|---:|---:|---:|---|---|
| set/2024 | 7 (6) | 16 de 30 | 310 ha | 3, 148 ha (×0,48) | 130, 4.687 ha (×15,1) |
| out/2024 | 34 (19) | 11 de 31 | 370 ha | 10, 163 ha (×0,44) | 107, 1.449 ha (×3,9) |
| set/2025 | 35 (24) | 4 de 30 | 493 ha | 12, 66 ha (×0,13) | 70, 372 ha (×0,75) |
| out/2025 | 17 (12) | 0 de 31 | 0 ha | 6, 17 ha | 52, 82 ha |

O IoU ficou entre 0 e 0,021 em todos esses meses. Em out/2025, o AQ1km não marcou nenhum pixel queimado, então
IoU e razão de área não se aplicam: uma rodada sem fogo "acertaria" o vazio.

## Leitura

- **O lugar ajuda, mas pouco.** Com a quantidade certa de ignições, a persistência concentrada foi a melhor
  variante em setembro: IoU 0,210 contra 0,146 da uniforme, e AUC por pixel de 0,702 contra 0,539. A persistência
  simples, sem o expoente, ficou no nível da uniforme (0,137). Mesmo a melhor ficou longe do replay com os focos
  observados (0,412). Saber a região do fogo não substitui saber os pontos.
- **A quantidade é o gargalo.** No nível B, o modelo de umidade classificou só 4 dos 30 dias de setembro de 2026
  como secos, com 70 mm de chuva espalhados no mês. A contagem por dia seco previu 70 ignições, contra 187 no nível
  A, e a área ficou em ×0,07–0,10. Em set/2024 aconteceu o contrário: 16 dias secos e só 7 focos, e o nível B
  queimou 15 vezes a área observada.
- **O tempo não explica quanto se queima na grade.** Um mês seco com pouco fogo (set/2024) e um mês úmido com muito
  fogo (set/2026) indicam que a quantidade de queimadas depende sobretudo da ação humana, que nenhum dado
  desta fase representa.
- **Outubro de 2026 continua fora de alcance.** O fogo foi para áreas novas (fase 6), e nenhum mapa de 2023
  aponta para elas.

## Limites

- **O κ dentro da amostra:** no mapa de persistência, o κ foi escolhido com os mesmos focos de 2023 que formam o
  mapa. As quatro variantes escolheram o mesmo valor, então isso não favoreceu a persistência.
- **O γ não é cego:** ele usa só 2023, mas a ideia veio depois de ver setembro de 2026.
- **Poucas rodadas:** com 10 rodadas, o erro-padrão de cada IoU médio fica perto de 0,013, e o da diferença entre
  duas variantes, perto de 0,022. A vantagem da persistência concentrada sobre a uniforme em setembro (0,064) é
  de cerca de 3 erros-padrão.
- **Correção:** a primeira versão desta fase contava o NOAA-21 nos focos do nível A. Em setembro de 2026, isso dava
  304 ignições em vez de 187, e a persistência concentrada aparecia com IoU 0,243 contra 0,201 da uniforme. A
  conclusão não mudou.
- **O modelo de propagação subestima a área:** mesmo com os focos observados, o replay de setembro queimou 22% da
  área do AQ1km. A previsão herda esse viés.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:forecast
```

O relatório e os mapas ficam em `pyrosim-app/results/previsao/`. A rodada leva cerca de 6 minutos com o cache
cheio.
