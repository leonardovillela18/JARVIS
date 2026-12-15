param(
    [Parameter(Mandatory)][string]$Folder,
    [switch]$PublishPublicly
)
$ErrorActionPreference = 'Stop'
$folderPath = (Resolve-Path -LiteralPath $Folder).Path
$version = ([xml](Get-Content -Raw "$PSScriptRoot/Directory.Build.props")).Project.PropertyGroup.Version
$tag = "desktop-v$version"
$repo = 'leonardovillela18/JARVIS-Releases'
$names = 'Jarvis.Desktop.Installer.exe','Jarvis.Desktop.Installer.exe.sha256','desktop-update.json','desktop-update.sig','RELEASE_NOTES.md'
$files = foreach ($item in $names) { Join-Path $folderPath $item }
function Test-DesktopSignature {
    & dotnet run --project "$PSScriptRoot/Jarvis.Desktop.Release" -c Release -- verify $folderPath $version
    if ($LASTEXITCODE) { throw 'Falha na validação do pacote.' }
}
Test-DesktopSignature
if (!$PublishPublicly) { Write-Output "Somente validação local de $tag."; return }
if ($env:CI -or $env:JARVIS_WINDOWS_PUBLIC_AUTHORIZED -ne 'true') {
    throw 'Publicação Windows não autorizada. Consulte docs/DESKTOP_RELEASES.md.'
}
function Invoke-DesktopGitHub {
    & gh @args
    if ($LASTEXITCODE) { throw 'Falha na operação do GitHub. Confira o rascunho.' }
}
$visibility = Invoke-DesktopGitHub repo view $repo --json visibility --jq .visibility
if ($visibility -ne 'PUBLIC') { throw 'Destino público inesperado.' }
$android = Invoke-DesktopGitHub api "repos/$repo/releases/latest" --jq .tag_name
if ($android -notmatch '^jarvis-\d+$') { throw 'Canal Android inesperado.' }
$tags = Invoke-DesktopGitHub api --paginate "repos/$repo/releases?per_page=100" --jq '.[].tag_name'
foreach ($old in $tags) {
    if ($old -match '^desktop-v(\d+\.\d+\.\d+)$' -and [version]$Matches[1] -ge [version]$version) {
        throw 'Existe uma versão igual ou superior. Confira também os rascunhos.'
    }
}
if ((Read-Host "Para distribuir publicamente em $repo digite PUBLICAR $tag") -cne "PUBLICAR $tag") { throw 'Cancelado.' }
Test-DesktopSignature
Invoke-DesktopGitHub release create $tag @files --repo $repo --draft --prerelease --title "JARVIS Desktop $version" --notes-file "$folderPath/RELEASE_NOTES.md"
$check = Join-Path ([IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString())
Invoke-DesktopGitHub release download $tag --repo $repo --dir $check
foreach ($item in $names) {
    if ((Get-FileHash -LiteralPath "$check/$item").Hash -ne (Get-FileHash -LiteralPath "$folderPath/$item").Hash) {
        throw 'Anexo divergente. Rascunho mantido.'
    }
}
Invoke-DesktopGitHub release edit $tag --repo $repo --draft=false --prerelease
$published = Invoke-DesktopGitHub release view $tag --repo $repo --json url,isPrerelease,isDraft | ConvertFrom-Json
$latest = Invoke-DesktopGitHub api "repos/$repo/releases/latest" --jq .tag_name
if ($published.isDraft -or !$published.isPrerelease -or $latest -ne $android) { throw 'Verifique os canais de entrega.' }
Write-Output $published.url