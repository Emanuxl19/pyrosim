# Fase 8 — Quanto queima: perda de floresta e a quantidade de focos

A fase 7 mostrou que a quantidade de ignições limita a previsão mais do que o lugar delas. O tempo não explicava a
quantidade: setembro de 2026 teve 4 dias secos e muito fogo, e setembro de 2024 teve 16 dias secos e quase nada.
Esta fase testa um dado de ação humana, a perda de floresta, para prever quantos focos uma área terá na estação.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `HansenLoss`: perda anual de floresta do Global Forest Change, a 30 m, por caixa | feito |
| 2 | `PoissonRegression` (IRLS) e `Ranks` (postos médios e Spearman) | feito |
| 3 | `RegionalCounts` e `CountRun`: 625 blocos a leste de Manaus, treino em 2023–2025 e teste em 2026 | feito |
| 4 | Nível C da previsão: quantidade de ignições de Careiro pelo modelo de perda | feito |

## Dados

| Dado | Fonte | Observação |
|---|---|---|
| Perda de floresta | Global Forest Change (Hansen/UMD), versão GFC-2025-v1.13 | camada `lossyear`: ano da perda menos 2000, de 2001 a 2025; peça 00N_060W, 117 MB |
| Focos 2022 | INPE, arquivo anual de todos os satélites | os mensais começam em 2023; colunas `latitude`, `longitude`, `data_pas` |
| Focos 2023–2026 | INPE, arquivos mensais | como nas fases anteriores |

A primeira escolha era o DETER, do INPE, que separa corte raso, degradação e cicatriz de queimada, com data. Em
25/11/2026, o servidor do TerraBrasilis respondia aos pedidos de metadados, mas devolvia erro 502 a todo pedido
de dados, inclusive para as camadas do PRODES. O Global Forest Change foi o substituto. A perda dele inclui a
floresta morta pelo fogo, o que pesa na leitura dos resultados.

Os focos contados são só os de NPP e NOAA-20 (`InpeFocos.viirsNppNoaa20`). O NOAA-21 não aparece nos arquivos de
2022 e 2023 e responde por cerca de um terço das detecções de 2025 e 2026. Sem a exclusão, as contagens dos anos
recentes seriam infladas.

## Blocos

São 25 × 25 blocos de 15,36 km, o tamanho da grade de Careiro, de −5,12° a −1,65° de latitude e de −59,92° a −56,46°
de longitude. O bloco de Careiro é exatamente a grade da simulação, e os outros seguem para leste, dentro da
mesma peça do Hansen. Cada bloco tem, por estação de agosto a novembro, a contagem de focos e a perda de floresta
de cada ano.

| Estação | Focos na região | Blocos sem foco | Perda no ano anterior | Careiro: focos | Careiro: perda |
|---|---:|---:|---:|---:|---:|
| 2023 | 44.387 | 225 | 36.634 ha (2022) | 998 | 175 ha |
| 2024 | 21.546 | 235 | 81.763 ha (2023) | 39 | 2.264 ha |
| 2025 | 9.182 | 278 | 79.848 ha (2024) | 51 | 651 ha |
| 2026 | 42.687 | 247 | 30.437 ha (2025) | 510 | 133 ha |

A perda de 2023 e 2024 dobrou em relação a 2022 e 2025. Esses são os anos de seca e fogo grande, e a floresta
queimada entra como perda.

## Regressão de Poisson

A contagem de focos de um bloco é modelada como Poisson, com média `μ = exp(b₀ + b₁x₁ + … + bₚxₚ)`. O ajuste é por
mínimos quadrados reponderados (IRLS). A cada volta, com a média atual `μ`, resolve-se

```
(Xᵀ W X) b = Xᵀ W z,    W = μ,    z = log μ + (y − μ) / μ
```

até os coeficientes pararem de mudar. No ponto final, as equações de escore valem: `Σ (y − μ) = 0` e
`Σ (y − μ) x = 0`. O teste `comContagensRuidosasOAjusteZeraAsEquacoesDeEscore` confere isso com contagens
inteiras e ruidosas.

As variáveis da estação Y usam só o que se sabe antes de agosto de Y, todas em `log(1 + x)`:

- **[0] persistência:** focos da estação Y−1 no bloco;
- **[1] perda recente:** hectares de perda no ano Y−1;
- **[2] perda acumulada:** hectares de perda de 2001 a Y−1, uma medida de quanto da área já foi aberta.

O desvio de Poisson, `2 Σ [y ln(y/μ) − (y − μ)]`, mede o erro das contagens. A correlação de Spearman mede se a
ordem dos blocos está certa, e é calculada em todos os blocos e nos 432 "ativos", que tiveram foco em alguma
estação de 2022 a 2025. Os blocos sempre vazios, como rio e floresta intacta, inflam a correlação.

## Resultados

Treino nas estações de 2023 a 2025 (1.875 linhas) e teste em 2026:

| Modelo | Coeficientes | Spearman 2026 (ativos) | Desvio por bloco 2026 | Total 2026 previsto | Careiro 2026 |
|---|---|---:|---:|---:|---:|
| Só intercepto | 3,690 | — | 196,8 | 25.038 | 40 |
| Persistência | 1,353; +0,689 | 0,870 (0,778) | 149,9 | 12.597 | 59 |
| Perda | −3,701; −0,165; +1,129 | 0,879 (0,803) | **59,7** | 32.583 | 405 |
| Persistência + perda | −2,648; +0,433; −0,386; +0,905 | 0,881 (0,807) | 76,7 | 24.055 | 269 |

