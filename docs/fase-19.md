# Fase 19 — A cidade: as ruas de Manaus, as zonas e as estradas da região

Pedido: renderizar as zonas, deixar Manaus com cara de cidade e dar às outras cidades "uma mínima civilização de
mapa". Esta fase põe no 3D as ruas e estradas reais do OpenStreetMap, as zonas industriais e comerciais, o aeroporto,
as seis zonas administrativas de Manaus, pontos conhecidos e os nomes das cidades e povoados em volta.

![Manaus de perto, com as ruas do OpenStreetMap](img/cidade-manaus-2026-09.png)

Centro de Manaus a uns 9 km de altura: avenidas (cinza-claro) e ruas (cinza-escuro) do OpenStreetMap, telhados de
cores variadas com a sombra dos vizinhos mais altos, as zonas Centro-Sul e Sul, e o Teatro Amazonas, a Arena da
Amazônia e o Porto de Manaus.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `OsmXml`: leitura em fluxo do XML do Overpass (StAX), sem montar a árvore na memória | feito |
| 2 | `GridRaster`: linhas e polígonos na grade, com prioridade entre as feições | feito |
| 3 | `OsmMap`: ruas, pistas, zonas e aeroporto na grade de 30 m; vias e lugares no mapa regional | feito |
| 4 | Superfície e shader: ruas, avenidas, pontes, galpões, aeroporto e telhados com sombra | feito |
| 5 | Nomes: as seis zonas de Manaus, pontos conhecidos e as cidades e povoados do OSM em volta | feito |

## De onde vêm os dados

O OpenStreetMap (© colaboradores do OpenStreetMap, licença ODbL) pelo Overpass, uma consulta por caixa, guardada no
cache (`~/.pyrosim/cache/osm`):

| Consulta | Caixa | O que vem | Tamanho |
|---|---|---|---|
| Cidade | quadro de Manaus (61 km) | ruas, vias principais, pistas, zonas, aeroporto | 17 MB, 23.934 vias |
| Região | mapa regional (300 km) | vias principais e lugares com nome (cidade, vila, povoado) | 2 MB |

O servidor principal do Overpass recusou o pedido sem identificação (HTTP 406) e, com ela, respondeu que estava
lotado (HTTP 502). Dois espelhos falharam (502 depois de 251 s e 504). O espelho público do maps.mail.ru respondeu em
21 s. O `OsmMap` tenta o principal e, se ele falhar, o espelho. Os downloads do
projeto passaram a mandar uma identificação genérica (`PyroSim/0.19`), sem dado pessoal.

O Overpass responde 200 mesmo quando a consulta estoura o tempo, com os dados pela metade e um aviso de "runtime
error" no fim. O `OsmMap` confere o fim do arquivo e recusa a resposta cortada.

## Da linha ao byte

Cada feição vira um código na grade, e o maior ganha: via principal ou pista (4) > rua (3) > aeroporto (2) > zona
industrial ou comercial (1).

- **Linhas:** amostradas a cada meia célula ao longo de cada segmento, sem buracos. Na grade de 30 m, a via principal e
  a pista ocupam duas células; a rua, uma. No mapa regional (600 m), só as vias principais, com uma célula.
- **Polígonos:** as células cujo centro cai dentro (regra par-ímpar), só para vias fechadas.
- **Na superfície:** os códigos viram os tipos 12 a 15 do byte de superfície, por cima da cobertura do WorldCover.
  Ruas e vias passam sobre a água (as pontes); zonas e aeroporto não. O bit do queimado observado fica.

O XML é lido em fluxo (StAX): cada via é desenhada assim que termina, e só o mapa de 4 MB fica na memória. A janela
ficou com 533 MB de processo depois de pronta, contra 534 MB na fase 18 sem o OpenStreetMap.

## O desenho da cidade

- **Ruas e avenidas:** asfalto escuro para as ruas e cinza mais claro para as vias principais e as pistas do aeroporto.
- **Telhados:** com as ruas do OSM, a área urbana deixa o padrão falso da fase 17 e vira telhados de quatro cores
  (metal, fibrocimento, telha cerâmica e concreto), misturadas com um cinza comum, mais a sombra do vizinho mais alto a
  noroeste, de onde vem a luz. A altura de cada telhado é um ruído fixo por célula: não há prédios de verdade.
- **Zonas industriais e comerciais:** galpões cinza-azulados, com uma emenda a cada 3 células.
- **Aeroporto:** pátio verde-acinzentado, com as pistas por cima.
- **Nomes:** as seis zonas de Manaus em letra grande e translúcida, e pontos conhecidos (Teatro Amazonas, Arena da
  Amazônia, Porto de Manaus, Ponte Rio Negro, UFAM, Ponta Negra, Reserva Ducke e o Distrito Industrial), só de perto
  (a câmera a menos de 45 km). As posições são aproximadas.

![Estradas e cidades do mapa regional](img/estradas-regional-2026-09.png)

O mapa regional com as vias principais do OSM: a BR-174 para Presidente Figueiredo, a AM-010 para Rio Preto da Eva,
a AM-070 para Manacapuru e a BR-319 para o sul. Os nomes das cidades vêm do OSM; os povoados aparecem de perto.

## Verificação

- **Testes:** 322 no build com `--rerun-tasks`, sem falhas nem testes pulados; 12 são novos (linhas e polígonos na
  grade, leitura do XML, códigos das feições, resposta cortada, superfície com as feições e as zonas de Manaus).
- **Mutantes:** os 8 conferidos morreram. Dois testes foram reforçados durante a conferência: uma célula de cidade ao
  lado da Zona Norte (para a zona não "pular" para ela) e uma escola com nome no XML (para um nó sem `place` não virar
  lugar).
- **A simulação não muda:** as ruas e as zonas vão só para o byte de superfície, que a propagação não lê.

## Limites

- **Ruas são desenho:** não são barreira para o fogo. Na realidade, uma estrada larga segura o fogo; aqui, não.
- **Telhados de mentira:** cores e sombras procedurais, não os prédios reais. Prédios em 3D, um bloco por célula urbana,
  custariam pela conta centenas de MB de malha na GPU integrada.
- **Ruas a 30 m:** uma rua de 10 m ocupa uma célula de 30 m; num bairro denso, as quadras ficam com poucas células.
- **Posições aproximadas:** as zonas e os pontos conhecidos foram postos à mão, com erro de até 1 ou 2 km.
- **OSM como está:** onde o mapeamento é ralo (povoados, ramais), a rede viária aparece incompleta.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu --place=1"
```

Na primeira vez, a janela baixa os 19 MB do OpenStreetMap. `--osm=off` abre sem as ruas, as zonas e os nomes do OSM.
