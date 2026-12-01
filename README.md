# PyroSim GPU Engine

Simulador de propagação de incêndios florestais em tempo real, com cálculo na GPU e visualização 3D.
Projeto científico e educacional: o modelo não é calibrado para previsão operacional de incêndios reais.

## Status

**Fase 1 — Motor matemático (concluída).** Autômato celular em Java puro, desenvolvido com TDD:
regra de ignição, motor de uma thread e paralelo (resultado idêntico bit a bit), fator diagonal
calibrado por teste de isotropia, exportação PNG/CSV e uma demonstração sem janela. 83 testes.
Quadro de tarefas, convenções e decisões em [docs/fase-1.md](docs/fase-1.md).

| Passo 100 | Fim (passo 522, 994,7 ha) |
|---|---|
| ![passo 100](docs/img/demo-passo-100.png) | ![final](docs/img/demo-final.png) |

Demonstração 512 × 512 (células de 10 m), vento para leste-nordeste. Cinza: queimado; laranja: frente
ativa; azul: rio e lago. O rio segura o fogo ao norte, e a faixa úmida em volta do lago fica intacta.

**Fase 2 — Aceleração na GPU (concluída).** O mesmo autômato roda na GPU Intel UHD via TornadoVM 8.1 (OpenCL),
com kernel só em `float` (a GPU não tem precisão dupla). Em 120 passos ressincronizados e em trajetórias de 250
passos, CPU e GPU deram resultado idêntico célula por célula; a demonstração acima sai igual byte a byte nos dois.
Detalhes em [docs/fase-2.md](docs/fase-2.md).

| Grade | CPU 1 thread | CPU paralelo | GPU (com transferência) |
|---|---|---|---|
| 512² | 6,5 ms/passo | 2,7 ms/passo | **0,53 ms/passo** |
| 2048² | 104 ms/passo | 42,7 ms/passo | **4,3 ms/passo** |

Benchmark JMH num i3-1215U com Intel UHD integrada.

**Fase 3 — Visualização 3D com Vulkan (concluída).** Janela com o terreno em relevo e o incêndio em tempo real
(LWJGL 3.4.3, Vulkan 1.3 com dynamic rendering), simulação na GPU ou na CPU, ~52–54 quadros por segundo. Arrastar
gira, a roda aproxima, o clique acende o fogo. `./gradlew :pyrosim-app:viewer --args="--engine=gpu"`. Detalhes em
[docs/fase-3.md](docs/fase-3.md).

![visualização 3D](docs/img/viewer-3d.png)

**Fase 4 — Terreno real (concluída).** Careiro (AM), outubro de 2023, o maior aglomerado de focos VIIRS a até 150 km
de Manaus no mês da crise de fumaça: relevo SRTM (AWS Terrain Tiles), cobertura do solo ESA WorldCover 10 m, 659
focos do INPE e vento ERA5 do Open-Meteo, tudo aberto e baixado uma vez para `~/.pyrosim/cache`. No modo previsão,
a propagação a partir dos primeiros focos **não** antecipa os focos seguintes (razão 0,81 em relação ao acaso): o
fogo de Careiro veio sobretudo de ignições novas, e o modelo ainda não está calibrado. Detalhes em
[docs/fase-4.md](docs/fase-4.md).

| Cobertura (WorldCover) | Previsão: amarelo = foco alcançado, magenta = não | Careiro em 3D |
|---|---|---|
| ![cobertura](docs/img/careiro-cobertura.png) | ![previsão](docs/img/careiro-previsao.png) | ![3D](docs/img/careiro-3d.png) |

**Fase 5 — Calibração e focos (concluída).** A simulação usa vento e umidade diários. A propagação foi ajustada
com quatro meses de 2023 e avaliada em setembro e outubro de 2026, em Careiro. O IoU foi 0,412 e 0,095,
respectivamente, abaixo da referência baseada nos focos observados. Um modelo espacial de focos por cobertura
do solo e borda da floresta foi avaliado nos mesmos meses de 2026. [Método, resultados e comandos](docs/fase-5.md).

**Fase 6 — Onde o fogo começa (concluída).** A densidade dos focos VIIRS de 2023, suavizada por um núcleo
gaussiano de 2,4 km, previu onde surgiram os focos de setembro de 2026. A AUC foi 0,858, e 79% dos focos caíram
nos 20% de células com maior densidade. Em outubro, o fogo foi para áreas novas, e a AUC caiu para 0,475. A
classe de cobertura ficou em 0,577 nos dois meses juntos. O desvio do núcleo foi escolhido com 2024, sem olhar 2026.
[Método, resultados e limites](docs/fase-6.md).

![persistência](docs/img/careiro-persistencia-2023.png)

Densidade dos focos de 2023 (do escuro ao laranja). Ciano: focos de setembro de 2026; magenta: outubro.

**Fase 7 — Previsão sem os focos do mês (concluída).** As ignições são sorteadas de um mapa, e o modelo da fase 5
propaga o fogo. Com a quantidade de ignições tirada dos focos do próprio mês, o mapa de persistência concentrado
deu IoU 0,210 em setembro de 2026, contra 0,146 com sorteio uniforme e 0,412 com os focos observados. Com a
quantidade prevista pelo tempo, o IoU caiu para 0,067. O modelo de umidade viu só 4 dias secos naquele mês, que
teve 608 focos, e em set/2024 houve 16 dias secos e 7 focos. A quantidade de queimadas, mais do que o lugar, é o
que falta prever. [Método, resultados e limites](docs/fase-7.md).

**Fase 8 — Quanto queima (concluída).** Em 625 blocos de 15 km a leste de Manaus, uma regressão de Poisson previu
os focos de agosto a novembro de 2026 com dados de antes de agosto. A perda de floresta acumulada desde 2001
(Global Forest Change) foi o melhor preditor: desvio de 59,7 por bloco, contra 149,9 dos focos do ano anterior. Para
Careiro, previu 405 focos contra 510 observados, mas errou 2024 e 2025 por seis vezes. Nenhum modelo acerta o
total do ano, que variou de 9 mil a 44 mil focos na região. A previsão completa de setembro de 2026, sem nenhum
dado de fogo do ano, ficou em IoU 0,070. [Método, resultados e limites](docs/fase-8.md).

