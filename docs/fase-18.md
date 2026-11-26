# Fase 18 — Agora: novembro de 2026, o mapa regional e menos memória

Três pedidos numa fase: ir para o mês de agora (novembro de 2026, com fumaça densa em Manaus), expandir o mapa para o
quadro simulado não ficar solto no céu, e medir e reduzir o consumo de memória, que já tinha derrubado uma rodada na
fase 16.

![Mapa regional em novembro de 2026](img/regional-2026-11.png)

Novembro de 2026 até o dia 25, com o mapa regional de 300 km em volta do quadro simulado de 61 km. Os focos que
brilham são os do dia mais recente do INPE; os pontos vermelhos, os dos outros dias. Nomes das cidades em volta:
Presidente Figueiredo, Rio Preto da Eva, Novo Airão, Manacapuru, Manaquiri, Careiro e Autazes.

## Tarefas

| # | Tarefa | Status |
|---|---|---|
| 1 | `MemoryProbe` e `--memory`: heap, pico, fora do heap, buffers diretos, processo e taxa de alocação | feito |
| 2 | Medir antes: a janela e a comparação regional | feito |
| 3 | Cortar o que mais aloca, com o mesmo resultado, e medir depois | feito |
| 4 | Mapa regional de 300 km: relevo, cobertura, cidades e focos em volta, numa segunda camada | feito |
| 5 | Mês em curso: tempo do ERA5 até o último dia publicado, focos do INPE até hoje, sem AQ1km | feito |

## Memória

### Como foi medido

O `MemoryProbe` lê da própria JVM: o heap usado (depois de um GC, para contar só o que está vivo), o heap reservado,
o pico do heap, a memória fora do heap da JVM, os buffers diretos, a memória comprometida do processo (os bytes
privados, no Windows) e quanto a JVM já alocou desde o início. A janela imprime as medidas com `--memory`, e a
comparação regional, a cada mês.

### O que alocava

| Onde | O quê | Quanto |
|---|---|---|
| Janela, a cada quadro | `snapshot()` criava um `byte[]` novo de 4 MB por quadro | ~150 MB/s |
| Leitura da cobertura | `dominantClass` criava um `int[256]` por célula | ~4,4 GB por quadro de Manaus |
| Mosaico do WorldCover | formatava o nome do bloco (`String.format`) por célula | ~2,5 GB por quadro de Manaus |
| Comparação com o AQ1km | um `Integer` por célula num `TreeMap` | ~64 MB por comparação |
| Referência dos focos | um `Integer` por célula no `contains` de um `HashSet` | ~64 MB por mês |
| Recorte do WorldCover | cópia pixel a pixel do array do leitor | 38 MB a mais no pico |

O custo do mosaico foi medido: a alocação total da `region` caiu de 93 para 68,5 GB com essa mudança (10 quadros de
Manaus). O do `dominantClass` é conta: 4,2 milhões de células × 1 KB.

### O que mudou

- **`snapshotInto(byte[])`** no contrato do motor: a CPU copia o array, a GPU copia do segmento nativo direto, e a
  janela reaproveita o mesmo array a cada quadro.
- **Contagem por classe reaproveitada** no `dominantClass`, zerada só nas classes usadas.
- **Mosaico com inteiros:** faixa e coluna do bloco comparadas como números.
- **Arrays por pixel** na comparação com o AQ1km e na referência dos focos, na mesma ordem de antes.
- **O array do leitor** do TIFF usado direto quando ele já tem um byte por pixel, sem margem.
- **Menos coisa viva na janela:** o queimado observado vira um bit do byte de superfície (sem o `boolean[]` de 4 MB),
  a malha sai da memória depois de ir para a GPU, um GC depois da carga devolve o lixo dela, e a janela roda com
  `-Xmx768m -XX:MaxHeapFreeRatio=30 -XX:MinHeapFreeRatio=10`.
- **Projetor do quadro:** com 20 mil marcadores, a matriz da câmera era refeita e dois vetores eram alocados por
  ponto, a cada quadro; agora a matriz é calculada uma vez por quadro.

### Antes e depois

Janela, setembro de 2026 no quadro de Manaus, GPU, 200 quadros com os painéis, sem o mapa regional:

| | Antes | Depois |
|---|---:|---:|
| Alocação com a janela rodando | 169 MB/s | **18,6 MB/s** |
| Heap reservado depois de 200 quadros | 536 MB | 123 MB |
| Pico do heap na carga | 712 MB | 403 MB |
| Processo depois de 200 quadros | 960 MB | **545 MB** |
| Quadros por segundo (média da captura) | 35,8 | 44,7 |

Comparação regional (`region`, 10 meses, dois quadros, três modos):

| | Antes | Depois |
|---|---:|---:|
| Processo (o maior dos 10 meses) | 1.709 MB | **490 MB** |
| Heap reservado (o maior) | 1.564 MB | 382 MB |
| Pico do heap | 1.471 MB | 505 MB |
| Alocado no total | 142 GB | 68,5 GB |
| Tempo | 523 s | 503 s |

O relatório da `region` saiu idêntico ao de antes, menos a linha do tempo de execução: as otimizações não mudaram
nenhum número. A última rodada usou `-Xmx1g -XX:MaxHeapFreeRatio=30 -XX:MinHeapFreeRatio=10` e correu junto com os
testes de mutantes. Sem o limite, o mesmo código chegou a 1.006 MB numa rodada: o G1 guarda heap reservado quando tem
espaço, e o limite e as razões de heap livre é que mantêm o processo pequeno.

