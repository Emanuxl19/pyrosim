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
| 3 | Kernel `float` e `GpuFireEngine` | |
| 4 | Equivalência CPU × GPU: probabilidade, um passo, trajetórias | |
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