**Fase 9 — Variação entre anos (concluída).** Uma série de 23 anos (2004–2026) com o satélite de referência do INPE
mostra que a seca da própria estação explica boa parte da variação do total de focos: a chuva de agosto a outubro
reduz o erro da média em 38%. Antes de agosto, quase nada prevê. O El Niño de maio a julho ganha só 6%, mas acerta
os anos de El Niño forte: em 2026, previu 2.369 focos contra 2.613. Anos como 2009, com muito fogo e clima normal,
apontam para causas humanas. [Método, resultados e limites](docs/fase-9.md).

![focos por ano](docs/img/interanual.png)

**Fase 10 — Seca acumulada (concluída).** A fase 9 sugeriu que o modelo de umidade não guardava a seca de meses. O
déficit hídrico acumulado (MCWD) foi testado nos focos diários de 2004 a 2026 e no replay de Careiro. Na média da
região, o fator de umidade do dia explica 44% do erro do total anual, mais que o déficit (24%), que não acrescenta
nada a ele. No replay, a calibração em 2023 rejeitou o termo de seca. Ele melhoraria 2026, mas só porque espalha
mais o fogo, já que Careiro teve menos déficit em 2026 do que em 2023. [Método, resultados e limites](docs/fase-10.md).

**Fase 11 — Transferência entre anos (concluída).** A propagação calibrada em 2023 queimava só 22% da área de
setembro de 2026. A causa é o tempo diário do ERA5: em 2026, ele põe chuva fraca em quase todos os dias de fogo, e o
modelo de umidade molha o combustível com qualquer chuva. Com umidade constante, o modelo calibra 2023 quase igual
(IoU 0,268 contra 0,275) e acerta setembro de 2026 com IoU 0,644. Pela primeira vez, a simulação supera a referência
dos pixels com foco (0,595). [Método, resultados e limites](docs/fase-11.md).

**Fase 12 — Previsão com umidade constante (concluída).** A previsão sem os focos do mês foi refeita com a propagação
da fase 11. Sem nenhum dado de fogo de 2026, setembro foi de IoU 0,07 para 0,19–0,21: as ignições vêm dos focos de
2023 e a quantidade, dos dias secos ou da perda de floresta. Com a quantidade observada, o mapa concentrado chega a
0,285. O custo são alarmes falsos maiores nos anos calmos, porque sem o tempo diário cada ignição a mais vira área.
[Método, resultados e limites](docs/fase-12.md).

![previsão completa](docs/img/careiro-previsao-completa-2026-09.png)

**Fase 13 — Chuva efetiva (concluída).** A propagação ganhou um terceiro modo, o tempo diário com a chuva efetiva
do FFMC canadense, que desconta os primeiros 0,5 mm de cada dia. Os alarmes falsos dos anos calmos voltam ao nível
do tempo diário ou ficam abaixo dele, mas a previsão completa de setembro de 2026 cai de 0,21 para 0,13. Com a
quantidade observada, chuva efetiva e mapa concentrado chegam a IoU 0,326, o melhor resultado do projeto com ignições
sorteadas. Nenhum modo é melhor em tudo. [Método, resultados e limites](docs/fase-13.md).

**Fase 14 — Quantas ignições (concluída).** A quantidade de ignições da previsão era calibrada em 2023. Na série de
23 anos do AQUA, 2023 é o segundo ano de mais focos em Careiro, e o tempo explica só 17% da variação entre anos (na
região, 44%). Mesmo assim, contar as ignições pela série longa (nível D) baixa o erro da contagem de 1,87 para 1,22
no log e corta os alarmes falsos dos meses calmos nos três modos, sem perder setembro de 2026. Com umidade constante,
o nível D chega a IoU 0,202 em setembro de 2026, com alarmes falsos de ×7,2, ×2,9 e ×1,8 (antes, ×12,5, ×9,4 e
×4,7). [Método, resultados e limites](docs/fase-14.md).

**Fase 15 — Sem o tempo do mês (concluída).** O nível D usava o tempo do ERA5 do próprio mês, como uma previsão do
tempo perfeita. Só com o que se sabe no fim do mês anterior, nenhuma previsão da contagem bate uma constante da série
longa, e o nível E (essa constante) leva setembro de 2026 de IoU 0,202 para 0,148 com umidade constante. Mesmo assim,
o E ainda tem menos área falsa que o B em 11 das 12 combinações de mês calmo e modo. Para uma previsão de verdade,
falta uma previsão sazonal do tempo com data de emissão conhecida. [Método, resultados e limites](docs/fase-15.md).

**Fase 16 — O 3D atualizado (concluída).** A janela 3D abre qualquer mês de 2023 a 2026 com a propagação calibrada,
nos três modos de umidade, num quadro de 61 km que inclui Manaus, o Encontro das Águas e Careiro (2048 × 2048 células
de 30 m, com mosaico de quatro blocos do WorldCover). A cidade aparece como cidade, a tecla O mostra a área queimada
observada, e o fim do mês bate, ao hectare, com o relatório. Fora de Careiro, todo IoU cai pela metade, inclusive o da
referência dos focos (0,33 para 0,15), mas o tempo diário e a chuva efetiva (0,175) continuam acima dela: a calibração
vale fora de onde foi feita. [Janela, resultados e limites](docs/fase-16.md).

```powershell
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu"
```

![Manaus e Careiro em 3D](docs/img/manaus-3d-2026-09-constante.png)

**Fase 17 — A interface do 3D (concluída).** A janela virou um mapa que se explora: W A S D, setas e o botão direito
andam pelo mapa, e as teclas de 1 a 9 voam até Manaus, Iranduba, Careiro da Várzea, o Encontro das Águas, o aeroporto
e os rios, que aparecem com nome. As cores vêm da cobertura do solo (floresta, pasto, agricultura, cidade, água), com
névoa e exagero do relevo ajustável. Cada foco VIIRS é um marcador; o clique abre o cartão com hora, satélite,
município, FRP, dias sem chuva, risco de fogo e o estado do ponto na simulação e no AQ1km. Painéis mostram o tempo do
dia, o fogo com os focos por dia e os destaques do mês. O texto é desenhado no próprio Vulkan, com um atlas de fonte do
stb_truetype. [Controles, painéis e limites](docs/fase-17.md).

![Painéis, nomes e focos](docs/img/manaus-painel-2026-09.png)

**Fase 18 — Agora: novembro de 2026, mapa regional e memória (concluída).** A janela abre o mês em curso (novembro de
2026: tempo do ERA5 até o último dia publicado, focos do INPE até hoje, sem AQ1km) e um mapa regional de 300 km em volta
do quadro simulado, com relevo, cobertura, as cidades em volta e os focos de fora (tecla 9). A memória foi medida
(`--memory`) e cortada sem mudar nenhum resultado: a janela passou de 169 para 18,6 MB/s de alocação e de 960 para
545 MB de processo, e a comparação regional, de 1.709 para 490 MB. Os focos de 23 a 25/11, os três dias com
mais focos do mês numa caixa de uns 1.000 km, estão quase todos fora dos 300 km. [Memória, mapa regional e
novembro](docs/fase-18.md).

