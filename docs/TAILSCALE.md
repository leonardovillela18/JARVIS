# JARVIS Mobile e Desktop pela rede Tailscale

Use o [plano Personal para uso pessoal](https://tailscale.com/pricing). O PC precisa estar ligado, com internet e fora da suspensão. O acesso inicial permite consultar nome, tempo ligado e autorizações, testar conexão e revogar o próprio celular. O canal de ferramentas usa a porta privada 48321. O [acesso à tela](REMOTE_DESKTOP.md) exige configuração separada do provedor.

## 1. Conectar o Windows e o Galaxy

1. Siga a [instalação oficial para Windows](https://tailscale.com/docs/install/windows). Entre na sua conta pelo ícone do Tailscale na bandeja. Use autenticação multifator na conta.
2. Somente após o proprietário consentir explicitamente com a VPN sem sessão iniciada, no ícone da bandeja, abra **Preferences → Run unattended** e confirme a elevação. Confira a marca de seleção conforme o [guia oficial](https://tailscale.com/docs/how-to/run-unattended). Esse modo mantém a VPN depois de sair da conta do Windows. A autorização do nó Tailscale ainda pode expirar. Confira a validade no console administrativo antes de viajar.
3. No Galaxy A34 5G, instale o [Tailscale para Android](https://tailscale.com/docs/install/android) pela Play Store. Entre na mesma rede privada, permita a VPN e conecte. Não exclua o JARVIS da VPN. Outra VPN ativa pode impedir a conexão.
4. Confira nomes e endereços IPv4 dos dois aparelhos no Tailscale. No PowerShell do PC, execute `tailscale status` e `tailscale ip -4`. Use os endereços da rede privada 100.64.0.0/10. Não use o IP da operadora, o endereço do roteador ou um nome DNS. Não ative Funnel, encaminhamento de portas ou uma regra para todas as interfaces.

## 2. Limitar a rede

No console administrativo do Tailscale, em **Access controls**, revise a política conforme a [sintaxe de grants](https://tailscale.com/docs/reference/syntax/grants). Exemplo com celular 100.70.10.20 e PC 100.70.10.30. Substitua pelos IPs reais.

```json
{
  "grants": [
    { "src": ["100.70.10.20"], "dst": ["100.70.10.30"], "ip": ["tcp:48321"] }
  ]
}
```

Integre a regra à política existente. As permissões são cumulativas. Revise regras amplas que já autorizem outros nós, inclusive a permissão inicial entre todos, preservando os demais acessos necessários. Confira no editor que o Galaxy tem acesso e que outro nó não tem. Para mais celulares, adicione seus IPs explicitamente.

Instale o [JARVIS Desktop](DESKTOP_SETUP.md). Abra o PowerShell **como administrador** na raiz do projeto. Confira o endereço do Galaxy e execute com o IP do celular.

```powershell
.\desktop\Configure-PrivateNetwork.ps1 -Phones '100.70.10.20'
Get-NetFirewallRule -Name JarvisDesktop-Tailscale-v1 | Get-NetFirewallAddressFilter
```

O script exige o cliente padrão em Arquivos de Programas, um nó conectado e o adaptador chamado Tailscale. Confere os pares conhecidos e limita a regra ao serviço, executável, interface, IP local, celulares e TCP 48321. Não libera o roteador. O Windows Firewall deve permanecer ativo. O script substitui a lista inteira. Para dois celulares use `-Phones '100.70.10.20','100.70.10.21'`. Se os endereços privados mudarem, revise a política e reaplique o script. Não é necessário IP público fixo.

## 3. Parear presencialmente

1. Abra o painel no console físico desbloqueado do Windows. Confira o IPv4 em **Acesso remoto**. Se a sessão não for reconhecida após instalar, use Win+L e desbloqueie localmente. O serviço pode precisar receber o evento de desbloqueio.
2. No Galaxy, abra **Mais → Computadores** ou a barra lateral em tela ampla. Informe o IPv4 Tailscale **do PC**. Uma VPN detectada indica que o Android tem um túnel ativo. A prova da conexão com o PC é uma resposta autenticada.
3. No PC, selecione **Autorizar novo celular** e confirme. Digite no Galaxy o código completo, incluindo o hífen, e toque em **Adicionar computador**. Não compartilhe o código. Vale por dois minutos, uma utilização e até cinco tentativas. Outro convite substitui o anterior.
4. Compare o nome do computador, o IP e o identificador em **Dispositivos autorizados**. Se a resposta for perdida após o envio, confira a lista no PC. Um novo pareamento do mesmo IP substitui a credencial anterior. A autorização vale 90 dias. Para renovar, remova o vínculo antigo e autorize presencialmente outra vez.

O APK debug é para teste. Não o instale sobre uma versão com outra assinatura nem desinstale o app com dados pessoais para contornar conflito de assinatura. Para o Galaxy com a versão permanente, use uma atualização assinada pelo pipeline habitual após revisão.

## 4. Validar em dados móveis

| Ensaio | Resultado esperado |
| --- | --- |
| Em Wi-Fi, tocar em Testar conexão | Nome do PC, estado online, tempo ligado e lista com validade. |
| Desligar Wi-Fi no Galaxy, confirmar 4G ou 5G com VPN ligada e repetir | Mesmo PC autenticado, sem alterar endereço. |
| Alternar entre dados móveis e outro Wi-Fi | Recuperação automática com a tela aberta ou pelo teste manual. |
| Desligar Tailscale no Galaxy e repetir | Aviso de VPN ou indisponibilidade. Não deve aparecer uma nova consulta bem-sucedida. |
| Parar o serviço, testar e reiniciar | Offline, depois recuperação. |
| Reiniciar o PC e parar na tela de login, sem entrar | Validar se o vínculo existente responde após a rede e os serviços iniciarem. Nenhum pareamento novo pode ser feito nessa tela. |
| Consultar `Get-NetTCPConnection -LocalPort 48321 -State Listen` com vínculo ativo | Apenas o IPv4 Tailscale do PC, sem 0.0.0.0, IPv6 genérico ou endereço LAN. |
| Tentar com outro nó sem permissão e pela LAN | Sem acesso. |
| Usar código errado, expirado ou repetido | Sem autorização. Gere outro código se a janela se fechar. |
| Revogar pelo Galaxy e repetir após novo pareamento, desta vez revogando pelo PC | Chaves anteriores sem acesso inclusive após reiniciar. Verificar Histórico. |

Registre versões, horários e resultados, sem guardar códigos. **Desvincular** apaga a chave no celular sem contatar o computador. **Revogar acesso** no Galaxy pede a invalidação ao serviço antes de apagar a chave. Se a confirmação falhar, confira o PC. No Desktop, **Revogar acesso remoto** invalida todos os vínculos e convites. Em caso de perda do Galaxy, revogue também o nó no Tailscale.

Antes de desinstalar ou para desativar a rede, revogue no painel e execute como administrador `.\desktop\Configure-PrivateNetwork.ps1 -Disable`. Isso remove a regra específica e desativa a configuração do listener. Para retirar um aparelho da lista do firewall, reaplique o script com os demais IPs. O serviço local continua disponível.
