# Fase 9 — Variação entre anos: clima e o total de focos

A fase 8 previu bem onde se queima, mas nenhum modelo acertou quanto se queima em cada ano: a região teve 44, 22,
9 e 43 mil focos de 2023 a 2026. Com quatro estações não dá para estudar essa variação. Esta fase monta uma série
de 23 anos com o mesmo satélite e testa se o clima, conhecido antes de agosto, prevê o total da estação.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | Satélite de referência do INPE e índices climáticos da NOAA (ONI e TNA) | feito |
| 2 | `LeastSquares`, com validação deixando um ano de fora | feito |
| 3 | Leitura do CSV direto do ZIP e nova tentativa quando o servidor limita os pedidos | feito |
| 4 | `InterannualRun`: série de 2004 a 2026, sete modelos de previsão e dois explicativos | feito |

## Dados

| Dado | Fonte | Observação |
|---|---|---|
| Focos de 2003 a 2025 | INPE, arquivos anuais do satélite de referência | só o AQUA_M-T, sem coluna de satélite; em set/2025, 28.214 focos, iguais aos do AQUA no arquivo mensal |
| Focos de 2026 | INPE, arquivos mensais | só os do AQUA_M-T |
| ONI | CPC/NOAA | anomalia do Niño 3.4 em trimestres; acima de +0,5 °C é El Niño |
| TNA | PSL/NOAA | anomalia mensal do Atlântico Norte tropical |
| Chuva | ERA5 pelo Open-Meteo | média de 5 pontos da região (centro e centros dos quadrantes), de 2003 a out/2026 |

A região é a mesma dos 625 blocos da fase 8, de −5,12° a −1,65° de latitude e de −59,92° a −56,46° de longitude.
A estação vai de agosto a outubro, e não até novembro. O arquivo de novembro de 2026 foi baixado em 18/11 e estava
incompleto.

O AQUA é o satélite de referência do INPE desde 2002: mesmo sensor, mesma órbita e mesmo horário de passagem em
toda a série. Ele detecta bem menos focos que os VIIRS, com pixel de 1 km contra 375 m, mas o que importa aqui é a
comparação entre anos.

## O modelo

O alvo é o logaritmo do total de focos do ano, ajustado por mínimos quadrados. No logaritmo, um erro de +0,69
corresponde ao dobro e um de −0,69 à metade, e todos os anos pesam igual. Na Poisson da fase 8, os anos de muito
fogo dominariam o ajuste.

Previsores conhecidos antes de agosto:

- **ONI de maio a julho:** o El Niño seca o norte e o centro da Amazônia;
- **TNA de maio a julho:** o Atlântico Norte quente puxa a chuva para o norte;
- **Chuva de janeiro a julho** na região;
- **Total da estação anterior.**

Previsores só explicativos, conhecidos depois do começo da estação: a chuva e o ONI de agosto a outubro.

### Validação deixando um ano de fora

Para cada ano de 2004 a 2025, o modelo é ajustado com os outros 21 anos e prevê o ano que ficou de fora. Com as 22
previsões, calculam-se duas medidas:

- **erro típico:** `exp(raiz do erro quadrático médio do log)`; ×1,58 quer dizer que o modelo costuma errar por um
  fator de 1,58 para cima ou para baixo;
- **ganho sobre a média:** `1 − erro do modelo / erro da média`, as duas também deixando um ano de fora; 0 é não
  ganhar nada da média, e negativo é piorar.

O teste fora do tempo é 2026, com o modelo ajustado em 2004–2025.

## Resultados

| Modelo | Erro típico | Ganho sobre a média | 2026 previsto (observado 2.613) |
|---|---:|---:|---:|
| Média (climatologia) | ×1,58 | 0 | 1.390 (×0,53) |
| ONI mai–jul | ×1,55 | +0,06 | 2.369 (×0,91) |
| TNA mai–jul | ×1,59 | −0,04 | 1.401 (×0,54) |
| Chuva jan–jul | ×1,63 | −0,16 | 1.431 (×0,55) |
| Estação anterior | ×1,61 | −0,08 | 1.521 (×0,58) |
| ONI + TNA mai–jul | ×1,54 | +0,09 | 2.453 (×0,94) |
| ONI + TNA + chuva jan–jul | ×1,58 | −0,01 | 2.385 (×0,91) |
| *Chuva ago–out (explicativo)* | *×1,43* | ***+0,38*** | *2.288 (×0,88)* |
| *ONI ago–out (explicativo)* | *×1,52* | *+0,15* | *2.633 (×1,01)* |

