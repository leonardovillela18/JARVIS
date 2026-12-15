# Distribuição e atualização do JARVIS Desktop

## Estado do canal

A versão Windows x64 é **1.2.0**. Os assemblies anteriores usavam 1.0.0.0 por padrão. O número em `desktop/Directory.Build.props` segue três inteiros crescentes em ordem de versão, sem relação com os códigos do APK. Atualize também o título e o texto de `desktop/RELEASE_NOTES.md`.

O código permanece em `leonardovillela18/JARVIS` privado. **A distribuição pública do Windows ainda não está autorizada.** O destino preparado é `leonardovillela18/JARVIS-Releases`. O Android mantém suas tags jarvis-N e seu manifesto em releases/latest. O Windows usa pré-lançamentos desktop-vX.Y.Z e consulta a [lista paginada de releases](https://docs.github.com/en/rest/releases/releases). A marca de pré-lançamento separa os canais. Não use esse prefixo para testes públicos, pois as instalações Windows consideram essas versões candidatas a atualização.

## CI e franquia

O workflow [desktop-windows.yml](../.github/workflows/desktop-windows.yml) é independente. Usa um runner padrão windows-2025, SDK .NET 10.0.405, permissões de leitura e ações fixadas pelo SHA. Aceita execução manual, PR destinado à main e push na main. Filtra alterações de desktop e do próprio workflow, exceto Markdown comum. As notas da versão entram no filtro. Ações concorrentes da mesma referência são canceladas, com limite de 15 minutos por job. O Android mantém seus próprios gatilhos, inclusive em pushes da main que só alterem o Desktop.

1. Confira o [consumo compartilhado do GitHub Actions](https://docs.github.com/en/billing/concepts/product-billing/github-actions) e a retenção. O Windows consome a franquia da conta junto com o Android. Antes de habilitar, confirme bloqueio de excedentes pagos no [orçamento da conta](https://docs.github.com/en/billing/how-tos/set-up-budgets). Alertas sozinhos não bloqueiam gastos. Se não houver garantia de execução gratuita, use o build local.
2. Em Settings → Secrets and variables → Actions → Variables, defina `JARVIS_WINDOWS_FREE_BUDGET_CONFIRMED=true` somente após a verificação. Sem essa variável o job é ignorado. A variável registra a confirmação, sem medir saldo. Retire-a se a cobertura mudar.
3. Após revisão e integração na main, execute **JARVIS Desktop Windows** e confira o log. O job restaura NuGet para win-x64, compila Release e executa o conjunto de testes, incluindo TLS em loopback. Publica o painel, o serviço e o agente como executáveis autônomos. O instalador inclui o conjunto inteiro. A verificação de leitura não instala o serviço.
4. Em main, baixe o artefato privado do run em até um dia. PRs não guardam pacote. O nome inclui o número da execução e tentativa. Confira o commit, o checksum do resumo e os arquivos antes de assinar. Não assine artefatos de PR ou de revisão desconhecida. O workflow não recebe chave de assinatura nem token do repositório de distribuição.

## Build e validação local

No Windows x64, com SDK .NET 10 e NuGet disponíveis, execute na raiz do projeto:

```powershell
.\desktop\build.ps1
dotnet run --project desktop/Jarvis.Desktop.Release -c Release -- check
```

O painel é `desktop/out/stage-<identificador>/Jarvis.Desktop.UI.exe`. Mantenha todos os arquivos da pasta juntos. O instalador autônomo fica em `desktop/out/setup`. A pasta `desktop/out/release-1.2.0` contém instalador, checksum, manifesto e notas. O build recusa substituir uma pasta de release com assinatura. Use uma cópia separada para revisão. Verifique que os símbolos de depuração, as chaves privadas e credenciais não estão no pacote. Não inclua o diretório de trabalho, logs ou a pasta de SDK nos anexos.

## Recuperação

A partir de 1.2.0, leia o [procedimento de backup, recuperação e rotação](RECUPERACAO_DESKTOP.md). A chave CNG original continua não exportável. O instalador e o atualizador aceitam também uma assinatura válida da chave independente de emergência. Não trate a cópia inicial protegida por perfil como backup portátil.

## Confiança e assinatura

A implementação usa [ECDSA P-256 do Windows CNG](https://learn.microsoft.com/dotnet/api/system.security.cryptography.ecdsacng) e SHA-256, sem mensalidade. A chave local `Jarvis.Desktop.Release.v1` é de usuário, com exportação privada bloqueada. O utilitário Initialize-ReleaseKey foi usado uma vez na estação de assinatura. Ele se recusa a sobrescrever a chave pública. Não o execute em CI ou em outra máquina para tentar recuperar a chave.

O arquivo público `desktop/release-public.b64` contém somente o blob público CNG em Base64, incorporado ao assembly Core. SHA-256 inicial do arquivo ASCII sem quebra de linha:

```text
39CD05EE068F2BF61638F9BD2E24495F1E9C38F92195D1EA5672007E474B9E42
```

Confirme a impressão por meio confiável separado antes da primeira instalação. Uma chave substituída no próprio pacote não cria confiança inicial. Use a ferramenta de verificação de uma revisão privada confiável. O arquivo .sha256 ajuda a detectar corrupção, mas um invasor com acesso aos anexos poderia trocar ambos os arquivos.

A assinatura destacada desktop-update.sig usa o formato binário P1363 de 64 bytes sobre os bytes exatos de desktop-update.json. O manifesto vincula o produto e plataforma, versão, tamanho e SHA-256 do instalador e SHA-256 das notas. O cálculo cobre o instalador completo, inclusive os executáveis internos. Não reformate JSON ou quebras de linha das notas depois de assinar. A ferramenta de revisão também confere as notas e o checksum. O painel não executa nem renderiza conteúdo das notas remotas.

A chave não é exportável, mas processos com o mesmo acesso ao perfil podem solicitar assinaturas. Proteja a estação, o perfil e a conta. Não há cópia portátil ou recuperação automática da chave. Planeje trocar a chave por uma versão de transição assinada pela anterior antes de desativar a estação. Perda da chave operacional exige a transição pela recuperação ou uma nova instalação confiável. Comprometimento exige reconfirmar a origem por canal independente. Uma alternativa gratuita para estudo é [Sigstore](https://docs.sigstore.dev/), que exigiria política de identidade, verificação da cadeia e avaliação de metadados públicos do projeto privado.

### Assinar após revisão privada

Use a cópia exata do pacote aprovado, sem recompilar o instalador. Na estação de assinatura, confira o hash contra o resumo da execução e use o mesmo código revisado da versão. Ajuste a pasta se o artefato baixado tiver um subdiretório.

```powershell
$pacote = (Resolve-Path .\desktop\out\review-1.2.0).Path
Get-FileHash "$pacote\Jarvis.Desktop.Installer.exe" -Algorithm SHA256
dotnet run --project desktop/Jarvis.Desktop.Release -c Release -- check-key
dotnet run --project desktop/Jarvis.Desktop.Release -c Release -- sign $pacote 1.2.0
.\desktop\Publish-Desktop.ps1 -Folder $pacote
```

A assinatura pede confirmação local. O último comando só valida. Também é possível executar `dotnet run --project desktop/Jarvis.Desktop.Release -c Release -- verify $pacote 1.2.0` com a chave pública. Uma assinatura emitida para um instalador local não vale para outro build do mesmo número.

### Distribuição pública futura

Somente após autorização explícita do proprietário para o Windows, autentique o GitHub CLI fora da aplicação com permissão de escrita de conteúdo apenas no destino público. Na sessão local autorizada, defina a variável de ambiente `JARVIS_WINDOWS_PUBLIC_AUTHORIZED` como `true` e execute `Publish-Desktop.ps1` com `-Folder $pacote -PublishPublicly`. Confira a confirmação nominal da tag e depois retire a variável. Nenhum token precisa entrar no executável.

O script confere assinatura, hashes, destino público, versão crescente e latest Android. Cria rascunho com apenas os cinco anexos, baixa os anexos para comparar hashes, publica como pré-lançamento e confere se o Android continuou latest. Em caso de erro inspecione o estado do rascunho ou release no GitHub antes de repetir. A variável e a confirmação são salvaguardas operacionais. As permissões do repositório controlam a publicação.

## Instalação e recuperação

- Primeira instalação ou migração do painel antigo exige cópia verificada por procedimento independente. Para instalação nova, escolha 1. Para atualizar uma instalação existente, mantenha o instalador, o manifesto e a assinatura juntos, feche os painéis e escolha 3. Não desinstale antes de atualizar. A desinstalação altera a identidade da instalação em um novo cadastro.
- Nas versões com o atualizador, use **Configurações → Verificar atualização do aplicativo**. A consulta pública sem token verifica assinatura e versão. Não há atualização silenciosa. A aprovação solicita UAC e fecha o painel. O auxiliar instalado confere a oferta novamente e baixa o arquivo para uma pasta protegida de Program Files. Confere tamanho e SHA-256, marca a origem da Internet e inicia o instalador. O instalador verifica o próprio arquivo e o manifesto e pede SIM antes de parar o serviço. Cancele se houver divergência.
- A troca preserva cadastro do serviço, caminho, identidade Installation, conta LocalService, pares, chaves CNG, regras de rede e preferências de usuário. Há uma verificação de inicialização pelo SCM. O instalador mantém a pasta anterior em JARVIS Desktop.previous-<identificador>. Falhas durante a troca tentam restaurá-la. A restauração de arquivos não desfaz migrações incompatíveis de dados. Novas versões precisam prever compatibilidade de retorno.
- Se houver interrupção com PendingUpdate, use o mesmo instalador confiável em modo 4 ou `--recover`. Ele recupera a pasta anterior quando disponível e tenta religar o serviço. Sem transação pendente esse modo é recusado. Não apague manualmente a identidade de instalação ou os dados do serviço. Se o Windows bloquear a operação, guarde o erro e solicite revisão. Mantenha os backups até confirmar serviço, pareamento e revogação. Pastas de preparação, falha e cópias anteriores podem consumir espaço.
- A assinatura do manifesto não é Authenticode. O Windows pode exibir editor desconhecido ou bloquear o arquivo. A [reputação SmartScreen](https://learn.microsoft.com/windows/apps/package-and-deploy/smartscreen-reputation) pode começar de novo a cada binário sem assinatura reconhecida. Um certificado autoassinado não recebe confiança pública automática. Mesmo um certificado comercial não garante ausência de alertas. Não desative SmartScreen, Defender, Smart App Control ou UAC.

## Homologação pendente

Em VM Windows 10/11 x64 com instantâneo e depois em equipamento autorizado, testar instalação nova e migração de 1.0.0, duas ofertas crescentes, assinatura errada e pacote truncado. Cancelar UAC e a confirmação final. Interromper a troca entre renomeações, forçar falha de inicialização em ambiente de teste e exercitar recuperação. Confirmar a persistência de pares e da chave TLS, privilégios, firewall, funcionamento antes do login e nova consulta OTA Android. Não usar o canal público para esse ensaio sem autorização.
