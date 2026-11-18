# Fase 1 — Motor matemático

Desenvolvimento em **TDD ping-pong**: em cada tarefa, um escreve os testes (vermelho) e o outro implementa
até passar (verde) e refatora. Os papéis se alternam a cada tarefa.

## Regras

1. Vermelho → verde → refatorar. Nenhum código de produção sem um teste falhando antes.
2. Quem implementa não altera os testes do outro. Se um teste parecer errado, discutimos antes de mudar.
3. Ao terminar, `./gradlew build` passa. Um commit por tarefa, na branch `fase-1`.
4. Revisão cruzada: quem escreveu os testes revisa a implementação antes da próxima tarefa.
5. No fim da fase, PR de `fase-1` para `main`.

## Quadro

| # | Tarefa | Testes | Implementação | Status |
|---|---|---|---|---|
| 1 | Tipos do domínio: `CellState`, `Landscape`, `Weather`, `SpreadParameters` | Claude | Claude | feito |
| 2 | `CounterRng`: número aleatório reproduzível por (semente, passo, célula) | Claude | Claude | feito |
| 3 | `SpreadRule`: probabilidade de ignição | Claude | **Emanuel** | feito |
| 4 | `FireSimulation` + `CpuFireEngine`: ignição, passo com double buffering, reset | Claude (a pedido) | Claude | feito |
| 5 | Motor: barreiras, bordas, reprodutibilidade por semente | Claude | Claude (a pedido) | feito |
| 6 | Isotropia: frente circular sem vento; calibrar `diagonalFactor` | Claude (a pedido) | Claude | feito: 0,3 |
| 7 | Motor paralelo (multithread) com resultado idêntico ao de 1 thread | Claude | Claude (a pedido) | feito |
| 8 | Exportação: PNG do estado e CSV de métricas por passo | Claude (a pedido) | Claude | feito |

## Convenções do modelo

- x cresce para leste, y para norte; índice `y * width + x`.
- Vento é para onde o ar se desloca (m/s), não de onde vem.
- `d̂` aponta do vizinho em chamas para a célula candidata.
- Declividade = (elevação da candidata − elevação do vizinho) / distância horizontal real
  (`cellSizeMeters` × 1 nos ortogonais, × √2 nos diagonais). Positiva morro acima.
- O fator diagonal entra antes do limite em 1. Calibrado em 0,3 (tarefa 6): com 1/√2 a frente ficava quadrada.
  Custo: o fogo em condições fracas (p0 entre 0,3 e 0,4) apaga mais, então p0 deve ser calibrado junto.
- A célula candidata usa o próprio combustível e a própria umidade.

## Tarefa 3 — `SpreadRule` (implementação: Emanuel)

Arquivo: `pyrosim-core/src/main/java/io/github/emanuxl19/pyrosim/core/SpreadRule.java`.
Testes: `SpreadRuleTest`, no mesmo pacote em `src/test`.

1. `neighborProbability(fuel, moisture, windAlong, slope, diagonal, params)` — um único vizinho:

   ```
   p = clamp( f_d · p0 · F · (1 − M)^alpha · e^(kWind · windAlong) · e^(kSlope · slope), 0, 1 )
   f_d = 1 (ortogonal) ou diagonalFactor (diagonal)
   ```

2. `ignitionProbability(x, y, state, landscape, weather, params)` — a célula inteira:
   - 0 se a célula não estiver `UNBURNED`;
   - percorre os 8 vizinhos dentro da grade e considera só os `BURNING`;
   - para cada um calcula `windAlong` (vento · `d̂`) e `slope`, e chama `neighborProbability`;
   - combina: `P = 1 − Π(1 − p_j)`;
   - não altera `state`.

Rodar só esses testes:

```
./gradlew :pyrosim-core:test --tests "*SpreadRuleTest"
```

No PowerShell use `.\gradlew.bat`. No IntelliJ, abra a pasta do projeto e rode a classe de teste.
Quando ficar verde: `./gradlew build`, commit na `fase-1` e me avise para a revisão.

## Resultado da fase

- 83 testes em 4 módulos (`core`, `cpu`, `export`, `app`), todos verdes.
- Tarefas 4 a 8 feitas inteiras pelo Claude, a pedido. Cada teste novo que passou de primeira foi
  conferido com um mutante (semente ignorada, barreira ignorada, buffer único), que derrubou o teste certo.
- `diagonalFactor` calibrado em 0,3 (tarefa 6). Com 1/√2 a diagonal ficava 9% a 25% mais rápida.
- Motor paralelo idêntico bit a bit ao de uma thread; ganho de 2,4× a 3× num i3-1215U (8 threads).
  512 × 512 roda a ~1,5 ms por passo.
- Demonstração: `./gradlew :pyrosim-app:run --args="results/demo"` (522 passos, 994,7 ha em ~2 s).

### Pendências levadas para as próximas fases

- Calibrar `p0` junto com o `diagonalFactor`: o fator 0,3 sobe o limiar de percolação (com p0 0,35 o fogo
  passa de 30 células em 2 de 40 sementes, contra 35 de 40 com 1/√2).
- Célula queima por um passo só; tempo de residência e consumo gradual de combustível ficam para a fase 5.
- Ignição sob vento forte satura em 1 nas duas direções (ortogonal e diagonal), e a frente volta a ficar
  quadrada a favor do vento.
