# Fase 28 — Previsão de fumaça em Manaus

Pedido: "vamos continuar, lembrando, o objetivo é esse sistema servir para algo", depois da fase 27. O roteiro ganhou
uma linha de uso prático. A previsão de fumaça vem primeiro porque usa o resultado mais forte do projeto: o
transporte pelo vento até Manaus (fase 23, r = 0,63 com os sensores em 2026). A validação em 30 m com o MapBiomas
foi da 28 para a 30.

## O plano

| Fase | O que é |
|---|---|
| 23 | Fumaça até Manaus: transporte pelo vento, comparado com medições de PM2.5 (PR #24) |
| 27 | Fumaça na janela 3D (PR #28) |
| **28** | **Previsão de fumaça em Manaus para hoje, amanhã e depois, testada contra os sensores e contra "amanhã igual a hoje" (esta)** |
| 29 | Boletim diário: a previsão, os focos e de onde vem a fumaça num relatório gerado todo dia |
| 30 | Saltos das brasas em 30 m com o MapBiomas Fogo (depende de uma conta no Google Earth Engine) |

## Especificação

**Pergunta:** de manhã, com o que já se sabe (os focos VIIRS até ontem, o vento previsto e os sensores até ontem),
dá para prever o PM2.5 médio de Manaus hoje, amanhã e depois de amanhã melhor do que repetindo o de ontem?

**A previsão, emitida no fim do dia D (UTC), para D+1, D+2 e D+3:**

- **O passado é o da fase 23:** os puffs de todos os focos até o fim de D, levados pelo vento do GFS em 925 e 850 hPa.
- **O futuro tem dois palpites:**
  - os focos de D se repetem em D+1, D+2 e D+3, na mesma hora e no mesmo lugar (persistência);
  - o vento é o previsto.
- **PM2.5 previsto** = 15,6 + 15,04 × fumaça média do dia em Manaus. É o ajuste da fase 23 contra os sensores, feito
  em 2023–2025.

**O vento previsto no teste do passado:**
- **O que dá para testar:** a Open-Meteo guarda previsões antigas do GFS (Previous Runs API, desde janeiro de 2024)
  só na superfície e a 100 m. Os níveis de 925 e 850 hPa da fase 23 não aceitam previsão antiga (testado: a API
  recusa o nome da variável).
- **Três ventos para o futuro,** que separam o efeito da altura do efeito do erro de previsão:
  1. **o vento analisado em 925/850 hPa,** o da fase 23: é o vento perfeito, o limite de cima;
  2. **o vento analisado a 100 m** (a previsão do próprio dia);
  3. **o vento previsto a 100 m,** emitido 1, 2 e 3 dias antes da hora prevista (`previous_day1` a `previous_day3`).
     Esta é a previsão de verdade do teste.
- **O que fica fora do teste:** a previsão ao vivo usa o vento previsto em 925/850 hPa (API de previsão do GFS), cuja
  qualidade o teste do passado não mede.

**Bases que a previsão precisa vencer, e variantes, todas fixadas antes de rodar:**

- **Bases:**
  - a persistência: o PM2.5 medido em D vale para D+1, D+2 e D+3 ("amanhã igual a hoje");
  - a climatologia: a média dos sensores no treino.
- **Variantes da previsão:**
  - sem focos novos: só a fumaça que já está no ar;
  - a híbrida: o medido em D mais a escala × (fumaça prevista em D+k − fumaça do modelo em D). Ela usa a medição de
    hoje como âncora e o modelo para a mudança.
- **O agora:** o modelo com os focos e o vento que de fato aconteceram, a fase 23. É o melhor que o método faria
  sabendo o futuro.

**Avaliação:**

- **Período e alvo:** agosto a novembro de 2024, 2025 e 2026 (até o último dia publicado), contra a mediana diária dos
  sensores PurpleAir de Manaus com a correção da EPA (fase 23). A chave do usuário fica fora do repositório.
- **Treino e teste:** 2026 é o teste, porque o fundo e a escala foram ajustados em 2023–2025. 2024 e 2025 entram, mas
  estão dentro do ajuste.
- **Medidas, para cada antecedência (1, 2 e 3 dias):**
  - erro (raiz do erro quadrático médio) e correlação;
  - os dias de fumaça, com mediana dos sensores de 35,5 µg/m³ ou mais (o começo de "insalubre para grupos sensíveis"
    no índice de qualidade do ar da EPA para 24 h): quantos a previsão acerta e quantos alarmes falsos dá.

**A previsão de hoje:**
- `:pyrosim-app:smokeforecast` usa os focos até ontem, o vento analisado até ontem e o vento previsto do GFS em
  925/850 hPa para hoje, amanhã e depois.
- O relatório traz o PM2.5 previsto em Manaus com o erro medido no teste do passado, de onde vem a fumaça (setor e
  distância, como na fase 23) e a medição de ontem (sensores, com a chave do usuário).

**Fica de fora:**
- o boletim diário automático (fase 29);
- a previsão de onde aparecem focos novos;
- outras cidades;
- a chuva e a altura da pluma (o modelo da fase 23 não tem).

## Arquitetura

| Módulo | Classe | O que faz | Depende de |
|---|---|---|---|
| `pyrosim-core` | `smoke.PuffModel` | `copy(WindField)`: os mesmos puffs, andando com outro vento (o galho da previsão) | — |
| `pyrosim-geo` | `ForecastWind` | o vento da grade de 11 × 11 pontos: o previsto a 100 m de 0 a 3 dias antes (Previous Runs API) e o previsto em 925/850 hPa ao vivo (API de previsão do GFS) | core, `UpperWind` |
| `pyrosim-app` | `SmokeForecast` | o mês com um galho por dia D e por variante: a fumaça de D+1 a D+3 em Manaus | core, `SmokeRun` |
| `pyrosim-app` | `SmokeSkill` | erro, correlação, acertos e alarmes falsos dos dias de fumaça | — |
| `pyrosim-app` | `SmokeHindcastRun` (`:pyrosim-app:smokehindcast`) | o teste do passado em 2024–2026 | todos |
| `pyrosim-app` | `SmokeTodayRun` (`:pyrosim-app:smokeforecast`) | a previsão de hoje | todos |

## Critérios de aceite

| ID | Critério | Como verificar |
|---|---|---|
| A01 | A cópia dos puffs anda igual ao original com o mesmo vento e diferente com outro, sem mexer no original | teste do `PuffModel` |
| A02 | O vento previsto a k dias sai da variável `previous_dayk` a 100 m, e o ao vivo, de 925 e 850 hPa; ponto sem dado é recusado | teste do `ForecastWind` com JSON de mentira |
| A03 | O galho de D começa dos puffs do fim de D, repete os focos de D nos 3 dias seguintes na mesma hora (ou nenhum, na variante sem focos) e mede a média de cada dia em Manaus | teste do `SmokeForecast` com um mês sintético |
| A04 | Sem galho (o agora), o resultado é o da fase 23: a mesma fumaça diária em Manaus | teste e rodada |
| A05 | A persistência, a climatologia e a híbrida seguem as definições acima | teste do `SmokeSkill` |
| A06 | Erro, correlação, acertos e alarmes falsos com 35,5 µg/m³, só nos dias com medição | teste do `SmokeSkill` |
| A07 | O teste do passado traz, para cada antecedência e cada previsão, as medidas em 2026 e em 2024–2025, contra a persistência | `:pyrosim-app:smokehindcast` |
| A08 | A previsão de hoje roda com os dados do dia e diz de onde vem a fumaça | `:pyrosim-app:smokeforecast` |
| A09 | Gate `PASSED`, mutantes mortos e revisão `APPROVED` | `scripts/quality-gate.ps1 -Rerun`, script de mutantes, agente revisor |

## Riscos e decisões

- **Nenhuma decisão depende do usuário:** a chave do PurpleAir já existe, e os dados são abertos.
- **O vento previsto do teste é a 100 m:** abaixo dos 925/850 hPa por onde a fumaça viaja. Os três ventos mostram
  quanto custa cada passo; a qualidade da previsão ao vivo em 925/850 hPa é uma estimativa.
- **A emissão:** o `previous_day1` foi emitido 24 h antes de cada hora prevista, ou seja, ao longo do dia D, um pouco
  antes do fim de D. É uma aproximação da previsão de verdade.
- **Os focos de D podem não estar todos publicados de manhã:** no teste do passado eles estão; na previsão de hoje,
  ontem é o último dia com focos no arquivo do INPE.

## O teste do passado

Rodada `:pyrosim-app:smokehindcast`, 12 meses. Os números são da terceira rodada (1.262 s), depois da revisão, com
todas as linhas na mesma amostra: os dias em que todas as previsões daquela antecedência existem. As duas rodadas
anteriores (2.031 e 2.160 s) contavam todos os dias na climatologia e no "agora"; as outras linhas saíram idênticas
nas três. A amostra comum tem 114, 110 e 106 dias em 2026 (1, 2 e 3 dias de antecedência) e 236, 228 e 220 em
2024–2025: os primeiros dias de cada mês não têm previsão.

A climatologia é a média dos 16 sensores em ago–nov de 2023 a 2025, 23,0 µg/m³. Em 2026 há 33 dias de fumaça em 118
dias medidos; em 2024–2025, 22 em 244. Erro e viés em µg/m³; "acertos" são os dias de fumaça que a previsão também
deu como dia de fumaça.

**2026 (o teste):**

| Previsão | 1 dia: erro · r · acertos · alarmes | 2 dias | 3 dias |
|---|---|---|---|
| persistência (o medido em D) | **17,4 · 0,74 · 22/33 · 9** | 24,2 · 0,49 · 17/32 · 13 | 27,4 · 0,35 · 15/32 · 13 |
| climatologia | 25,5 · — · 0/33 · 0 | 25,9 · — · 0/32 · 0 | 26,3 · — · 0/32 · 0 |
| agora (o modelo com os focos e o vento reais) | 20,4 · 0,63 · 11/33 · 7 | 20,7 · 0,64 · 10/32 · 7 | 21,0 · 0,64 · 10/32 · 6 |
| **previsão: vento previsto a 100 m, focos de D** | 18,7 · 0,65 · 15/33 · 11 | **18,8 · 0,69 · 20/32 · 19** | **21,6 · 0,62 · 22/32 · 19** |
| previsão sem focos novos | 19,8 · 0,63 · 15/33 · 8 | 20,4 · 0,65 · 12/32 · 6 | 23,7 · 0,55 · 4/32 · 0 |
| vento analisado a 100 m, focos de D | 20,7 · 0,55 · 12/33 · 11 | 21,5 · 0,52 · 14/32 · 11 | 24,5 · 0,40 · 17/32 · 14 |
| vento analisado em 925/850 hPa, focos de D | 20,1 · 0,64 · 12/33 · 5 | 21,6 · 0,53 · 9/32 · 5 | 23,4 · 0,42 · 11/32 · 6 |
| híbrida (o medido em D + a mudança prevista) | 17,5 · 0,77 · 23/33 · 13 | 25,5 · 0,64 · 23/32 · 20 | 30,5 · 0,53 · 26/32 · 25 |

**2024–2025 (dentro do ajuste do fundo e da escala):**

| Previsão | 1 dia: erro · r | 2 dias | 3 dias |
|---|---|---|---|
| persistência | 10,2 · 0,76 | 14,3 · 0,53 | 16,4 · 0,39 |
| climatologia | 15,9 · — | 15,9 · — | 16,0 · — |
| previsão: vento previsto a 100 m, focos de D | 11,8 · 0,79 | 13,5 · 0,70 | 14,8 · 0,55 |
| previsão sem focos novos | 11,5 · 0,78 | 11,6 · 0,72 | 12,5 · 0,59 |
| vento analisado em 925/850 hPa, focos de D | 11,0 · 0,79 | 11,3 · 0,78 | 11,9 · 0,73 |
| híbrida | **8,5 · 0,85** | 12,2 · 0,69 | 14,8 · 0,52 |

- **Para amanhã, repetir o de hoje é difícil de bater.** Em 2026, a persistência erra 17,4 e a híbrida 17,5; a
  híbrida acerta um dia de fumaça a mais (23 contra 22), com 4 alarmes falsos a mais. O modelo sozinho erra 18,7. Em
  2024–2025, a híbrida é a melhor (8,5 contra 10,2).
- **Para 2 e 3 dias, o modelo erra menos que a persistência, mas os dias de fumaça dependem do vento:**
  - **com o vento previsto a 100 m,** em 2026, erra 18,8 e 21,6 contra 24,2 e 27,4, e acerta 20 e 22 dos 32 dias de
    fumaça, contra 17 e 15, com 19 alarmes falsos em cada antecedência (persistência: 13);
  - **com o vento analisado em 925/850 hPa** (os níveis da previsão ao vivo, mas o vento que de fato soprou, o melhor
    caso), o erro também fica abaixo da persistência (21,6 e 23,4), mas os dias de fumaça acertados caem para 9 e 11
    de 32, abaixo dos 17 e 15 da persistência;
  - **em 2024–2025,** a vantagem no erro existe mas é menor (13,5 e 14,8 contra 14,3 e 16,4).

  Para a previsão ao vivo, o teste indica um erro menor que o da persistência a 2 e 3 dias, com o vento analisado em
  925/850 hPa (o melhor caso) e com o previsto a 100 m. O vento previsto em 925/850 hPa, o que a previsão ao vivo
  usa, não foi testado. Acertar mais dias de fumaça só aconteceu com o vento a 100 m, e em parte por compensar o viés.
- **A híbrida só serve para amanhã:** com 2 e 3 dias, ela soma ao medido de hoje um aumento previsto e erra mais que a
  persistência (25,5 e 30,5 em 2026).
- **Os ventos se comportam como esperado em 2024–2025, não em 2026:**
  - Em 2024–2025, o vento analisado em 925/850 hPa é o melhor vento do modelo em todas as antecedências (11,0, 11,3 e
    11,9).
  - Em 2026, o vento previsto a 100 m sai melhor que os analisados (18,8 contra 21,5 e 21,6 em 2 dias). O viés dele é
    positivo (+4,4, contra −4,0 do vento em 925/850 hPa) e compensa a falta do modelo nos dias fortes.

  Isso não mostra que a previsão seja melhor que o vento real: é a compensação de dois erros num ano só. Por isso a
  qualidade da previsão ao vivo, que usa 925/850 hPa, é uma estimativa.
- **Sem focos novos, a previsão erra menos em 2024–2025 e mais em 2026:**
  - em 2024–2025, o modelo da fase 23 já tem viés de +6,0 com o futuro real; repetir os focos acrescenta pouco a 1 dia
    (+7,0 contra +6,3 sem focos novos) e mais a 2 e 3 dias (+7,4 contra +5,0 e +6,7 contra +2,6);
  - em 2026, o ano de fumaça forte, repetir os focos ajuda. Sem focos novos, 3 dias à frente só acerta 4 dos 32 dias
    de fumaça.
- **O modelo com o futuro real não é um limite de cima para o erro:** na mesma amostra, erra de 20,4 a 21,0 em 2026,
  com viés de −3,7 a −4,6, porque o modelo da fase 23 fica abaixo dos dias fortes. A previsão com os focos repetidos
  e o vento previsto a 100 m erra menos que ele a 1 e 2 dias (18,7 e 18,8) e um pouco mais a 3 dias (21,6 contra
  21,0).

## A previsão de hoje

Rodada `:pyrosim-app:smokeforecast` em 28/11/2026 (27 s e 23 s nas duas rodadas). O último dia com focos no arquivo do INPE era 26/11; a
previsão vale para 27, 28 e 29/11. Em 26/11, a mediana dos sensores foi 124 µg/m³, e o modelo deu 30.

| Dia (antecedência desde 26/11) | PM2.5 previsto (focos de 26/11 repetidos) | Sem focos novos | Híbrida (sensores de 26/11 + mudança) |
|---|---:|---:|---:|
| 27/11 (1 dia) | 36 µg/m³ | 36 | 131 |
| 28/11 (2 dias) | 43 µg/m³ | 34 | 138 |
| 29/11 (3 dias) | 29 µg/m³ | 18 | 124 |

- **De onde viria a fumaça prevista:** supondo que os focos de 26/11 se repitam, 97% do leste, 44% de 500 a 750 km e
  40% de 750 a 1.000 km. É consequência dessa suposição e da fumaça que já estava no ar, a mesma origem do episódio
  de 23 a 26/11 na fase 23.
- **Como ler, pelo teste do passado** (as antecedências contam a partir de 26/11, o último dia com focos):
  - **Para 27/11 (1 dia),** a melhor previsão é o medido em 26/11: a persistência (124) ou a híbrida (131).
  - **Para 28 e 29/11 (2 e 3 dias),** o modelo erra menos que a persistência em média. Neste episódio, porém, ele está
    4 vezes abaixo da medição (30 contra 124 em 26/11), e o teste não mediu se a mudança prevista de um dia para o
    outro acerta. Os números dele não dizem o nível nem a tendência.
- A previsão foi rodada duas vezes, antes e depois da revisão; os números são os mesmos, e a segunda tem as datas nos
  rótulos.

## Verificação

- **A01 a A06:**
  - testes do `PuffModel.copy`: anda igual com o mesmo vento e diferente com outro, sem mexer no original;
  - testes do `ForecastWind`: as variáveis `previous_dayk`, os pedidos e o cache lido sem rede;
  - testes do `SmokeForecast`:
    - num mês sintético em que o fogo se repete e o vento é o mesmo, o galho dá exatamente o que aconteceu (a 1e-12);
    - a previsão do último dia vai 3 dias além dos dados;
    - a emissão de cada galho, o vento de cada variante e o vento que troca com a antecedência;
  - testes do `SmokeSkill` e do `SmokeHindcastRun.evaluate`: persistência, galho do dia, híbrida, medidas, o limite de
    35,5, a mesma amostra em todas as linhas e os meses que não se atravessam;
  - testes do `SmokeTodayRun`: o relógio do vento, as partes por setor e faixa e a cobertura do vento ao vivo.
- **A07 e A08:** as rodadas acima. A04 também na rodada: o "agora" é a série da fase 23.
- **Gate (`scripts/quality-gate.ps1 -Rerun`):**
  - **Linha de base:** `PASSED`.
  - **Primeira rodada com o código:** `FAILED` na cobertura de linhas do geo (81%, limite 82%): as funções que leem o
    cache do `ForecastWind` sem teste. Entrou o teste com o cache numa pasta temporária.
  - **Segunda rodada:** `PASSED`, com 544 testes.
  - **Terceira rodada, depois da correção da revisão:** `PASSED`, com 548 testes sem falhas nem testes pulados; 35
    são novos.
  - A catraca subiu: app 26% e 27%. SpotBugs com os mesmos 47 achados. Nenhum limite foi baixado.
- **Mutantes:** 25, todos mortos:
  - a cópia (longitudes divididas, sem o instante, com o vento antigo);
  - o dia da previsão antiga e o começo da ao vivo;
  - o galho:
    - a antecedência, os focos no dia errado;
    - o galho em toda hora e além do mês;
    - os focos na variante sem focos novos;
    - o último dia e a média das etiquetas;
    - a emissão zero;
  - as medidas:
    - a persistência e o sinal da híbrida;
    - o limite exclusivo e o alarme que conta acerto;
    - o galho de outro dia, a média com dias sem medição e a amostra comum;
  - a rodada de hoje: o relógio ao contrário, o setor pela faixa, a parte sem fumaça e a cobertura do vento.
- **Revisão independente, primeiro ciclo:** `APPROVED`, sem `CRITICAL` nem `HIGH`. O revisor conferiu os números do
  documento e do README contra os relatórios e não achou a chave do PurpleAir em nenhum arquivo. Achados:
  1. (`MEDIUM`) as linhas da tabela não usavam a mesma amostra (a climatologia e o "agora" contavam todos os dias) →
     a mesma amostra em todas as linhas, com teste, e a terceira rodada;
  2. (`MEDIUM`) os 20 e 22 acertos de dias de fumaça eram do vento a 100 m, e o produto ao vivo usa 925/850 hPa, que
     acertou 9 e 11 → dito no documento e no README;
  3. (`MEDIUM`) "o dia 3 tende a ser mais limpo" e a origem da fumaça diziam mais que a rodada → frase tirada, e a
     origem dita como consequência de supor os focos repetidos;
  4. (`LOW`) o viés de +7 era quase todo do modelo da fase 23 → reescrito com os números;
  5. (`LOW`) "focos de ontem" e "previsão de 28/11" confundiam as datas → as datas nos rótulos;
  6. (`LOW`, hipótese) o galho podia começar antes do vento ao vivo, e o segundo mês sem dados dava erro → os dois
     viram aviso e saída limpa, com teste;
  7. (`LOW`, hipótese) o cache das previsões antigas pode guardar horas que faltavam no mês aberto → nos limites;
  8. (`LOW`) a mediana do FRP dos focos sem FRP usa o mês inteiro → nos limites;
  9. (`LOW`) o tempo da rodada e o roteiro do README → corrigidos;
  10. (`LOW`) faltavam testes da emissão de cada galho e da híbrida da rodada de hoje → os dois, com a híbrida numa
      função só.
- **Revisão, segundo ciclo:** `APPROVED`, sem defeito novo de código. Os achados do primeiro ciclo foram dados como
  resolvidos ou bem declarados, e os números novos conferem com os relatórios. Três achados de texto, corrigidos:
  - (`MEDIUM`) os 21,6 e 23,4 são do vento *analisado* em 925/850 hPa, o melhor caso, não do previsto da previsão ao
    vivo → dito no documento e no README que o vento previsto nesses níveis não foi testado;
  - (`LOW`) o tempo da previsão de hoje (27 s na primeira rodada, 23 s na segunda) → os dois;
  - (`LOW`) faltava o tamanho da amostra comum → 114, 110 e 106 dias em 2026, 236, 228 e 220 em 2024–2025.
- **Revisão, terceiro ciclo** (só os três textos): `APPROVED`, os três resolvidos e nenhum achado novo.
- **Revisor:** o agente `code-reviewer` do projeto só é lido na abertura de uma sessão. Nesta, os ciclos foram feitos
  por um revisor somente leitura que seguiu o contrato do `.claude/agents/code-reviewer.md`.

## Limites

- **O teste do vento previsto é a 100 m:** a previsão ao vivo usa 925/850 hPa, cuja qualidade é uma estimativa. Com o
  vento analisado nesses níveis, o erro a 2 e 3 dias fica abaixo da persistência, mas os dias de fumaça acertados
  ficam abaixo dela.
- **Um ano de teste:** 2026, com 33 dias de fumaça e sem intervalo de confiança; ganhos de 1 a 3 µg/m³ entre
  variantes podem ser sorte.
- **O modelo fica muito abaixo dos episódios fortes:** em 26/11/2026, 30 contra 124 µg/m³. Para o nível, o medido de
  ontem vale mais.
- **Os focos de amanhã são supostos iguais aos de hoje.** No teste, os focos de D estão completos; na previsão real,
  o último dia publicado pode estar incompleto. A habilidade do teste é um teto.
- **A emissão é aproximada:** `previous_day1` é a previsão feita 24 h antes de cada hora, ou seja, ao longo do dia D.
- **Dois vazamentos pequenos:**
  - o foco sem FRP usa a mediana do FRP do mês inteiro, inclusive de dias depois de D;
  - no mês aberto, o cache das previsões antigas pode ter horas que a API ainda não tinha, repetidas pela vizinha.
- **Só Manaus,** com os 16 sensores PurpleAir; outras cidades ficam para depois.

## Como reproduzir

```powershell
.\gradlew.bat :pyrosim-app:smokehindcast
.\gradlew.bat :pyrosim-app:smokeforecast
```

Os relatórios saem em `pyrosim-app/results/previsao-fumaca/` e `pyrosim-app/results/previsao-hoje/`. A chave do
PurpleAir vem de `~/.pyrosim/purpleair.key` ou de `PURPLEAIR_API_KEY`. Focos: INPE (BDQueimadas, América do Sul);
vento: GFS pela Open-Meteo (histórico de previsões, Previous Runs API e previsão ao vivo); sensores: PurpleAir com a
correção da EPA (Barkjohn et al., 2022).