![Mapa regional em novembro de 2026](docs/img/regional-2026-11.png)

**Fase 19 — A cidade (concluída).** Manaus ganhou as ruas e avenidas reais do OpenStreetMap, desenhadas na grade de
30 m, com pontes sobre os rios, zonas industriais e comerciais, o aeroporto e telhados de cores variadas com sombra. As
seis zonas administrativas e pontos conhecidos (Teatro Amazonas, Arena da Amazônia, Porto, Ponte Rio Negro) aparecem
de perto. No mapa regional, as vias principais ligam Manaus às cidades e povoados em volta, com os nomes do OSM. É
desenho: a propagação não usa as ruas. Os dados vêm do Overpass, lidos em fluxo, sem custo de memória visível.
[Dados, desenho e limites](docs/fase-19.md). Ruas e zonas: © colaboradores do OpenStreetMap.

![Manaus com as ruas do OpenStreetMap](docs/img/cidade-manaus-2026-09.png)

**Fase 20 — A geografia da cidade e os filtros (concluída).** O relevo da cidade, das ruas e dos rios sai liso no
desenho (o SRTM mede o topo dos telhados e da copa; a simulação continua no relevo de verdade). Uma barra de filtros
mostra os focos até o dia da simulação, só um dia ou o mês inteiro, e troca o mês e o ano sem fechar a janela, com o
mês novo carregado em segundo plano. A leitura do CSV do INPE passou a pular as linhas fora da grade antes de separar
as colunas: a troca de mês caiu de 4,6 GB para 913 MB de alocação e de 16 para 6 s. O roteiro ganhou a ordem das
próximas fases (21 a 24). [Relevo, filtros e limites](docs/fase-20.md).

![Filtro de um dia](docs/img/filtro-dia-2026-09-22.png)

**Fase 21 — Estradas como aceiro (concluída).** As vias do OpenStreetMap viram barreira na simulação, como a água e a
cidade, com as passagens na diagonal fechadas (o fogo passa para os 8 vizinhos); o foco que cai na via acende o mato
do lado. Em Careiro, são 2.439 células de via (73 km). Nos 10 meses da comparação, o aceiro com todas as ruas tira de
5% a 15% da área simulada e não muda o p0 de nenhum modo; com 5 sementes da propagação, o IoU muda menos de 0,015 em
média, com o sinal dependendo do modo, dentro do sorteio. A janela 3D usa o aceiro com todas as ruas
(`--firebreaks=none` desliga). [Aceiro, sorteio e limites](docs/fase-21.md).

**Fase 22 — O mapa até 1.000 km de Manaus (concluída).** Um anel de 2.000 km de lado, com células de 4 km, fica em
volta do de 300 km, com os focos do arquivo da América do Sul do INPE (o mapa pega as Guianas, a Venezuela e a
Bolívia). A cobertura vem do nível reduzido do WorldCover, lido aos pedaços pela internet (HTTP Range): pedidos de
64 KB em vez de ~1 GB de arquivos, e o cache dos 49 blocos tem 1,2 MB. Os focos do anel são calor no próprio
terreno, e o painel diz para que lado de Manaus e a que distância está o fogo do filtro. Em novembro de 2026, até o dia
25: 154.727 focos até ~1.000 km, 70% a leste (no Pará; Almeirim, Prainha e Uruará à frente), metade a mais de 754 km;
em 24 e 25/11, o vento em Manaus veio de leste, e 87% a 88% dos focos daqueles dias estavam desse lado. A rodada
`:pyrosim-app:farmap` faz as contas e o mapa.
[O mapa, os focos de novembro e os limites](docs/fase-22.md).

![O anel de 2.000 km em novembro de 2026](docs/img/mapa-2000km-janela-2026-11.png)

**Fase 23 — Fumaça até Manaus (concluída).** Cada foco VIIRS do quadrado de 2.000 km solta um puff de PM2.5 com a
massa pelo FRP, levado pelo vento de 925 e 850 hPa do GFS, e a rodada `:pyrosim-app:smoke` mede a fumaça em Manaus
hora a hora de agosto a novembro de 2023 a 2026. Ajustado em 2023 a 2025 e testado em 2026 contra os 16 sensores
PurpleAir de Manaus (com a correção da EPA), o modelo correlaciona 0,63 com o PM2.5 do dia e erra 20,4 µg/m³; sem o
vento, as mesmas fontes caem para 0,45, e as contagens de focos perto da cidade ficam em 0,34 a 0,40. Na fumaça de 23 a
26/11, 94% da fumaça simulada veio do leste e 80% de 500 a 1.000 km, do Pará; o modelo acompanha a subida, mas fica
muito abaixo do pico medido. A fase também trouxe a esteira de qualidade (`docs/ESTEIRA.md`): gate com cobertura e
SpotBugs, revisor independente e o `CLAUDE.md`. [Transporte, sensores e limites](docs/fase-23.md).

![A fumaça simulada em 25/11/2026](docs/img/fumaca-2026-11-25.png)

**Fase 24 — Rothermel (concluída).** A frente passa a andar pela física do combustível: o modelo de Rothermel (1972)
com as correções de Albini, conferido contra um teste da biblioteca behave do Serviço Florestal dos EUA (46,631688
cadeias/h, reproduzido até a quinta casa). O combustível vem dos modelos de Anderson pela classe do WorldCover. A
umidade do morto vem da tarde do ERA5, o vento é levado a meia chama, e a encosta sai do relevo. O fogo anda pelo
tempo mínimo de chegada com 16 vizinhos, num relógio só das horas de queima de cada dia, e as horas de queima `B` são
o único ajuste. A rodada `:pyrosim-app:rothermel` escolhe `B` = 2 h em ago–nov/2023 e compara com o autômato das
fases 5 a 21, rodado na mesma sessão com 5 sementes. Em 2026, o Rothermel tem IoU de 0,354, pouco acima do autômato
de tempo diário (0,323 a 0,348) e abaixo da umidade constante (0,419 a 0,471) e da chuva efetiva (0,414 a 0,444). Ele
queima 31% a mais que o observado em 2023 e 73% a menos em 2026: com o tempo médio do dia, um `B` só não acerta os
dois anos. [A física, a escolha de `B` e as sensibilidades](docs/fase-24.md).