Coeficientes ajustados em 2004–2025: no modelo do ONI, cada +1 °C de anomalia de maio a julho multiplica o total
por e^0,39 ≈ 1,48. No da chuva de agosto a outubro, cada 100 mm a menos multiplica por e^0,24 ≈ 1,27.

![focos por ano e previsão pelo ONI](img/interanual.png)

Focos AQUA de agosto a outubro por ano, em escala logarítmica. Em laranja, o observado. Em ciano, a previsão pelo
ONI de maio a julho: cada ano previsto sem ele, e 2026 com o modelo de 2004–2025.

## Leitura

- **A seca da própria estação explica boa parte da variação.** A chuva de agosto a outubro reduz em 38% o erro da
  média. Os três anos com menos chuva nessa época, 2015 (50 mm), 2026 (96 mm) e 2023 (119 mm), estão entre os quatro
  de mais fogo.
- **Antes de agosto, quase nada prevê.** O ONI de maio a julho ganha 6%, e com o TNA, 9%. A chuva do primeiro
  semestre e o total do ano anterior pioram a previsão.
- **O El Niño forte é a exceção.** Quando ele já aparece em maio a julho, como em 2015 (+1,19) e em 2026 (+1,39), o
  modelo acerta a direção e quase o tamanho: em 2026, previu 2.369 contra 2.613 observados. Na maior parte dos anos,
  o ONI do meio do ano fica perto de zero e não diz nada.
- **Há anos de fogo que o clima não explica.** 2009 teve 2.810 focos com ONI de +0,34 e chuva normal. 2006 teve
  2.422 com ONI perto de zero. Esses anos apontam para causas humanas, como preço do gado, fiscalização ou obras de
  estrada, que nenhum dado desta fase representa.
- **O modelo de umidade da simulação não guarda a seca de meses.** A chuva de agosto a outubro de 2026 foi a segunda
  menor da série. Mesmo assim, o modelo de umidade da fase 7 viu só 4 dias secos em setembro, porque reage à umidade
  do ar do dia, com atraso de 0,5 dia. Um termo de seca acumulada, como o déficit de chuva dos últimos meses,
  descreveria melhor o estado da paisagem.

## Limites

- **22 anos:** com dois previsores, ganhos de poucos pontos percentuais estão dentro do ruído. Os ganhos negativos
  dos modelos fracos são o comportamento esperado da validação deixando um de fora quando o previsor não tem sinal.
- **Muitos modelos:** nove modelos testados nos mesmos dados aumentam a chance de um parecer bom por acaso. O teste
  de 2026 ajuda, mas é um ano só.
- **Satélite envelhecendo:** desde 2022, a órbita do AQUA deriva e a passagem fica mais tarde, o que pode mudar as
  contagens dos anos recentes.
- **Chuva média de 5 pontos do ERA5:** é uma aproximação da chuva de uma região de 380 km.

## Mudanças de infraestrutura

- **CSV lido direto do ZIP:** o disco C: encheu durante a extração dos arquivos do INPE. O leitor passou a abrir o
  CSV de dentro do ZIP, sem extrair. Os CSVs extraídos que tinham ZIP ao lado foram apagados do cache, e o cache do
  INPE caiu de 3,6 para 2,1 GB.
- **Nova tentativa em limite de pedidos:** o Open-Meteo respondeu 429 aos pedidos de 24 anos de chuva diária. O
  `Downloads` agora espera o `Retry-After` (ou um minuto, no máximo cinco) e tenta até 5 vezes.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:interannual
```

A primeira execução baixa os 23 arquivos de referência (cerca de 120 MB em ZIP) e a chuva diária de 5 pontos. O
relatório e o gráfico ficam em `pyrosim-app/results/interanual/`.
