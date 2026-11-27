# Fase 24 — Rothermel

Pedido: "VAMOS CONTINUAR", depois da fase 23. A fila dizia "modelo físico avançado, incluindo Rothermel e brasas, com
validação contra dados históricos".

## O plano

| Fase | O que é |
|---|---|
| 23 | Fumaça até Manaus: transporte pelo vento, comparado com os sensores PurpleAir (PR #24) |
| **24** | **Rothermel: a velocidade da frente pela física do combustível, validada contra a área queimada histórica (esta)** |
| 25 | Brasas: focos novos à frente do fogo, que pulam estradas e rios |

O item da fila juntava o Rothermel e as brasas. Ficaram em duas fases: o Rothermel se valida contra a área queimada do
AQ1km, como as fases 5 a 21, mas o pixel de 1 km do AQ1km não mostra uma brasa pulando uma estrada de 30 m; as brasas
precisam de outra validação, e foram para a fase 25. Nada saiu da fila.

## Especificação

**Pergunta:** a propagação pela física do combustível (Rothermel) acerta a área queimada observada em Careiro melhor
que o autômato calibrado das fases 5 a 21?

**Entra:**

- **Rothermel (1972), com as correções de Albini (1976), como na biblioteca behave do Serviço Florestal dos Estados
  Unidos (domínio público):** leito por classes (1 h, 10 h, 100 h, vivo herbáceo, vivo lenhoso), umidade de extinção
  do vivo, fatores de vento e de encosta somados como vetor, velocidade efetiva do vento e a elipse de Anderson (1983)
  para as outras direções. O teste de referência é um caso dos testes da própria behave.
- **Combustível por classe do WorldCover (modelos de Anderson, 1982):** floresta e mangue → modelo 8 (folhiço de
  floresta fechada); arbusto → 6; campo, pasto e lavoura → 1 (capim baixo); área alagável herbácea → 1; cidade, água,
  solo exposto, musgo e neve → sem combustível. Sensibilidade: floresta com o modelo 9 e pasto com o modelo 3. As
  vias do OpenStreetMap entram como variante (todas as ruas sem combustível), contra o autômato com as mesmas vias.
- **Umidade do combustível morto:** a umidade de equilíbrio de Simard (1968) da tarde (temperatura máxima e umidade
  mínima do ERA5) para o de 1 hora, mais 1 ponto para o de 10 horas e 2 para o de 100 horas. Num dia com 5 mm de
  chuva ou mais, o morto fica a 35%, acima da umidade de extinção de todos os modelos usados: nada anda. Os 5 mm foram
  fixados antes de qualquer rodada, e não são ajustados.
- **Vento a meia chama:** o vento médio do dia a 10 m (ERA5), levado a 6,1 m (20 pés) e reduzido pelo fator de vento da
  behave: aberto no pasto, no arbusto e no campo alagável; abrigado sob a copa da floresta, com 80% de cobertura, 25 m
  de altura e razão de copa de 0,5. São valores típicos de floresta de terra firme, fixados antes das rodadas.
- **Encosta:** a declividade e a direção morro acima de cada célula de 30 m, pelo relevo.
- **Propagação:** tempo mínimo de chegada (Finney, 2002) na grade de 30 m, com 16 vizinhos, para a frente não sair
  octogonal; o tempo de uma aresta usa a velocidade na direção dela nas duas células.
- **O dia:** a frente só anda nas horas de queima do dia (`B` horas, com o tempo daquele dia); à noite fica parada. O
  tempo de chegada corre num relógio só dessas horas, o mês inteiro de uma vez: um passo entre duas células anda, em
  cada dia, com a velocidade daquele dia, e o que andou num dia continua no seguinte. Um dia em que o passo não anda
  (combustível úmido demais) apaga o fogo que passava por ele. Os focos VIIRS do dia acendem as suas células no começo
  do dia. O que queimou não queima de novo: um foco num dia posterior, numa célula já queimada, não acende nada,
  nem depois de um dia de chuva ter apagado o fogo dali.
  A primeira versão recomeçava cada dia do centro da célula e apagava a frente que não chegava a uma célula nova. Ela
  foi trocada antes de qualquer resultado: o folhiço sob a copa anda uns 5 m/h, e com poucas horas de queima a
  floresta, 70% do quadro, nunca queimaria por um artefato da grade, não pela física.
- **Avaliação:** os 10 meses da comparação regional (ago–nov/2023, set–out de 2024, 2025 e 2026), IoU dos pixels
  somados contra o AQ1km, como na fase 21. `B` é o único ajuste: entre 1, 2, 3, 4, 6, 8 e 12 horas, o de maior IoU
  somado de ago–nov/2023, testado nos outros anos. A comparação é com o autômato nos três modos de umidade, rodado na
  mesma sessão com 5 sementes (média, menor e maior). O Rothermel é determinístico: não tem sorteio, e roda uma vez.

**Fica de fora:** brasas (fase 25), fogo de copa, a umidade do combustível vivo (os modelos usados não têm carga viva),
o ciclo do dia hora a hora (o vento e a umidade são os do dia) e a janela 3D com o Rothermel.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-core` | `rothermel.FuelModel` | parâmetros de um modelo de combustível; os de Anderson usados | — |
| `pyrosim-core` | `rothermel.SurfaceFire` | Rothermel: velocidade sem vento, com vento e encosta, direção de máxima propagação | `FuelModel` |
| `pyrosim-core` | `rothermel.FireEllipse` | razão comprimento/largura e velocidade numa direção qualquer | — |
| `pyrosim-core` | `rothermel.WindAdjustment` | vento de 10 m para 20 pés e o fator de vento a meia chama | — |
| `pyrosim-core` | `rothermel.ArrivalTime` | tempo mínimo de chegada na grade, com as horas de queima e a extinção | `SurfaceFire` |
| `pyrosim-app` | `RothermelRun` (`:pyrosim-app:rothermel`) | os 10 meses, o ajuste de `B`, a comparação | todos |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | Reproduz o teste da behave "Fuel Model 4, north oriented mode, 20 foot 90 degree wind" (46,631688 cadeias/h) | teste |
| A02 | Sem vento e sem encosta dá a velocidade de base; umidade na de extinção dá zero; sem combustível dá zero | teste |
| A03 | Vento de 10 m para 20 pés e fator de vento, aberto e abrigado, como na behave | teste |
| A04 | Elipse: na direção de máxima propagação, a velocidade máxima; atrás, a de recuo; razão de forma de Anderson | teste |
| A05 | Umidade do morto a partir da temperatura e da umidade do ar | teste |
| A06 | Tempo de chegada: campo uniforme sem vento dá um círculo; com vento, a elipse; barreira não queima | teste |
| A07 | Horas de queima e extinção: sem horas nada anda; o que andou num dia continua no outro; dia sem avanço apaga o fogo que passava | teste |
| A08 | `:pyrosim-app:rothermel` roda os 10 meses, escolhe `B` em 2023 e compara com o autômato | rodada |
| A09 | Gate verde sem baixar limite; revisão `APPROVED` | `scripts/quality-gate.ps1`, revisor |

## Riscos e decisões

- **O Rothermel foi feito para combustíveis dos Estados Unidos:** os modelos de Anderson são uma aproximação do
  folhiço da floresta amazônica e do pasto. A sensibilidade aos modelos entra no relatório.
- **Um ajuste só:** `B` (horas de queima por dia) é o único número ajustado, em 2023; o resto vem da física e dos
  dados. Se o melhor `B` sair no limite da grade testada, é sinal de que a física sozinha não explica o tamanho.
- **Tempo do dia, não da hora:** o vento médio do dia é mais fraco que o da tarde.

## O terreno e o tempo

No quadro de Careiro (512 × 512 células de 30 m), 69,5% das células são floresta (modelo 8, sob a copa), 29,8% são
campo, pasto e lavoura (modelo 1) e 0,7% não têm combustível. A velocidade da cabeça no plano, no dia seco médio de
cada mês, mostra a escala do problema: o capim anda de 70 a 175 m/h, e o folhiço sob a copa, de 3,9 a 5,0 m/h.

| Mês | Focos por dia | Dias com chuva ≥ 5 mm | Morto de 1 h nos outros dias | Vento de 10 m | Capim (1) | Folhiço (8) |
|---|---|---|---|---|---|---|
| ago/2023 | 1,0 | 2 | 8,2% | 1,7 m/s | 153 m/h | 4,7 m/h |
| set/2023 | 9,6 | 2 | 7,5% | 1,8 m/s | 175 m/h | 5,0 m/h |
| out/2023 | 21,3 | 4 | 7,0% | 1,5 m/s | 145 m/h | 5,0 m/h |
| nov/2023 | 0,7 | 4 | 8,0% | 1,3 m/s | 122 m/h | 4,6 m/h |
| set/2024 | 0,2 | 1 | 7,2% | 1,7 m/s | 170 m/h | 5,0 m/h |
| out/2024 | 1,1 | 4 | 8,3% | 1,2 m/s | 109 m/h | 4,4 m/h |
| set/2025 | 1,2 | 8 | 8,8% | 1,0 m/s | 91 m/h | 4,2 m/h |
| out/2025 | 0,5 | 12 | 9,8% | 1,0 m/s | 70 m/h | 3,9 m/h |
| set/2026 | 20,3 | 5 | 7,3% | 1,2 m/s | 119 m/h | 4,7 m/h |
| out/2026 | 6,3 | 10 | 7,7% | 0,9 m/s | 95 m/h | 4,4 m/h |

## A escolha de `B`

IoU dos pixels somados de ago–nov/2023, para cada número de horas de queima por dia:

| Variante | 1 h | 2 h | 3 h | 4 h | 6 h | 8 h | 12 h | Escolhido |
|---|---|---|---|---|---|---|---|---|
| **floresta 8, capim 1 (base)** | 0,241 | **0,263** | 0,233 | 0,201 | 0,166 | 0,145 | 0,128 | **2 h** |
| floresta 9, capim 1 | **0,308** | 0,226 | 0,175 | 0,147 | 0,128 | 0,123 | 0,109 | 1 h (no limite) |
| floresta 8, capim 3 | **0,232** | 0,215 | 0,179 | 0,162 | 0,145 | 0,133 | 0,113 | 1 h (no limite) |
| base, todas as ruas sem combustível | 0,226 | **0,272** | 0,261 | 0,220 | 0,187 | 0,164 | 0,142 | 2 h |

Na base, o melhor `B` (2 h) fica dentro da grade. Nas duas sensibilidades, fica na ponta de baixo (1 h). Pelo risco
declarado na especificação, isso diz que, com esses modelos, a física sozinha queima demais, e o ótimo pode estar
abaixo de 1 h. A grade não foi estendida depois de ver o resultado.

## Rothermel contra o autômato

IoU dos pixels somados e área simulada (ha). A área observada no AQ1km é de 9.381 ha em 2023, 1.172 ha em 2024–2025 e
10.082 ha em 2026. O autômato roda com o p0 de cada modo, com 5 sementes (média, menor e maior). O Rothermel não tem
sorteio: roda uma vez.

| Modelo | 2023 (treino) | 2024–2025 (calmos) | 2026 (teste) |
|---|---|---|---|
| **Rothermel de base, `B` 2 h** | **0,263** · 12.310 ha | **0,081** · 1.922 ha | **0,354** · 2.677 ha |
| Rothermel, floresta 9, `B` 1 h (escolhido) | 0,308 · 10.972 ha | 0,130 · 1.000 ha | 0,365 · 2.744 ha |
| Rothermel, capim 3, `B` 1 h (escolhido) | 0,232 · 10.522 ha | 0,079 · 1.856 ha | 0,286 · 2.622 ha |
| Rothermel de base, todas as ruas, `B` 2 h | 0,272 · 10.687 ha | 0,107 · 1.083 ha | 0,358 · 2.471 ha |
| Autômato, tempo diário | 0,350 (0,323 a 0,379) · 8.974 ha | 0,138 (0,050 a 0,188) · 596 ha | 0,334 (0,323 a 0,348) · 1.992 ha |
| Autômato, umidade constante | 0,308 (0,285 a 0,321) · 11.311 ha | 0,049 (0,031 a 0,082) · 3.635 ha | 0,444 (0,419 a 0,471) · 5.984 ha |
| Autômato, chuva efetiva | 0,338 (0,315 a 0,364) · 12.251 ha | 0,130 (0,107 a 0,158) · 862 ha | 0,433 (0,414 a 0,444) · 3.641 ha |

Com as ruas, o autômato fica em 0,337, 0,116 e 0,321 (tempo diário), 0,322, 0,033 e 0,454 (umidade constante) e
0,332, 0,107 e 0,424 (chuva efetiva), como na fase 21.

**A resposta à pergunta da fase é não.** No ano de teste, o Rothermel de base (0,354) fica pouco acima da faixa do
autômato de tempo diário (0,323 a 0,348) e bem abaixo das faixas da umidade constante (0,419 a 0,471) e da chuva
efetiva (0,414 a 0,444). Em 2023, o ano em que os dois foram ajustados, fica abaixo dos três modos. Nos anos calmos
(0,081), fica dentro das faixas do tempo diário (0,050 a 0,188) e da umidade constante (0,031 a 0,082) e abaixo da
chuva efetiva (0,107 a 0,158).

O que pesa é a área. Com o mesmo `B`, o Rothermel queima 31% a mais que o observado em 2023 e 73% a menos em 2026.
Mês a mês:

- **ago/2023:** com um foco por dia, simula 4.055 ha contra 583 observados. No dia seco médio, o capim anda 153 m/h,
  ou uns 300 m em 2 h de queima. Pela regra do modelo, o fogo só apaga num dia com 5 mm de chuva, e o mês teve dois. A
  hipótese é que o fogo no pasto passe semanas andando; a rodada não guarda o rastro de cada célula para confirmar.
- **set/2026:** com 20 focos por dia, simula 2.173 ha contra 7.808 observados.

Um `B` só não acerta os dois meses. O tempo médio do dia não explica a diferença. Em set/2026, o morto estava um
pouco mais seco (7,3% contra 8,2%), mas o vento era mais fraco (1,2 contra 1,7 m/s). No balanço, o próprio Rothermel
dá ao capim uma velocidade menor em set/2026 (119 contra 153 m/h no plano), justamente no mês que queimou 13 vezes
mais.

Há uma regra do modelo que pode pesar em 2026, também sem medida aqui. Um foco num dia posterior, numa célula que já
queimou, não acende nada. Depois de um dia de chuva, o fogo daquela área morreu, e as detecções seguintes no mesmo
lugar não o trazem de volta. Set/2026 teve 5 dias de chuva e 20 focos por dia. Reacender é outra mudança de modelo.

Mês a mês, sem aceiro (IoU e área simulada; o autômato é a média das 5 sementes):

| Mês | Observado | Rothermel (`B` 2 h) | Tempo diário | Umidade constante | Chuva efetiva |
|---|---|---|---|---|---|
| ago/2023 | 583 ha | 0,081 · 4.055 ha | 0,085 · 640 ha | 0,096 · 1.461 ha | 0,079 · 1.210 ha |
| set/2023 | 3.776 ha | 0,377 · 3.427 ha | 0,428 · 2.217 ha | 0,385 · 3.653 ha | 0,445 · 3.673 ha |
| out/2023 | 4.529 ha | 0,313 · 4.626 ha | 0,355 · 5.984 ha | 0,325 · 5.682 ha | 0,338 · 7.125 ha |
| nov/2023 | 493 ha | 0,333 · 202 ha | 0,230 · 133 ha | 0,207 · 515 ha | 0,340 · 243 ha |
| set/2024 | 310 ha | 0,176 · 1.067 ha | 0,299 · 185 ha | 0,275 · 334 ha | 0,257 · 301 ha |
| out/2024 | 370 ha | 0,000 · 451 ha | 0,000 · 250 ha | 0,007 · 1.946 ha | 0,000 · 328 ha |
| set/2025 | 493 ha | 0,000 · 307 ha | 0,120 · 125 ha | 0,031 · 1.094 ha | 0,160 · 164 ha |
| out/2025 | 0 ha | 0,000 · 98 ha | 1,000 · 37 ha | 0,000 · 260 ha | 0,400 · 69 ha |
| set/2026 | 7.808 ha | 0,471 · 2.173 ha | 0,424 · 1.752 ha | 0,620 · 3.615 ha | 0,507 · 2.814 ha |
| out/2026 | 2.274 ha | 0,071 · 505 ha | 0,053 · 240 ha | 0,184 · 2.369 ha | 0,251 · 827 ha |

Em out/2025 não houve área observada. O IoU de 1,000 do tempo diário é a média de 5 sementes sem nenhum pixel
simulado (0/0 conta 1 num mês isolado); por isso a tabela de cima soma os pixels dos meses.

**As sensibilidades:**

- **O modelo da floresta é o que mais pesa.** Com o folhiço mais solto (modelo 9), o IoU de 2023 sobe de 0,263 para
  0,308, mas o melhor `B` vai para a ponta da grade, e o teste fica em 0,365.
- **A linha "floresta 9 com o `B` da base"** dá 0,467 em 2026. Não vale como resultado: 2023 escolhe 1 h para essa
  variante, e usar 2 h seria escolher pelo teste.
- **O capim alto (modelo 3) piora tudo.**
- **As ruas sem combustível** mudam pouco, como na fase 21: +0,009 em 2023 e +0,004 em 2026.

## Mapas

![Rothermel em set/2026](img/rothermel-2026-09.png)

![Autômato em set/2026](img/automato-2026-09.png)

Os dois mapas são de set/2026, o mês de teste com mais fogo, contra o AQ1km. Em vermelho, o que queimou nos dois; em
laranja, só na simulação; em azul, só no AQ1km. O primeiro é o Rothermel de base, e o segundo, o autômato de umidade
constante com a semente 2026.

O Rothermel desenha duas coisas que o autômato não desenha:
- **No pasto:** manchas compactas, que tomam o pedaço de pasto inteiro e param na floresta.
- **Na floresta:** dezenas de círculos pequenos. Cada foco no folhiço anda uns 10 m por dia, quase sem vento sob a
  copa, então a forma fica redonda.

O autômato espalha um padrão recortado que encosta em muito mais pixels de 1 km do bloco observado. Há uma hipótese,
não medida aqui: o limiar de 20% de célula queimada por pixel favorece o padrão espalhado, porque a mesma área
recortada marca mais pixels que uma mancha compacta.

## Verificação

- **A01:** o Java reproduz o teste da behave do modelo 4 (46,631688 cadeias/h) dentro de 1e-5, com a direção de
  máxima propagação a 189,95°. As fórmulas vieram da leitura dos fontes da behave por um agente. Ele recalculou o
  teste à mão (46,632) antes de qualquer linha de Java; instalar uma biblioteca Python de referência foi negado pelo
  controle de permissões, e isso não foi contornado.
- **Gate (`scripts/quality-gate.ps1 -Rerun`):** PASSED, com 432 testes, sem falhas nem testes pulados; 28 são novos.
  - Cobertura do core: 98,8% de linhas e 95,0% de branches. Do geo: 81,9% e 75,8%. Do app: 22,6% e 23,4%.
  - SpotBugs: os mesmos 47 achados da linha de base.
  - O gate barrou uma vez, na cobertura de branches do core (90%) e num achado do SpotBugs no app (igualdade de
    `double`), e nenhum limite foi baixado (`docs/ESTEIRA.md`).
  - Depois, a catraca subiu: core 98% e 94%, app 22% e 23%.
- **Mutantes:** 19, aplicados um a um a partir de uma cópia e restaurados com conferência de hash, todos mortos. Entre
  eles:
  - o salto de cavalo atravessando a barreira;
  - o avanço parcial que não passa ao dia seguinte;
  - o dia úmido que não apaga;
  - o foco do dia aceso no instante zero;
  - a encosta sem o quadrado;
  - o sumidouro de calor sem a densidade;
  - a umidade fina do morto;
  - o limite da copa rala;
  - o teto da elipse;
  - o limite de chuva;
  - o morro acima trocado;
  - o fator de vento ignorado;
  - o mapa de classes;
  - a via que não bloqueia;
  - o azimute negativo;
  - a proteção 0/0;
  - o leito sem profundidade;
  - a copa baixa;
  - o modelo trocado.

  Na primeira passada, o do salto de cavalo sobreviveu. A "barreira diagonal de uma célula" do teste tinha duas
  células de largura, e nela os dois lados do salto estão sempre bloqueados. O teste passou a usar a diagonal x = y,
  de uma célula. Uma proteção do fator de vento era equivalente (ln(∞) já dá fator 0) e saiu do código.
- **Rodada repetida:** `:pyrosim-app:rothermel` rodou de novo sobre o commit revisado. O relatório e os dois mapas
  saíram idênticos (só o tempo mudou).
- **Revisão independente, primeiro ciclo:** `APPROVED`, sem `CRITICAL` nem `HIGH`. Achados, todos tratados:
  1. (`MEDIUM`) "nos anos calmos, dentro da faixa deles" valia para dois modos de três → texto corrigido;
  2. (`MEDIUM`) a regra de não reacender célula queimada não estava declarada → declarada na especificação e nos
     limites, e citada como hipótese para a área de 2026;
  3. (`LOW`) o tempo da rodada e as "semanas" no pasto → o tempo medido e a hipótese marcada como tal;
  4. (`LOW`) duas diferenças da behave sem efeito aqui (corte da encosta, finos vivos nulos) → documentadas no
     `SurfaceFire`;
  5. (`LOW`) horas de queima sem validação → recusa fora de 0 a 24 h, com teste escrito antes.
- **Revisão, segundo ciclo:** `APPROVED`, com os cinco achados corrigidos e nenhum defeito novo. Ainda apontou que o
  tempo da primeira rodada não estava em nenhum relatório gravado; o documento ficou só com o da rodada gravada.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão. Nesta, os dois ciclos foram
  feitos por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.
- **Ordem das escolhas:** as escolhas fixadas antes das rodadas entraram neste documento antes da rodada, nesta
  sessão: a copa da floresta, a grade de `B`, o critério de escolha, os 5 mm e a troca da temporada. O commit do
  documento veio depois, com os resultados.

## Limites

- **Modelos dos Estados Unidos:** o modelo 8 é folhiço compacto de coníferas, e o 1, capim baixo de pradaria. O
  folhiço da floresta amazônica e o pasto de braquiária têm cargas e superfícies próprias. A sensibilidade mostra que a
  escolha do modelo da floresta muda o IoU de 2023 de 0,263 para 0,308.
- **Tempo do dia, não da hora:** o vento é a média do dia, mais fraco que o da tarde, e a umidade do morto é a da
  tarde o dia inteiro. As horas de queima `B` juntam a física que falta (o ciclo do dia, a noite úmida) com o que não é
  física (combate, aceiros de fazenda). Por isso `B` = 2 h não é uma medida das horas de fogo de verdade.
- **O fogo só para com chuva forte:** abaixo de 5 mm por dia, a frente segue a umidade de equilíbrio da tarde e não
  apaga. No pasto, a hipótese é que isso faça o fogo de agosto de 2023 andar semanas (sem rastro por célula na rodada).
- **Sem reignição:** o foco que cai em célula já queimada não acende, nem depois de a chuva apagar o fogo dali. Pode
  pesar na área de 2026, com 5 dias de chuva e 20 focos por dia; não foi medido.
- **Sem fogo de copa, sem brasas e sem o vivo:** os modelos usados não têm carga viva. O fogo de copa fica fora; as
  brasas são a fase 25.
- **Um quadro e um ponto de tempo:** os 10 meses são do quadro de Careiro, com o tempo do ponto do ERA5 de Careiro,
  como nas fases 5 a 21.
- **AQ1km em pixels de 1 km:** o limiar de 20% de célula queimada por pixel, herdado das fases anteriores, pode
  favorecer o padrão espalhado do autômato frente às manchas compactas do Rothermel. A hipótese não foi medida.

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:rothermel
```

O relatório sai em `pyrosim-app/results/rothermel/rothermel.txt` e os dois mapas em `pyrosim-app/results/rothermel/`.
A rodada gravada levou 547 s (uns 9 minutos): 4 variantes do Rothermel e 300 replays do autômato. As fórmulas do Rothermel seguem a
biblioteca behave do Serviço Florestal dos Estados Unidos (domínio público). Tempo: ERA5 pela Open-Meteo; cobertura:
ESA WorldCover; relevo: AWS Terrain Tiles; focos: INPE (BDQueimadas); área queimada: AQ1km (INPE); vias:
OpenStreetMap (© colaboradores do OpenStreetMap).
