param([string]$Mensagem)

$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)

function Invoke-Git {
    & git @args
    if ($LASTEXITCODE -ne 0) { throw "Comando Git falhou ($LASTEXITCODE)." }
}

$branch = Invoke-Git branch --show-current
if ($branch -ne 'main') { throw 'Abra a branch main para usar a tarefa de publicacao.' }
$origin = Invoke-Git remote get-url --push origin
if ($origin -notmatch '^(?:https://github\.com/|git@github\.com:)([\w.-]+/[\w.-]+?)(?:\.git)?$') {
    throw 'Configure o remoto origin com uma URL do GitHub sem credenciais embutidas.'
}
$repository = $Matches[1]
$localGitHubCli = Join-Path $PSScriptRoot '../.local-tools/github-cli/bin/gh.exe'
$githubCli = if (Test-Path -LiteralPath $localGitHubCli -PathType Leaf) { $localGitHubCli }
    else { (Get-Command gh -ErrorAction SilentlyContinue).Source }
if (-not $githubCli) { throw 'Instale o GitHub CLI e execute gh auth login.' }
$visibility = & $githubCli repo view $repository --json visibility --jq '.visibility'
if ($LASTEXITCODE -ne 0 -or $visibility -ne 'PRIVATE') { throw 'O remoto precisa estar acessivel e confirmado como privado.' }
Invoke-Git status --short
if ((Read-Host 'Adicione com git add apenas os arquivos revisados. Pressione S para revisar o staged') -ine 'S') { return }
Invoke-Git diff --cached --check
$paths = @(Invoke-Git -c core.quotepath=false diff --cached --name-only --diff-filter=ACMR)
$all = @(Invoke-Git diff --cached --name-only)
if ($all.Count -eq 0) { throw 'Nenhuma alteracao staged. Use git add nos arquivos escolhidos.' }
foreach ($path in $paths) {
    if ($path -match '(^|/)(\.signing/|\.env(?:\.|$)|local\.properties$|(?:keystore|gradle-signing)\.properties$|(?:credentials|secrets|service-account)[^/]*\.(?:json|properties)$|google-services\.json$|tokenizer\.(?:model|json)$|id_(?:rsa|ed25519))' -or
        $path -match '\.(?:apk|aab|jks|keystore|p12|pfx|pkcs12|pkcs8|key|pem|token|secret|base64|b64|pte|pt|bin|gguf|safetensors|db(?:-wal|-shm)?|sqlite[\w-]*)$') {
        throw "Arquivo sensivel staged. Remova-o do indice antes de continuar: $path"
    }
}
$stagedDiff = Invoke-Git diff --cached --no-ext-diff --unified=0
if ($stagedDiff -match '^\+.*(?:-----BEGIN [^-]*PRIVATE KEY-----|gh[pousr]_[0-9A-Za-z]{30,}|github_pat_[0-9A-Za-z_]{30,}|(?:AKIA|ASIA)[0-9A-Z]{16})') {
    throw 'Possivel segredo no diff staged. Revise o indice antes de prosseguir.'
}
Invoke-Git --paginate diff --cached --no-ext-diff
if (-not $Mensagem) { $Mensagem = Read-Host 'Mensagem do commit' }
if ([string]::IsNullOrWhiteSpace($Mensagem)) { throw 'Informe a mensagem do commit.' }
if ((Read-Host "Criar commit e enviar para $repository (S/N)?") -ine 'S') { return }
Invoke-Git commit -m $Mensagem
Invoke-Git push -u origin main
