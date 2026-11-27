# Fase 16 — O 3D atualizado: Manaus, a calibração e os meses de 2023 a 2026

Até aqui, a janela 3D mostrava só o cenário da fase 4: o quadro de 15 km de Careiro em outubro de 2023, com a umidade
fixa (70% da tabela), 24 passos por dia e o vento médio de 3 a 13/10. A calibração das fases 5 a 15 só aparecia nos
relatórios e nas imagens PNG. Esta fase leva a propagação calibrada para a janela, num quadro de 61 km que inclui a
cidade de Manaus, e mede se a calibração feita em Careiro vale no resto desse quadro.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | Mosaico do WorldCover: grades que atravessam a borda de um bloco de 3° | feito |
| 2 | Quadro de Manaus (`MapArea`): 2048 × 2048 células de 30 m, com Manaus e Careiro | feito |
| 3 | `MonthPlayback`: o laço diário do replay, dividido entre os relatórios e a janela | feito |
| 4 | Janela: mês real com a propagação calibrada, cidade, área queimada observada e malha com passo | feito |
| 5 | `RegionRun`: a propagação calibrada dentro e fora do quadro de Careiro | feito |

## O quadro de Manaus

| Quadro | Centro | Células | Lado |
|---|---|---|---|
| Careiro (fases 4 a 15) | 3,387° S, 59,848° W | 512 × 512 de 30 m | 15,4 km |
| Manaus e Careiro (fase 16) | 3,20° S, 59,94° W | 2048 × 2048 de 30 m | 61,4 km |

O quadro novo vai de 3,48° a 2,92° S e de 60,22° a 59,66° W: a cidade de Manaus, o Encontro das Águas, Iranduba a
oeste e o quadro de Careiro inteiro, com 2 km de folga ao sul. Ele atravessa os 3° S e os 60° W, então toca quatro
blocos do WorldCover (S03W063, S03W060, S06W063 e S06W060). O leitor agora monta um mosaico: lê o pedaço de cada bloco
e decide cada célula pelo bloco que contém o centro dela.

As células continuam com 30 m, como na calibração, e o tempo do ERA5 continua vindo do ponto de Careiro. No quadro
grande, o vento e a umidade são os mesmos em todo lugar.

## A janela

```powershell
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu"
```

- **Mês real:** os focos VIIRS de cada dia acendem na virada do dia, e o vento e a umidade mudam dia a dia. O laço é o
  mesmo do replay dos relatórios (`MonthPlayback`), então a janela termina o mês com o resultado do relatório. Um teste
  confere que o laço novo dá, célula a célula, o mesmo estado do laço antigo.
- **Modos de umidade:** `--moisture=daily` (padrão, fase 5), `constant` (fase 12) ou `effective` (fase 13), cada um
  com o seu p0.
- **Cidade:** a área urbana do WorldCover é barreira, como a água, e antes aparecia em azul. Agora cada célula tem um
  byte fixo com o tipo de superfície, e a cidade aparece em cinza claro.
- **Área queimada observada:** a tecla O pinta de ciano as células dos pixels do AQ1km que queimaram no mês.
- **Fim do mês:** a simulação para, e o console mostra a comparação com o AQ1km, como nos relatórios.
- **Velocidade:** + e − vão de 1 passo a cada 16 quadros a 64 passos por quadro. Com 6 passos por dia, um mês tem
  180 passos.
- **Malha com passo:** no quadro de 2048², a malha tem um vértice a cada 4 células (513 × 513 vértices), com a
  elevação média de um bloco de 5 × 5 células em volta. O estado e a superfície continuam célula a célula.
- **Exagero vertical:** 16× no quadro de Manaus e 8× no de Careiro (`--exaggeration=` muda).

`--area=careiro` abre o quadro de 15 km com a calibração, e `--scenario=careiro` continua abrindo o cenário da fase 4.

![Manaus e Careiro em 3D, setembro de 2026](img/manaus-3d-2026-09-constante.png)

Setembro de 2026 no fim do mês, com umidade constante e a área queimada observada ligada (tecla O). No alto, Manaus
(cinza claro) na margem norte do Rio Negro, que encontra o Solimões e forma o Amazonas. Em ciano, os pixels do AQ1km
que queimaram no mês; em cinza escuro, o que a simulação queimou. A janela termina o mês com 8.765 ha simulados e
19.507 ha observados, os mesmos números do relatório da `RegionRun` (3.724 + 5.041 e 7.805 + 11.702 ha): a janela,
na GPU, chega à mesma área simulada, ao hectare, que o replay na CPU.

![Manaus e Careiro em 3D, meio de outubro de 2023](img/manaus-3d-2023-10-chuva-efetiva.png)

Dia 16 de outubro de 2023, com chuva efetiva: no mês da crise de fumaça, o fogo queima dos dois lados do rio, de
Iranduba (a oeste) a Careiro (ao sul).

## A calibração fora de Careiro

A `RegionRun` roda o replay de 10 meses nos dois quadros, nos três modos de umidade, e compara com o AQ1km por pixel
de 1 km, como nas fases anteriores. No quadro de Manaus, separa as células dentro da caixa de Careiro das de fora. O
p0 de cada modo foi escolhido em Careiro, em agosto a novembro de 2023 (fase 11): fora de Careiro, nada foi ajustado.

