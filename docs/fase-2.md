# Fase 2 — Aceleração na GPU

Mesmo autômato da fase 1 rodando na GPU Intel UHD via TornadoVM (OpenCL), com equivalência à CPU
comprovada por testes e benchmark honesto (JMH, contando transferência de dados).

## Ambiente

- TornadoVM **8.1.0** pelo Maven Central (`io.github.beehive-lab:tornado-runtime` e `tornado-drivers-opencl`,
  versão `8.1.0-jdk22plus`). Os drivers chamam o OpenCL por `java.lang.foreign`: sem instalador, sem JDK especial.
- A JVM precisa de `--enable-native-access=ALL-UNNAMED` e `-Dtornado.enabled.backends=opencl`.
- GPU: Intel UHD Graphics, 64 unidades de cálculo a 1,1 GHz, 10,7 GB de memória compartilhada.
- **Sem precisão dupla:** a GPU não tem `cl_khr_fp64`. Um kernel com `double` falha com `TC-E4012`.

## Quadro

| # | Tarefa | Status |
|---|---|---|
| 1 | Sondagem: TornadoVM enxerga a GPU e roda kernel `float`; `double` é recusado | feito |
| 2 | Contrato `FireSimulation` como testes reutilizáveis (test fixtures) + `restore` | feito |
| 3 | Kernel `float` e `GpuFireEngine` | feito |
| 4 | Equivalência CPU × GPU: probabilidade, um passo, trajetórias | feito |
| 5 | Benchmark JMH: CPU 1 thread, CPU paralelo, GPU | feito |
| 6 | Exploração: para onde vai o tempo da GPU; estado residente compensa? | feito: não por enquanto |
| 7 | Demonstração com motor escolhido (`cpu` ou `gpu`) | feito |

## Decisões

- **Fórmula duplicada no kernel, por necessidade.** O `SpreadRule` calcula `exp` e `pow` em `double`, que a GPU
  não tem. O kernel tem a própria versão em `float` com `TornadoMath`; um teste compara as duas em milhares de
  casos, sem precisar de GPU.
- **Sorteio compartilhado.** O kernel chama o próprio `CounterRng`, que só usa inteiros: os números aleatórios
  são idênticos na CPU e na GPU, e a diferença fica só nas últimas casas de `p`.
- **Critério de equivalência** (do README): partindo do mesmo estado, um passo da GPU só pode diferir da CPU em
  células com `|r − p| < ε`.
- **Prova de que roda na GPU.** Os testes rodam com `-Dtornado.recover.bailout=False`: se a compilação para a GPU
  falhar, o TornadoVM lança erro em vez de executar o Java na CPU em silêncio. Com `-Dtornado.printKernel=True`
  e `-Dtornado.threadInfo=True` dá para ver o OpenCL gerado e o dispositivo (`Intel(R) UHD Graphics`).
- **O que o OpenCL gerado mostra:** tudo em `float` (`pow`, `exp`); o `CounterRng` do core compilado dentro do
  kernel, com a parte que só depende da semente já pré-calculada (a semente é constante por motor); e uso de
  `fma` no cálculo do vento, que arredonda diferente da CPU nas últimas casas.

## Resultado da equivalência (tarefa 4)

- **Fórmula:** a versão float do kernel, rodando na JVM, bate com o `SpreadRule` a 1e-5 em 23.040 células de 40
  cenários aleatórios (`GpuKernelsTest`).
- **Um passo do mesmo estado:** ressincronizando a GPU com a CPU a cada passo, por 120 passos, 20.798 células na
  frente do fogo comparadas, **nenhuma** com destino diferente. O teste aceitaria diferença onde `|r − p| < 1e-4`.
- **Trajetórias longas:** 3 sementes, 250 passos, grade 256×256: CPU e GPU **idênticas célula por célula**, sem
  nenhuma divergência. A diferença de precisão em `p` é tão pequena que nenhum sorteio caiu dentro dela. O teste
  só exige área queimada a 2%, porque com outras sementes ou grades maiores uma divergência é possível.

## Benchmark (tarefa 5)

`./gradlew :pyrosim-benchmark:jmh` — JMH 1.37, 1 fork, 3 × 1 s de aquecimento, 5 × 2 s de medição. Tempo de um
`step()` completo; na GPU inclui mandar o estado e trazer o próximo. i3-1215U + Intel UHD, na tomada.

| Grade | CPU 1 thread | CPU paralelo (8 threads) | GPU | GPU × paralelo |
|---|---|---|---|---|
| 256² | 1,55 ± 0,31 ms | 0,68 ± 0,11 ms | 0,38 ± 0,18 ms | 1,8× |
| 512² | 6,47 ± 1,67 ms | 2,66 ± 0,50 ms | 0,53 ± 0,12 ms | 5,0× |
| 1024² | 28,2 ± 8,3 ms | 11,2 ± 3,3 ms | 1,27 ± 0,29 ms | 8,8× |
| 2048² | 104 ± 14 ms | 42,7 ± 5,2 ms | 4,32 ± 0,88 ms | 9,9× |

As margens (até ±30%) são de notebook: frequência e temperatura variam entre iterações.

## Para onde vai o tempo da GPU (tarefa 6)

`./gradlew :pyrosim-benchmark:gpuBreakdown`, com `GpuFireEngine.profiled`:

| Grade | Passo sem profiler | Kernel | Envio + retorno |
|---|---|---|---|
| 16² | 0,375 ms | ~0 | ~0 |
| 512² | 0,50 ms | 0,12 ms | 0,03 ms |
| 1024² | 1,17 ms | 0,47 ms | 0,12 ms |
| 2048² | 3,78 ms | 1,87 ms | 0,45 ms |

- **Custo fixo de ~0,37 ms por `execute()`** (despacho do TornadoVM), visto na grade 16². Em 512² é 75% do passo.
- **Transferência é barata:** a GPU integrada usa a mesma RAM; 8 MB vão e voltam em menos de 1 ms.
- **Decisão:** manter o estado residente na GPU economizaria no máximo ~25% em 2048² e quase nada em 512²; não
  compensa agora. Se a fase 3 precisar de mais, a alavanca é **rodar vários passos por despacho**, para diluir os
  0,37 ms. A 60 quadros por segundo (16,7 ms), 512² já permite mais de 30 passos por quadro.

## Demonstração na GPU (tarefa 7)

`./gradlew :pyrosim-app:run --args="results/demo-gpu gpu"` roda o mesmo cenário da fase 1 no motor de GPU. O
resultado é **idêntico** ao da CPU: os 523 registros do CSV e a imagem final, byte a byte (522 passos, 994,7 ha).
A demonstração não fica mais rápida na GPU (2,3 s contra 2,0 s), porque a cada passo ela tira uma cópia do estado,
calcula métricas no host e grava PNGs, e a GPU ainda compila o kernel na largada.
