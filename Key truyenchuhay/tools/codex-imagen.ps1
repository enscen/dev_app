param(
    [Parameter(ValueFromRemainingArguments = $true)]
    [string[]]$Args
)

$ErrorActionPreference = 'Stop'

$codexHome = if ($env:CODEX_HOME) { $env:CODEX_HOME } else { Join-Path $env:USERPROFILE '.codex' }
$scriptPath = Join-Path $codexHome 'skills\codex-imagen\scripts\codex-imagen.mjs'

if (-not (Test-Path $scriptPath)) {
    throw "codex-imagen chưa được cài ở $scriptPath"
}

& node $scriptPath --cwd $PSScriptRoot\.. @Args
