param([switch]$Offline)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
function Invoke-DotNetBuildStep {
    & dotnet @args
    if ($LASTEXITCODE) { throw "dotnet $args" }
}
try {
    $version = ([xml](Get-Content -Raw Directory.Build.props)).Project.PropertyGroup.Version
    if (!$Offline) { Invoke-DotNetBuildStep restore -r win-x64 }
    Invoke-DotNetBuildStep build -c Release --no-restore
    Invoke-DotNetBuildStep run --project Jarvis.Desktop.Tests -c Release --no-build
    $stage = "out/stage-" + [guid]::NewGuid()
    foreach ($part in 'Service','SessionAgent','UI') {
        Invoke-DotNetBuildStep publish "Jarvis.Desktop.$part" -c Release -r win-x64 --self-contained --no-restore '-p:DebugType=None' '-p:DebugSymbols=false' -o $stage
    }
    $unsafe = Get-ChildItem -LiteralPath $stage -Recurse -File | Where-Object {
        $_.Name -match '(?i)\.(pdb|pfx|key|pem|jks|token|env|b64|secret)$|^credentials|^secrets'
    }
    if ($unsafe) { throw 'Arquivo inesperado no pacote.' }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = Join-Path $PWD 'out/payload.zip'
    if (Test-Path $zip) { Remove-Item -LiteralPath $zip }
    [IO.Compression.ZipFile]::CreateFromDirectory((Resolve-Path $stage).Path,$zip)
    Invoke-DotNetBuildStep publish Jarvis.Desktop.Installer -c Release -r win-x64 --self-contained --no-restore '-p:PublishSingleFile=true' '-p:IncludeNativeLibrariesForSelfExtract=true' -o out/setup
    & .\out\setup\Jarvis.Desktop.Installer.exe --verify
    if ($LASTEXITCODE) { throw 'Pacote inválido' }
    $release = "out/release-$version"
    New-Item -ItemType Directory -Force -Path $release | Out-Null
    if (Test-Path "$release/desktop-update.sig") { throw 'Preserve a versão já assinada antes de recompilar.' }
    Copy-Item -LiteralPath 'out/setup/Jarvis.Desktop.Installer.exe','RELEASE_NOTES.md' -Destination $release -Force
    Invoke-DotNetBuildStep run --project Jarvis.Desktop.Release -c Release --no-build -- prepare $release $version
    Write-Output "Aplicativo: $stage"
    Write-Output "Pacote para revisão: $release"
} finally { Pop-Location }

