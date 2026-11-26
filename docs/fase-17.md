# Fase 17 — A interface do 3D: andar pelo mapa, nomes, focos e painéis

A fase 16 levou a propagação calibrada para a janela 3D, mas a janela ainda era só o terreno: a câmera girava em
volta do centro, nada tinha nome, e os números ficavam no console. Esta fase transforma a janela num mapa que se
explora: dá para andar por ele, a cidade e os rios têm nome, cada foco de calor é um marcador com os seus dados, e
painéis mostram o tempo do dia, o fogo e os destaques do mês.

![Painéis, nomes e focos em setembro de 2026](img/manaus-painel-2026-09.png)

Dia 16 de setembro de 2026, com umidade constante. À esquerda, a situação, o tempo do dia e o fogo, com os focos
por dia; à direita, os destaques do mês e a legenda. No mapa, os nomes, o contorno do quadro de Careiro, os focos de
hoje (laranja, com brilho) e os de dias anteriores (pontos vermelhos).

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | Andar pelo mapa: W A S D, setas, botão direito, Q/E, Page Up/Down, ir para os lugares | feito |
| 2 | Mapa semirreal: cores por cobertura do solo, ruas na cidade, brilho na água, névoa e exagero ajustável | feito |
| 3 | Texto por cima do 3D: atlas de fonte (stb_truetype) e um segundo pipeline, 2D e transparente | feito |
| 4 | Nomes: Manaus, Iranduba, Careiro da Várzea, Encontro das Águas, aeroporto e os três rios | feito |
| 5 | Focos como marcadores, com cartão de dados ao clicar; dias sem chuva e risco de fogo lidos do INPE | feito |
| 6 | Painéis: situação, tempo do dia, fogo, destaques, seleção, legenda, ajuda, bússola e escala | feito |

## Andar pelo mapa

| Tecla ou mouse | O que faz |
|---|---|
| W A S D ou setas | anda para a frente, para trás e para os lados, na direção em que a câmera olha |
| Botão direito + arrastar | arrasta o mapa |
| Arrastar | gira a câmera em volta do ponto olhado |
| Q / E | gira para os lados |
| Page Up / Page Down | inclina |
| Roda do mouse | aproxima e afasta |
| 1 a 9 | voa até um lugar com nome (a lista aparece no console ao abrir) |
| 0 ou Home | volta ao mapa inteiro |
| Clique | mostra os dados do foco (a até 12 pixels) ou do ponto do terreno |
| G | voa até o foco ou ponto selecionado |
| Ctrl + clique | acende o fogo (antes, era o clique simples) |
| V | exagero do relevo: 1, 2, 4, 8 ou 16 vezes |
| L / F / O | liga e desliga os nomes, os focos e a área queimada observada |
| Tab / H | esconde os painéis / mostra a ajuda |
| Espaço / R / + / − | pausa / recomeça o mês / velocidade |

A velocidade de andar acompanha a distância: perto do chão, anda devagar; de longe, anda quilômetros por segundo. O
ponto olhado acompanha o relevo, para a câmera girar em volta do chão, e não sai do mapa.

## Mapa semirreal

- **Cores por cobertura do solo:** cada célula guarda a classe do ESA WorldCover, e o shader a pinta com uma cor
  próxima da natural (floresta verde-escura, pasto verde-claro, agricultura amarelada, área alagável verde-acinzentada,
  cidade cinza, água azul-escura). Um ruído fixo por célula tira a cor chapada.
- **Cidade:** linhas mais escuras a cada 4 células (120 m) fazem a mancha urbana ler como cidade de perto. **As ruas
  são um padrão visual, não as ruas reais.**
- **Água:** superfície plana com o brilho do sol refletido conforme a posição da câmera.
- **Névoa:** a cor vai para a do céu com a distância (metade da mistura a uns 112 km no quadro de Manaus).
- **Relevo:** o exagero padrão do quadro de Manaus caiu de 16 para 8 vezes, porque de perto o ruído do SRTM virava
  montanha. A tecla V muda o exagero na hora: o shader escala a altura e a inclinação, sem refazer a malha.

## Texto e painéis