### Onde está o fogo

| | Careiro | Resto do quadro de Manaus |
|---|---:|---:|
| Área | 236 km² | 3.539 km² |
| Focos VIIRS nos 10 meses | 1.894 | 3.610 |
| Queimado observado, out/2023 | 4.527 ha (19% da área) | 9.529 ha (2,7%) |
| Queimado observado, set/2026 | 7.805 ha (33%) | 11.702 ha (3,3%) |
| Focos em set/2024 | 7 | 518 |

O quadro de Careiro foi escolhido na fase 4 como o maior aglomerado de focos perto de Manaus, e é: com 6% da área,
tem 34% dos focos. Fora dele, o fogo é mais espalhado. E os meses que as fases 12 a 15 chamaram de calmos eram calmos
em Careiro, não na região: em setembro de 2024, Careiro teve 7 focos, e o resto do quadro teve 518, com 3.836 ha
queimados.

### O IoU

IoU dos 10 meses juntos, com os pixels somados. A média simples do IoU daria 1 a um mês sem nada observado nem
simulado (outubro de 2025 em Careiro), o que inflaria a média.

| | Careiro (quadro de 15 km) | Manaus, dentro de Careiro | Manaus, fora de Careiro |
|---|---:|---:|---:|
| Focos (pixel com foco = queimado) | 0,331 | 0,332 | 0,150 |
| Tempo diário | 0,321 | 0,329 | **0,175** |
| Umidade constante | 0,318 | 0,267 | 0,142 |
| Chuva efetiva | **0,350** | **0,358** | **0,175** |

- **Dentro de Careiro, o quadro grande reproduz o pequeno.** O IoU muda pouco com o tempo diário e com a chuva
  efetiva. Com umidade constante, cai de 0,318 para 0,267: o fogo de fora entra na caixa de Careiro, sobretudo em
  agosto de 2023 (2.676 contra 1.121 ha simulados) e em outubro de 2026 (3.026 contra 2.199 ha).
- **Fora de Careiro, todo IoU cai pela metade, inclusive o da referência dos focos** (de 0,33 para 0,15). A queda não
  é da calibração: com o fogo espalhado em manchas pequenas, cada pixel de 1 km erra mais, para qualquer previsão.
- **Em relação à referência, a calibração vale fora de Careiro como vale dentro.** Fora, o tempo diário e a chuva
  efetiva (0,175) ficam acima da referência dos focos (0,150); dentro, ficam perto dela. A umidade constante, que a
  fase 12 escolheu para a previsão de setembro de 2026, fica abaixo da referência fora de Careiro (0,142).
- **Setembro de 2026 é o mês em que o IoU mais cai de dentro para fora:** dentro, a umidade constante chega a
  0,640; fora, a 0,169, com só 5.041 ha simulados para 11.702 observados.

## Leitura

- **O 3D agora mostra o modelo dos relatórios.** A janela abre qualquer mês de 2023 a 2026 com a propagação
  calibrada, e termina o mês com a mesma área simulada dos relatórios.
- **Careiro não representa a região inteira.** É o lugar com mais fogo, e as conclusões das fases 12 a 15 sobre os
  meses calmos valem para ele, não para os arredores de Manaus.
- **A calibração não piora fora de onde foi feita.** O que piora é a pontuação de qualquer previsão quando o fogo
  fica espalhado.
- **Para a fumaça, o quadro ainda é pequeno.** Os 61 km cobrem Manaus e os focos mais próximos, mas a fumaça que chega
  à cidade vem também de focos a centenas de quilômetros. Um modelo de fumaça precisaria de uma grade bem maior, com
  células de quilômetros, separada da grade de 30 m do fogo.

## Limites

- **Um ponto de tempo para 61 km:** o vento e a umidade vêm do ponto do ERA5 em Careiro. No quadro grande, a chuva de
  um lado do rio vale para o outro.
- **AQ1km:** o produto mensal de 1 km do MODIS perde queimadas pequenas, e fora de Careiro elas são a maioria.
- **Treino e teste:** os meses de 2023 são de treino em Careiro e de teste fora dele; os de 2024 a 2026 são de teste
  nos dois.
- **Bordas da caixa:** "dentro de Careiro" no quadro grande não é o mesmo que o quadro de Careiro: o fogo atravessa a
  borda nos dois sentidos, e os pixels do AQ1km cortados pela borda contam só com as células de cada lado.
- **Relevo:** o SRTM mede o topo da copa, não o chão, e o exagero de 16× amplia esse ruído. Com o passo 4 da malha, o
  relevo de cada vértice é a média de um bloco de 5 × 5 células (150 m).
- **Desempenho:** na Intel UHD, o quadro de 2048² rodou a uns 12 quadros por segundo com 4 passos por quadro e a 23
  com 2.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:region
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu --observed"
```

A `region` leva de 6 a 8 minutos com memória livre (uns 3 GB) e escreve `pyrosim-app/results/regiao/regiao.txt`,
salvo a cada mês. Na primeira vez, baixa os dois blocos do WorldCover que faltavam (S03W063 e S03W060, 32 MB juntos).
Na primeira tentativa, com pouca memória livre, a rodada foi interrompida depois de 8 meses e 15 minutos.