![O Rothermel em set/2026 contra o AQ1km](docs/img/rothermel-2026-09.png)

**Fase 25 — Brasas (concluída).** O Rothermel ganha as brasas do fogo de superfície, como na behave:
- **A física:** a intensidade da linha de fogo, o comprimento de chama, a distância máxima de Albini (1979) e a
  probabilidade de ignição de Schroeder (1969), cada uma conferida contra um teste da própria behave (598,339039
  Btu/ft/s, 0,22005 milha, 0,54831705).
- **A simulação:** cada célula alcançada pela frente lança `n` brasas, que caem a favor do vento até a distância
  máxima e acendem com a probabilidade do lugar onde caem.
- **A física em Careiro:** no dia seco médio, as brasas do capim vão a 27–62 m e as do folhiço sob a copa, a 5–8 m.
  Atravessar uma via de uma célula pede 45 m, o que o dia médio só alcança em 4 dos 10 meses.
- **A rodada `:pyrosim-app:embers`:** com as ruas sem combustível, de 18 a 65 brasas pulam uma via em ago–nov/2023, e
  de 11 a 46 cruzam uma célula de água.
- **A escolha em 2023:** `n` = 0. As brasas só aumentam a área num ano em que o modelo já queima demais. O teste de
  2026 fica igual ao da fase 24 (0,354). Com brasas, ele subiria para até 0,367 (o melhor dos `n` testados), ainda
  longe do autômato (0,444), e escolher assim seria olhar o teste.

[A física das brasas, os saltos e a validação que falta](docs/fase-25.md).

![As brasas em set/2026, com as ruas sem combustível](docs/img/brasas-2026-09.png)

**Fase 26 — Vento da tarde (concluída).** O Rothermel e as brasas usavam a média vetorial do vento das 24 horas do
dia, mas a umidade do morto é a da tarde. A rodada `:pyrosim-app:afternoon` troca o vento pela média das 12–18 h
locais e escolhe de novo, em 2023, as horas de queima por dia (`B`) e as brasas por célula (`n`):
- **O vento:** a média do dia perde força porque a direção muda ao longo do dia, e o vento da tarde é 0,4 a 0,8 m/s
  mais forte. No dia seco médio, o capim anda de 27% a 64% mais rápido, e as brasas do capim vão a 37–87 m (antes,
  27–62 m): passam uma via de uma célula em 9 dos 10 meses, contra 4.
- **A área:** com o mesmo `B` de 2 h, o vento da tarde sobe o teste de 2026 de 0,354 para 0,378, mas recupera só 5% da
  área que faltava. A rajada e o vento hora a hora não foram testados.
- **A escolha de `B` fica frágil:** sem aceiro, um fogo pequeno (0,5 h) e um grande (2 h) dão quase o mesmo IoU em 2023
  (0,271 e 0,252). A escolha cai na ponta da grade, e o teste de 2026 despenca para 0,079. Com as ruas sem combustível,
  vence 2 h, e 2026 fica em 0,371 (vento do dia: 0,358).
- **As brasas:** 2023 escolhe `n` = 0 de novo; com as ruas e o mesmo `B`, os saltos de via em 2023 vão de 18–65 para
  40–210.
- **Decisão:** as rodadas `rothermel` e `embers` continuam com o vento do dia, e o vento da tarde fica disponível.

[O vento da tarde, a escolha frágil de `B` e os saltos](docs/fase-26.md).

![Set/2026 com o vento da tarde e meia hora de queima por dia](docs/img/vento-tarde-2026-09.png)

**Fase 27 — Fumaça na janela 3D (concluída).** A fumaça do modelo da fase 23 aparece na janela como um véu sobre o
terreno, nos três quadros (Manaus, 300 km e 2.000 km), no dia do filtro:
- **O modelo é o mesmo da fase 23:** focos VIIRS do quadrado de 2.000 km, vento do GFS e puffs da base. O campo do
  dia é a média de 4 grades (0, 6, 12 e 18 h UTC) de 125 × 125 células de 16 km. A escala e o fundo da fase 23
  passam a concentração para µg/m³. O valor de Manaus continua o exato da fase 23. Contra a tabela de 20 a 26/11/2026
  dela, seis dias batem, e 24/11 fica na beira do arredondamento.
- **A conta da grade:** feita ponto a ponto, levava de 775 a 1.082 s por mês. A gaussiana de cada puff, separada em
  linha e coluna (`PuffModel.addConcentrationGrid`), dá o mesmo campo em 39 a 43 s (novembro) e 46 a 57 s (setembro).
  Com 4 grades por dia, o véu do mês
  inteiro fica a menos de 1% da média exata em Manaus. O véu de um dia erra em média de 10% a 15%, e até 54%.
- **Na janela:**
  - o cálculo corre em segundo plano, com cache por mês;
  - a tecla P liga e desliga o véu, e `--smoke=off` abre sem ele;
  - o painel do fogo mostra a fumaça e o PM2.5 previsto em Manaus, e o cartão de uma célula de 4 km mostra a dela.
  - Com o cache, o véu fica 2 MB acima no heap (três rodadas de cada).

[O véu, a conta da grade e a memória](docs/fase-27.md).

![A janela em 24/11/2026, com o véu de fumaça](docs/img/fumaca-janela-2026-11-24.png)

**Fase 28 — Previsão de fumaça em Manaus (concluída).** A primeira fase da linha de uso prático: o PM2.5 de Manaus
para os próximos 3 dias, com os focos até ontem e o vento previsto.
- **O galho:** no fim de cada dia, o modelo de puffs da fase 23 é copiado e anda 3 dias com o vento previsto e com os
  focos de ontem repetidos. A rodada `:pyrosim-app:smokeforecast` faz a previsão de hoje.
- **O teste no passado:** `:pyrosim-app:smokehindcast` usa as previsões antigas do GFS, que a Open-Meteo só guarda a
  100 m, em 2024–2026, e compara com os 16 sensores PurpleAir de Manaus. Em 2026, o ano de teste:
  - **Para amanhã,** repetir o medido de hoje é quase imbatível (erro de 17,4 µg/m³).
  - **Para 2 e 3 dias,** o modelo erra menos: 18,8 e 21,6 com o vento previsto a 100 m, contra 24,2 e 27,4 da
    persistência. Esse vento também acerta mais dias de fumaça (20 e 22 de 32, contra 17 e 15), com mais alarmes
    falsos (19 contra 13). Com o vento analisado em 925/850 hPa (o melhor caso para os níveis da previsão ao vivo,
    cujo vento previsto não foi testado), o erro continua menor (21,6 e 23,4), mas os dias de fumaça acertados caem
    para 9 e 11.
