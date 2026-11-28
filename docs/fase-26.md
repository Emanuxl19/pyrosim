# Fase 26 — Vento da tarde

Pedido: "vamos seguir seu roteiro", depois da fase 25, que terminou com a fila vazia e três candidatos oferecidos: a
validação das brasas em 30 m com o MapBiomas, a fumaça na janela 3D e o vento da tarde no lugar do vento médio do
dia. Os três entraram na fila. A validação em 30 m foi para o fim porque depende de uma conta do usuário no Google
Earth Engine; o vento da tarde veio primeiro porque fecha a pergunta que as fases 24 e 25 deixaram aberta (o
Rothermel queima 73% a menos que o observado em 2026, e a distância das brasas foi calculada com o vento médio do dia).

## O plano

| Fase | O que é |
|---|---|
| 24 | Rothermel: a velocidade da frente pela física do combustível (PR #25) |
| 25 | Brasas: focos novos à frente do fogo, que pulam estradas e rios (PR #26) |
| **26** | **Vento da tarde: o Rothermel e as brasas com o vento das 12–18 h no lugar da média do dia (esta)** |
| 27 | Fumaça na janela 3D: a pluma dos puffs da fase 23 desenhada sobre o mapa |
| 28 | Saltos das brasas em 30 m com o MapBiomas Fogo (depende de uma conta no Google Earth Engine) |

## Especificação

**Pergunta:** o Rothermel das fases 24 e 25 usa o vento médio vetorial das 24 horas do dia (UTC), mas a umidade do
morto é a da tarde (Simard, com a temperatura máxima e a umidade mínima) e a frente só anda `B` horas por dia. Com o
vento da tarde, o mesmo das horas quentes da umidade, o Rothermel acerta melhor a área queimada de Careiro, e as
brasas vão mais longe?

**Entra:**

- **O vento da tarde:** a média vetorial do vento horário a 10 m do ERA5 (Open-Meteo, o mesmo arquivo em cache das
  fases 4 a 25, sem download novo) das 12 h às 18 h no horário de Careiro (UTC−4, sem horário de verão), ou seja, das
  16 h às 22 h UTC, com a hora das 22 h fora. A janela foi fixada antes de qualquer rodada: é a tarde da umidade de
  Simard e cobre a passagem do VIIRS (perto das 13 h 30 locais).
- **O vento do dia** continua como antes (00–24 h UTC) e serve de base: com ele, a rodada tem que reproduzir os
  números da fase 24.
- **O Rothermel com cada vento:** o `B` (horas de queima por dia) é escolhido de novo em ago–nov/2023 para cada vento
  e cada terreno (sem aceiro e com todas as ruas sem combustível). A grade de `B` ganha 0,5 h, decidido antes das
  rodadas: o vento da tarde deve ser mais forte, o que empurra o `B` para baixo, e na fase 24 duas sensibilidades já
  pararam na ponta de 1 h. Grade: 0,5, 1, 2, 3, 4, 6, 8 e 12 h.
- **As brasas com o vento da tarde:** a física da fase 25 sem mudança, com o vento da tarde a 20 pés e o `B`
  escolhido para o vento da tarde. O `n` (brasas por célula) é escolhido de novo em 2023 entre 0, 1, 4 e 16, com 5
  sementes, nos dois terrenos; os saltos de via e de água são contados como na fase 25.
- **O tempo de cada mês:** a velocidade média do vento do dia e da tarde (média vetorial e média das velocidades
  horárias) e, no dia seco médio, a velocidade do capim e do folhiço e a distância das brasas com cada vento.
- **Comparação:** IoU dos pixels somados contra o AQ1km em 2023 (treino), 2024–2025 (calmos) e 2026 (teste), contra o
  Rothermel com o vento do dia e contra o autômato da rodada da fase 24 (5 sementes).

**Fica de fora:**

- o vento hora a hora dentro das horas de queima (cada hora com as suas velocidades pediria um cache por hora, de
  12 a 24 vezes a memória da temporada);
- o autômato com o vento da tarde (o `p0` dele foi calibrado com o vento do dia; trocar o vento pede recalibrar as
  fases 5, 11 e 13);
- a rajada e o vento de outra fonte além do ERA5.

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-geo` | `OpenMeteoWind` | médias de cada dia numa janela de horas UTC: vetorial (`dailyMeans`) e das velocidades (`dailyMeanSpeeds`) | `Weather` |
| `pyrosim-app` | `MonthScenario` | guarda o vento horário do mês e devolve o vento de uma janela de horas; o vento do dia sai da mesma conta | `OpenMeteoWind` |
| `pyrosim-app` | `EmberRun` | a temporada com brasas recebe o `B` (antes fixo em 2 h); os saltos ficam visíveis no pacote | `RothermelRun` |
| `pyrosim-app` | `AfternoonWindRun` (`:pyrosim-app:afternoon`) | os dois ventos, a escolha de `B` e de `n`, o tempo de cada mês e a comparação | `RothermelRun`, `EmberRun` |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | A média de cada dia usa só as horas da janela, em média vetorial: ventos opostos se anulam na janela do dia e não na da tarde | teste do `OpenMeteoWind` com horas sintéticas |
| A02 | A janela da tarde é 16–22 h UTC (12–18 h locais), com a hora final fora; dia sem hora na janela é erro | teste do `OpenMeteoWind` e do `AfternoonWindRun` |
| A03 | A média das velocidades horárias é a média escalar (não se anula com ventos opostos) | teste do `OpenMeteoWind` |
| A04 | Com o vento do dia e `B` de 2 h, a rodada reproduz o Rothermel da fase 24 (IoU 0,263 / 0,081 / 0,354; 12.310 / 1.922 / 2.677 ha) | rodada `:pyrosim-app:afternoon` |
| A05 | A temporada com brasas usa o `B` recebido | teste do `EmberRun` |
| A06 | O `B` de cada vento e terreno é escolhido só em 2023, na grade de 0,5 a 12 h | rodada |
| A07 | O `n` das brasas com o vento da tarde é escolhido só em 2023, com 5 sementes, e o resultado vem com a variação entre sementes | rodada |
| A08 | O relatório traz o tempo de cada mês com os dois ventos, o IoU e a área de cada variante e a comparação com o autômato da fase 24 | rodada |
| A09 | Gate `PASSED`, mutantes mortos e revisão `APPROVED` | `scripts/quality-gate.ps1 -Rerun`, script de mutantes, agente revisor |

## Riscos e decisões

- **Nenhuma decisão depende do usuário:** os dados já estão no cache.
- **O vento mais forte pode piorar 2023:** o modelo já queima 31% a mais em 2023, e o `B` recalibrado pode cair para
  a ponta da grade (0,5 h). Nesse caso, o resultado de 2026 vem com o `B` da ponta, e isso é dito.
- **A janela é uma escolha:** 12–18 h foi fixada antes das rodadas; outras janelas não são testadas, para não
  escolher a janela pelo teste.

## O vento da tarde em Careiro

Rodada `:pyrosim-app:afternoon` (130 s; repetida em 146 s depois de as contas do relatório saírem do `main` para
funções testadas, com o relatório idêntico). Vento a 10 m em m/s, média dos dias do mês. A coluna "vetorial" é a média
vetorial de cada dia, e "velocidades" é a média das velocidades horárias. O dia seco médio é o das fases 24 e 25: a
umidade do morto de 1 h dos dias sem chuva forte, com o vento médio do mês tomado como a média do tamanho do vetor de
cada dia.

| Mês | Dia: vetorial (velocidades) | Tarde: vetorial (velocidades) | Capim (m/h), dia → tarde | Folhiço sob copa (m/h) | Brasas do capim (m) | Brasas do folhiço (m) |
|---|---|---|---|---|---|---|
| 2023-08 | 1,7 (2,0) | 2,1 (2,2) | 153 → 199 | 4,7 → 4,9 | 56 → 70 | 8 → 9 |
| 2023-09 | 1,8 (2,1) | 2,5 (2,6) | 175 → 266 | 5,0 → 5,4 | 62 → 87 | 8 → 10 |
| 2023-10 | 1,5 (1,9) | 2,1 (2,3) | 145 → 220 | 5,0 → 5,4 | 50 → 74 | 7 → 9 |
| 2023-11 | 1,3 (1,8) | 2,1 (2,2) | 122 → 200 | 4,6 → 5,0 | 44 → 70 | 6 → 9 |
| 2024-09 | 1,7 (2,1) | 2,3 (2,4) | 170 → 246 | 5,0 → 5,4 | 59 → 81 | 8 → 10 |
| 2024-10 | 1,2 (1,7) | 1,8 (1,9) | 109 → 158 | 4,4 → 4,7 | 39 → 58 | 6 → 8 |
| 2025-09 | 1,0 (1,6) | 1,7 (1,9) | 91 → 139 | 4,2 → 4,5 | 33 → 53 | 5 → 7 |
| 2025-10 | 1,0 (1,5) | 1,4 (1,7) | 70 → 89 | 3,9 → 4,1 | 27 → 37 | 5 → 6 |
| 2026-09 | 1,2 (1,8) | 1,7 (1,9) | 119 → 161 | 4,7 → 5,0 | 41 → 57 | 6 → 8 |
| 2026-10 | 0,9 (1,6) | 1,5 (1,7) | 95 → 143 | 4,4 → 4,7 | 31 → 51 | 5 → 7 |

- **A média do dia perde força porque a direção muda:** em set/2026, as velocidades horárias do dia dão 1,8 m/s, mas a
  média vetorial dá 1,2. Na tarde a direção muda menos: 1,9 contra 1,7.
- **O vento da tarde é 0,4 a 0,8 m/s mais forte** na média vetorial. A cabeça do capim no plano anda de 27% a 64% mais
  rápido; o folhiço sob a copa, só de 4% a 9%, porque, sob a copa, o fator de vento abrigado da fase 24 corta o vento
  a meia chama.
- **As brasas do capim passam de 27–62 m para 37–87 m.** Passar uma via de uma célula pede 45 m (fase 25), e o dia seco
  médio chega lá em 9 dos 10 meses com o vento da tarde (4 com o do dia). As brasas do folhiço ficam em 6–10 m.

## A escolha de `B`

IoU dos pixels somados de ago–nov/2023 para cada `B` (horas de queima por dia):

| Vento | Terreno | 0,5 h | 1 h | 2 h | 3 h | 4 h | 6 h | 8 h | 12 h | Escolhido |
|---|---|---|---|---|---|---|---|---|---|---|
| dia | sem aceiro | 0,230 | 0,241 | **0,263** | 0,233 | 0,201 | 0,166 | 0,145 | 0,128 | 2 h |
| dia | todas as ruas | 0,224 | 0,226 | **0,272** | 0,261 | 0,220 | 0,187 | 0,164 | 0,142 | 2 h |
| tarde | sem aceiro | **0,271** | 0,250 | 0,252 | 0,219 | 0,187 | 0,154 | 0,140 | 0,124 | 0,5 h |
| tarde | todas as ruas | 0,240 | 0,233 | **0,263** | 0,244 | 0,202 | 0,177 | 0,160 | 0,136 | 2 h |

- **Com o vento do dia, o `B` continua 2 h,** e os números da fase 24 voltam exatos (A04).
- **Com o vento da tarde e sem aceiro, a curva tem dois picos quase da mesma altura:** 0,271 em 0,5 h e 0,252 em 2 h.
  Em 0,5 h, o fogo simulado de 2023 tem um terço da área observada (3.222 de 9.381 ha); em 2 h, uma vez e meia
  (13.969 ha). O IoU somado de um ano só quase não separa as duas soluções, e a escolha caiu na ponta da grade, como
  o risco escrito antes da rodada previa.
- **Sem a meia hora acrescentada à grade,** o vento da tarde sem aceiro escolheria 2 h, por 0,252 contra 0,250 em 1 h.
  A meia hora foi decidida antes das rodadas e fica; a margem de 0,002 mostra como a escolha é frágil.
- **Com todas as ruas, o pico de 2 h vence (0,263 contra 0,240).** Com as vias sem combustível, o fogo de 2 h de 2023
  tem 12.034 ha, contra 13.969 sem aceiro.

## Rothermel contra o AQ1km

IoU dos pixels somados e área simulada (ha). Observado no AQ1km: 9.381 ha em 2023, 1.172 em 2024–2025 e 10.082 em
2026. O Rothermel sem brasas é determinístico: não há variação entre sementes.

| Vento | Terreno | `B` | 2023 (treino) | 2024–2025 (calmos) | 2026 (teste) |
|---|---|---|---|---|---|
| dia | sem aceiro | 2 h (escolhido) | 0,263 · 12.310 | 0,081 · 1.922 | 0,354 · 2.677 |
| dia | todas as ruas | 2 h (escolhido) | 0,272 · 10.687 | 0,107 · 1.083 | 0,358 · 2.471 |
| tarde | sem aceiro | **0,5 h (escolhido)** | 0,271 · 3.222 | 0,071 · 248 | **0,079 · 707** |
| tarde | sem aceiro | 2 h (o da fase 24) | 0,252 · 13.969 | 0,065 · 2.530 | 0,378 · 3.068 |
| tarde | todas as ruas | 2 h (escolhido) | 0,263 · 12.034 | 0,094 · 1.374 | 0,371 · 2.855 |

O autômato da rodada da fase 24 (5 sementes, sem aceiro), no mesmo formato: tempo diário 0,350 / 0,138 / 0,334,
umidade constante 0,308 / 0,049 / 0,444, chuva efetiva 0,338 / 0,130 / 0,433.

- **Pelo protocolo, o resultado de 2026 é 0,079 sem aceiro e 0,371 com todas as ruas.** Sem aceiro, o `B` de 0,5 h
  derruba o teste. Com as ruas, o vento da tarde ganha 0,013 do vento do dia.
- **Com o mesmo `B` de 2 h, o vento da tarde sobe 2026 de 0,354 para 0,378 sem aceiro:** a área de 2026 cresce 15%
  (2.677 → 3.068 ha), mas ainda falta 70% da área observada. Faltavam 7.405 ha, e o vento da tarde recupera 391
  (5%). A mesma troca piora 2023 (0,263 → 0,252) e os anos calmos (0,081 → 0,065).
- **Se a escolha do vento também fosse feita em 2023,** sem aceiro ficaria o vento da tarde (0,271 contra 0,263), com o
  teste de 0,079; com as ruas ficaria o vento do dia (0,272 contra 0,263), com 0,358.
- **Nenhuma variante chega ao autômato de umidade constante** (0,444 em 2026).

Mês a mês, sem aceiro, cada vento com o seu `B` (IoU e área simulada, ha):

| Mês | Observado | Dia (2 h) | Tarde (0,5 h) | Tarde (0,5 h) com 16 brasas por célula |
|---|---|---|---|---|
| 2023-08 | 583 | 0,081 · 4.055 | 0,200 · 385 | 0,141 · 647 |
| 2023-09 | 3.776 | 0,377 · 3.427 | 0,293 · 1.130 | 0,251 · 1.578 |
| 2023-10 | 4.529 | 0,313 · 4.626 | 0,288 · 1.668 | 0,306 · 2.672 |
| 2023-11 | 493 | 0,333 · 202 | 0,000 · 39 | 0,000 · 61 |
| 2024-09 | 310 | 0,176 · 1.067 | 0,200 · 54 | 0,400 · 107 |
| 2024-10 | 370 | 0,000 · 451 | 0,000 · 108 | 0,000 · 235 |
| 2025-09 | 493 | 0,000 · 307 | 0,000 · 69 | 0,000 · 157 |
| 2025-10 | 0 | 0,000 · 98 | 1,000 · 17 | 1,000 · 31 |
| 2026-09 | 7.808 | 0,471 · 2.173 | 0,104 · 591 | 0,226 · 1.145 |
| 2026-10 | 2.274 | 0,071 · 505 | 0,000 · 116 | 0,043 · 176 |

O IoU de 1,000 em out/2025 é o mês sem área observada: com o fogo pequeno da tarde, nenhum pixel de 1 km chegou ao
limite de queimado da comparação, e com os dois lados vazios o IoU é 1.

## As brasas com o vento da tarde

A física da fase 25 sem mudança, com o vento da tarde e o `B` escolhido para ele em cada terreno. O `n` é escolhido em
ago–nov/2023 com 5 sementes (IoU somado médio, menor a maior):

| Terreno | `B` | n = 0 | n = 1 | n = 4 | n = 16 | Escolhido |
|---|---|---|---|---|---|---|
| sem aceiro | 0,5 h | **0,271** | 0,258 (0,256 a 0,261) | 0,266 (0,264 a 0,266) | 0,258 (0,250 a 0,262) | 0 |
| todas as ruas | 2 h | **0,263** | 0,258 (0,255 a 0,260) | 0,252 (0,247 a 0,254) | 0,253 (0,250 a 0,255) | 0 |

- **2023 escolhe de novo `n` = 0 nos dois terrenos.** Com `n` = 0, a temporada dá a mesma área que o Rothermel da tarde
  sem brasas em todos os meses (conferido na rodada).
- **Em 2026, as brasas não escolhidas** levariam o teste sem aceiro de 0,079 a 0,130–0,180: o fogo de 0,5 h tem 707 ha
  em 2026, e com brasas chega a 972–1.321 ha. Com as ruas, ficariam em 0,347–0,366, abaixo do `n` = 0 (0,371).

## Os saltos

Com todas as ruas sem combustível, o `B` é de 2 h nesta fase e na 25. A única diferença é o vento, e os saltos se
comparam direto (média por semente; fase 25 → fase 26):

| `n` | Brasas que acenderam em 2023 | Distância média | Saltos de via em 2023 | Saltos de água em 2023 | Saltos de via em 2026 |
|---|---|---|---|---|---|
| 1 | 10.757 → 12.705 | 53 → 65 m | 18 → 40 | 11 → 18 | 1 → 15 |
| 4 | 25.154 → 31.974 | 53 → 65 m | 37 → 104 | 24 → 48 | 5 → 36 |
| 16 | 40.079 → 52.727 | 54 → 65 m | 65 → 210 | 46 → 88 | 12 → 68 |

- **Os saltos de via em 2023 dobram ou triplicam,** e os de água quase dobram. A largura da água continua não medida.
- **Parte do aumento vem de mais brasas acesas** (de 18% a 32% a mais em 2023), e não só de brasas mais longas; a rodada
  não separa as duas coisas.
- **Em 2026, os saltos de via vão de 1–12 para 15–68.** No dia seco médio de 2026, a distância máxima das brasas do
  capim passa de 31–41 m para 51–57 m, acima dos 45 m que uma via de uma célula pede.

## Mapa

![set/2026, vento da tarde, B de 0,5 h](img/vento-tarde-2026-09.png)

Set/2026 sem aceiro, com o vento da tarde e `B` = 0,5 h. Vermelho: queimado nos dois; laranja: só na simulação; azul:
só no AQ1km. Com meia hora de queima por dia, cada foco vira um ponto ou uma mancha pequena, quase sempre dentro dos
pixels observados. A área simulada é menos de um décimo da observada (591 de 7.808 ha), e o IoU do mês é 0,104.

## O que a fase responde

- **A média vetorial das 12–18 h não explica o que falta em 2026:** com o mesmo `B` de 2 h, ela recupera 5% da área que
  faltava. A rajada e o vento hora a hora não foram testados.
- **O vento da tarde deixa a calibração de `B` frágil:** em 2023, um fogo pequeno e um fogo grande têm quase o mesmo IoU somado.
  Sem aceiro, a escolha caiu na ponta da grade, e o teste de 2026 despencou.
- **As brasas vão mais longe e pulam mais vias,** mas 2023 continua sem pedir brasa nenhuma.
- **Decisão:** as rodadas `rothermel` e `embers` continuam com o vento do dia. O vento da tarde fica disponível em
  `MonthScenario.windBetween` e na `AfternoonWindRun`, com o resultado registrado aqui. Trocar o vento de base pelo
  resultado de 2026 seria escolher pelo teste.

## Verificação

- **A01 a A03 e A05:** testes do `OpenMeteoWind` (horas sintéticas com ventos opostos, a hora final fora, dia sem hora
  na janela, média das velocidades), do `MonthScenario` (a janela começa no dia 1 do mês, um valor por dia) e do
  `EmberRun` (a cabeça anda velocidade × `B` com 0,5 h e 1 h).
- **A04:** com o vento do dia e `B` de 2 h, a rodada reproduz exatamente o Rothermel da fase 24: 0,263 / 0,081 /
  0,354 e 12.310 / 1.922 / 2.677 ha sem aceiro; 0,272 / 0,107 / 0,358 com todas as ruas.
- **A06 a A08:** a rodada `:pyrosim-app:afternoon`, nas tabelas acima. Com `n` = 0, a temporada com brasas dá a mesma
  área que o Rothermel sem brasas em todos os meses.
- **Gate (`scripts/quality-gate.ps1 -Rerun`):**
  - **Linha de base:** `PASSED` antes do código.
  - **Primeira rodada com o código:** `FAILED` na cobertura de branches do app (22%, limite 23%), por causa do `main`
    sem teste da rodada nova. As contas do relatório saíram para funções testadas, e a rodada repetida deu o relatório
    idêntico.
  - **Segunda rodada:** `PASSED`. Depois da correção da revisão, a terceira rodada também deu `PASSED`, com 474 testes
    sem falhas nem testes pulados; 22 são novos.
  - Cobertura do core: 98,9% de linhas e 95,8% de branches. Do geo: 82,2% e 76,4% (a catraca subiu para 82% e 76%).
    Do app: 22,9% e 23,3%.
  - SpotBugs: os mesmos 47 achados da linha de base. Nenhum limite foi baixado.
- **Mutantes:** 30, aplicados um a um a partir de uma cópia e restaurados com conferência de hash, todos mortos.
  - **Geo:** as pontas da janela vetorial e da janela das velocidades, o dia que vira o primeiro, a divisão por 24 e o
    dia sem hora.
  - **App:** o fuso e a janela da tarde, o empate da escolha, a chuva no limite, as médias do dia seco médio, a
    cobertura do capim e do folhiço, o vento de 10 m sem passar a 20 pés, o `B` ignorado pela temporada, a soma dos
    saltos, a média das sementes, a escolha de `B` fora do treino, a busca na grade e o dia de início da janela do
    mês.

  Dois só morreram com testes mais fortes:
  - **A chuva exatamente no limite de encharcar (5 mm):** o primeiro teste não tinha esse dia.
  - **A cobertura fechada no lugar da aberta no capim:** na distância de Albini, a cobertura conta como o maior entre a
    altura dela (metade se aberta) e a altura crítica. Com o leito de 1 pé, a altura crítica vence em quase todo fogo
    de capim. O teste passou a usar o morto a 11,8%, perto da umidade de extinção (12%), quando a cobertura aberta dá
    16,7 m e a fechada 13,8 m.
- **Revisão independente, primeiro ciclo:** `APPROVED`, sem `CRITICAL` nem `HIGH`. O revisor conferiu cada número do
  documento contra os relatórios, sem divergência. Achados:
  1. (`LOW`) frases causais que diziam mais que a rodada ("a falta não está no vento", "as vias cortam o excesso", os
     saltos só por brasas mais longas) → reescritas com os números e com o que não foi testado;
  2. (`LOW`) a janela de vento do `MonthScenario` sem teste direto → métodos estáticos com teste escrito antes, e três
     mutantes mortos;
  3. (`INFO`) os testes da janela e da grade só conferem constantes → ficam, como trava de decisões declaradas;
  4. (`INFO`) no mês corrente, a tarde incompleta do último dia do ERA5 dá erro → declarado nos limites e no javadoc.
- **Revisão, segundo ciclo:** `APPROVED`. Os achados 1 e 2 foram dados como resolvidos, sem defeito novo, e o texto
  novo do documento e do README foi conferido contra os relatórios. Um `LOW` de redação ("Ele" sem antecedente) foi
  corrigido.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão. Nesta, os ciclos foram feitos
  por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.

## Limites

- **Uma janela só:** a média vetorial das 12–18 h, fixada antes; outras janelas, a rajada e o vento hora a hora dentro
  das horas de queima não foram testados.
- **Um ano de treino não separa as soluções de `B`:** em 2023, um fogo pequeno e um grande têm quase o mesmo IoU
  somado. Outro critério de calibração (a área, ou mais anos de treino) pode separar, mas não foi testado.
- **O ERA5 a 0,25°** suaviza o vento local, e as horas são amostras instantâneas.
- **O autômato continua com o vento do dia:** o `p0` dele foi calibrado assim.
- **Mês corrente:** se o último dia publicado do ERA5 não tiver as horas da tarde, a janela dá erro, enquanto o dia
  inteiro funciona. A rodada só usa meses fechados.
- **Os limites das brasas da fase 25 continuam:** queda uniforme até a distância máxima, cobertura da célula de origem,
  só o fogo de superfície, sem validação dos saltos em 30 m (fase 28 da fila).

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:afternoon
```

O relatório sai em `pyrosim-app/results/vento-tarde/vento-tarde.txt` e o mapa em `pyrosim-app/results/vento-tarde/`.
Tempo: ERA5 pela Open-Meteo (vento horário a 10 m, em cache); cobertura: ESA WorldCover; relevo: AWS Terrain Tiles;
focos: INPE (BDQueimadas); área queimada: AQ1km (INPE); vias: OpenStreetMap (© colaboradores do OpenStreetMap). A
física segue a biblioteca behave do Serviço Florestal dos Estados Unidos (domínio público).
