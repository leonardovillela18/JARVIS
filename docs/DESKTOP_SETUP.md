# Instalar e testar o JARVIS Desktop

Depois do pareamento, abra **Desktop Control** na conta que gerou o convite. Veja [permissões, cadastro e limites](DESKTOP_CONTROL.md).

Para conectar o Galaxy, siga o [guia de Tailscale e pareamento](TAILSCALE.md) após instalar o Desktop. Antes de remover o Desktop, revogue os vínculos e execute `desktop\Configure-PrivateNetwork.ps1 -Disable` como administrador para remover a regra do firewall.

Pacote autônomo x64 para Windows 10 e 11. A [matriz da Microsoft](https://learn.microsoft.com/dotnet/core/install/windows) limita o suporte oficial no Windows 10 às edições LTSC e Enterprise indicadas. Outras edições não foram homologadas. O instalador ainda não tem assinatura Authenticode. A assinatura do Android é separada.

## Utilizar o pacote

1. Execute `desktop\out\setup\Jarvis.Desktop.Installer.exe`. Guarde essa mesma versão para remoção. A opção `--verify` lê o pacote sem instalar e não autentica sua origem.
2. Selecione 1 e autorize o UAC. O destino é `%ProgramFiles%\JARVIS Desktop`. O instalador registra JarvisDesktop como automático, solicita a inicialização e cria o atalho no menu Iniciar. O atalho requer Windows Script Host disponível.
3. Abra JARVIS Desktop pelo menu Iniciar sem elevação. Confira o painel e Hardware. Sem o serviço, as métricas ficam indisponíveis. O agente de sessão funciona separadamente.
4. Em Acesso remoto, confirme a revogação e confira o Histórico. Em Segurança, confirme a interrupção com UAC. Para retomar, inicie JarvisDesktop em `services.msc` com privilégios administrativos ou reinicie o Windows.
5. Para remover, feche os painéis de todas as sessões, execute o mesmo instalador e escolha 2. Também existem os argumentos `--install` e `--uninstall`. Para atualizar preservando vínculos, use o [procedimento assinado](DESKTOP_RELEASES.md) sem desinstalar. O log do Windows e a marca de revogação são preservados.

## Compilar no Windows x64

Com o SDK .NET 10 no PATH e acesso ao NuGet, execute no PowerShell a partir da raiz.

```powershell
Set-Location desktop
.\build.ps1
```

Para usar a cópia local do SDK desta máquina com as dependências já restauradas, a partir de desktop, em uma sessão temporária do PowerShell, use os comandos abaixo.

```powershell
$env:DOTNET_ROOT = "$PWD\.sdk"
$env:Path = "$env:DOTNET_ROOT;$env:Path"
$env:DOTNET_CLI_HOME = "$PWD\.cli"
$env:APPDATA = "$PWD\.cli"
.\build.ps1 -Offline
```

O script compila a solução, executa os testes e indica a pasta `out\stage-*` com o painel e suas dependências. Mantenha os arquivos juntos. O instalador em `out\setup` pode ser transportado sozinho. Para repetir apenas os testes após o build, use `dotnet run --project Jarvis.Desktop.Tests -c Release --no-build`. O teste de servidor falso só roda sem registro detectado do serviço.

## Ferramentas do assistente

Depois de atualizar os dois lados, faça novo pareamento na conta do proprietário. Em Computadores no Android, confira o identificador exibido ao lado do nome. Se houver vários PCs, informe o identificador desejado. O assistente recebe identificadores opacos e a medição solicitada.

- O serviço consulta estado, hardware, CPU, RAM, discos, tempo ligado e zonas térmicas ACPI acessíveis mesmo antes do login. Uma zona térmica pode medir outro componente. Falta de resposta não comprova desligamento.
- Para listar ou abrir programas, bloquear, reiniciar ou desligar, mantenha o painel aberto na sessão local desbloqueada do proprietário. Em Configurações, autorize individualmente VS Code instalado para todos os usuários ou Bloco de Notas. Inicialmente nenhum programa está autorizado. Confirme ações no celular. O Windows pode impedir o encerramento se houver trabalho pendente.
- [Acesso remoto ao PC](REMOTE_DESKTOP.md) abre o diagnóstico e permite escolher RustDesk independente ou Windows RDP. O JARVIS não configura acesso não supervisionado nem abre portas.
- Ligar aciona somente a tomada protegida do Home Assistant. Desligar solicita encerramento pelo Windows. Nunca use a tomada para forçar reinicialização.

## Validação física pendente

- Em Windows 10 e 11 x64, testar UAC aceito e cancelado, instalação limpa, reinício sem login e estado automático pelo SCM. Confirmar que o painel roda como usuário padrão.
- Comparar métricas com o Gerenciador de Tarefas, incluindo suspensão, retomada, várias unidades e troca rápida de usuários.
- Verificar DPI, contraste, teclado e leitor de tela nas sete telas. Testar bloqueio, desbloqueio, RDP e sessões simultâneas.
- Validar conexão legítima ao serviço, recusa de logon de rede, concorrência, eventos, persistência da revogação, parada e recuperação.
- Conferir remoção, reinstalação e ausência de arquivos bloqueados. Não enviar o pacote ao canal OTA Android.