- **A previsão emitida em 28/11/2026,** com os focos até 26/11 (para 27, 28 e 29/11):
  - supondo que os focos de 26/11 se repitam, a fumaça viria do leste (97%, de 500 a 1.000 km);
  - o modelo fica 4 vezes abaixo do medido em 26/11 (30 contra 124 µg/m³), então, para o nível, vale o medido em
    26/11.

[O teste no passado, os ventos e como ler a previsão](docs/fase-28.md).

**Fase 29 — Boletim diário de fumaça (concluída).** A previsão da fase 28 virou uma página por dia, para quem mora em
Manaus. `.\scripts\boletim.ps1` (ou `:pyrosim-app:bulletin`) grava `pyrosim-app/results/boletim/boletim.html`, um HTML
só, sem nada de fora, que se lê no celular. A página traz:
- **O medido:** a mediana dos sensores e o modelo nos últimos 7 dias, num gráfico.
- **Os próximos 3 dias:** em destaque, a previsão que errou menos no teste de 2026 naquela antecedência, com o erro
  típico e a faixa de qualidade do ar (as da EPA, mais a marca de 50 µg/m³ do padrão brasileiro de 24 h). A tabela
  completa traz o modelo, sem focos novos, a híbrida e a persistência.
- **Um aviso** quando o modelo fica abaixo do medido por mais que o erro dele.
- **De onde vem a fumaça,** e três mapas da fumaça prevista com os focos do último dia.

No boletim de 28/11/2026 (focos até 26/11), o destaque é 124 µg/m³ para 27/11 (a persistência, erro 17,4), 43 para
28/11 e 29 para 29/11 (o modelo, erros 21,6 e 23,4), com o aviso: em 26/11 o modelo ficou em 30 contra 124 dos
sensores. Os números são os mesmos da `smokeforecast`. Registrar a rodada diária no Agendador de Tarefas fica para o
usuário decidir; o comando está no documento.

[A página, as regras do destaque e do aviso, e os limites](docs/fase-29.md).

**Fase 30 — Episódios fortes (concluída).** Nos dias de muita fumaça, o modelo fica bem abaixo dos sensores. A
`:pyrosim-app:episodes` testou no passado três causas, cada uma com duas calibrações, com a regra de escolha fixada
antes. Em 2026, o teste:
- **(a) A camada de mistura do dia** (a camada limite do ERA5 em Manaus) piorou a correlação (0,63 para 0,43).
- **(b) Uma calibração que não encolhe os dias fortes** (eixo maior reduzido) quase dobrou os dias de fumaça
  acertados, com mais alarmes falsos.
- **(c) A queima pelo ciclo do dia** (cada foco solta 4 puffs ao longo de 24 h) subiu a correlação de 0,63 para 0,75,
  mas em 2023–2025 quase nada mudou.

A regra escolheu (c) com (b), mas no teste do passado da previsão ela piorou a previsão de 2 e 3 dias (a escala do eixo
maior dobra o viés da previsão). Por escolha do usuário, testou-se (c) com a calibração de antes: nos mesmos dias, o
erro do destaque do boletim foi de 22,9 e 24,5 para 22,2 e 24,4 µg/m³, e ela entrou no boletim por não piorar (não é
a ganhadora da regra, e a diferença é quase nenhuma). Os dias fortes continuam abaixo (em 27/11, 51 contra 127 µg/m³
dos sensores).

[As três causas, a regra, a previsão com cada modelo e as decisões tomadas depois de ver](docs/fase-30.md).

**Fase 31 — MapBiomas Fogo em 30 m (concluída).** O PyroSim passou a ler o Google Earth Engine com uma conta de
serviço (a chave fica em `~/.pyrosim`, fora do repositório), e a `:pyrosim-app:scars` mediu as brasas da fase 25 contra
a área queimada do MapBiomas Fogo em 30 m em Careiro (cada célula é quase um pixel).
- **As fontes discordam:** em ago–nov/2023, o monitor do MapBiomas viu 11.454 ha, a Coleção 5.1, 5.699 ha, e o AQ1km,
  9.381 ha.
- **A escolha das brasas depende da referência:** contra o monitor (fixado antes, por ser o único com 2026), a regra da
  fase 25 escolhe brasas (16 sem aceiro, 4 com as ruas); contra a Coleção 5.1, nenhuma. As diferenças são do tamanho do
  ruído das sementes.
- **As travessias de vias** (queimado dos dois lados de uma via de até 90 m), por 1.000 células queimadas, ficam mais
  perto das observadas no modelo com as ruas sem combustível e sem brasas: 2,3, 0,6 e 1,3 contra 2,0, 0,2 e 0,9 em
  2023, 2024–2025 e 2026. As brasas sobem a taxa.
- **As travessias de água** saem muito acima do observado em todos os modelos (de 1,1 a 2,8 por 1.000 células, contra
  0,05 em 2023 e 2026): o modelo queima dos dois lados de cursos d'água estreitos, e a realidade quase nunca.

[As fontes, a escolha de `n`, as travessias e os limites](docs/fase-31.md).

**Fase 32 — Só a parte do mapa em vista (concluída).** A janela passou a abrir sem esperar o mapa em volta e a desenhar
só os blocos do terreno que a câmera vê.
- **A medida:** a abertura agora diz o tempo de cada etapa. Com o cache quente, ela levava 11 a 14 s, e os anéis de
  300 e 2.000 km (relevo, cobertura, focos da América do Sul e estradas) eram 43% a 44% disso nas aberturas com a
  fumaça (42% a 46% nas sem).
- **Os anéis em segundo plano:** a janela abre só com o quadro simulado, e os anéis chegam alguns segundos depois. Em
  oito pares alternados na mesma versão, o primeiro quadro saiu em 7,9 s contra 12,0 s (medianas), mais cedo em todos
  os pares; os anéis aparecem na mesma hora de antes (mediana da diferença: −0,05 s). A primeira versão disso segurava
  as malhas dos anéis no `main` (28 MB a mais); corrigido, o heap vivo ficou igual ao de antes (135 MB).