O texto é desenhado na própria janela Vulkan. O `FontAtlas` rasteriza, com o stb_truetype do LWJGL, os caracteres de
32 a 255 (Latin-1, com os acentos do português) da Segoe UI em quatro tamanhos, numa imagem de 1024 × 1024. No pé da
imagem ficam um quadrado branco (retângulos e linhas) e um disco de borda suave (marcadores). O `OverlayBatch` monta,
a cada quadro, os triângulos 2D em pixels, e o `OverlayRenderer` os desenha depois do terreno, no mesmo passe, com
transparência e sem profundidade.

Os nomes ficam em cima do que nomeiam: cada cidade vai para a célula de área urbana do WorldCover mais próxima, e
cada rio para a de água, a até 4 km do ponto aproximado.

### Os focos

Os focos VIIRS do mês viram marcadores: os de hoje em laranja, com brilho pulsante e tamanho pela potência radiativa
(FRP); os de dias anteriores em pontos vermelhos. Clicar num foco abre o cartão:

| Campo | De onde vem |
|---|---|
| Satélite, hora de Manaus (UTC−4), município, FRP | CSV mensal do INPE |
| Dias sem chuva e risco de fogo | CSV mensal do INPE (lidos a partir desta fase; −999 vira "sem dado") |
| Cobertura | WorldCover na célula do foco |
| Na simulação, agora | estado da célula no passo atual |
| AQ1km no mês | se o pixel de 1 km do foco foi marcado como queimado |
| Distância de Manaus | do centro da cidade, em km |

![O foco de maior FRP de setembro de 2026](img/manaus-foco-2026-09.png)

O foco de maior potência de setembro de 2026: 325,6 MW às 14h13 de 30/09, em Iranduba, a 9,7 km do centro de Manaus,
em área alagável herbácea, junto de uma mancha urbana. A simulação queimou a célula dele, e o AQ1km não marcou o
pixel. Em volta, o que a simulação queimou (cinza-escuro), o fogo ativo (laranja) e os focos dos outros dias
(vermelho).

### Os destaques do mês

Calculados uma vez, ao abrir o mês (`MonthInsights`). Em setembro de 2026, no quadro de Manaus:

- **Pico:** 22/09, com 246 focos (20% do mês).
- **Dia mais seco:** também 22/09, com umidade mínima de 29%.
- **Chuva no mês:** 70 mm em 13 dias.
- **A até 25 km do centro de Manaus:** 186 focos.
- **No quadro de Careiro:** 50% dos focos.
- **Municípios com mais focos:** Careiro (534), Careiro da Várzea (495) e Iranduba (161).
- **Maior FRP:** 325,6 MW em 30/09, em Iranduba.

Os dias são os do UTC, como no replay; a hora no cartão do foco é a de Manaus.

## Verificação

- **Testes:** 294 no build com `--rerun-tasks`, sem falhas nem testes pulados; 27 são novos (atlas de fonte, lote 2D,
  câmera, superfície, lugares, destaques e a leitura do INPE). Os 11 mutantes conferidos morreram.
- **A simulação não mudou:** a janela termina setembro de 2026 com IoU 0,320 e 8.765 ha, como na fase 16.
- **Desempenho:** na Intel UHD, com os painéis, o quadro de 2048² rodou a 7–19 quadros por segundo na média das
  capturas, conforme os passos por quadro e o zoom.

## Limites

- **Fonte do sistema:** a janela procura a Segoe UI ou a Arial (Windows) e a DejaVu Sans (Linux). Sem nenhuma, abre
  sem textos nem painéis.
- **Nomes sem oclusão:** um nome atrás de um morro continua aparecendo, e os painéis cobrem parte do mapa (Tab esconde).
- **Marcadores na célula de 30 m:** o pixel do VIIRS tem 375 m; o marcador fica no centro dele.
- **Semirreal, não fotográfico:** as cores vêm das classes do WorldCover, não de imagem de satélite, e as ruas da
  cidade são um padrão.
- **Tempo de um ponto:** o painel do tempo mostra o ERA5 do ponto de Careiro, o mesmo que a propagação usa no quadro
  inteiro.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu"
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu --select=strongest"
```

A segunda abre com a câmera no foco de maior FRP do mês e o cartão dele aberto. `--place=N` começa perto do lugar N, e
`--hud=off` desenha só o terreno.
