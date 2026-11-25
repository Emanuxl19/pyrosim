# PyroSim GPU Engine

Simulador de propagação de incêndios florestais em tempo real, com cálculo na GPU e visualização 3D.
Projeto científico e educacional: o modelo não é calibrado para previsão operacional de incêndios reais.

## Status

**Fase 1 — Motor matemático (em andamento).** Autômato celular em Java puro, desenvolvido com TDD
ping-pong. Quadro de tarefas e convenções em [docs/fase-1.md](docs/fase-1.md).

## Stack

| Camada | Tecnologia |
|---|---|
| Aplicação | Java 25 |
| Build | Gradle (wrapper) com toolchain Java 25 provisionado automaticamente |
| Computação GPU | TornadoVM — backend OpenCL ou SPIR-V (PTX/CUDA quando houver GPU NVIDIA) |
| Renderização | Vulkan via LWJGL |
| Shaders | GLSL → SPIR-V |
| Geoprocessamento | GDAL ou GeoTools |
| Testes | JUnit 6 + AssertJ |

### Hardware de desenvolvimento

GPU integrada Intel UHD Graphics (sem NVIDIA), com OpenCL e Vulkan 1.4 disponíveis.
O kernel é escrito uma vez em Java; o TornadoVM escolhe o backend. Por isso o módulo de GPU
se chama `pyrosim-gpu`, e não `pyrosim-cuda`.

## Módulos

| Módulo | Responsabilidade | Fase |
|---|---|---|
| `pyrosim-core` | Estado das células, ambiente, regra de ignição, interface `FireSimulation` | 1 |
| `pyrosim-cpu` | Motor em Java puro (1 thread e paralelo) — referência e baseline | 1 |
| `pyrosim-gpu` | Motor TornadoVM | 2 |
| `pyrosim-vulkan` | Terreno 3D, frente de fogo, efeitos | 3 |
| `pyrosim-geo` | Importação de GeoTIFF (SRTM, MapBiomas) | 4 |
| `pyrosim-benchmark` | Benchmarks JMH CPU × GPU | 2 |
| `pyrosim-app` | Aplicação e controles | 3 |

## Modelo de propagação (MVP)

Probabilidade de ignição de uma célula a partir de um vizinho em chamas:

```
p = clamp( f_d · p0 · F · (1 − M)^α · exp(k_w · (W · d̂)) · exp(k_s · S), 0, 1 )
P_ignição = 1 − Π (1 − p_j)
```

- `f_d` vale 1 para vizinhos ortogonais e `diagonalFactor` para diagonais (calibrado pelo teste de isotropia).

- `d̂` aponta **do vizinho em chamas para a célula candidata**. Com `(dx, dy)` sendo o deslocamento
  da candidata até o vizinho, o alinhamento é `−(W · (dx, dy)) / distância`.
- `S` é positivo quando o fogo sobe o morro: `(elev[candidata] − elev[vizinho]) / (tamCélula · distância)`.
- Não é o modelo de Rothermel; é uma aproximação a calibrar. Rothermel entra na Fase 5.

### Requisitos de corretude

- **Isotropia:** vizinhos diagonais estão a √2 de distância. Sem correção, a frente vira quadrado ou
  octógono sem vento. Um teste em terreno plano e sem vento compara o alcance nos eixos e nas diagonais.
- **Double buffering:** cada passo lê um estado imutável e escreve em outro buffer.
- **Aleatoriedade reproduzível:** número aleatório derivado de hash inteiro de (semente, passo, célula),
  idêntico na CPU e na GPU.
- **Equivalência CPU × GPU:** não se exige trajetória idêntica (o `exp` da GPU difere em ULPs e uma única
  célula basta para divergir). O critério é: um passo a partir do mesmo estado coincide fora das células
  com `|r − p| < ε`, e a área queimada coincide estatisticamente em N sementes.
- **Benchmark honesto:** GPU comparada com CPU de 1 thread e CPU paralela, incluindo transferência de dados.

## Build

```
./gradlew build
```

Na primeira execução o Gradle baixa a distribuição e o JDK 25.

## Roadmap

1. Motor matemático em Java puro, com testes de vento, umidade, obstáculos, declividade e reprodutibilidade.
2. Aceleração TornadoVM, buffers duplos, comparação com a CPU.
3. Renderer Vulkan: janela, swapchain, malha do terreno, textura dinâmica da frente de fogo.
4. Terrenos reais: GeoTIFF, vegetação, ignição georreferenciada.
5. Modelo avançado: Rothermel, brasas, meteorologia variável.
6. Validação contra dados históricos e benchmarks.
