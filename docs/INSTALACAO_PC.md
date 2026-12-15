# Instalação acompanhada no PC de casa • Windows 11 Pro x64

> Registro da versão 1.1.0. Para o Desktop 1.2.0 e a nova OTA siga o [roteiro atual](ACEITE_1_2.md). Não misture as regras manuais antigas com o assistente.

Objetivo do primeiro ensaio: com alguém diante do computador e o celular fora do Wi-Fi, conseguir entrar pela rede privada, autenticar normalmente no Windows e desconectar. A instalação e os ensaios abaixo estão pendentes. Confira o [parecer da auditoria](AUDITORIA_JARVIS.md) antes de iniciar.

## 1. Conferir o pacote e a versão do celular

Use a raiz local JARVIS na qual estão AGENTS.md, desktop e app. No PowerShell comum aberto nessa pasta, estes comandos exibem o caminho absoluto e conferem a cópia sem instalar ou recompilar:

```powershell
$pacote = (Resolve-Path '.\desktop\out\review-1.1.0').Path
$instalador = Join-Path $pacote 'Jarvis.Desktop.Installer.exe'
$instalador
Get-FileHash -LiteralPath $instalador -Algorithm SHA256
Get-AuthenticodeSignature -LiteralPath $instalador
```

- SHA-256 do instalador auditado: `9B7A5E0E99D1C0E7E609F51F4A627A6CB8EE6F6C6F51B1BDE99301C30C22E0F8`. Tamanho 138167479 bytes. Mantenha o manifesto, a assinatura, o checksum e as notas na pasta.
- A ferramenta de verificação é separada e exige runtime .NET 10 x64. Neste ambiente havia uma cópia temporária usada para validar o pacote. O instalador é autônomo. Não requer Visual Studio, Gradle ou SDK .NET no PC de destino.
- A confiança inicial depende de uma ferramenta de revisão obtida de origem confiável e da impressão da chave pública no [guia de assinatura](DESKTOP_RELEASES.md). O hash do mesmo download sozinho não estabelece autenticidade. Havendo divergência, pare.
- O resultado Authenticode observado foi NotSigned. A assinatura destacada é do manifesto. Se o SmartScreen ou uma política bloquear o instalador, não contorne. Obtenha um pacote aprovado para esse ambiente. Consulte a [orientação da Microsoft](https://learn.microsoft.com/windows/apps/package-and-deploy/smartscreen-reputation).

Para repetir a conferência com o verificador já compilado em ambiente que disponha do runtime .NET 10:

```powershell
$verificador = '.\desktop\Jarvis.Desktop.Release\bin\Release\net10.0-windows\Jarvis.Desktop.Release.exe'
& $verificador verify $pacote 1.1.0
if ($LASTEXITCODE -ne 0) { throw 'Não instale este pacote.' }
& $instalador --verify
if ($LASTEXITCODE -ne 0) { throw 'Pacote ilegível.' }
```

No Android 10 ou posterior, confira a versão instalada. Preserve o JARVIS oficial. A [release Android conferida](https://github.com/leonardovillela18/JARVIS-Releases/releases/tag/jarvis-1017) tem também cópia local em `dist/verified-release-1017/jarvis.apk`, SHA-256 `0EFFEBB6FF59EA8836866EA3FC039884CEF22A2C02525F19FF9E73FF78388587`. Se já tiver uma edição oficial mais recente, não faça downgrade. O APK debug em `app/build/outputs/apk/debug/app-debug.apk` tem assinatura diferente, código menor e OTA vazio. Não o use para substituir o oficial.

**O aplicativo público 0.1.1017 já permite parear e testar o PC. Para acessar a tela, abra o RustDesk diretamente no celular.** A nova tela interna e as ferramentas do PC pelo Gemini dependem de futura OTA Android assinada. O acesso pelo cliente independente não depende do Gemini.

## 2. Instalar o JARVIS Desktop

1. Tenha acesso presencial ao PC, uma conta Windows protegida, permissão administrativa para instalar e uma forma de recuperação local. Salve o trabalho. Confirme que não há outro serviço JarvisDesktop registrado.
2. Abra o instalador conferido. Para primeira instalação escolha **1** e leia a solicitação de elevação do UAC. Se já existir uma cópia instalada, interrompa e consulte o procedimento de atualização. Não desinstale para atualizar.
3. Destino padrão: `C:\Program Files\JARVIS Desktop`. Abra o painel pelo menu Iniciar como usuário padrão. O atalho usa Windows Script Host. Em caso de bloqueio corporativo, pare e consulte o administrador.
4. Abra services.msc e confira JARVIS Desktop. O serviço JarvisDesktop deve estar em execução, modo automático, com conta LocalService. Não mude para LocalSystem ou sua conta. Confira também pelo PowerShell:

```powershell
Get-CimInstance Win32_Service -Filter "Name='JarvisDesktop'" |
    Select-Object Name, State, StartMode, StartName, PathName
```

5. Confira o painel de hardware e a sessão. O serviço atende consultas básicas sem painel. O SessionAgent verifica o estado da sessão. Para bloquear, reiniciar, desligar pelo assistente ou abrir aplicativos, mantenha o painel do proprietário aberto e o console desbloqueado. Em Configurações, autorize somente os programas desejados. O VS Code precisa estar instalado para todos os usuários.

## 3. Rede privada gratuita

1. Confira o [plano pessoal gratuito](https://tailscale.com/pricing). Instale o [Tailscale para Windows](https://tailscale.com/docs/install/windows) na localização padrão e o [Tailscale para Android](https://tailscale.com/docs/install/android) pela loja oficial. Entre na mesma rede privada com MFA. Não habilite recursos pagos.
2. Aprove somente os aparelhos reconhecidos. No celular autorize a VPN e mantenha o JARVIS e RustDesk incluídos no túnel. No PC confira `tailscale status` e `tailscale ip -4`. Anote os dois IPv4 Tailscale. Não use o IP local do roteador ou o da operadora.
3. Em Access controls do Tailscale, limite a origem ao celular e o destino ao PC. Exemplo fictício, com 100.70.10.20 para o celular e 100.70.10.30 para o PC. Integre à política existente conforme a [sintaxe oficial](https://tailscale.com/docs/reference/syntax/grants).

```json
{
  "grants": [
    { "src": ["100.70.10.20"], "dst": ["100.70.10.30"], "ip": ["tcp:48321", "tcp:21118"] }
  ]
}
```

4. Revise regras amplas preexistentes. Permissões se somam. Teste a política no editor antes de salvar. Não crie exceção pública no roteador, DMZ ou Funnel. Para o ensaio RustDesk mantenha RDP desligado.
5. Sem autorização específica do proprietário para uso pré-login, mantenha a VPN limitada à sessão atual. Quando autorizado, habilite **Preferences → Run unattended** no ícone do Tailscale do PC, conforme [documentação oficial](https://tailscale.com/docs/how-to/run-unattended). Confira a validade do dispositivo e planeje renovação antes de viajar.

## 4. Autorizar o celular no serviço Windows

A configuração usa o endereço **do celular** no PC. O cadastro no Android usará o endereço **do PC**.

**Opção assistida por script.** O script revisado usa o adaptador chamado Tailscale, confere os pares conhecidos e substitui a lista inteira de celulares. A política PowerShell desta máquina era Restricted na auditoria. Use o comando abaixo só em ambiente onde o script esteja autorizado, em PowerShell administrativo na raiz, substituindo o IP. Não altere a política de execução para realizar este passo.

```powershell
.\desktop\Configure-PrivateNetwork.ps1 -Phones '100.70.10.20'
Get-NetFirewallRule -Name JarvisDesktop-Tailscale-v1 | Get-NetFirewallAddressFilter
```

**Alternativa administrativa quando scripts não são permitidos.** Reproduza apenas a configuração específica do serviço com autorização local. Se não estiver familiarizado com o Registro, solicite ajuda do administrador. Não sobrescreva uma instalação existente.

1. Em Firewall do Windows Defender com Segurança Avançada, crie regra de entrada personalizada para `C:\Program Files\JARVIS Desktop\Jarvis.Desktop.Service.exe`, somente serviço JarvisDesktop, TCP local 48321, IP local exato do PC Tailscale e IP remoto exato do celular Tailscale. Não permita travessia de borda. Se a interface gráfica não permitir restringir ao adaptador exato, prefira criar a regra pelo cmdlet abaixo, após conferir o adaptador e os dois IPs. Não crie duas regras. Se a política de administração não permitir, pare aqui.

```powershell
Get-NetIPAddress -InterfaceAlias Tailscale -AddressFamily IPv4
Get-NetFirewallRule -Name JarvisDesktop-Tailscale-v1 -ErrorAction SilentlyContinue
```

Somente se a regra ainda não existir e após substituir os IPs de exemplo, execute no console administrativo autorizado:

```powershell
New-NetFirewallRule -Name JarvisDesktop-Tailscale-v1 -DisplayName 'JARVIS Desktop - Tailscale' -Action Allow -Direction Inbound -Protocol TCP -LocalPort 48321 -LocalAddress '100.70.10.30' -RemoteAddress '100.70.10.20' -InterfaceAlias Tailscale -Program 'C:\Program Files\JARVIS Desktop\Jarvis.Desktop.Service.exe' -Service JarvisDesktop -EdgeTraversalPolicy Block -Profile Any
```

2. Na chave existente `HKEY_LOCAL_MACHINE\SOFTWARE\JarvisDesktop` do Registro de 64 bits, preserve **Installation**. Confira antes que este é o PC de destino. Configure **Peers** como valor de várias cadeias REG_MULTI_SZ com um IPv4 Tailscale permitido por linha. Por último, configure **Local** como REG_SZ com o IPv4 Tailscale do PC. Não edite outros valores. Se Installation não existir, interrompa e confira o instalador.
3. Acompanhe o estado Tailscale no painel. Restrinja também qualquer regra adicional criada por outro software. O JARVIS só deve escutar na porta privada durante convite válido ou com par ativo. Se o IP mudar, revise a política, o firewall e o cadastro.

## 5. Fazer pareamento presencial

1. Abra o painel do PC no console físico desbloqueado. Se a sessão não for reconhecida, bloqueie e desbloqueie presencialmente uma vez para que o serviço receba o evento.
2. No Galaxy, abra **Mais → Computadores** ou a barra lateral. Digite o IPv4 Tailscale do computador.
3. No painel Windows, entre em **Acesso remoto → Autorizar novo celular**. Confirme e introduza o código completo com hífen somente no campo de pareamento. Use-o em até dois minutos. Não envie ao assistente. Há cinco tentativas e uso único.
4. Toque em **Adicionar computador**, depois em **Testar conexão**. Confira identidade e tempo ligado. No PC confira Dispositivos autorizados e validade. O vínculo expira em 90 dias. Renove presencialmente antes de viajar. Desvincular localmente não revoga a autorização no PC.

## 6. RustDesk para tela, teclado e mouse

1. Instale o [cliente oficial](https://github.com/rustdesk/rustdesk/releases) no Android e obtenha a versão Windows x64. Confira origem e assinatura. Não contrate plano Pro. Comece com o proprietário presente e senha temporária.
2. Em Segurança no PC, habilite acesso direto por IP e confira TCP 21118. Restrinja a lista de IPs ao celular Tailscale. Exija autenticação por senha. Permita apenas tela, teclado e mouse. Desative recursos dispensáveis, como arquivos, área de transferência, túneis e configuração remota. Veja as [opções do RustDesk](https://rustdesk.com/docs/en/self-host/client-configuration/advanced-settings/).
3. No firewall, confira o caminho real do RustDesk e suas regras de entrada. Restrinja o programa à interface Tailscale, IP local do PC, IP remoto do celular e TCP 21118. A regra JARVIS não cobre essa porta. Verifique que nenhum acesso via LAN, nó fora da lista ou ID externo consegue iniciar uma sessão. O [cliente independente](https://rustdesk.com/docs/en/client/) pode usar servidores públicos. Escolher IP direto não elimina por si só essas rotas. Se o isolamento falhar, não deixe acesso permanente ativo.
4. No celular conectado ao Tailscale, abra o RustDesk. Informe o IPv4 privado do PC no campo de destino. Confirme o computador, autentique-se pelo provedor e, quando solicitado, entre manualmente no Windows. Confira vídeo, cursor e teclado. Ajuste qualidade e resolução no cliente conforme disponível. Saia ou bloqueie o Windows quando terminar e desconecte na barra do cliente.
5. **Somente com consentimento explícito para acesso não supervisionado**, instale o serviço pelo fluxo oficial do RustDesk para Windows. Use senha permanente exclusiva e forte no próprio provedor, com autenticação obrigatória. Não salve a senha do Windows no JARVIS ou no assistente. Verifique no services.msc o serviço automático e em execução. Teste primeiro com a tela bloqueada e depois com reinicialização. O modo portátil pode depender de login local.
6. Se os controles de segurança do RustDesk não puderem ser garantidos, interrompa o ensaio. Este Windows 11 Pro admite avaliar [RDP em rede privada](REMOTE_DESKTOP.md) com autorização separada e NLA. O RDP pode abrir sessão distinta do console. Não o habilite junto no primeiro teste.

## 7. Gemini opcional

Em um projeto do [Google AI Studio](https://aistudio.google.com/apikey) sem faturamento, verifique [cota e elegibilidade gratuitas](https://ai.google.dev/gemini-api/docs/pricing) do modelo configurado, gemini-3.5-flash-lite. Se não disponível, mantenha comandos locais. Não habilite cobrança para resolver um erro de cota.

No Android abra **Configurações → Inteligência artificial → Gemini principal → Sua chave da API**. Insira a chave apenas nesse campo e selecione **Aplicar provedor**. Desative o compartilhamento de histórico e memórias para o ensaio. Use **Testar conexão com Gemini**. Esse teste não chama ferramentas nem verifica o PC. Nunca dite senha, convite, código MFA ou PIN. Mantenha a escuta por voz desativada durante a autenticação remota.

Após uma OTA que inclua as ferramentas Desktop, teste “Meu computador já ligou?” e “Quanto de RAM meu computador está usando?”. Compare com o painel. Em seguida solicite uma ação que exija confirmação e **recuse-a**. Confira que nada aconteceu. Para “Quero acessar meu computador”, o resultado esperado é a tela de seleção do cliente, sem login automático.

## 8. Ficha de aceite físico

Faça os ensaios com acompanhamento local. Registre horário, resultado e versão, sem fotos de credenciais. Todos os itens abaixo estão pendentes.

- [ ] Com o PC ligado, valide o par JARVIS e abra o RustDesk pela VPN. Confira que outro dispositivo não autorizado é recusado.
- [ ] Desligue o Wi-Fi do celular. Confirme 5G, mantenha o Tailscale ativo e repita. Depois repita em 4G. Não use o próprio celular como roteador do PC.
- [ ] Bloqueie o Windows. Reconecte pelo cliente e confirme a tela de login. Autentique-se manualmente. Encerre a conexão e confira o indicador no cliente.
- [ ] Após salvar o trabalho, reinicie normalmente o PC. Não faça login no console. Aguarde rede, Tailscale, JarvisDesktop e RustDesk. Confirme pelo celular o estado JARVIS, depois a tela do Windows no RustDesk e a autenticação normal. Anote os tempos de cada etapa.
- [ ] Para partida a frio, valide antes que o PC possa inicializar após retorno da alimentação e que a rede esteja disponível antes do login. Use somente um estado inicial seguro, com desligamento normal confirmado presencialmente e tomada já desligada. Se a tomada estiver ligada, não corte energia para forçar o teste. Acione ligarComputador apenas após conferir o alvo e confirmar. Compare a leitura da tomada com a partida física. Se houver PIN pré-boot do BitLocker ou solicitação de firmware, pare e use acesso local.
- [ ] Confirme que as ações interativas JARVIS são recusadas sem painel ou sessão desbloqueada. Após login, abra o painel. Teste um aplicativo permitido e um negado quando houver APK oficial compatível.
- [ ] Revogue um par de teste, confirme a recusa no JARVIS e encerre a sessão do cliente. Remova separadamente o dispositivo do Tailscale, da política, do firewall e da lista do RustDesk. Teste a recusa do provedor. Refaça o pareamento autorizado antes de depender do acesso fora de casa.

Se o teste JARVIS funcionar mas a tela não abrir, investigue o serviço e a porta do provedor. Se a tela funcionar mas o JARVIS estiver offline, confira a porta 48321, o cadastro e a validade do vínculo. Se ambos falharem antes do login, verifique localmente energia, suspensão, rede, VPN e estado dos serviços. Nunca interprete timeout como prova de PC desligado.
