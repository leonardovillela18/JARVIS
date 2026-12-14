param([switch]$Offline)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
function Invoke-DotNetBuildStep {
    & dotnet @args
    if ($LASTEXITCODE) { throw "dotnet $args" }
}
try {
    if (!$Offline) { Invoke-DotNetBuildStep restore -r win-x64 }
    Invoke-DotNetBuildStep build -c Release --no-restore
    Invoke-DotNetBuildStep run --project Jarvis.Desktop.Tests -c Release --no-build
    $stage = "out/stage-" + [guid]::NewGuid()
    foreach ($part in 'Service','SessionAgent','UI') {
        Invoke-DotNetBuildStep publish "Jarvis.Desktop.$part" -c Release -r win-x64 --self-contained --no-restore -o $stage
    }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = Join-Path $PWD 'out/payload.zip'
    if (Test-Path $zip) { Remove-Item -LiteralPath $zip }
    [IO.Compression.ZipFile]::CreateFromDirectory((Resolve-Path $stage).Path,$zip)
    Invoke-DotNetBuildStep publish Jarvis.Desktop.Installer -c Release -r win-x64 --self-contained --no-restore -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -o out/setup
    & .\out\setup\Jarvis.Desktop.Installer.exe --verify
    if ($LASTEXITCODE) { throw 'Pacote inválido' }
    Write-Output "Aplicativo: $stage"
} finally { Pop-Location }

