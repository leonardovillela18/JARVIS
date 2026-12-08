[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Keystore,
    [string]$Alias = 'jarvis',
    [switch]$Criar,
    [string]$CertificadoInstalado
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$repository = 'leonardovillela18/JARVIS'
$githubCli = Join-Path $root '.local-tools/github-cli/bin/gh.exe'
if (-not (Test-Path -LiteralPath $githubCli)) { $githubCli = (Get-Command gh).Source }
$keytool = Join-Path $env:JAVA_HOME 'bin/keytool.exe'
$path = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Keystore)
if ($path.StartsWith($root.TrimEnd('\') + '\', [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Use uma pasta privada fora do repositorio para a keystore.'
}
if ($Criar -and (Test-Path -LiteralPath $path)) { throw 'O arquivo da chave ja existe.' }
if (-not $Criar -and -not (Test-Path -LiteralPath $path -PathType Leaf)) { throw 'Keystore nao encontrada.' }
$visibility = & $githubCli repo view $repository --json visibility --jq '.visibility'
if ($LASTEXITCODE -ne 0 -or $visibility -ne 'PRIVATE') { throw 'Confirme o repositorio privado apos autenticar no GitHub.' }

function Read-Secret([string]$Prompt) {
    $secure = Read-Host $Prompt -AsSecureString
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer); $secure.Dispose() }
}

$certificate = New-TemporaryFile
$request = New-TemporaryFile
try {
    $env:JARVIS_LOCAL_STORE_PASSWORD = Read-Secret 'Senha da keystore (entrada oculta)'
    if ($env:JARVIS_LOCAL_STORE_PASSWORD.Length -lt 6) { throw 'Informe uma senha com pelo menos seis caracteres.' }
    if ($Criar) {
        $confirmation = Read-Secret 'Repita a senha (entrada oculta)'
        if ($confirmation -cne $env:JARVIS_LOCAL_STORE_PASSWORD) { throw 'Senhas diferentes.' }
        $confirmation = $null
        & $keytool -genkeypair -storetype PKCS12 -keystore $path -alias $Alias -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=JARVIS Release' -storepass:env JARVIS_LOCAL_STORE_PASSWORD
        if ($LASTEXITCODE -ne 0) { throw 'Falha ao criar a keystore.' }
        $env:JARVIS_LOCAL_KEY_PASSWORD = $env:JARVIS_LOCAL_STORE_PASSWORD
    } else {
        $env:JARVIS_LOCAL_KEY_PASSWORD = Read-Secret 'Senha da chave (vazio se for a mesma da keystore)'
        if (-not $env:JARVIS_LOCAL_KEY_PASSWORD) { $env:JARVIS_LOCAL_KEY_PASSWORD = $env:JARVIS_LOCAL_STORE_PASSWORD }
    }

    & $keytool -certreq -keystore $path -alias $Alias -file $request.FullName -storepass:env JARVIS_LOCAL_STORE_PASSWORD -keypass:env JARVIS_LOCAL_KEY_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao verificar acesso a chave privada.' }
    & $keytool -exportcert -keystore $path -alias $Alias -file $certificate.FullName -storepass:env JARVIS_LOCAL_STORE_PASSWORD
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao exportar o certificado publico.' }
    $fingerprint = (Get-FileHash -LiteralPath $certificate.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    Write-Host "SHA-256 do certificado publico: $fingerprint"
    if ($CertificadoInstalado -and $fingerprint -ine ($CertificadoInstalado -replace '[:\s]','')) {
        throw 'O certificado instalado difere. Revise a exportacao e a reinstalacao antes de prosseguir.'
    }
    if ((Read-Host 'Enviar os segredos de assinatura ao repositorio privado (S/N)?') -ine 'S') { return }
    [Convert]::ToBase64String([IO.File]::ReadAllBytes($path)) | & $githubCli secret set JARVIS_KEYSTORE_BASE64 --repo $repository
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao cadastrar a keystore.' }
    $env:JARVIS_LOCAL_STORE_PASSWORD | & $githubCli secret set JARVIS_STORE_PASSWORD --repo $repository
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao cadastrar a senha da keystore.' }
    $env:JARVIS_LOCAL_KEY_PASSWORD | & $githubCli secret set JARVIS_KEY_PASSWORD --repo $repository
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao cadastrar a senha da chave.' }
    $Alias | & $githubCli secret set JARVIS_KEY_ALIAS --repo $repository
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao cadastrar o alias.' }
    & $githubCli variable set JARVIS_CERT_SHA256 --body $fingerprint --repo $repository
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao cadastrar o fingerprint.' }
} finally {
    Remove-Item Env:JARVIS_LOCAL_STORE_PASSWORD,Env:JARVIS_LOCAL_KEY_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $certificate.FullName,$request.FullName -ErrorAction SilentlyContinue
}