## O mapa regional

Em volta do quadro simulado, uma segunda camada de terreno, só para ver: 300 km de lado com células de 600 m
(500 × 500), com o mesmo centro do quadro de Manaus, então as coordenadas das duas malhas coincidem.

- **Cobertura:** o WorldCover lido com um pixel a cada 20 (200 m), o que cabe em uns 2 MB em vez de uns 900 MB a 10 m;
  cada célula fica com a classe predominante das 3 × 3 amostras. Os quatro blocos que já estavam no cache cobrem os
  300 km.
- **Relevo:** Terrarium no zoom 9 (~300 m por pixel).
- **Buraco:** a malha regional não tem os quadrados que caem dentro do quadro simulado, com uma célula de sobreposição
  na borda, e fica 4 m abaixo, para o quadro simulado ficar por cima.
- **Desenho:** o mesmo pipeline do terreno, com o tamanho da grade e as opções da camada num push constant; a camada
  regional não tem fogo nem queimado observado.
- **Focos e cidades:** os focos VIIRS do mês fora do quadro simulado viram marcadores um pouco menores, com cartão
  (dados do INPE, cobertura da célula de 600 m e distância de Manaus); as oito cidades em volta têm nome.
- **Tecla 9:** voa até a visão do mapa regional inteiro.

Custo: uns 10 MB de heap a mais.

![Mapa regional em setembro de 2026](img/regional-2026-09.png)

Setembro de 2026 visto de longe: 1.216 focos VIIRS no quadro simulado e 18.959 no resto dos 300 km. Só 6% dos focos
da região caíram no quadro simulado.

## Novembro de 2026: o mês de agora

O mês corrente não tem tudo:

- **ERA5:** chega com uns 5 dias de atraso. O mês vai até o último dia seguido que o Open-Meteo devolve (25/11 neste
  dia 26), e o replay para ali.
- **INPE:** o CSV do mês corrente cresce a cada dia; é baixado de novo quando tem mais de 6 horas. O de 18/11 tinha
  44 MB; o de hoje, 73 MB.
- **AQ1km:** só sai depois do mês; a janela diz "ainda não publicado" e não compara no fim.
- **No fim do período,** os focos do dia mais recente do INPE brilham: são os de agora.

| Novembro de 2026, até o dia 25 | Focos VIIRS |
|---|---:|
| Quadro simulado (61 km) | 29 |
| Mapa regional (300 km) | 1.629 |
| Caixa de uns 1.000 km em volta de Manaus | 19.989 |

Por dia, com as caixas arredondadas (a de 300 km dá 1.628 focos, um a menos que a grade exata):

| Dia | 300 km | ~1.000 km |
|---|---:|---:|
| 20/11 | 0 | 85 |
| 21/11 | 21 | 446 |
| 22/11 | 12 | 764 |
| 23/11 | 30 | 1.430 |
| 24/11 | 105 | 1.780 |
| 25/11 | 154 | 1.847 |

A fumaça densa sobre Manaus em 26/11 combina com o salto de focos dos últimos dias, mas quase todo esse salto está
fora dos 300 km: na caixa de uns 1.000 km (de 7,7° S a 1,3° N e de 64,4° W a 55,4° W), os dias 23 a 25 foram os três
com mais focos do mês. É uma contagem de focos, não de fumaça: para saber de onde a fumaça veio, é preciso o vento
dos dias e um modelo de transporte.

## Verificação

- **Testes:** 310 no build com `--rerun-tasks`, sem falhas nem testes pulados; 16 são novos (seis deles são os dois
  testes de `snapshotInto` no contrato, rodados nos três motores). Dos 12 mutantes conferidos, 11 morreram; o que zerava
  a contagem do `dominantClass` só morreu depois de um teste novo, e um era equivalente (uma checagem redundante, que
  saiu do código).
- **Mesmos resultados:** o relatório da `region` idêntico ao de antes das otimizações; a janela termina setembro de
  2026 com IoU 0,320 e 8.765 ha, como nas fases 16 e 17.

## Limites

- **Mapa regional só para ver:** não há propagação fora do quadro de 61 km.
- **300 km não alcançam a fumaça de agora:** o salto de focos de 23 a 25/11 está quase todo mais longe.
- **Cobertura regional amostrada:** um pixel a cada 20 do WorldCover; manchas menores que 200 m podem sumir.
- **Processo medido pela JVM:** a memória comprometida inclui o driver OpenCL e o Vulkan, que a JVM não separa.
- **Mês corrente muda a cada dia:** o INPE e o ERA5 acrescentam dias, então os números de novembro valem para 26/11.

## Como reproduzir

No PowerShell, na raiz do repositório:

```powershell
.\gradlew.bat :pyrosim-app:viewer --args="--month=2026-11 --moisture=constant --engine=gpu --memory"
.\gradlew.bat :pyrosim-app:region
```

A janela abre com o mapa regional (`--region=off` tira), e a tecla 9 mostra os 300 km. Com `--memory`, o console
mostra as medidas de memória na carga, com a janela pronta e no fim.
