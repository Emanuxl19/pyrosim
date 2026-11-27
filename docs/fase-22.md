# Fase 22 — O mapa até 1.000 km de Manaus

Pedido: seguir o roteiro para a fase 22, um mapa regional de uns 1.000 km para alcançar os focos que mandam a fumaça
de agora para Manaus.

## O plano

| Fase | O que é |
|---|---|
| 21 | Estradas como aceiro: as vias do OpenStreetMap barram o fogo (PR #22) |
| **22** | **O mapa até 1.000 km de Manaus (2.000 km de lado), com os focos da América do Sul (esta)** |
| 23 | Fumaça até Manaus: transporte pelo vento, comparado com medições de PM2.5 |
| 24 | Modelo físico avançado (Rothermel) e validação contra incêndios históricos |

O roteiro dizia "uns 1.000 km" sem dizer se era o lado ou a distância. Os focos de novembro decidiram: um quadrado de
1.000 km de lado (500 km para cada lado de Manaus) tem 19.267 focos VIIRS de 1 a 25/11; um de 2.000 km, uns 154 mil,
oito vezes mais. O mapa ficou com 2.000 km de lado, ou seja, até 1.000 km de Manaus.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | O país de cada foco (`FireDetection.country`) e o arquivo mensal da América do Sul do INPE | feito |
| 2 | Leitura aos pedaços (HTTP Range) do nível reduzido do WorldCover, com cache de ~25 KB por bloco | feito |
| 3 | `RegionalMap.Ring`: o anel de 300 km (fase 18) e o de 2.000 km, com os focos divididos entre eles | feito |
| 4 | Janela 3D: duas camadas em volta do quadro, os focos do anel de 2.000 km como calor no terreno | feito |
| 5 | Painel: focos do filtro até 1.000 km, para que lado de Manaus e a que distância; cartão da célula de 4 km | feito |
| 6 | `FarMapRun` (`:pyrosim-app:farmap`): os focos do mês por anel, país, distância, setor e dia, e o mapa | feito |

## Como o mapa é feito

| Camada | Lado | Célula | Cobertura | Relevo |
|---|---:|---:|---|---|
| Quadro simulado (fase 16) | 61 km | 30 m | WorldCover inteiro | AWS Terrain Tiles |
| Anel de 300 km (fase 18) | 300 km | 600 m | WorldCover, 1 pixel a cada 20 | Terrarium, zoom 9 |
| Anel de 2.000 km (esta) | 2.000 km | 4 km | WorldCover, nível 6 (~600 m) | Terrarium, zoom 6 |

- **O mesmo centro:** os três têm o centro do quadro de Manaus, então as coordenadas do mundo coincidem. Cada malha
  tem um buraco onde fica a de dentro, com uma célula de sobra na borda para não abrir fresta, e fica um pouco abaixo
  dela (4 m o de 300 km, 20 m o de 2.000 km).
- **49 blocos do WorldCover, sem baixar nenhum inteiro:** o quadrado toca 49 blocos de 3° × 3°, de 15 a 35 MB cada
  (~1 GB). Cada bloco é um GeoTIFF otimizado para a nuvem (COG), com seis versões reduzidas dentro; as tags e a versão
  mais reduzida (562 × 562 pixels de ~600 m) ficam no começo do arquivo. Num bloco de 35 MB, um pedido de 64 KB
  (HTTP Range) trouxe tudo o que o anel precisa. A primeira carga levou 36 s, com os focos; o cache dos 49 níveis
  ocupa 1,2 MB, e a segunda carga leva 9 s.
- **Focos da América do Sul:** o quadrado pega as Guianas, o sul da Venezuela, a Colômbia e o norte da Bolívia. O INPE
  publica o arquivo mensal da América do Sul (as mesmas colunas, com o país) desde 2023; antes disso, o anel usa o do
  Brasil, e o painel avisa. O quadro simulado continua com o arquivo do Brasil, como nas fases anteriores.
- **Cada foco num anel só:** o do quadro fica no quadro; o de 300 km, no anel de 300 km; o resto, no de 2.000 km.

## Os focos de novembro de 2026

Do `:pyrosim-app:farmap`, com os focos VIIRS (NPP, NOAA-20 e NOAA-21) de 1 a 25 de novembro:

| Onde | Focos VIIRS | % |
|---|---:|---:|
| Quadro simulado (61 km) | 29 | 0,0% |
| Anel de 300 km, fora do quadro | 1.600 | 1,0% |
| Anel de 2.000 km, fora dos 300 km | 153.098 | 98,9% |
| Total, até ~1.000 km de Manaus | 154.727 | 100% |

| Distância de Manaus | Focos | % |
|---|---:|---:|
| 0 a 150 km | 1.435 | 0,9% |
| 150 a 300 km | 2.638 | 1,7% |
| 300 a 500 km | 10.546 | 6,8% |
| 500 a 750 km | 61.470 | 39,7% |
| 750 a 1.000 km | 58.055 | 37,5% |
| Mais de 1.000 km (os cantos do quadrado) | 20.583 | 13,3% |

| Setor visto de Manaus | Focos | % |
|---|---:|---:|
| Leste | 108.500 | 70,1% |
| Norte | 19.116 | 12,4% |
| Nordeste | 13.572 | 8,8% |
| Sudoeste | 6.513 | 4,2% |
| Os outros quatro | 7.026 | 4,5% |

- **O fogo de novembro está longe e a leste:** metade dos focos fica a mais de 754 km de Manaus, e 70% no setor
  leste, no Pará. Os municípios com mais focos: Almeirim (16.534), Prainha (10.760), Uruará (9.044), Mojuí dos Campos
  (6.003) e Alenquer (5.870). Só 9% ficam a menos de 500 km.
- **13,6% são de fora do Brasil:** Guiana (9.217), Suriname (4.520), Venezuela (3.305), Bolívia (2.344), Guiana
  Francesa (1.289) e Colômbia (418).

![Os focos de novembro de 2026 no mapa de 2.000 km](img/mapa-2000km-2026-11.png)

Vermelho: focos de 1 a 22/11. Amarelo: de 23 a 25/11. Os quadrados do centro são o anel de 300 km e o quadro de 61 km.

### O vento em Manaus nos dias

A fumaça vai para onde o vento sopra. O vento médio do dia em Manaus (ERA5) diz de onde ele vinha; a última coluna
conta a fração dos focos do dia que estavam numa cunha de 90° desse lado. Com focos espalhados por igual, daria 25%.

| Dia | Focos até ~1.000 km | Vento em Manaus vem de | Focos do lado do vento |
|---|---:|---|---:|
| 20/11 | 2.951 | leste (99°) | 84% |
| 21/11 | 6.232 | sul (200°) | 1% |
| 22/11 | 7.408 | sudoeste (211°) | 4% |
| 23/11 | 10.096 | sudoeste (235°) | 3% |
| 24/11 | 13.351 | leste (94°) | 88% |
| 25/11 | 11.523 | leste (83°) | 87% |

- **Nos dias de vento leste, quase todo o fogo estava do lado de onde o vento vinha:** em 24 e 25/11, o vento em
  Manaus veio de leste, e 87% a 88% dos focos daqueles dias estavam nessa direção. Para a fumaça densa de 26/11 (o
  ERA5 desse dia ainda não saiu), a explicação mais simples é a fumaça do Pará trazida pelo vento leste.
- **Nem todo dia é assim:** em 21 a 23/11, o vento veio do sul e do sudoeste, onde quase não havia fogo.
- **Isto não é um modelo de fumaça:** o vento de um ponto não diz o caminho da fumaça por 700 km, nem quanto chega. É a
  fase 23: transporte pelo vento numa grade de km e comparação com o PM2.5 medido.

## Na janela 3D

![O anel de 2.000 km na janela, em novembro de 2026](img/mapa-2000km-janela-2026-11.png)

- **Dois anéis em volta do quadro:** o de 300 km continua com um marcador por foco, como na fase 18; o de 2.000 km
  pinta os focos no próprio terreno. Um marcador por foco não caberia: são 153 mil focos em novembro e 193 mil em
  setembro, e a camada de texto tem 120 mil vértices. Cada célula de 4 km com foco nos dias do filtro acende, do
  vermelho escuro (1 foco) ao amarelo (63 ou mais); os focos de hoje puxam para a cor do fogo e tremulam. O estado da
  camada só é trocado quando o dia ou o filtro mudam.
- **Câmera:** a tecla 9 vai para o anel de 300 km e, de novo, para o de 2.000 km, olhando mais de cima (72°). A
  câmera agora vai até 2.500 km de distância (antes, 200 km), e a escala chega a 500 km.
- **Névoa:** com o anel de 2.000 km, a névoa acompanha a distância da câmera: de perto, o horizonte a mil quilômetros
  some no céu; de longe, o mapa inteiro aparece. Sem ele (`--far=off`), fica como antes.
- **Nomes:** as cidades e vilas do OpenStreetMap no anel (Boa Vista, Santarém, Itaituba, Altamira, Porto Velho...).
  Vendo o anel inteiro, só Manaus e as cidades dele: os nomes de perto se amontoariam no centro.
- **Painel:** o fogo do filtro até 1.000 km (quantos, quantos de fora do Brasil, para que lado de Manaus e a que
  distância fica a metade). Em setembro de 2026, até o fim do mês: 213.486 focos, 16.293 de fora do Brasil, 31% a
  sudeste, metade a menos de 669 km.
- **Cartão da célula de 4 km:** um clique no anel mostra a posição, a cobertura, a distância e o lado de Manaus, quantos
  focos a célula teve no filtro e o mais forte deles.

![O cartão de uma célula do anel de 2.000 km](img/mapa-2000km-cartao-2026-11.png)

A célula escolhida fica a 631 km a leste de Manaus, em Mojuí dos Campos, ao sul de Santarém: 55 focos em novembro, o
mais forte com 55,7 MW em 15/11.

### Memória

| Novembro de 2026, quadro de Manaus | Sem o anel (`--far=off`) | Com o anel, 1ª versão | Com o anel |
|---|---:|---:|---:|
| Heap vivo depois da carga | 89 MB | 136 MB | 119 MB |
| Processo com a janela pronta | 542 MB | 658 MB | 637 MB |
| Alocação com a janela rodando | 15,3 MB/s | 30,8 MB/s | 20,8 MB/s |

As três medidas usam o mesmo mês, os painéis ligados e o filtro do mês inteiro. A primeira versão teve duas
correções. O estado de base do anel (250 KB) era refeito a cada quadro e agora fica guardado. E cada foco guardava o
próprio texto do satélite e do município; agora o leitor do INPE guarda um texto só por satélite, município e país.
O anel ainda custa uns 30 MB de heap vivo (os 153 mil focos e os índices dele) e uns 95 MB de processo (com as malhas
e os buffers na GPU).

## Verificação

- **Testes:** 367 no build com `--rerun-tasks`, sem falhas nem testes pulados; 22 são novos. A leitura aos pedaços e o
  nível reduzido são testados com um GeoTIFF sintético de 3 níveis e um servidor de mentira, sem rede: os mesmos
  pixels lidos do arquivo e aos pedaços, o cache dos níveis e a ordem cache, arquivo local, servidor.
- **Mutantes:** os 20 conferidos morreram: pedaços lidos de novo, pixel do nível com o tamanho do nível 0, nível além do
  último, nível fora do cache, servidor antes do arquivo local, um texto de país por linha, país vazio sem a coluna,
  "fora do Brasil" invertido, foco nos dois anéis, foco do quadro no anel, buraco sem a borda, contagem que dá a volta
  em 64, tudo brilhando, o brilho sem refazer o estado, foco de outro mês no calor, setor sem a meia fatia, resumo
  guardado para qualquer dia, cunha do vento de 45°, rumo negativo e faixa de distância com a borda de fora.
- **O fogo simulado não mudou:** setembro de 2026 na janela, com os dois anéis, termina com IoU 0,321 e 8.067 ha, como
  na fase 21. Os anéis não entram na propagação.
- **Os focos do anel de 300 km são os mesmos:** com o arquivo da América do Sul, novembro dá 1.600 no anel e 29 no
  quadro, os 1.629 da fase 18 com o arquivo do Brasil.

## Limites

- **Só para ver:** não há propagação nos anéis; o fogo simulado continua no quadro de 61 km.
- **Célula de 4 km:** cada célula com foco acende inteira no anel de 2.000 km, mas um foco VIIRS marca um pixel de
  375 m. O calor mostra onde há fogo e quanto, não a área queimada.
- **O vento de um ponto:** a tabela do vento usa o vento médio do dia em Manaus; a 700 km, o vento pode ser outro.
- **Antes de 2023, só o Brasil:** o INPE não tem o arquivo mensal da América do Sul antes disso.
- **O mapa é plano:** a 1.000 km do centro, a curvatura da Terra baixaria o chão uns 78 km; o mapa ignora isso.

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:farmap --args="--month=2026-11"
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --moisture=constant --engine=gpu --place=10"
```

O mapa sai em `pyrosim-app/results/mapa-2000km/focos-AAAA-MM.png`. Na janela, a tecla 9 vai para o anel de 300 km e,
de novo, para o de 2.000 km; `--far=off` tira o anel de 2.000 km. Cobertura: ESA WorldCover 2021 (CC BY 4.0); focos:
INPE (BDQueimadas); vento: ERA5 pelo Open-Meteo; estradas e cidades: © colaboradores do OpenStreetMap (ODbL).
