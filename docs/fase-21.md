# Fase 21 — Estradas como aceiro

Pedido: seguir o roteiro para a fase 21, com as vias do OpenStreetMap barrando o fogo e uma rodada nova para medir o
efeito.

## O plano

| Fase | O que é |
|---|---|
| 20 | A geografia da cidade e os filtros de dia, mês e ano (PR #21) |
| **21** | **Estradas como aceiro: as vias do OpenStreetMap barram o fogo, com uma rodada nova para medir o efeito (esta)** |
| 22 | Mapa regional de uns 1.000 km, para alcançar os focos da fumaça de agora |
| 23 | Fumaça até Manaus: transporte pelo vento, comparado com medições de PM2.5 |
| 24 | Modelo físico avançado (Rothermel) e validação contra incêndios históricos |

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `Landscape.withBarriers`: cópia do terreno com barreiras a mais, sem mexer no original | feito |
| 2 | `Firebreaks`: vias principais ou todas as ruas do OSM viram barreira; passagens na diagonal fechadas | feito |
| 3 | Foco VIIRS que cai na via acende a célula livre mais perto do ponto do foco | feito |
| 4 | `OsmMap.city(grade, caixa)`: as ruas do quadro de Manaus, já no cache, na grade de Careiro | feito |
| 5 | `FirebreakRun` (`:pyrosim-app:firebreak`): 10 meses, 3 modos, 3 terrenos, p0 de novo e 5 sementes | feito |
| 6 | Janela 3D com aceiro (`--firebreaks=all\|major\|none`), linha "Aceiro" e célula de via no painel | feito |
| 7 | Comparação regional da fase 20 rodada de novo: relatório idêntico | feito |
| 8 | Mapa da diferença em set/2026: vias, o que o aceiro salvou e o que queimou só com ele | feito |

## Como a via vira aceiro

O mapa do OpenStreetMap da fase 19 já tinha, em cada célula de 30 m, o código da feição: zona, aeroporto, rua ou via
principal. Agora as células de via podem virar barreira, como a água e a cidade já eram:

- **Que vias:** "vias principais" (motorway a secondary, e pistas de pouso) ou "todas as ruas" (também tertiary,
  residential, unclassified e living_street). Zonas e aeroportos não viram aceiro.
- **Ponte continua água:** a via que passa sobre o rio não conta como aceiro novo.
- **A diagonal:** o fogo da simulação passa para os 8 vizinhos, e a via desenhada na diagonal deixa um buraco em cada
  degrau: de (1, 0) para (0, 1), passando por cima de (0, 0)–(1, 1). Em cada bloco de 2 × 2 com barreira só numa
  diagonal (uma delas de via) e as outras duas células livres, uma das livres vira aceiro. A via diagonal fica com um
  degrau de largura a mais, e o fogo não atravessa. Um teste solta o fogo dos dois lados de uma via na diagonal e de
  uma via que encosta no rio pela quina.
- **Passagens só de água ficam:** o terreno sem estradas é o mesmo de antes, célula por célula.
- **Foco na via:** o pixel do VIIRS tem 375 m, e o foco de beira de estrada queima o mato do lado. Se a célula do foco
  virou aceiro, acende a vizinha sem barreira com o centro mais perto do ponto do foco. Nos 10 meses, só 4 dos 1.894
  focos de Careiro caíram numa célula de via.

No quadro de Careiro (512 × 512 células de 30 m, 260.463 que podem queimar):

| Terreno | Células de aceiro | Das que queimavam | Via de 30 m | Focos na via (10 meses) |
|---|---:|---:|---:|---:|
| Vias principais | 1.465 | 0,56% | 44 km | 2 de 1.894 |
| Todas as ruas | 2.439 | 0,94% | 73 km | 4 de 1.894 |

## O efeito na área queimada

`FirebreakRun` roda o replay dos focos VIIRS nos mesmos 10 meses da comparação regional (ago-nov/2023, set-out de
2024 e 2025, set-out/2026), nos 3 modos de umidade e nos 3 terrenos. A referência é a de sempre: o AQ1km do INPE.

O terreno sem aceiro deu os números de antes, mês por mês (umidade constante em setembro de 2026: 0,644; tempo diário:
0,412; chuva efetiva: 0,522).

### Com o mesmo p0

IoU dos meses juntos (pixels somados), com o p0 de cada modo:

| Modo | Terreno | 2023 (treino) | 2024-2025 (calmos) | 2026 (teste) |
|---|---|---:|---:|---:|
| Tempo diário (p0 0,6) | sem aceiro | 0,345 | 0,050 | 0,337 |
| | vias principais | 0,323 | 0,050 | 0,326 |
| | todas as ruas | 0,319 | 0,053 | 0,315 |
| Umidade constante (p0 0,7) | sem aceiro | 0,321 | 0,031 | 0,471 |
| | vias principais | 0,343 | 0,033 | 0,471 |
| | todas as ruas | 0,346 | 0,019 | 0,483 |
| Chuva efetiva (p0 0,6) | sem aceiro | 0,333 | 0,130 | 0,438 |
| | vias principais | 0,316 | 0,136 | 0,438 |
| | todas as ruas | 0,318 | 0,095 | 0,432 |

O aceiro tira área de todos os modos. Em setembro de 2026, com umidade constante, a área simulada cai de 3.592 para
3.393 ha com todas as ruas (−6%); em outubro, de 2.199 para 1.912 ha (−13%). O fogo encosta em 307 das 2.439 células
de via em setembro de 2026. Onde o modelo já queimava de menos (tempo diário e chuva efetiva), o IoU cai um pouco; onde
queimava de mais em alguns meses (umidade constante em out/2023, 5.725 contra 4.529 ha), sobe um pouco.

### Com o p0 escolhido de novo

Em ago-nov/2023, pelo IoU médio dos 4 meses (p0 de 0,4 a 1,0), o p0 escolhido não muda com o aceiro em nenhum dos
3 modos: 0,6, 0,7 e 0,6. O teste é o mesmo da tabela de cima.

### O sorteio

A propagação sorteia, a cada passo, quais células pegam fogo. As diferenças de cima são de uma semente só (a de
sempre, 2026). Com 5 sementes e o p0 de cada modo, a diferença pareada (com aceiro menos sem aceiro, mesma semente):

| Modo | Terreno | 2023: diferença média (menor a maior) | 2026: diferença média (menor a maior) | Área simulada 2023 / 2026 |
|---|---|---:|---:|---:|
| Tempo diário | vias principais | −0,010 (−0,030 a +0,008) | −0,002 (−0,011 a +0,000) | ×0,93 / ×0,98 |
| | todas as ruas | −0,014 (−0,030 a +0,003) | −0,013 (−0,033 a +0,004) | ×0,90 / ×0,93 |
| Umidade constante | vias principais | +0,008 (−0,010 a +0,023) | +0,003 (−0,003 a +0,019) | ×0,88 / ×0,97 |
| | todas as ruas | +0,014 (−0,009 a +0,025) | +0,009 (+0,000 a +0,019) | ×0,85 / ×0,93 |
| Chuva efetiva | vias principais | −0,005 (−0,017 a +0,005) | −0,004 (−0,010 a +0,000) | ×0,91 / ×0,99 |
| | todas as ruas | −0,006 (−0,016 a +0,002) | −0,008 (−0,020 a +0,000) | ×0,89 / ×0,95 |

- **O efeito tem sinal por modo:** com umidade constante e todas as ruas, o IoU de 2026 não caiu em nenhuma das 5
  sementes; com chuva efetiva, não subiu em nenhuma.
- **Mas é pequeno:** a diferença média fica abaixo de 0,015, menor que a variação do próprio IoU entre as sementes (de
  0,425 a 0,483 em 2026, com umidade constante e todas as ruas).
- **A semente de sempre estava no alto:** com umidade constante e sem aceiro, o IoU de 2026 da semente 2026 é 0,471; a
  média das 5 é uns 0,445 (IoU médio com aceiro menos a diferença média). Os números de uma semente só das fases
  anteriores carregam essa sorte.

### O mapa

Setembro de 2026, umidade constante, quadro de Careiro (2 pixels por célula, norte para cima): as vias em branco, o
que queimou só sem aceiro em âmbar e o que queimou só com aceiro em magenta. O queimado nos dois fica cinza escuro.

![Diferença do aceiro em setembro de 2026](img/aceiro-2026-09.png)

O âmbar fica colado nas vias do canto noroeste: sem aceiro, o fogo passava da estrada norte-sul para o oeste e da
leste-oeste para o sul; com aceiro, para na via. São os 199 ha a menos do mês (3.592 para 3.393 ha). Os pontos
magenta, dentro do queimado, são o sorteio: depois que os dois estados se separam, uma célula tem vizinhos queimando
diferentes, e o mesmo número sorteado dá outro resultado. Na via do centro-leste, onde o fogo também encosta, as duas
cores aparecem pouco; longe das vias, o mapa é o mesmo.

### Na janela 3D

No quadro de Manaus (2048² células), todas as ruas dão 78.360 células de aceiro. Em setembro de 2026, com umidade
constante e a semente de sempre, a área simulada no fim do mês cai de 8.765 para 8.067 ha (−8%), e o IoU do quadro
inteiro fica igual: 0,320 sem aceiro e 0,321 com. O painel ganhou a linha "Aceiro", e a célula de via clicada diz
"não queima (aceiro: via do OSM)".

![Janela 3D com o aceiro](img/aceiro-janela-2026-09.png)

### A decisão

Com todas as ruas, o aceiro tira de 5% a 15% da área simulada (só com as vias principais, de 1% a 12%) e não muda o p0
de nenhum modo. O efeito no IoU fica dentro do sorteio, com o sinal dependendo de o modo queimar de mais ou de menos.
Na janela 3D, o aceiro com todas as ruas fica ligado por padrão, porque no leito da estrada não há combustível e o
ajuste não piora além do sorteio; `--firebreaks=none` volta ao terreno de antes. A previsão e a comparação regional
seguem sem aceiro, com os números das fases anteriores.

## Verificação

- **Testes:** 345 no build com `--rerun-tasks`, sem falhas nem testes pulados; 16 são novos (o terreno com
  barreiras, o aceiro, a caixa do OSM, o foco na via, as células encostadas, o IoU somado e o mapa da diferença).
- **Mutantes:** os 15 conferidos morreram: vias principais pegando as ruas, ponte contando como aceiro, cada um dos
  dois fechamentos da diagonal desligado, passagem só de água fechada, foco ficando na via, primeiro vizinho livre em
  vez do mais perto, vizinho na água servindo, barreira nova só onde já era, cópia dividindo o combustível, caixa sem
  o leste, replay ignorando o aceiro, só o queimado contando como encostado, mês vazio valendo 1 e as cores do mapa
  trocadas.
- **O terreno sem aceiro não mudou:** o replay sem aceiro deu os números da fase 20 em todos os meses e modos.
- **Fase 20:** a comparação regional completa, interrompida por falta de memória na entrega da fase 20, rodou de novo:
  relatório idêntico ao de antes da leitura nova do INPE, linha por linha, fora o tempo (807 s, pico de 507 MB de heap).
  O documento e o PR #21 foram corrigidos.

## Limites

- **O OSM de Careiro é magro:** 73 km de via no quadro de 15 km, e a consulta da fase 19 só pede vias de carro; os
  ramais de terra marcados como `track` ficam de fora. O aceiro só barra o fogo onde a via está no mapa.
- **A via tem 30 m:** a célula é mais larga que a estrada de terra (uns 6 a 10 m) e que a BR-319. Barreira total
  numa célula de 30 m superestima o aceiro de uma estrada estreita, e o modelo não tem fagulha que pula a estrada.
- **O AQ1km tem pixel de 1 km:** não mostra o fogo parando na beira da estrada; o IoU mede o efeito só pela área.
- **Só no replay de Careiro e na janela:** a previsão (`forecast`) e a comparação regional seguem sem aceiro.

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:firebreak
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu"
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu --firebreaks=none"
```

O relatório sai em `pyrosim-app/results/aceiro/aceiro.txt`. As vias são © colaboradores do OpenStreetMap (ODbL).
