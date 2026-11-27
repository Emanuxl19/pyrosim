# Gate da esteira da PyroSim (docs/ESTEIRA.md): roda o build inteiro e devolve o código de saída do Gradle.
# O build cobre compilação com -Xlint, testes, cobertura mínima de cada módulo (JaCoCo) e o limite de achados do
# SpotBugs. Uso: .\scripts\quality-gate.ps1 [-Rerun]   (-Rerun força todas as tarefas, para contar os testes)
param([switch]$Rerun)
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
try {
    # no PowerShell 5.1, uma linha no stderr de um programa vira erro com 'Stop' quando a saída é redirecionada
    $ErrorActionPreference = 'Continue'
    $gradleArgs = @('build')
    if ($Rerun) { $gradleArgs += '--rerun-tasks' }
    & .\gradlew.bat @gradleArgs
    $code = $LASTEXITCODE
} finally {
    Pop-Location
}
exit $code