- **Só os blocos na vista:** as malhas saem em blocos de 64 × 64 quadrados, e cada quadro desenha só os que estão
  dentro da vista. Perto de Manaus, são 7% dos triângulos. Na vista de abertura, a imagem com e sem o recorte sai igual
  pixel a pixel. O efeito na velocidade não
  foi mensurável nesta máquina: com vsync (o padrão), a janela fica no ritmo do monitor; sem (`--vsync=off`, só para
  medir), as diferenças entre pares (−28% a +39%) são ruído.
- **Depois da revisão:** o foco escolhido não some mais quando os anéis chegam, e uma trava por arquivo do cache impede
  que os anéis e a fumaça baixem o mesmo arquivo do INPE ao mesmo tempo. A medida sem vsync achou um defeito da fase 3:
  a captura podia cair se a swapchain fosse refeita no quadro dela; agora ela é gravada antes de apresentar o quadro.
- **A máquina tinha ruído:** duas séries de rodadas saíram lentas até nas etapas que não mudaram, e a comparação foi
  refeita alternando as duas formas na mesma versão (`--rings=sync` e `--culling=off` refazem o jeito antigo).

[A medida, os anéis, o recorte, o vazamento e os limites](docs/fase-32.md).

**Fase 33 — Baixo nível na carga e na memória (concluída).** A fumaça do mês passou a calcular só o dia novo, e a
abertura passou a ler os dados prontos de um cache binário, mapeado do disco.
- **A fumaça do dia:** no começo do último dia, os puffs vivos ficam num ponto de partida, com uma impressão digital das
  entradas até ali; no dia seguinte, o cálculo parte dele. Na janela, em três pares alternados, o primeiro cálculo do
  dia caiu de 208–251 s (o mês inteiro, como antes) para 7–10 s. Com dados reais, o mês retomado sai igual, bit a bit,
  ao calculado do zero.
- **A grade da fumaça:** a soma passou a parar a 6σ de cada puff. Longe dele, as contas caíam em números subnormais,
  muito lentos na CPU. Com uma hora de puffs, a grade ficou 2,2 vezes mais rápida; no mês real, pelo JFR, só 1,29 vez,
  e o mês inteiro, de 1,21 a 1,26 vez em duas rodadas. A grade continua em uns 86% do cálculo. A diferença ficou em
  1,08 × 10⁻⁷ do máximo (a tolerância, fixada antes, era 10⁻⁶), e o véu da janela saiu igual byte a byte.
- **O cache binário:** o relevo, a cobertura, as ruas e os focos já na grade, lidos por `FileChannel.map` (FFM do Java
  25). Em quatro pares alternados, o quadro caiu de 8,7–16,3 s para 0,7–2,9 s, e os anéis, de 8,5–30,6 s para
  1,1–3,3 s; a alocação dessas duas etapas, de uns 4,1 GB para uns 220 MB. As capturas saíram iguais byte a byte.
- **A memória, só medida:** dos 635 MB do processo com a GPU, o NMT da JVM vê 381 MiB (o heap, o GC, os 56 MiB dos
  arrays do TornadoVM no host); uns 254 MiB são das bibliotecas nativas (o driver Vulkan, o OpenCL, a LWJGL). Com a CPU,
  os buffers diretos caem a zero e o processo a uns 490 MB. O corte fica para a fase 34.
- **A máquina tinha ruído:** o mesmo cálculo levou de 167 a 496 s em lote; só as comparações alternadas na mesma versão
  contam (`--smoke=exact` e `--cache=off` refazem o jeito antigo).

[O ponto de partida, a grade, o cache, a memória e os limites](docs/fase-33.md).

**Fase 34 — O corte da memória fora do heap (concluída).** O terreno passou a existir uma vez só, fora do heap, e a
memória do processo ganhou uma medida por etapa.
- **O terreno numa cópia só:** o relevo, o combustível e a umidade saíram do heap para `MemorySegment` (FFM), com uma
  folga antes dos dados; o TornadoVM usa essa memória sem copiar (`FloatArray.fromSegmentShallow`). Com a GPU, o processo
  caiu de 632–635 para 554–557 MB, e o heap vivo de 134 para 77 MB. O cenário de Careiro saiu igual byte a byte ao da
  fase 33, com a CPU e com a GPU, e as capturas também.
- **O motor na CPU ficou dentro dos 5%** fixados antes, em 3 rodadas alternadas do JMH com a fase 33 (de −9,8% a +4,8%
  nos quatro casos; o ruído entre rodadas é maior que a diferença).
- **Para onde vai a memória:** com a GPU, uns 244 MiB ficam fora do NMT da JVM. Uns 66 MiB são o que o Vulkan pede ao
  driver (agora contado), uns 56 MiB são a cópia do terreno que o TornadoVM guarda no OpenCL, e o resto é o driver e as
  bibliotecas nativas. A criação do contexto do Vulkan dá um pico de uns 200 a 250 MB.
- **O GC ficou o G1:** o Serial tira os 51 MiB do G1 e pausa menos, mas fica com 380 MiB de heap comprometido, e o
  processo sobe uns 200 MB.
- **O próximo bloco do heap:** os 176.930 focos do anel de 2.000 km ocupam uns 30 MB em objetos.

[A medida por etapa, o terreno fora do heap, o JMH, o GC e os limites](docs/fase-34.md).

**Fase 35 — A abertura da janela (concluída).** A abertura ganhou a divisão por dentro, e o primeiro quadro chega uns
1,4 s mais cedo.
- **A virada do mês:** já em 1º de dezembro em UTC, a janela de novembro caía com HTTP 404, porque o mês fechado exigia o
  ERA5 completo e o AQ1km do INPE, que sai semanas depois. Agora o mês fica parcial enquanto o ERA5 não tem todos os
  dias, o AQ1km que ainda não saiu vira um aviso, e o cache do ERA5 recente é baixado de novo a cada dia.
- **A medida por dentro:** o maior pedaço único era o shaderc compilando os 4 shaders em toda abertura (1,1 a 1,2 s);
  depois, os primeiros passos (1,5 s com a GPU, com a compilação do kernel) e a malha (0,9 s).
- **Três cortes, escolhidos pelo usuário:** o SPIR-V guardado no cache, pelo SHA-256 do texto do shader; o kernel da
  GPU compilado em segundo plano (`withPreCompilation`); e o primeiro quadro antes dos passos e dos anéis (os anéis,
  prontos antes do laço pelo cache da fase 33, subiam para a GPU no quadro 0).
- **O resultado, em 5 pares alternados com cada motor:** o primeiro quadro foi de 5,7 para 4,1 s com a GPU e de 4,6
  para 3,5 s com a CPU (medianas), mais cedo em todos os pares; as capturas saíram iguais byte a byte.