O observado em 2026 foi 42.687 focos na região e 510 em Careiro.

O modelo de perda previu Careiro em todas as estações:

| Estação | Previsto | Observado |
|---|---:|---:|
| 2023 (treino) | 269 | 998 |
| 2024 (treino) | 234 | 39 |
| 2025 (treino) | 308 | 51 |
| 2026 (teste) | 405 | 510 |

### Nível C da previsão

A estação prevista para Careiro em 2026 (405 focos) foi repartida pelos meses com a fração regional de 2023 a 2025:
agosto 15%, setembro 33%, outubro 39% e novembro 13%. Com o `κ = 0,5` da fase 7, setembro recebeu 67 ignições e
outubro, 78. Em setembro, o nível A teve 187.

| Setembro de 2026 | Ignições | IoU | AUC por pixel |
|---|---:|---:|---:|
| A, persistência concentrada (quantidade observada) | 187 | 0,210 ± 0,053 | 0,702 |
| B, persistência concentrada (dias secos de 2023) | 70 | 0,067 ± 0,034 | 0,616 |
| **C, persistência concentrada (perda de floresta)** | **67** | **0,070 ± 0,043** | **0,619** |
| C, uniforme | 67 | 0,037 ± 0,038 | 0,545 |
| C, classe de cobertura | 67 | 0,025 ± 0,034 | 0,524 |

Em outubro de 2026, nenhuma variante do nível C passou de IoU 0,009.

## Leitura

- **A perda acumulada indica onde se queima.** É o melhor modelo para as contagens de 2026: desvio de 59,7 por
  bloco, contra 149,9 da persistência. A persistência sofreu porque 2025 foi um ano calmo e previu um 2026 calmo.
  A perda acumulada mede a extensão da área já aberta, onde o fogo é usado para manejar pasto e lavoura, e muda
  pouco de um ano para o outro.
- **A perda recente entra com sinal negativo.** A floresta morta pelo fogo conta como perda, então os anos de muito
  fogo (2023 e 2024) geram muita perda e são seguidos por anos mais calmos. Com o DETER, que separa corte raso de
  cicatriz de queimada, essa variável poderia medir o desmatamento de fato.
- **Nenhum modelo acerta o total do ano.** A região teve 44 mil, 22 mil, 9 mil e 43 mil focos de 2023 a 2026,
  mas os modelos ficam entre 24 e 33 mil. Em Careiro, o modelo de perda dá de 230 a 400 todo ano. Acertou 2026
  (405 contra 510) e errou 2024 e 2025 por seis vezes. O acerto de 2026 é mais nível típico do que previsão.
- **A época dentro da estação também conta.** Careiro teve 73% dos focos de 2026 em setembro, contra 33% na média
  regional. Mesmo com a estação quase certa, o nível C deu a setembro um terço das ignições reais, e o IoU ficou no
  nível do B.
- **A previsão completa continua fraca.** Sem nenhum dado de fogo de 2026, o melhor IoU de setembro foi 0,070. A
  variação de um ano para o outro (clima, como o El Niño, e fiscalização) e a época do fogo na estação ficam para
  a próxima etapa.

## Limites

- **Quatro estações:** o total do ano é uma série de quatro pontos, curta demais para aprender a variação entre
  anos.
- **Perda de floresta mistura desmatamento e fogo:** a perda recente não é um sinal limpo de desmatamento. O DETER
  estava fora do ar.
- **Uma peça do Hansen:** a região fica a leste de Careiro, porque Manaus e o oeste estão na peça 00N_070W.
- **Novembro de 2026 incompleto:** o arquivo mensal de novembro de 2026 foi baixado em 18/11/2026 e vai até o dia
  17. Como novembro tem cerca de 13% dos focos da estação, a contagem de 2026 fica subestimada em uns 6%. As
  conclusões não mudam, e a fase 9 passa a usar a estação de agosto a outubro.
- **Blocos sem dependência espacial:** a regressão trata os blocos como independentes. Isso não muda as previsões,
  mas tornaria otimista qualquer intervalo de confiança dos coeficientes, que por isso não são mostrados.

## Correção na fase 7

Esta fase mostrou que a fase 7 contava o NOAA-21 nos focos do nível A, embora o `κ` tivesse sido calibrado em
2023, sem ele. A correção foi feita na própria fase 7 (PR #8). Em setembro de 2026, as ignições do nível A caíram
de 304 para 187, e o IoU da persistência concentrada, de 0,243 para 0,210. O da uniforme caiu de 0,201 para 0,146.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:count
.\gradlew.bat :pyrosim-app:forecast
```

A primeira execução baixa a peça do Hansen (117 MB) e o arquivo anual de focos de 2022 (73 MB em ZIP, 518 MB de
CSV). O `count` leva alguns minutos e o `forecast`, cerca de 8. Os relatórios ficam em
`pyrosim-app/results/contagem/` e `pyrosim-app/results/previsao/`.
