# Fase 20 — A geografia da cidade e os filtros de dia, mês e ano

Pedido: melhorar a geografia das zonas ("está cheio de relevo na cidade") e criar filtros por dia ou por mês e ano,
encaixando no plano antes de furar a fila.

## O plano

Antes de começar, o roteiro ganhou a ordem das próximas fases, para os pedidos novos não empurrarem o resto sem
registro:

| Fase | O que é |
|---|---|
| **20** | **A geografia da cidade e os filtros de dia, mês e ano (esta)** |
| 21 | Estradas como aceiro: as vias do OpenStreetMap barram o fogo, com uma rodada nova para medir o efeito |
| 22 | Mapa regional de uns 1.000 km, para alcançar os focos da fumaça de agora |
| 23 | Fumaça até Manaus: transporte pelo vento, comparado com medições de PM2.5 |
| 24 | Modelo físico avançado (Rothermel) e validação contra incêndios históricos |

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | Relevo aplainado no desenho da cidade, das ruas e da água, com a simulação no relevo de verdade | feito |
| 2 | `ViewFilter`: focos até o dia da simulação, só um dia ou o mês inteiro; dia, mês e ano | feito |
| 3 | Barra de filtros com botões de clicar e atalhos (U, J/K, N/M e Shift) | feito |
| 4 | Troca de mês na janela, em segundo plano, sem montar o terreno de novo | feito |
| 5 | Leitura do CSV do INPE que pula as linhas fora da grade antes de separar as colunas | feito |

## A geografia da cidade

O SRTM mede o topo dos telhados e da copa, não o chão. Com o exagero de 8 vezes, um prédio de 20 m vira um morro de
160 m. A malha agora aplaina, só no desenho, as células de cidade, rua, zona industrial, aeroporto e água:

- **Em cada vértice,** a fração dessas células numa janela de raio 4 (270 m) mistura a média do bloco do vértice (150 m)
  com a média larga, de raio 8 (uns 500 m). Um vértice no meio da cidade fica com a média larga; um na floresta, com o
  relevo de antes; e as manchas de mata dentro da cidade também alisam.
- **A água** fica plana, sem o ruído do SRTM na superfície dos rios.
- **A simulação** continua no relevo de verdade: a declividade da propagação não mudou.

![Manaus com o relevo aplainado](img/relevo-cidade-2026-09.png)

O centro de Manaus com o relevo aplainado: o terreno ondula, mas os telhados não viram morro, e o rio fica plano.

## Os filtros

![Filtro de um dia: 22/09/2026](img/filtro-dia-2026-09-22.png)

A barra de filtros fica no alto, entre os painéis:

| Controle | Atalho | O que faz |
|---|---|---|
| Focos: até o dia | U | os focos até o dia da simulação; os de hoje brilham (como antes) |
| Focos: só um dia | U ou J/K | só os focos do dia escolhido, todos brilhando |
| Focos: mês inteiro | U | todos os focos do mês; os do dia escolhido brilham |
| Dia « » | J / K | dia anterior e próximo do filtro |
| Mês « » | N / M | carrega o mês anterior ou o próximo |
| Ano « » | Shift + N / M | carrega o mesmo mês do ano anterior ou do próximo |

A barra mostra quantos focos o filtro deixa ver, somando o quadro simulado e o mapa regional. Em 22/09/2026, o pico do
mês, foram 3.002 focos nos 300 km (246 no quadro simulado). Os meses vão de janeiro de 2012 (o começo do VIIRS) ao mês
corrente.

### Trocar de mês sem fechar a janela

O `MonthLoader` carrega o mês novo numa linha separada, enquanto a janela continua desenhando com um aviso de
"carregando". Reaproveita o relevo, a cobertura e as ruas do OpenStreetMap, que não mudam de um mês para o outro, e
troca os focos, o tempo do ERA5, o AQ1km, os focos do mapa regional e o byte de superfície (o queimado observado
muda). O motor da GPU é reiniciado e o mês recomeça no dia 1.

![Outubro de 2026 carregado na janela](img/troca-mes-2026-10.png)

Outubro de 2026, carregado a partir de setembro sem fechar a janela: 814 focos no quadro, pico em 09/10 e 7.492 ha
observados.

### A leitura do INPE

A troca de setembro para outubro alocou 4,6 GB em 16 s. O CSV mensal do INPE tem o Brasil inteiro (144 MB em
outubro), e cada linha era separada em 16 colunas antes de testar se o foco cai na grade; o mês era lido duas vezes
(o quadro e o mapa regional). Agora a leitura com a grade lê só a latitude e a longitude e pula as linhas fora da
caixa antes de separar as colunas; o resultado é o mesmo (um teste compara as duas leituras).

| Troca de setembro para outubro de 2026 | Antes | Depois |
|---|---:|---:|
| Alocado durante a troca | 4.579 MB | **913 MB** |
| Tempo até a captura depois da troca | 16,2 s | **5,8 s** |
| Heap vivo depois do GC | 110 MB | 110 MB |

O processo depois da troca ficou em 635 MB numa rodada e em 824 MB na outra, com o mesmo heap vivo: a diferença
está fora do heap da JVM e muda de uma rodada para a outra. Não achei a causa nesta fase; fica como limite.

## Verificação

- **Testes:** 329 no build com `--rerun-tasks`, sem falhas nem testes pulados; 7 são novos (o relevo aplainado, o
  filtro e a leitura do INPE com a grade).
- **Mutantes:** os 7 conferidos morreram (o relevo, o filtro e um pré-filtro estrito demais na leitura do INPE). Os que
  afrouxam o pré-filtro são equivalentes: o filtro completo, depois dele, ainda tira os focos de fora.
- **Mesmos focos:** a leitura com a grade deu os mesmos números de antes: 1.216 focos no quadro e 18.959 no mapa
  regional em setembro de 2026, e 814 no quadro em outubro. Um teste compara as duas leituras. A comparação regional
  completa (`:pyrosim-app:region`, 10 meses, 3 modos, Careiro e Manaus) deu o relatório idêntico ao de antes da
  leitura nova, linha por linha, fora o tempo: 807 s, pico de 507 MB de heap.

## Limites

- **Relevo aplainado é desenho:** a declividade da simulação usa o SRTM como ele é, inclusive o topo dos telhados.
- **A troca de mês recomeça o mês:** o estado da simulação do mês anterior não passa para o seguinte.
- **Meses antigos baixam o CSV do INPE:** o primeiro acesso a um mês fora do cache leva o tempo do download (dezenas
  de MB).
- **Memória fora do heap na troca de mês:** de 635 a 824 MB de processo depois da troca, conforme a rodada, com o
  mesmo heap vivo; a causa não foi achada.
- **A janela precisa estar visível:** com a janela escondida ou a tela bloqueada, o Windows segura a apresentação dos
  quadros; uma captura feita assim ficou mais de uma hora parada.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-09 --moisture=constant --engine=gpu"
```

Na janela: U troca o modo dos focos, J e K andam o dia, N e M trocam o mês (com Shift, o ano). Para capturas:
`--filter=day:22` ou `--filter=month`, e `--load-month=2026-10` pede outro mês no segundo quadro.
