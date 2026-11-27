# Fase 25 — Brasas

Pedido: "comece ai", depois da fase 24, com a fase 25 da fila: "Brasas: focos novos à frente do fogo, que pulam
estradas e rios".

## O plano

| Fase | O que é |
|---|---|
| 24 | Rothermel: a velocidade da frente pela física do combustível, validada contra a área queimada histórica (PR #25) |
| **25** | **Brasas: focos novos à frente do fogo, que pulam estradas e rios (esta)** |

Depois da 25, a fila está vazia. A fumaça na janela 3D foi só sugerida e não entrou na fila.

## Especificação

**Pergunta:** até onde vão as brasas do fogo de superfície em Careiro, elas pulam as vias e os rios do quadro, e
mudam a área queimada simulada?

**Entra:**

- **A física das brasas, como na behave do Serviço Florestal dos Estados Unidos (domínio público):**
  - intensidade da linha de fogo (Byram, 1959): velocidade × intensidade de reação × tempo de residência (384/σ);
  - comprimento de chama: 0,45·I^0,46, em pés e Btu/ft/s;
  - distância máxima das brasas do fogo de superfície (Albini, 1979; `spot.cpp`): a altura que a brasa alcança, sai
    da intensidade da linha de fogo e do vento a 20 pés; a altura da cobertura a favor do vento (metade dela se a
    cobertura é aberta) e a deriva entram na distância em terreno plano;
  - probabilidade de uma brasa acender o combustível onde cai (Schroeder, 1969; `ignite.cpp`): temperatura do
    combustível (a do ar mais 25 °F, menos 20 °F × sombra) e umidade do morto de 1 hora.
- **Os modelos dinâmicos da behave:** a cura transfere parte da carga herbácea viva para o morto (toda abaixo de 30%
  de umidade; a fração 1,333 − 1,11·M até 120%). Entra para reproduzir os testes da behave, que usam o modelo GS4 de
  Scott e Burgan. Os modelos de Anderson da rodada são estáticos e não mudam.
- **As brasas na temporada da fase 24:** cada célula, quando queima, lança `n` brasas. Cada brasa cai:
  - a uma distância sorteada entre zero e a distância máxima da célula naquele dia;
  - na direção para onde o vento sopra, com um desvio sorteado de até 15° para cada lado.

  Ela acende a célula onde cai com a probabilidade de Schroeder, no mesmo instante, se a célula tiver combustível e
  ainda não tiver queimado. O sorteio de cada brasa depende só da semente, da célula de origem e do número da brasa,
  e não da ordem do cálculo.
  - **O alvo é o centro da célula mais próxima do ponto de queda:** pode ficar até meia diagonal (21 m) além da
    distância máxima. A brasa que cai a menos de meia célula da origem fica na própria célula e não faz nada.
  - **Um foco de dia posterior numa célula que uma brasa já acendeu não acende de novo** (a célula já queimou). Como
    ela foi acesa por brasa, também não lança brasas.
- **As entradas por célula, fixadas antes das rodadas:**
  - **Floresta:** cobertura fechada de 25 m e sombra de 80%, os mesmos números da copa da fase 24.
  - **Pasto, lavoura e campo alagável:** cobertura aberta com a altura do leito do modelo 1 (1 pé) e sombra zero.
  - **Arbusto:** cobertura aberta com a altura do leito do modelo 6 (2,5 pés).
  - **A cobertura usada:** a da célula de onde a brasa sai.
  - **A temperatura do ar:** a máxima do dia.
  - **O vento das brasas:** o de 20 pés, sem o fator de meia chama, como na behave.
- **Avaliação, nos 10 meses de Careiro da fase 24:**
  - **O que fica e o que entra:** o `B` fica no da fase 24 (2 h), sem reajuste. O único número novo é `n`, escolhido
    entre 0, 1, 4 e 16 pelo IoU somado médio de ago–nov/2023.
  - **Terreno e sementes:** dois terrenos (sem aceiro e todas as ruas sem combustível), com 5 sementes por valor de
    `n`.
  - **Comparação:** IoU dos pixels somados contra o AQ1km, contra o Rothermel sem brasas (`n` = 0) e contra o
    autômato da rodada da fase 24.
  - **Saltos:** cada brasa que acende é guardada com a origem. Uma brasa "pula" uma via ou um rio quando a linha reta
    da origem até onde caiu atravessa uma célula de via ou de água.

**Fica de fora:**
- brasas de árvores em chamas e do fogo de copa;
- terreno montanhoso (o quadro é quase plano);
- a janela 3D com as brasas;
- a validação dos saltos com área queimada em 30 m (ver Riscos).

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-core` | `rothermel.FuelModel` | ganha a marca de modelo dinâmico | — |
| `pyrosim-core` | `rothermel.SurfaceFire` | cura dos dinâmicos; intensidade da linha de fogo e comprimento de chama na `Spread` | `FuelModel` |
| `pyrosim-core` | `rothermel.Firebrand` | distância máxima das brasas do fogo de superfície e probabilidade de ignição | — |
| `pyrosim-core` | `rothermel.ArrivalTime` | a `Season` ganha as brasas (interface `Embers`), o sorteio e a lista dos saltos | `CounterRng` |
| `pyrosim-app` | `EmberRun` (`:pyrosim-app:embers`) | os 10 meses, a escolha de `n`, os saltos por via e rio, a comparação | `RothermelRun` |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | Reproduz a intensidade da linha de fogo da behave com o GS4 (598,339039 Btu/ft/s), o que passa pela cura dinâmica | teste |
| A02 | Reproduz a distância máxima das brasas do fogo de superfície da behave com o GS4 (0,22005 milha em terreno plano) | teste |
| A03 | Reproduz a probabilidade de ignição da behave (0,54831705 e 50,717573%) | teste |
| A04 | O teste do modelo 4 da fase 24 (46,631688 cadeias/h) continua passando | teste |
| A05 | Brasas: caem a favor do vento e nunca além da distância máxima (mais a meia diagonal do arredondamento ao centro da célula); não acendem célula bloqueada, queimada ou com probabilidade zero; a mesma semente dá o mesmo resultado; com `n` = 0, a temporada é a da fase 24 | teste |
| A06 | Uma brasa pula uma barreira de uma célula e o salto fica registrado; uma barreira mais larga que a distância máxima nunca é pulada | teste |
| A07 | `:pyrosim-app:embers` roda os 10 meses nos dois terrenos, escolhe `n` em 2023 com 5 sementes e conta os saltos por via e por rio | rodada |
| A08 | Gate verde sem baixar limite; revisão `APPROVED` | `scripts/quality-gate.ps1`, revisor |

## Riscos e decisões

- **Sem validação dos saltos em 30 m:** o AQ1km tem pixel de 1 km e não mostra um fogo cruzando uma via de 30 m.
  - O MapBiomas Fogo (Coleção 5, área queimada mensal em 30 m, 1985–2025, CC-BY-SA) mostraria. Os links diretos dos
    GeoTIFFs dão 403, a lista do bucket é fechada, e a página de downloads aponta para o Google Earth Engine, que pede
    conta.
  - Criar a conta é decisão do usuário. A fase segue sem ela, e a validação em 30 m fica como pendência. Mesmo com o
    dado, 2026 não estaria coberto.
- **A distância de Albini é a máxima:** cair uniforme entre zero e ela é uma simplificação, e não há medida da
  distribuição em Careiro.
- **`n` não tem medida:** é o número novo ajustado, em 2023, com o `B` da fase 24 fixo.
- **Só o fogo de superfície:** sob a copa, a chama é baixa e a cobertura é alta, e a física deve dar brasas curtas. As
  brasas longas da literatura vêm de árvores em chamas e do fogo de copa, que ficam de fora.

## A física em Careiro

No dia seco médio de cada mês (plano, vento de 20 pés do dia médio, temperatura máxima média), a rodada dá:

| Mês | Capim: chama | Capim: brasas até | Capim: ignição | Folhiço sob copa: chama | Folhiço: brasas até | Folhiço: ignição |
|---|---|---|---|---|---|---|
| ago/2023 | 0,42 m | 56 m | 0,45 | 0,12 m | 8 m | 0,42 |
| set/2023 | 0,46 m | 62 m | 0,49 | 0,12 m | 8 m | 0,46 |
| out/2023 | 0,43 m | 50 m | 0,53 | 0,12 m | 7 m | 0,50 |
| nov/2023 | 0,38 m | 44 m | 0,46 | 0,12 m | 6 m | 0,43 |
| set/2024 | 0,46 m | 59 m | 0,52 | 0,13 m | 8 m | 0,49 |
| out/2024 | 0,36 m | 39 m | 0,44 | 0,12 m | 6 m | 0,41 |
| set/2025 | 0,32 m | 33 m | 0,40 | 0,11 m | 5 m | 0,37 |
| out/2025 | 0,26 m | 27 m | 0,35 | 0,11 m | 5 m | 0,32 |
| set/2026 | 0,39 m | 41 m | 0,51 | 0,12 m | 6 m | 0,48 |
| out/2026 | 0,34 m | 31 m | 0,48 | 0,12 m | 5 m | 0,44 |

- **No capim**, a brasa vai de 27 a 62 m. Para atravessar uma via de uma célula no eixo da grade, a brasa precisa
  cair a 45 m ou mais: o centro da célula do outro lado fica a 60 m da origem, e o alvo é o centro mais próximo. No
  dia seco médio, isso só acontece em 4 dos 10 meses (ago a out/2023 e set/2024, de 50 a 62 m). Nos outros, os saltos
  da rodada devem vir dos dias de vento ou de secura acima da média, ou de vias na diagonal da grade; a rodada não
  separa as duas coisas.
- **Sob a copa**, vai de 5 a 8 m, menos que uma célula: a chama de 12 cm não levanta a brasa acima da floresta de
  25 m.
- **A probabilidade de acender** fica entre 0,32 e 0,53. A sombra da copa baixa um pouco a do folhiço.

## A escolha de `n`

IoU dos pixels somados de ago–nov/2023, média das 5 sementes (menor e maior):

| Terreno | `n` = 0 | 1 | 4 | 16 | Escolhido |
|---|---|---|---|---|---|
| sem aceiro | **0,263** | 0,257 (0,252 a 0,264) | 0,250 (0,247 a 0,252) | 0,244 (0,242 a 0,246) | **0** |
| todas as ruas | **0,272** | 0,267 (0,264 a 0,273) | 0,262 (0,261 a 0,263) | 0,260 (0,256 a 0,266) | **0** |

Em 2023, o Rothermel da fase 24 já queima 31% a mais que o observado sem aceiro (14% com as ruas). As brasas só
acrescentam área, e o IoU cai a cada brasa a mais. O ano de treino escolhe ficar sem brasas, nos dois terrenos.

**Regressão:** com `n` = 0, a rodada reproduz exatamente o Rothermel da fase 24 (0,263, 0,081 e 0,354 sem aceiro;
0,272, 0,107 e 0,358 com as ruas, com as mesmas áreas).

## Brasas contra o AQ1km

IoU dos pixels somados, média das sementes (menor e maior), e área simulada média. A área observada é de 9.381 ha em
2023, 1.172 ha em 2024–2025 e 10.082 ha em 2026.

| Terreno | `n` | 2023 (treino) | 2024–2025 (calmos) | 2026 (teste) |
|---|---|---|---|---|
| sem aceiro | **0 (escolhido)** | 0,263 · 12.310 ha | 0,081 · 1.922 ha | 0,354 · 2.677 ha |
| sem aceiro | 1 | 0,257 (0,252 a 0,264) · 13.143 ha | 0,075 (0,075 a 0,077) · 2.099 ha | 0,351 (0,347 a 0,357) · 2.945 ha |
| sem aceiro | 4 | 0,250 (0,247 a 0,252) · 13.894 ha | 0,069 (0,067 a 0,073) · 2.410 ha | 0,367 (0,367 a 0,367) · 3.108 ha |
| sem aceiro | 16 | 0,244 (0,242 a 0,246) · 14.473 ha | 0,061 (0,061 a 0,063) · 2.911 ha | 0,365 (0,364 a 0,367) · 3.248 ha |
| todas as ruas | **0 (escolhido)** | 0,272 · 10.687 ha | 0,107 · 1.083 ha | 0,358 · 2.471 ha |
| todas as ruas | 1 | 0,267 (0,264 a 0,273) · 11.551 ha | 0,097 (0,091 a 0,100) · 1.275 ha | 0,361 (0,358 a 0,368) · 2.699 ha |
| todas as ruas | 4 | 0,262 (0,261 a 0,263) · 12.147 ha | 0,096 (0,088 a 0,100) · 1.434 ha | 0,371 (0,371 a 0,371) · 2.903 ha |
| todas as ruas | 16 | 0,260 (0,256 a 0,266) · 12.780 ha | 0,086 (0,081 a 0,091) · 1.619 ha | 0,369 (0,367 a 0,371) · 3.090 ha |

**A resposta para a área é que as brasas não ajudam onde foram escolhidas.**
- **Em 2023 e nos anos calmos,** onde o modelo já queima demais, elas pioram tudo.
- **Em 2026,** onde falta área, sobem o IoU de 0,354 para 0,365–0,367 sem aceiro e de 0,358 para 0,369–0,371 com as
  ruas, acima do sorteio. A área sobe de 2.677 para até 3.248 ha, longe dos 10.082 observados, e o IoU continua
  abaixo do autômato de umidade constante (0,444, com 0,419 a 0,471 entre sementes, na rodada da fase 24).
- **Usar um `n` maior que zero em 2026** seria escolher pelo teste. A escolha feita em 2023 deixa o teste igual ao da
  fase 24.

## Os saltos

Brasas que acenderam, distância média da origem ao alvo, e quantas pularam uma via e quantas pularam água: médias por
semente, somadas nos meses de cada período.

| Terreno | `n` | 2023: brasas | 2023: distância | 2023: via | 2023: água | 2026: brasas | 2026: via | 2026: água |
|---|---|---|---|---|---|---|---|---|
| todas as ruas | 1 | 10.757 | 53 m | 18 | 11 | 2.987 | 1 | 1 |
| todas as ruas | 4 | 25.154 | 53 m | 37 | 24 | 7.002 | 5 | 1 |
| todas as ruas | 16 | 40.079 | 54 m | 65 | 46 | 10.594 | 12 | 1 |
| sem aceiro | 16 | 46.723 | 53 m | 521 | 41 | 11.246 | 41 | 2 |

- **Com as ruas sem combustível, as brasas pulam vias de verdade:** de 18 a 65 em 2023, conforme `n`. São poucas
  perto do total, cerca de 0,16% das brasas que acenderam com 16 por célula: a maioria cai dentro da própria mancha,
  a uma ou duas células da frente.
- **Sem aceiro,** a via é capim como o resto, e a "via pulada" conta só a brasa que passou por cima de uma célula de
  via. O fogo também cruzaria andando.
- **Água:** de 11 a 46 brasas cruzaram ao menos uma célula de água em 2023. A rodada não mede a largura da água
  cruzada nem o alcance máximo de cada dia. Que sejam igarapés estreitos, e não rios largos, é uma hipótese, que
  combina com a distância média de 53 m, mas não foi medida.

Mês a mês, com 16 brasas por célula, a área sobe em todos os meses, e o IoU só sobe em out/2026 (0,071 → 0,107 sem
aceiro e 0,074 → 0,111 com as ruas). Em set/2026 cai um pouco (0,471 → 0,467).

## Mapa

![Brasas em set/2026](img/brasas-2026-09.png)

Set/2026 com todas as ruas sem combustível, 16 brasas por célula, semente 2026, contra o AQ1km. Em vermelho, o que
queimou nos dois; em laranja, só na simulação; em azul, só no AQ1km; em branco, as vias; em magenta, as células acesas
por brasa.
- **No pasto:** as manchas se enchem de magenta. A grande mancha da esquerda atravessa a via norte–sul e queima a
  oeste dela, fora da área observada.
- **Na floresta:** os círculos de folhiço não têm magenta, porque a brasa de 5 a 8 m não sai da célula.

## Verificação

- **A01 a A04:** o Java reproduz os testes da behave, todos dentro de 1e-4 ou menos:
  - a intensidade da linha de fogo com o GS4 e a cura dinâmica (598,339039 Btu/ft/s);
  - a distância máxima de brasa do fogo de superfície (0,22005 milha);
  - a probabilidade de ignição (0,54831705 e 50,717573%).

  O teste do modelo 4 da fase 24 (46,631688 cadeias/h) continua passando.
- **Gate (`scripts/quality-gate.ps1 -Rerun`):** `PASSED`, com 452 testes, sem falhas nem testes pulados; 20 são novos.
  - Cobertura do core: 98,9% de linhas e 95,8% de branches. Do app: 22,5% e 23,1%.
  - SpotBugs: os mesmos 47 achados da linha de base.
  - **No caminho:** a primeira rodada foi parada pelo Claude Code por falta de memória no sistema, e só voltou com o
    pedido do usuário. A segunda barrou na cobertura de branches do core (93%, limite 94%) e foi resolvida com testes.
    Nenhum limite foi baixado (`docs/ESTEIRA.md`); a catraca de branches do core subiu para 95%.
- **Mutantes:** 28, aplicados um a um a partir de uma cópia e restaurados com conferência de hash, todos mortos.
  - **Física:** a cura, a marca de dinâmico, o tempo de residência, o expoente da chama, a cobertura aberta, a deriva,
    a altura crítica, a sombra, o teto do calor de ignição e a cobertura nula.
  - **Temporada:** a brasa que relança, o desvio, a distância, a probabilidade invertida, a célula bloqueada, o instante
    da ignição, as bordas da grade e o dia das brasas.
  - **App:** a cobertura da floresta, o vento das brasas, as pontas e a resolução da linha, e a barreira na
    probabilidade.

  Dois sobreviveram na primeira passada e só morreram com testes mais fortes:
  - o desvio de 45° no lugar de 15° (com 100 m de alcance, o arredondamento escondia o ângulo; o teste passou a usar
    600 m);
  - a linha amostrada uma vez por coluna (faltava a linha que passa pela quina de uma célula).

  No caminho, um XML de teste velho mascarou um erro de compilação de um teste novo. O mutante repetido acusou o
  problema, e a conferência passou a apagar os XML antes.
- **Rodada:** `:pyrosim-app:embers` (56 s), sobre o código do commit revisado. Depois dela, só mudaram testes e a
  proteção da razão de finos, que não pesa nos modelos estáticos usados. Com `n` = 0, ela reproduz exatamente o
  Rothermel da fase 24.
- **Revisão independente, primeiro ciclo:** `APPROVED`, sem `CRITICAL` nem `HIGH`. Achados, todos tratados:
  1. (`MEDIUM`) "27 a 62 m pula uma via de 30 m" não valia: com o alvo no centro da célula, passar uma via pede 45 m,
     e o dia médio só chega lá em 4 dos 10 meses → texto corrigido;
  2. (`MEDIUM`) "igarapés" e "rio fora do alcance" não saíam da rodada → "célula de água", com a largura declarada
     como não medida;
  3. (`MEDIUM`) "a física é um piso" era amplo demais → restrito à distância, por causa do vento médio do dia;
  4. (`LOW`) o arredondamento do alvo pode passar da distância máxima → declarado na especificação e no A05;
  5. (`LOW`) foco de dia posterior aceso antes por brasa não lança as próprias brasas → declarado;
  6. (`LOW`) nenhum teste distinguia o dia das brasas → teste novo, e três mutantes do dia mortos;
  7. (`INFO`) a razão de finos morto/vivo dividia por zero no modelo dinâmico sem lenha com o capim todo curado (com
     a umidade do morto na de extinção, dava NaN) → corrigido como na behave, com teste escrito antes.
- **Revisão, segundo ciclo:** `APPROVED`, com todos os achados resolvidos e nenhum novo.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão. Nesta, os ciclos foram feitos
  por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.

## Limites

- **Sem validação dos saltos:** o AQ1km não resolve uma via de 30 m. A validação com o MapBiomas Fogo em 30 m depende
  de uma conta no Google Earth Engine, decisão do usuário, e não cobriria 2026.
- **A distância de Albini é a máxima, e a queda é uniforme até ela:** a forma da distribuição não tem medida em
  Careiro. Uma cauda mais longa daria mais saltos.
- **A brasa acende no mesmo instante e não lança de novo:** a brasa leva segundos no ar; a célula acesa por brasa
  precisa queimar a vizinha para lançar. Sem essa regra, as brasas se encadeariam no mesmo instante e atravessariam o
  pasto todo de uma vez.
- **A cobertura é a da célula de origem,** não a do caminho da brasa: uma brasa que sai do pasto e passa sobre a
  floresta é tratada como se tudo fosse pasto.
- **O vento é a média do dia:** é mais fraco que o da tarde, enquanto a temperatura (a máxima) e a umidade do morto
  (a da tarde) são de pico. A distância das brasas tende a crescer com o vento, então ela tende a ficar subestimada.
  A tabela com o vento da tarde não foi rodada, e a probabilidade de ignição não é subestimada por isso.
- **Só o fogo de superfície:** as brasas longas da literatura vêm de árvores em chamas e do fogo de copa.

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:embers
```

O relatório sai em `pyrosim-app/results/brasas/brasas.txt` e o mapa em `pyrosim-app/results/brasas/`. A física segue a
biblioteca behave do Serviço Florestal dos Estados Unidos (domínio público). Tempo: ERA5 pela Open-Meteo; cobertura:
ESA WorldCover; relevo: AWS Terrain Tiles; focos: INPE (BDQueimadas); área queimada: AQ1km (INPE); vias:
OpenStreetMap (© colaboradores do OpenStreetMap).
