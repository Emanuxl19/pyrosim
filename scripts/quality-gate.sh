#!/usr/bin/env bash
# Gate da esteira da PyroSim (docs/ESTEIRA.md): roda o build inteiro e devolve o código de saída do Gradle.
# Uso: ./scripts/quality-gate.sh [--rerun]   (--rerun força todas as tarefas, para contar os testes)
set -u
cd "$(dirname "$0")/.."
args=(build)
if [ "${1:-}" = "--rerun" ]; then
    args+=(--rerun-tasks)
fi
./gradlew "${args[@]}"
exit $?
