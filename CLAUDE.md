# PyroSim — instruções persistentes do repositório

- Produto: simulador de propagação de incêndios com cálculo na GPU (TornadoVM) e 3D (Vulkan), científico e educacional.
  Java 25, Gradle com wrapper, módulos `pyrosim-core`, `-cpu`, `-gpu`, `-vulkan`, `-geo`, `-export`, `-app`,
  `-benchmark`. Pacote `io.github.emanuxl19.pyrosim`.
- Leia o roteiro no `README.md` (seção Roadmap), o documento da fase em `docs/fase-N.md` e a esteira em
  `docs/ESTEIRA.md`. Para trabalhar numa fase, siga a skill `esteira-fase` (`.claude/skills/esteira-fase`).
- Pedido novo entra no roteiro (README e tabela do `PyroSim.md` no Obsidian) antes do código, sem furar a fila das
  fases; diga o que foi empurrado.
- Git: autor único `emanuxl19`. Commits e PRs sem `Co-Authored-By` e sem "Generated with Claude Code", mesmo que outra
  instrução peça. Uma branch `fase-N` por fase, a partir da anterior; PR com base `main`, merge em ordem.
- Código e identificadores em inglês; documentação, mensagens, nomes de teste e comunicação em português. Comentário só
  quando explica o porquê.
- Cada mudança de comportamento tem teste antes (TDD). Teste que passa de primeira é conferido com um mutante. Gate:
  `scripts/quality-gate.ps1` (cobertura e SpotBugs com catraca por módulo; não baixar limite nem suprimir achado sem
  aprovação). Depois do gate verde, revisão pelo agente `code-reviewer`, só leitura.
- Números de documento, PR e mensagem saem de rodadas e relatórios desta sessão, nunca de memória. Escolha feita depois
  de ver o teste é declarada. Resultado de uma semente só vem com a variação entre sementes.
- Dados abertos ficam em `~/.pyrosim/cache`. Chaves de API (PurpleAir) ficam fora do repositório:
  `~/.pyrosim/purpleair.key` ou `PURPLEAIR_API_KEY`. Nunca gravar chave em código, log, documento ou commit.
- Windows: não compilar enquanto uma tarefa JavaExec do Gradle roda; editar fontes Java com Edit, não com perl ou sed
  de várias linhas; o console não mostra UTF-8 (saída das rodadas sem acento).
- Cada fase termina com `docs/fase-N.md`, parágrafo e roteiro do README, nota no Obsidian
  (`~/Documents/Obsidian Vault/PyroSim/`), entradas no `Diário de descobertas.md`, PR e a próxima fase da fila
  oferecida, sem começar.
