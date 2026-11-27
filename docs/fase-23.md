# Fase 23 — Fumaça até Manaus

Pedido: "vamos para a fase 23; use a pipeline, skills e esteira que estou usando na sessão 'Especificação, roadmap e
CLAUDE.md' se for de utilidade, podendo criar uma própria para você".

## O plano

| Fase | O que é |
|---|---|
| 22 | O mapa até 1.000 km de Manaus, com os focos da América do Sul (PR #23) |
| **23** | **Fumaça até Manaus: transporte pelo vento, comparado com medições de PM2.5 (esta)** |
| 24 | Modelo físico avançado (Rothermel) e validação contra incêndios históricos |

A fase começa pela esteira (`docs/ESTEIRA.md`): gate com cobertura e SpotBugs, revisor independente, `CLAUDE.md` e a
skill `esteira-fase`, adaptados da esteira do NEXUS. Esta especificação foi escrita antes do código, como a skill pede.

## Especificação

**Pergunta:** quanto da fumaça que chega a Manaus vem dos focos do anel de 2.000 km, e de onde, dia a dia; e se um
transporte pelo vento explica o PM2.5 medido melhor que a contagem de focos perto da cidade.

**Entra:**

- **Fontes:** cada foco VIIRS do mês no quadrado de 2.000 km (arquivo da América do Sul, fase 22) solta um puff de
  fumaça na hora da detecção, com massa proporcional ao FRP: PM2.5 = FRP × 0,368 kg/MJ (Wooster et al., 2005) ×
  9,1 g/kg (fator de emissão de floresta tropical, Andreae, 2019) = 3,35 g por MJ. Um foco sem FRP usa a mediana do
  mês. Quantas horas de queima cada detecção representa não se sabe: é o fator `α` (horas), ajustado aos dados.
- **Vento:** GFS 0,25° pelo histórico de previsões da Open-Meteo (o ERA5 da Open-Meteo não tem níveis de pressão, e o
  ECMWF IFS só começa em 2024). Média do vento de 925 e 850 hPa (uns 0,8 e 1,5 km), onde a fumaça viaja, hora a hora,
  numa grade de 2° (11 × 11 = 121 pontos) que cobre o quadrado. Interpolação bilinear no espaço e linear no tempo.
- **Transporte:** puffs gaussianos (modelo lagrangiano). O centro anda com o vento (passo de 30 min, ponto médio); a
  largura cresce com a difusão horizontal, σ² = σ₀² + 2Kt; a massa cai com o tempo de vida, m = m₀ e^(−t/τ). A fumaça
  fica misturada numa camada de altura H constante. Valores de partida: σ₀ = 2 km, K = 5 × 10⁴ m²/s, τ = 4 dias,
  H = 1.500 m, com sensibilidade a K e τ.
- **Receptor:** concentração em Manaus, C = Σ m / (2π σ² H) × e^(−d²/2σ²), hora a hora, e a média do dia.
- **Medição:** os sensores PurpleAir de Manaus (os da UEA, que alimentam o aplicativo SELVA, e os da rede da SEMA-AM),
  pela API do PurpleAir (chave do usuário, fora do repositório), com a correção da EPA para sensores PurpleAir
  (Barkjohn et al., 2022). Referência sem conta: o PM2.5 do CAMS (Copernicus) pela Open-Meteo, que é modelo, não
  medição.
- **Avaliação:** séries diárias de 2023 a 2026 (agosto a novembro). PM2.5 do dia = fundo + `a` × fumaça simulada, com
  fundo e `a` ajustados em 2023 a 2025 e testados em 2026. Medidas: correlação, erro médio quadrático e o `α`
  implícito (se der milhares de horas por detecção, o modelo está errado). Bases ingênuas para vencer: os focos a até
  500 km no dia e no dia anterior.
- **De onde veio:** a fração da fumaça simulada em Manaus por setor e por faixa de distância, no episódio de 23 a 26/11.

**Fica de fora:** altura de injeção da pluma, química e envelhecimento do aerossol, chuva (o tempo de vida é
constante), fumaça de fora do quadrado de 2.000 km e a fumaça na janela 3D.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-core` | `smoke.WindField` | vento (m/s, para leste e para norte) num ponto e numa hora | — |
| `pyrosim-core` | `smoke.LatticeWind` | `WindField` de uma grade regular de pontos, hora a hora | — |
| `pyrosim-core` | `smoke.Puff`, `smoke.PuffModel` | puffs: soltar, andar, crescer, decair, concentração num ponto | `WindField` |
| `pyrosim-geo` | `UpperWind` | baixa o vento de 925 e 850 hPa do GFS numa grade e monta o `LatticeWind` | core |
| `pyrosim-geo` | `CamsPm25` | PM2.5 do CAMS num ponto, hora a hora | — |
| `pyrosim-geo` | `PurpleAir` | sensores e histórico do PurpleAir, com a correção da EPA | — |
| `pyrosim-app` | `SmokeSources` | focos VIIRS → puffs, com massa pelo FRP | core, geo |
| `pyrosim-app` | `SmokeRun` (`:pyrosim-app:smoke`) | os meses, a avaliação, a origem da fumaça e o mapa | todos |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | Vento da grade interpolado: campo linear volta exato em qualquer ponto e hora entre os pontos | teste |
| A02 | Puff num vento uniforme anda u·t; sem decaimento, a massa total se conserva | teste |
| A03 | σ² cresce 2K por segundo e a massa cai e^(−t/τ) | teste |
| A04 | A concentração no receptor bate com a fórmula gaussiana e com o puff passando pelo receptor | teste |
| A05 | Foco vira puff com massa 3,35 g/MJ × FRP × 1 h; sem FRP, a mediana do mês | teste |
| A06 | Leitura do vento, do CAMS e do PurpleAir a partir de respostas gravadas, sem rede | teste |
| A07 | Correção da EPA no PurpleAir; chave lida do arquivo ou da variável, nunca escrita em log; sem chave, mensagem clara | teste |
| A08 | `:pyrosim-app:smoke` roda os meses, ajusta em 2023–2025 e testa em 2026, com as bases ingênuas e o CAMS | rodada |
| A09 | A origem da fumaça em Manaus de 23 a 26/11, por setor e distância | rodada |
| A10 | Mapa da fumaça simulada no quadrado de 2.000 km num dia escolhido | rodada (PNG) |
| A11 | Gate verde sem baixar limite; revisão `APPROVED` | `scripts/quality-gate.ps1`, agente `code-reviewer` |

## Riscos e decisões

- **Medição dependia de uma chave do usuário:** o usuário criou a chave de leitura do PurpleAir; a rodada final compara
  com os sensores e com o CAMS.
- **Muitos parâmetros fixos (H, K, τ, α):** só o fundo e a escala são ajustados; K e τ entram como sensibilidade, não
  como ajuste, para não ajustar o teste.
- **Vento de previsão:** o histórico de previsões guarda a previsão de curto prazo, não uma reanálise.
- **Arquivos grandes:** o arquivo mensal da América do Sul tem de 110 a 180 MB nos meses de 2026, e são 20 meses (os 16
  e os quatro julhos do aquecimento); cada mês é recortado para o quadrado de 2.000 km, e o arquivo inteiro de um mês
  passado sai do cache. Medidos no cache, os 20 recortes somam 1,03 GB, de 3,5 a 185 MB (agosto e setembro de 2024
  passam de 170 MB).

## Os dados

| Mês | Puffs (focos VIIRS no quadrado, com os 10 dias de aquecimento) |
|---|---:|
| ago–nov/2023 | 229.922 · 341.894 · 309.976 · 198.179 |
| ago–nov/2024 | 884.132 · 1.206.711 · 375.140 · 207.033 |
| ago–nov/2025 | 118.437 · 149.557 · 112.585 · 69.005 |
| ago–nov/2026 | 161.444 · 288.107 · 426.913 · 256.140 (até 26/11) |

- **Focos:** o arquivo mensal da América do Sul, recortado para o quadrado de 2.000 km. Setembro de 2024, o pior ano
  da série, passa de 1,2 milhão de puffs; novembro de 2025, o mais calmo, tem 69 mil.
- **Vento:** 16 pedidos ao histórico de previsões (121 pontos, até 41 dias cada; de 3,8 a 4,4 MB no cache).
- **CAMS:** o PM2.5 hora a hora em Manaus, de agosto de 2023 a 26/11/2026.
- **Sensores:** 16 sensores PurpleAir ao ar livre num raio de uns 28 km do centro de Manaus (os da UEA, o
  `MIT_NAMA_UFAM`, o `FAS-Ar`...); a média diária de cada um, corrigida, e a mediana dos que têm dado no dia. O
  histórico diário do PurpleAir marca o dia pela meia-noite UTC, conferido no `UEA_EducAIR_6`.
- **Amostra:** os mesmos dias em todas as linhas: 354 de treino (2023 a 2025) e 114 de teste (2026), sem o primeiro
  dia de cada mês, que não tem o dia anterior para a base ingênua.
- **Tempo:** a rodada final levou 25 minutos, com 6 configurações dos puffs. Uma rodada anterior foi interrompida pelo
  Claude Code no 14º mês, com a memória do sistema baixa; a final rodou inteira.

## Contra os sensores

PM2.5 do dia em Manaus = fundo + escala × fumaça simulada, com fundo e escala ajustados em 2023 a 2025 e testados em
2026 (`:pyrosim-app:smoke`). Erro = raiz do erro quadrático médio no teste.

| Preditor | r no treino | r no teste | Erro no teste (µg/m³) | Fundo (µg/m³) | Escala |
|---|---:|---:|---:|---:|---:|
| Só o fundo (média do treino) | — | — | 25,5 | 23,1 | — |
| **Puffs, base (K 5 × 10⁴ m²/s, τ 4 dias)** | **0,47** | **0,63** | **20,4** | 15,6 | 15,0 |
| Puffs, K 2 × 10⁴ | 0,46 | 0,62 | 21,2 | 16,7 | 12,5 |
| Puffs, K 1 × 10⁵ | 0,49 | 0,65 | 19,6 | 14,3 | 17,7 |
| Puffs, τ 2 dias | 0,51 | 0,63 | 19,4 | 14,0 | 24,9 |
| Puffs, τ 8 dias | 0,45 | 0,63 | 21,1 | 16,3 | 11,4 |
| Puffs da base sem vento (ablação) | 0,42 | 0,45 | 25,3 | 12,6 | 17,7 |
| Focos a até 500 km no dia | 0,24 | 0,34 | 23,6 | 18,2 | — |
| Focos a até 500 km no dia anterior | 0,31 | 0,40 | 22,9 | 16,7 | — |
| Focos a até 500 km, no dia e no anterior | 0,29 | 0,39 | 23,1 | 17,0 | — |
| CAMS | 0,72 | 0,67 | 29,5 | −11,0 | 1,72 |

- **Contra a medição, o vento é o que faz a diferença:** os puffs da base correlacionam 0,63 com os sensores em 2026,
  e erram 20,4 µg/m³. As mesmas fontes, com a mesma difusão e o mesmo decaimento, sem o vento, caem para 0,45 e erram
  25,3, o mesmo que só o fundo (25,5). As bases ingênuas dos focos perto da cidade ficam em 0,34 a 0,40.
- **O CAMS correlaciona mais (0,67), mas o ajuste dele em 2023 a 2025 não vale em 2026:** com aquele fundo e aquela
  escala, erra 29,5 µg/m³ em 2026, mais do que só o fundo. Os puffs erram menos (20,4).
- **K e τ mexem pouco:** de 0,62 a 0,65 no teste. O K de 1 × 10⁵ e o τ de 2 dias erram um pouco menos, mas a base foi
  escolhida antes do teste e fica.
- **O teste melhor que o treino** vem de um ano só (2026), com 114 dias seguidos e parecidos entre si; não é sinal de
  que o modelo melhora com o tempo.

## Contra o CAMS

| Preditor | r no treino | r no teste | Erro no teste (µg/m³) | Fundo (µg/m³) | Escala |
|---|---:|---:|---:|---:|---:|
| Só o fundo (média do treino) | — | — | 23,7 | 19,8 | — |
| **Puffs, base** | **0,49** | **0,57** | **21,4** | 16,5 | 6,58 |
| Puffs, K 2 × 10⁴ | 0,46 | 0,55 | 21,8 | 17,1 | 5,35 |
| Puffs, K 1 × 10⁵ | 0,52 | 0,60 | 20,8 | 15,9 | 7,89 |
| Puffs, τ 2 dias | 0,51 | 0,52 | 20,9 | 16,0 | 10,4 |
| Puffs, τ 8 dias | 0,48 | 0,59 | 21,7 | 16,8 | 5,08 |
| Puffs da base sem vento (ablação) | 0,29 | 0,54 | 20,0 | 16,8 | 5,05 |
| Focos a até 500 km no dia | 0,11 | 0,09 | 23,5 | 18,9 | — |
| Focos a até 500 km no dia anterior | 0,21 | 0,35 | 22,8 | 18,0 | — |
| Focos a até 500 km, no dia e no anterior | 0,16 | 0,23 | 23,2 | 18,4 | — |

- **Contra o CAMS, a ablação não separa os dois em 2026:** o vento ajuda no treino (0,49 contra 0,29), mas no teste
  a versão sem vento fica perto (0,54 contra 0,57) e erra menos (20,0 contra 21,4). O CAMS é modelo, com as emissões e
  o transporte dele: a comparação com ele é em parte circular. A medição dos sensores é a que vale.

### A escala

A escala é um fator de ajuste efetivo, não horas de queima de verdade: junta a altura da camada, o fator de emissão,
a perda pela chuva e o viés do alvo. Contra o CAMS, ela dá 6,6 horas por detecção; contra os sensores, 15. A diferença
entre as duas vem dos alvos (os sensores ficam acima do CAMS nos dias de fumaça) e de quanto os puffs acertam cada um;
não dá para ler uma só causa nela.

## De onde veio a fumaça de 23 a 26/11

A parte de cada etiqueta (setor e faixa de distância de onde o puff saiu) na fumaça simulada em Manaus, somada de 23
a 26/11/2026:

| Setor | % | | Distância de Manaus | % |
|---|---:|---|---|---:|
| Leste | 94,3 | | 0 a 150 km | 1,3 |
| Nordeste | 5,2 | | 150 a 300 km | 4,3 |
| Sudeste | 0,5 | | 300 a 500 km | 10,4 |
| Os outros cinco | 0,0 | | 500 a 750 km | 43,6 |
| | | | 750 a 1.000 km | 35,9 |
| | | | Mais de 1.000 km (cantos) | 4,5 |

| Dia (nov/2026) | Puffs, escala do CAMS (µg/m³) | CAMS (µg/m³) | Sensores (µg/m³) | Focos a até 500 km |
|---|---:|---:|---:|---:|
| 20 | 17 | 27 | 11 | 62 |
| 21 | 17 | 21 | 18 | 355 |
| 22 | 19 | 34 | 41 | 570 |
| 23 | 26 | 36 | 42 | 985 |
| 24 | 28 | 53 | 75 | 1.215 |
| 25 | 28 | 58 | 68 | 1.341 |
| 26 | 23 | 41 | 124 | 993 |

- **94% da fumaça simulada veio do leste, e 80% de 500 a 1.000 km:** é a região que a fase 22 mostrou, com os
  municípios de mais focos no Pará (Almeirim, Prainha, Uruará, na contagem da fase 22). Os focos a menos de 150 km de
  Manaus deram 1,3% da fumaça simulada.
- **O modelo acompanha a subida, não o tamanho:** de 22 a 25/11, os puffs sobem junto com o CAMS e os sensores, mas
  em 26/11 os sensores marcaram 124 µg/m³ de média do dia (a mediana dos sensores de Manaus), e os puffs, com a
  escala do CAMS, 23. Numa reportagem de 26/11 com o mapa de monitoramento, pontos da cidade passavam de 260 µg/m³
  (Adrianópolis 276,1, Japiim 268,0, perto do Centro 264,2;
  [Portal Tucumã](https://portaltucuma.com.br/manaus-registra-niveis-pessimos-de-poluicao-do-ar-com-indices-acima-de-270-%C2%B5g-m%C2%B3/));
  são leituras de um momento num ponto, não a média do dia.

## Mapas

A fumaça simulada no quadrado de 2.000 km ao meio-dia UTC (8 h em Manaus), com os focos VIIRS do dia em laranja. O
cinza é o PM2.5 da fumaça numa escala logarítmica, de 1/1.000 do máximo dos quatro mapas ao máximo.

![Fumaça simulada em 24/11/2026](img/fumaca-2026-11-24.png)

![Fumaça simulada em 25/11/2026](img/fumaca-2026-11-25.png)

Os mapas de 23 e 26/11 estão em `docs/img/fumaca-2026-11-23.png` e `docs/img/fumaca-2026-11-26.png`.

## A decisão

- **Fica o modelo de puffs com o vento do GFS, nos parâmetros da base:** contra os sensores de Manaus, explica uns 40%
  da variação do PM2.5 do dia em 2026 (r 0,63) e erra menos que o CAMS recalibrado e que as contagens de focos.
- **A fumaça do fim de novembro veio do Pará:** 94% do leste, 80% de 500 a 1.000 km; a fumaça local foi pouca.
- **O tamanho dos picos não:** o modelo subestima os dias de fumaça densa. As causas prováveis estão nos limites.

## Verificação

- **Gate (`scripts/quality-gate.ps1 -Rerun`):** PASSED, com 404 testes, sem falhas nem testes pulados; 37 são novos.
  Cobertura do core 97,7% de linhas e 93,1% de branches, do geo 81,9% e 75,8%, do app 21,9% e 23,2%; a catraca subiu
  nos três. SpotBugs com os mesmos 47 achados da linha de base. O gate barrou três vezes no caminho
  (`docs/ESTEIRA.md`), e nenhum limite foi baixado.
- **Mutantes:** os 22 da primeira rodada morreram (interpolação no tempo, borda da grade, passo de Euler, difusão sem
  o 2, decaimento, idade limite, gaussiana sem 2π, etiqueta, sentido do vento, média das camadas, hora sem dado no
  CAMS, faixas da correção da EPA, critério dos canais, umidade ausente, chave do arquivo antes da variável, recorte,
  FRP ausente, foco antes do início, etiqueta sem a faixa, fundo do ajuste, foco de outro mês, média sem dividir). Dos
  5 do ciclo de correção, 4 morreram; o quinto (a proteção do ajuste) era equivalente, porque sem dois pontos ou com x
  constante a conta já dá 0/0 = NaN, e a proteção saiu do código.
- **Revisão independente:** `APPROVED` na primeira passada, sem `CRITICAL` nem `HIGH`, com cinco achados `MEDIUM`, todos
  corrigidos com teste ou no texto:
  1. o dia 26/11 entrava no teste sem os focos publicados → a série do mês aberto para no último dia com focos;
  2. a conclusão "depende do vento" não tinha rodada → ablação sem vento, modelo nulo e amostra comum, e o texto mudou;
  3. a escala era lida como horas reais e havia fatos sem fonte → "fator de ajuste efetivo" e as fontes citadas;
  4. o recorte feito com o mês aberto valeria para sempre → o cache vence quando o mês acaba;
  5. o laço da simulação não tinha teste → teste de integração com um foco a 100 km e vento uniforme.

  Dos achados `LOW`, entraram: a amostra comum, a especificação desatualizada, o sensor que falha sem derrubar o mês e
  a catraca do SpotBugs sem relatório. Os outros ficaram nos limites.
- **Os focos do anel de 300 km da janela** continuam os mesmos: a janela passou a ler o recorte, que tem as mesmas
  linhas do arquivo inteiro dentro do quadrado.

- **Revisão, segundo ciclo:** `APPROVED`, com os achados 1, 2, 4 e 5 resolvidos e o 3 resolvido no essencial. Ainda
  apontou, e entrou no documento ou no código:
  - uma das duas reportagens citadas era de 08/10, não de 26/11 (saiu);
  - a razão das duas escalas estava lida como o quanto o CAMS fica abaixo dos sensores, o que a própria tabela não
    sustenta;
  - "a escala do CAMS muda de um ano para outro" virou "o ajuste de 2023 a 2025 não vale em 2026";
  - rodar no dia 2 de um mês com o dia 1 ainda sem focos montava um mês com o período invertido: agora o mês é pulado.

  Ficou nos limites: o último dia publicado pelo INPE pode estar pela metade.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão; nesta, as duas passadas foram
  feitas por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.

## Limites

- **Camada de mistura constante (1.500 m), sem chuva e sem altura de injeção:** a fumaça densa fica mais baixa e mais
  concentrada que a média do modelo; a chuva tira fumaça que o modelo deixa.
- **Vento de previsão de 2° em 2°:** o histórico de previsões do GFS, amostrado a cada 2°, não vê brisas nem o vento
  dos rios; fora da grade e do período vale a borda, e hora sem dado repete a vizinha.
- **Sensores de baixo custo:** a correção da EPA é para os Estados Unidos; aplicada à média do dia, só equivale à
  correção hora a hora abaixo de 570 µg/m³ de valor cru, e o artigo tem uma nota de correção de 2024 que não foi lida.
  A lista de sensores fica no cache depois do primeiro pedido.
- **Um ano de teste:** 114 dias de 2026, seguidos e parecidos entre si; a correlação não tem barra de erro.
- **O último dia do mês aberto:** a série vai até o último dia com focos no arquivo do INPE, mas esse dia pode ainda
  estar pela metade (em 26/11, 993 focos a até 500 km, contra 1.341 no dia 25, sem sinal claro de corte).
- **Sem a fumaça na janela 3D:** os mapas são PNG; a janela ainda não mostra a fumaça.

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:smoke
```

O relatório sai em `pyrosim-app/results/fumaca/fumaca.txt` e os mapas em `pyrosim-app/results/fumaca/`. A comparação
com os sensores pede a chave de leitura do PurpleAir em `~/.pyrosim/purpleair.key` (ou `PURPLEAIR_API_KEY`); sem ela,
a rodada compara só com o CAMS. Vento: GFS pela Open-Meteo; PM2.5 do CAMS: Copernicus pela Open-Meteo; sensores:
PurpleAir; focos: INPE (BDQueimadas).
