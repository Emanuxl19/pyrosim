# Boletim diário de fumaça em Manaus (docs/fase-29.md): roda a tarefa :pyrosim-app:bulletin e diz onde ficou a página.
# Uso: .\scripts\boletim.ps1 [-Open]   (-Open abre a página no navegador padrão)
# Para rodar todo dia, veja "Para gerar todo dia" em docs/fase-29.md (registrar a tarefa fica para o usuário decidir).
param([switch]$Open)
$ErrorActionPreference = 'Stop'
$root = Resolve-Path (Join-Path $PSScriptRoot '..')
$page = Join-Path $root 'pyrosim-app\results\boletim\boletim.html'
$before = if (Test-Path $page) { (Get-Item $page).LastWriteTime } else { $null }
Push-Location $root
try {
    # no PowerShell 5.1, uma linha no stderr de um programa vira erro com 'Stop' quando a saída é redirecionada
    $ErrorActionPreference = 'Continue'
    & .\gradlew.bat ':pyrosim-app:bulletin' '--quiet'
    $code = $LASTEXITCODE
} finally {
    Pop-Location
}
if ($code -ne 0) {
    Write-Output "o boletim falhou (codigo $code)"
    exit $code
}
if (-not (Test-Path $page) -or (Get-Item $page).LastWriteTime -eq $before) {
    Write-Output 'nenhuma pagina nova: veja a saida acima (sem focos publicados ou sem vento previsto)'
    exit 1
}
Write-Output "boletim: $page"
if ($Open) {
    Start-Process $page
}
exit 0
