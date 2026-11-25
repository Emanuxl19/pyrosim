# Fase 4 — Terreno real: Careiro (AM), outubro de 2023

Simular sobre relevo, vegetação e focos de calor reais, com ignição por coordenada geográfica.

## Cenário

Escolhido pelos dados: em outubro de 2023, mês da crise de fumaça em Manaus, a maior concentração de focos VIIRS
(375 m) num raio de 150 km da cidade foi em **Careiro / Careiro da Várzea**, 35 km a sudeste, do outro lado do rio
Amazonas: 625 focos entre 1 e 29/10, centro em 3,387° S, 59,848° W, bioma Amazônia, 7 dias sem chuva em média.
Seguem Nova Olinda do Norte (520) e Autazes (493).

## Fontes (todas abertas, sem login)

| Dado | Fonte | Formato | Observação |
|---|---|---|---|
| Relevo | AWS Terrain Tiles (`elevation-tiles-prod`, derivado do SRTM) | PNG *terrarium* | elevação = R·256 + G + B/256 − 32768 |
| Cobertura do solo | ESA WorldCover 2021 v200, 10 m | GeoTIFF por bloco de 3° | bloco `S06W063` (22 MB) cobre Manaus e o sul |
| Focos de calor | INPE BDQueimadas, focos mensais | CSV em ZIP | `focos_mensal_br_202310.zip` (43 MB) |

O MapBiomas era a primeira opção para a cobertura do solo, mas os arquivos do bucket público responderam 403 em
18/11/2026 (inclusive o exemplo da documentação); o download agora passa pela plataforma, com login. O WorldCover
tem classes equivalentes para o que importa ao fogo (floresta, arbusto, campo/pasto, agricultura, urbano, água,
áreas alagáveis).

Os downloads ficam em `~/.pyrosim/cache` e são feitos uma vez só.

## Quadro

| # | Tarefa | Status |
|---|---|---|
| 1 | Geometria: grade local em metros ↔ latitude/longitude; Web Mercator | feito |
| 2 | Relevo dos tiles *terrarium* | feito |
| 3 | Cobertura do solo do GeoTIFF (georreferência pelas tags) | feito |
| 4 | Tabela classe → combustível, umidade, barreira | feito (valores provisórios) |
| 5 | Focos do INPE: leitura, filtro por área e data | feito |
| 6 | Cenário Careiro 2023: terreno real, focos como ignição, vento ERA5, modos replay e previsão, janela 3D | feito |

## Relevo real (tarefa 2)

Grade de Careiro (512 × 512 células de 30 m, 15,4 km de lado, de 3,4565° a 3,3175° S e de 59,9171° a 59,7789° W),
amostrada nos tiles terrarium do zoom 13 (~19 m por pixel): elevação de −6,7 a 63,1 m, média de 26,6 m. Os valores
negativos (552 células) são o artefato conhecido do SRTM sobre a água, onde o radar reflete mal. 16 tiles, 5,5 s
com o download.

## Cobertura do solo (tarefas 3 e 4)

O WorldCover vem em GeoTIFF de 36.000 × 36.000 pixels, em blocos de 1024 com compressão Deflate; o leitor TIFF do
próprio Java lê só os blocos da área pedida (a de Careiro sai em 0,2 s). A georreferência vem das tags do arquivo:
pixel de 1/12.000° (~9,3 m) e canto superior esquerdo do bloco `S06W060` em 60° W, 3° S. Careiro, em 59,85° W, fica
nesse bloco e não no `S06W063` de Manaus (60,02° W): os 2 km entre as duas longitudes mudam de bloco.

Cada célula de 30 m recebe a **classe majoritária** dos ~3 × 3 pixels que cobre. Na área de Careiro:

| Classe | Fração | Combustível | Umidade | Barreira |
|---|---|---|---|---|
| 10 floresta | 69% | 0,90 | 0,50 | |
| 30 campo e pasto | 29% | 0,85 | 0,15 | |
| 80 água | 0,6% | | | sim |
| 90 área alagável herbácea | 0,6% | 0,60 | 0,55 | |
| 50 urbano, 60 solo exposto | 0,1% | 0 / 0,05 | | urbano |

