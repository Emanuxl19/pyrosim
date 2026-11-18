# Fase 3 — Visualização 3D com Vulkan

Janela com o terreno em 3D e o incêndio em tempo real, renderizada com Vulkan pelo LWJGL, com a simulação na
GPU (TornadoVM) ou na CPU.

## Ambiente

- LWJGL **3.4.3** (GLFW, Vulkan, shaderc) e JOML **1.10.9**. No Windows o Vulkan vem do driver (`vulkan-1.dll`).
- Intel UHD com **Vulkan 1.4**: o renderer usa *dynamic rendering* e *synchronization2* (Vulkan 1.3), que dispensam
  render pass e framebuffers.
- **Sem camada de validação**: só há as camadas do Steam; a de validação vem com o Vulkan SDK. Por isso todo
  retorno do Vulkan é conferido e vira exceção com o nome da chamada.
- Shaders em GLSL compilados para SPIR-V **em tempo de execução** pelo shaderc: não precisa do SDK.

## Quadro

| # | Tarefa | Status |
|---|---|---|
| 1 | Módulo `pyrosim-vulkan` com LWJGL e JOML | feito |
| 2 | Parte testável sem GPU: malha, câmera, clique → célula, compilação dos shaders (16 testes) | feito |
| 3 | Renderer: contexto, swapchain, pipeline, dois quadros em andamento, captura em PNG | feito |
| 4 | Janela `FireViewer` com controles e telemetria no título | feito |
| 5 | Verificação visual por captura e clique simulado | feito |

## Como usar

```
./gradlew :pyrosim-app:viewer --args="--engine=gpu"
```

| Controle | Ação |
|---|---|
| arrastar com o botão esquerdo | girar a câmera |
| roda do mouse | aproximar e afastar |
| clique (sem arrastar) | acender o fogo na célula sob o mouse |
| Espaço | pausar e continuar |
| R | recomeçar |
| + e − | dobrar ou reduzir os passos por quadro (1 a 64) |
| Esc | fechar |

Opções: `--engine=gpu` (padrão: CPU paralela), `--size=512`, `--speed=N` (passos por quadro),
`--capture=arquivo.png --frames=N` (grava o quadro N e fecha), `--click=x,y` (simula um clique no primeiro quadro;
x e y de −1 a 1, y para baixo).

## Decisões

- **Mundo:** metros, centro do mapa na origem, x para leste, y para cima, norte em −z. A câmera com yaw 0 fica ao
  sul olhando para o norte. O relevo é exagerado 3× para os morros aparecerem num mapa de 5 km.
- **Um vértice por célula;** o vértice leva a própria célula (x, y), e o fragment shader arredonda a célula
  interpolada para buscar o estado da mais próxima. Cada célula aparece com borda nítida.
- **Estado num storage buffer** com 4 células por `uint`, reescrito a cada quadro; cada quadro em andamento tem o
  seu, para o host não escrever no que a GPU ainda lê.
- **B8G8R8A8_UNORM:** as cores saem como foram escritas no shader, iguais às do PNG exportado.
- **Brilho de calor só visual:** células vizinhas ao fogo ficam alaranjadas. Sem isso a frente, de uma célula,
  vira um traço de 2 pixels quando o mapa inteiro está na tela.

## Verificação

Rendering não tem teste unitário. O que dá para testar sem GPU está coberto (malha, câmera, clique, shaders), e
o resto foi verificado por captura:

- `--capture` grava a imagem da swapchain num PNG: terreno com relevo, rio ao norte, lago a sudeste, área
  queimada avançando para leste e frente laranja só do lado a favor do vento.
- `--click=0,0` acendeu a célula (257, 252), ao lado do centro (256, 256), e um segundo foco cresceu dali. Isso
  prova o caminho tela → raio → relevo → célula → ignição com a câmera e o aspecto reais.
- **Desempenho:** ~52–54 quadros por segundo em média, nos dois motores (o teto é 60, pelo vsync; a média
  inclui a largada, com a compilação dos shaders e do kernel).

## Pendências

- Setas do campo de vento e texto na tela (hoje a telemetria vai no título da janela).
- Fumaça e efeitos volumétricos.
- Camada de validação do Vulkan (instalar o Vulkan SDK) para pegar erros de uso da API.
- Testar redimensionar e minimizar a janela à mão; o código recria a swapchain, mas só a captura foi verificada.