- **O que fica no caminho:** o quadro (uns 1,0 s), a malha (0,9 s) e a verificação da GPU (uns 0,5 s).

[A virada do mês, a medida por dentro, os cortes e os limites](docs/fase-35.md).

**Fase 36 — A memória do heap (concluída).** Os focos do anel de 2.000 km passaram para colunas, e o heap vivo caiu
17 MB.
- **A medida antes:** os 178 mil focos em objetos (cada `FireDetection` com um `LocalDateTime` e até três `Float`)
  somavam 29,7 MB do histograma; o resto do heap são arrays de 4 MiB, abaixo dos 5 MB da regra.
- **As colunas (`DetectionColumns`):** uma lista de leitura que monta o foco só quando pedido, igual ao de origem; o
  cache binário devolve as próprias colunas, a ordem pela hora vai por uma chave `long`, a divisão em anéis pelos
  índices, o mapa de calor guarda uma vista (só os índices) e a bússola lê as partes sem juntá-las.
- **Três tentativas, todas medidas:** a primeira copiava as colunas em cada lugar e o heap só caiu 5 a 6 MB; a segunda
  passou no heap, mas os anéis ficaram mais lentos (1,5 para 2,6 s com a GPU); a terceira, com o cache e a ordem em
  colunas, passou nas tolerâncias.
- **O resultado, em 5 pares alternados com a fase 35:** o heap vivo depois do GC foi de 78 para 61 MB com a GPU e de
  86 para 68 e 69 MB com a CPU; os anéis ficaram prontos mais cedo (medianas de 2,3 para 2,1 s e de 1,4 para 0,8 s) e
  o processo encolheu de 24 a 34 MB. 28 das 29 capturas da fase 36 saíram iguais às da fase 35 byte a byte; a outra mostra a vista da tecla 9.
- **O que ficou:** a alocação da montagem dos anéis subiu de 127 para 145 MB (duas cópias de passagem), e o maior bloco
  do heap agora são os arrays de 4 MiB do quadro.

[A medida antes, as três tentativas, o histograma depois e os limites](docs/fase-36.md).

## Stack

| Camada | Tecnologia |
|---|---|
| Aplicação | Java 25 |
| Build | Gradle (wrapper) com toolchain Java 25 provisionado automaticamente |
| Computação GPU | TornadoVM — backend OpenCL ou SPIR-V (PTX/CUDA quando houver GPU NVIDIA) |
| Renderização | Vulkan via LWJGL |
| Shaders | GLSL → SPIR-V |
| Geoprocessamento | GDAL ou GeoTools |
| Testes | JUnit 6 + AssertJ |

### Hardware de desenvolvimento

GPU integrada Intel UHD Graphics (sem NVIDIA), com OpenCL e Vulkan 1.4 disponíveis.
O kernel é escrito uma vez em Java; o TornadoVM escolhe o backend. Por isso o módulo de GPU
se chama `pyrosim-gpu`, e não `pyrosim-cuda`.

## Módulos

| Módulo | Responsabilidade | Fase |
|---|---|---|
| `pyrosim-core` | Estado das células, ambiente, regra de ignição, métricas, interface `FireSimulation`; fumaça (`smoke`); Rothermel, brasas e tempo mínimo de chegada (`rothermel`) | 1, 23, 24, 25 |
| `pyrosim-cpu` | Motor em Java puro (1 thread e paralelo) — referência e baseline | 1 |
| `pyrosim-export` | PNG do estado (norte para cima, relevo sombreado) e CSV de métricas por passo | 1 |
| `pyrosim-app` | Demonstração sem janela, na CPU ou na GPU; aplicação com janela e controles (fase 3) | 1, 2, 3 |
| `pyrosim-gpu` | Motor TornadoVM (kernel float, perfil de tempo por passo) | 2 |
| `pyrosim-benchmark` | Benchmark JMH dos três motores e divisão do tempo da GPU | 2 |
| `pyrosim-vulkan` | Terreno 3D, frente de fogo, superfície por cobertura do solo, malha com passo, texto e painéis (atlas de fonte e camada 2D) | 3, 16, 17 |
| `pyrosim-geo` | Grade georreferenciada, relevo (AWS Terrain Tiles), cobertura (ESA WorldCover, com mosaico), focos (INPE), vento (ERA5) | 4, 16 |

## Modelo de propagação (MVP)

Probabilidade de ignição de uma célula a partir de um vizinho em chamas:

```
p = clamp( f_d · p0 · F · (1 − M)^α · exp(k_w · (W · d̂)) · exp(k_s · S), 0, 1 )
P_ignição = 1 − Π (1 − p_j)
```

- `f_d` vale 1 para vizinhos ortogonais e `diagonalFactor` para diagonais. Calibrado em **0,3** pelo teste de
  isotropia: com 1/√2 a diagonal ficava 9% a 25% mais rápida que o eixo.

- `d̂` aponta **do vizinho em chamas para a célula candidata**. Com `(dx, dy)` sendo o deslocamento
  da candidata até o vizinho, o alinhamento é `−(W · (dx, dy)) / distância`.
- `S` é positivo quando o fogo sobe o morro: `(elev[candidata] − elev[vizinho]) / (tamCélula · distância)`.
- A regra de ignição é uma aproximação por autômato celular. Rothermel está no roadmap do modelo físico avançado.

### Requisitos de corretude

- **Isotropia:** vizinhos diagonais estão a √2 de distância. Sem correção, a frente vira quadrado sem
  vento. O `IsotropyTest` mede, no plano e sem vento, a velocidade de chegada do fogo nos eixos e nas
  diagonais; com `diagonalFactor` 0,3 elas ficam a ±7% para p0 de 0,6 a 1. Custo: diagonais mais fracas
  sobem o limiar de percolação, e o fogo em condições fracas (p0 entre 0,3 e 0,4) apaga mais; p0 deve ser
  calibrado junto.
- **Double buffering:** cada passo lê um estado imutável e escreve em outro buffer.
- **Aleatoriedade reproduzível:** número aleatório derivado de hash inteiro de (semente, passo, célula),
  idêntico na CPU e na GPU.
- **Equivalência CPU × GPU:** não se exige trajetória idêntica (o `exp` da GPU difere em ULPs e uma única
  célula basta para divergir). O critério é: um passo a partir do mesmo estado coincide fora das células
  com `|r − p| < ε`, e a área queimada coincide estatisticamente em N sementes.