**Valores provisórios, não calibrados.** Com p0 0,6 e fator diagonal 0,3, a floresta úmida dá p ≈ 0,27, abaixo do
limiar de percolação (~0,38), e o pasto dá p ≈ 0,43, acima: o fogo corre no pasto e morre na floresta, a menos de
seca forte, vento ou declive. `FuelTable.withMoistureFactor` simula a seca reduzindo a umidade de todas as classes.

## Cenário Careiro 2023 (tarefa 6)

```
./gradlew :pyrosim-app:scenario --args="--engine=gpu"                    # replay
./gradlew :pyrosim-app:scenario --args="--engine=gpu --mode=forecast"    # previsão
./gradlew :pyrosim-app:viewer --args="--scenario=careiro --engine=gpu"   # janela 3D
```

- **Focos:** 659 focos VIIRS na grade em outubro de 2023, em 658 células diferentes. Quase nenhum se repete: são
  muitas ignições, típicas de queimada de desmatamento e de manejo de pasto, e não uma frente única.
  Linha do tempo: 9 focos em 1–2/10, 617 de 3 a 13/10 (pico de 96, 100 e 85 em 8–10/10), 10 de 14 a 26/10, 30 em 27–29/10.
- **Vento:** Open-Meteo (reanálise ERA5), horário, convertido da convenção meteorológica (de onde vem) para a do
  simulador (para onde sopra). Média vetorial de 3 a 13/10: 1,9 m/s rumo a 251°, vento de lés-nordeste (o alísio);
  velocidade média das horas 2,4 m/s. O simulador usa vento constante: a média do período mais ativo.
- **Tempo:** 24 passos por dia, **não calibrado**.

### Replay

Os focos de cada dia acendem as células daquele dia. A área queimada simulada chega a 11.740 ha, quase metade da
grade, provavelmente exagerada (o modelo não tem chuva, ciclo dia/noite nem combate). Em vários dias menos focos
acendem do que foram detectados (10/10: 85 focos, 36 acesos): os outros caíram onde o fogo simulado já tinha passado.

### Previsão

Só os focos de 1 a 3/10 acendem; o resto do mês é propagação. Depois, cada foco posterior é um acerto se caiu em
célula que o modelo queimou.

| Umidade | Ignições | Área queimada | Focos posteriores na área queimada | Ao acaso | Razão |
|---|---|---|---|---|---|
| × 0,7 (seca de 2023) | 43 | 6.271 ha (26,7%) | 133 de 612 (21,7%) | 26,7% | 0,81 |
| × 1,0 | 46 | 405 ha (1,7%) | 7 de 612 (1,1%) | 1,7% | 0,66 |

**A propagação a partir dos primeiros focos não antecipa onde aparecem os focos seguintes; fica abaixo do acaso.**
O fogo simulado corre para oeste e sudoeste, levado pelo alísio, e entra na floresta; os focos reais que ele não
alcança se concentram no grande bloco de pasto a nordeste, contra o vento, onde houve ignições novas. A razão abaixo
de 1 também é coerente com o combustível: onde já queimou, não queima de novo.

**Sensibilidade:** a área queimada muda 15 vezes só com o fator de seca. A floresta fica com p ≈ 0,35 com seca e
0,27 sem, contra um limiar de percolação de ~0,38; a favor do vento (× 1,33) ela passa do limiar só com seca. O modelo
opera colado no limiar, e qualquer parâmetro pesa demais.

**Hipótese descartada:** o SRTM é um radar e poderia medir o topo da copa, criando um "barranco" de ~25 m na borda
floresta–pasto que o fator de declividade transformaria num atalho para o fogo. Medido: na borda, a floresta fica só
0,4 m mais alta em média, e nenhum dos 39.806 pares de vizinhas tem degrau acima de 15 m. Os tiles (~19 m por pixel)
não carregam o degrau; a textura encaroçada na janela 3D é ruído do SRTM ampliado pelo exagero vertical de 8×.

## Pendências

- Calibrar p0, umidade por classe, fator diagonal e passos por dia juntos (fase 5), contra área queimada real.
- MapBiomas (cobertura e cicatrizes de fogo, o MapBiomas Fogo) exige login na plataforma: seria a referência de
  área queimada para a calibração.
- Vento e umidade variando no tempo (o motor usa valores constantes).
- Grade que atravessa dois blocos do WorldCover (mosaico).
- Ignições novas como processo do modelo (a maior parte do fogo em Careiro não veio de propagação).
