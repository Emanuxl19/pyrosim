---
name: esteira-fase
description: Esteira de uma fase da PyroSim, do roteiro ao PR - especificação com critérios de aceite, gate de base, TDD, rodadas, mutantes, revisão independente, documentação e entrega. Usar ao começar ou continuar uma fase do roteiro.
---

# Esteira de uma fase da PyroSim

As regras do `CLAUDE.md` prevalecem. Os gates e os limites estão em `docs/ESTEIRA.md`.

## 1. Roteiro

- Confira a fila no `README.md` (Roadmap) e no `PyroSim.md` do Obsidian. Marque a fase como em andamento nos dois.
- Pedido novo que não está na fila entra nela antes de qualquer código; diga o que foi empurrado.
- Abra a branch `fase-N` a partir da `fase-(N-1)`.

## 2. Especificação antes do código

Comece o `docs/fase-N.md` com:

- **Pedido** (as palavras do usuário) e **o plano** (a fila, com a fase atual em negrito).
- **Especificação:** o que entra e o que fica de fora; dados e fontes (com licença); modelo e hipóteses.
- **Arquitetura:** classes novas por módulo e de quem cada uma depende.
- **Critérios de aceite** numa tabela com ID (`A01`, `A02`...), cada um verificável por teste ou rodada.
- **Riscos e decisões que dependem do usuário** (conta, chave, download grande): pergunte só o que não dá para
  decidir sozinho, e siga com o resto.

## 3. Gate de base

Rode `scripts/quality-gate.ps1` antes de mexer no código. Registre o código de saída e qualquer falha que já existia.

## 4. TDD

- Teste falhando, implementação, refatoração. Nomes de teste em português, descrevendo o comportamento.
- Teste que passa de primeira entra na lista de mutantes (passo 6).
- Rede não entra em teste: use arquivo, fluxo ou servidor de mentira.

## 5. Rodadas e números

- Rodadas pesadas em segundo plano, com a saída num arquivo; não compile enquanto uma JavaExec roda.
- Os números do documento saem dessas saídas. Escolha feita depois de ver o teste é declarada; sorteio vem com a
  variação entre sementes; quando houver modelo de referência ou base ingênua, compare com ela.

## 6. Gate, mutantes e revisão

1. Rode `scripts/quality-gate.ps1 -Rerun` e conte os testes pelos XMLs de `*/build/test-results`.
2. Mutantes: um script no scratchpad aplica cada mutação, roda os testes do módulo e restaura o arquivo. Todos
   precisam morrer; mutante equivalente é dito como tal.
3. Com o gate verde e o código commitado, delegue ao agente `code-reviewer` o diff (`git diff fase-(N-1)..fase-N`), o
   `docs/fase-N.md` e os relatórios. As skills `java-code-review`, `test-quality` e `performance-smell-detection`
   servem de lista para ele.
4. Corrija só achado confirmado, cada um com teste. Correção invalida gate e revisão: rode os dois de novo. No máximo
   três ciclos; depois disso, pare e reporte `BLOCKED`.
5. Subir um limite da catraca (`*/gradle.properties`) quando a cobertura melhorar; nunca baixar sem aprovação.

## 7. Documentação e entrega

- `docs/fase-N.md` completo: especificação, resultados com tabelas, imagens em `docs/img/`, verificação (testes,
  mutantes, revisão, estado de cada gate: `PASSED`, `FAILED`, `BLOCKED`, `SKIPPED` ou `PARTIAL`), limites e como
  reproduzir. Gate que não rodou nunca conta como aprovado.
- README: parágrafo da fase e roteiro com "(concluída)".
- Commits por camada (geo, core, vulkan, app, docs), push e PR com base `main`, sem coautoria.
- Obsidian: nota da fase, imagens em `imagens/`, linha da tabela com o link do PR, entradas no
  `Diário de descobertas.md` (Contexto, Descoberta, Decisão, Onde). Memória do projeto atualizada.
- Mensagem final em português: o que mudou, os números, a decisão tomada, o que ficou pendente e a próxima fase da
  fila, oferecida sem começar.
