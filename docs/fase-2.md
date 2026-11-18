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
| 5 | Benchmark JMH: CPU 1 thread, CPU paralelo, GPU | |
| 6 | Exploração: estado residente na GPU, sem transferência a cada passo | |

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
