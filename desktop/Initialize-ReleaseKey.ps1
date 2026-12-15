# Only run on the owner's Windows signing workstation, never in Actions.
$ErrorActionPreference = 'Stop'
if ($env:CI) { throw 'Inicialize a chave fora do CI.' }
$file = Join-Path $PSScriptRoot 'release-public.b64'
if (Test-Path -LiteralPath $file) { throw 'Chave pública já definida. Rotação exige revisão.' }
$name = 'Jarvis.Desktop.Release.v1'
if ([Security.Cryptography.CngKey]::Exists($name)) {
    $key = [Security.Cryptography.CngKey]::Open($name)
} else {
    $parameters = [Security.Cryptography.CngKeyCreationParameters]::new()
    $parameters.ExportPolicy = [Security.Cryptography.CngExportPolicies]::None
    $parameters.KeyUsage = [Security.Cryptography.CngKeyUsages]::Signing
    $key = [Security.Cryptography.CngKey]::Create([Security.Cryptography.CngAlgorithm]::ECDsaP256,$name,$parameters)
}
try {
    $blob = $key.Export([Security.Cryptography.CngKeyBlobFormat]::EccPublicBlob)
    [IO.File]::WriteAllText($file,[Convert]::ToBase64String($blob),[Text.Encoding]::ASCII)
} finally { $key.Dispose() }