- **Benchmark honesto:** GPU comparada com CPU de 1 thread e CPU paralela, incluindo transferência de dados.

## Build

```
./gradlew build
```

Na primeira execução o Gradle baixa a distribuição e o JDK 25.

### Demonstração

```
./gradlew :pyrosim-app:run --args="results/demo"
```

Gera em `pyrosim-app/results/demo/` um PNG a cada 50 passos, o `final.png` e o `metricas.csv`
(`step,unburned,burning,burned,non_burnable,burned_area_ha`, vírgula e ponto decimal). No Excel em
português, importe o CSV indicando ponto como separador decimal.

Para rodar no motor de GPU: `--args="results/demo-gpu gpu"`. Sem dispositivo TornadoVM, a demonstração avisa
e roda na CPU.

### GPU e benchmark

- O TornadoVM vem do Maven Central; não precisa instalar nada além do driver OpenCL da placa. A JVM precisa de
  `--enable-native-access=ALL-UNNAMED` (os módulos `app`, `gpu` e `benchmark` já configuram).
- Os testes de GPU rodam com `-Dtornado.recover.bailout=False`, para nunca passarem executando o Java na CPU em
  silêncio; numa máquina sem OpenCL, eles são pulados.
- `./gradlew :pyrosim-benchmark:jmh` — benchmark dos três motores (≈ 4 min; resultado em
  `pyrosim-benchmark/build/results/jmh/results.csv`).
- `./gradlew :pyrosim-benchmark:gpuBreakdown` — quanto de um passo da GPU é kernel, transferência e despacho.

## Roadmap

1. Motor matemático em Java puro, com testes de vento, umidade, obstáculos, declividade e reprodutibilidade.
2. Aceleração TornadoVM, buffers duplos, comparação com a CPU.
3. Renderer Vulkan: janela, swapchain, malha do terreno, textura dinâmica da frente de fogo.
4. Terrenos reais: GeoTIFF, vegetação, ignição georreferenciada.
5. Meteorologia variável, calibração com área queimada e modelo espacial de focos.
6. Persistência espacial dos focos: onde o fogo começa.
7. Previsão da área queimada com ignições sorteadas, sem os focos do mês.
8. Quantidade de focos por estação, com perda de floresta e regressão de Poisson.
9. Variação entre anos: El Niño, Atlântico e chuva contra o total de focos (2004–2026).
10. Seca acumulada: déficit hídrico nos focos diários e no modelo de umidade.
11. Transferência entre anos: o tempo diário do ERA5 contra a umidade constante.
12. Previsão sem os focos do mês, com a propagação de umidade constante.
13. Chuva efetiva: um meio-termo entre o tempo diário e a umidade constante.
14. Quantas ignições: a série longa do AQUA em Careiro (2004–2026) e o nível D da previsão.
15. Sem o tempo do mês: quanto do nível D sobra com o que se sabe no fim do mês anterior (nível E).
16. O 3D atualizado: a propagação calibrada na janela, num quadro de 61 km com Manaus.
17. A interface do 3D: andar pelo mapa, nomes, focos com os seus dados e painéis.
18. Agora: o mês em curso, o mapa regional de 300 km e a memória medida e reduzida.
19. A cidade: as ruas, zonas e estradas do OpenStreetMap no 3D.
20. A geografia da cidade (relevo sem ruído nas áreas urbanas e nos rios) e os filtros de dia, mês e ano (concluída).
21. Estradas como aceiro: as vias do OpenStreetMap barram o fogo, com uma rodada nova para medir o efeito (concluída).
22. O mapa até 1.000 km de Manaus (2.000 km de lado), com os focos da América do Sul: alcança os focos da fumaça de agora (concluída).
23. Fumaça até Manaus: transporte pelo vento, comparado com medições de PM2.5 (concluída).
24. Rothermel: a velocidade da frente pela física do combustível, validada contra a área queimada histórica (concluída).
25. Brasas: focos novos à frente do fogo, que pulam estradas e rios (concluída).
26. Vento da tarde: o Rothermel e as brasas com o vento das 12–18 h no lugar da média do dia (concluída).
27. Fumaça na janela 3D: a pluma dos puffs da fase 23 desenhada sobre o mapa (concluída).
28. Previsão de fumaça em Manaus para hoje, amanhã e depois: o vento previsto e os focos de ontem, testada no passado contra os sensores e contra "amanhã igual a hoje" (concluída).
29. Boletim diário: a previsão de fumaça, os focos e de onde vem a fumaça numa página gerada todo dia (concluída).
30. Episódios fortes: três causas testadas no passado contra os sensores (a camada de mistura do dia, uma calibração que não encolhe os dias fortes e a queima pelo ciclo do dia); entrou a queima pelo ciclo do dia (concluída).
31. Saltos das brasas em 30 m com o MapBiomas Fogo: a área queimada em 30 m no lugar do AQ1km, a escolha das brasas de novo e as travessias de vias e rios (concluída).
32. Só a parte do mapa em vista: a janela abre sem esperar os anéis em volta e desenha só os blocos que a câmera vê; abertura e memória medidas antes e depois (concluída; menos detalhe longe ficou de fora, como possibilidade).
33. Baixo nível na carga e na memória: os dados já prontos num cache binário lido direto do disco (mapeado em memória, fora do heap) e a fumaça do mês mais rápida (202 s na janela em 29/11/2026), com só o dia novo calculado e a grade mais barata; a memória fora do heap medida, sem corte; medidas antes e depois (concluída; as malhas prontas no cache ficaram de fora, como possibilidade).
34. O corte da memória fora do heap, com a medida da fase 33: o que são os cerca de 254 MiB do processo fora do NMT da JVM (com a GPU), e o terreno numa cópia só (concluída; o GC ficou o G1, pela medida, e os focos em objetos ficaram de fora).
35. A abertura da janela: o tempo de cada etapa por dentro (a JVM antes do main, a fonte, o GLFW, o Vulkan, os shaders, a swapchain, a malha, o primeiro quadro) e o corte das maiores, com a imagem igual pixel a pixel (concluída; a virada do mês corrigida na fase; a malha pronta no cache ficou de fora).
36. A memória do heap: os focos em colunas (uns 30 MB em objetos na fase 34) e o que mais a medida apontar dentro da JVM (concluída; o heap vivo caiu 17 MB, e nada mais passou dos 5 MB da regra).
37. A fumaça calculada do zero: a grade, uns 86% do cálculo (fase 33), mais barata com uma tolerância fixada antes.
