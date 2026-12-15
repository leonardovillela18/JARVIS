# Acesso remoto ao PC

**Estado em 14/12/2026. O ciclo de partida a frio e login por 5G aguarda teste físico.** A primeira versão usa clientes independentes. O JARVIS abre o diagnóstico no Android. A tela, os controles e as credenciais ficam no cliente escolhido.

## Escolha do provedor

| Necessidade | RustDesk | Windows RDP |
| --- | --- | --- |
| Visualizar o console físico | Opção preferida. Verificar o serviço instalado e a tela de login na máquina real. | Pode bloquear o console ou abrir outra sessão. |
| Windows Home como destino | Avaliar o instalador oficial do RustDesk | Incompatível |
| Entrada no Android | Abrir cliente e digitar o IPv4 privado | URI documentada com IPv4 privado, se o cliente a reconhecer |
| Porta TCP padrão do destino | 21118 | 3389 |
| Indicação e encerramento da sessão | Barra da sessão RustDesk | Controles da conexão Microsoft |

O Android verifica o pareamento por chave, a identidade TLS do JARVIS Desktop e os dados de diagnóstico do Windows. Ele consulta novamente antes de abrir o cliente. Uma VPN ativa isoladamente não identifica a rede. A porta em escuta não comprova passagem pelo firewall ou identidade do processo. A conexão TCP observada corresponde ao IP do celular e à porta do PC. Não confirma login, não inclui outros clientes e pode deixar de aparecer após mudanças de transporte. O indicador definitivo de sessão e o comando de desconexão ficam no cliente. O JARVIS não grava imagens, teclas, tokens ou senhas do provedor.

## Preparação com o proprietário presente

1. Instale as duas versões atuais e siga [instalação](DESKTOP_SETUP.md) e [pareamento](TAILSCALE.md). Confira o IPv4 Tailscale do PC e de cada dispositivo autorizado. Use MFA na conta e confira a validade dos nós. Mantenha acesso local de recuperação.
2. Antes de habilitar o provedor, restrinja a política da tailnet e o Firewall do Windows. Para cada origem autorizada, permita somente o IPv4 do PC na interface Tailscale e as portas necessárias. No celular, mantenha TCP 48321 para o diagnóstico. Para outro Windows basta a porta do provedor. Exemplo de grant para o celular com RustDesk, com IPs fictícios:

```json
{ "src": ["100.70.10.20"], "dst": ["100.70.10.30"], "ip": ["tcp:48321", "tcp:21118"] }
```

   Adapte a [política de grants](https://tailscale.com/docs/reference/syntax/grants) sem apagar outras regras da rede. As permissões são cumulativas. Revise permissões amplas existentes. Para RDP escolha TCP 3389 no lugar de 21118. O script Configure-PrivateNetwork trata exclusivamente de 48321. No firewall avançado confira regras criadas pelo instalador ou pelo Windows, limite o escopo local ao IPv4 Tailscale e o remoto aos IPs dos clientes autorizados. Não publique portas no roteador. Teste a recusa por LAN e por um nó sem permissão.
3. **Sem consentimento explícito, limite o teste ao acesso acompanhado.** A autorização de pareamento não autoriza acesso não supervisionado. Instalar um serviço persistente, habilitar o RDP, configurar uma senha permanente ou habilitar a VPN sem login requer uma decisão consciente do proprietário. O JARVIS não faz essas alterações.

### RustDesk independente

- Obtenha o [cliente oficial](https://github.com/rustdesk/rustdesk/releases) para cada plataforma. Confira origem e assinatura antes de instalar. No PC de destino, em Segurança, habilite acesso direto por IP e confira 21118. Use a lista de IPs permitidos para restringir aos IPv4 Tailscale dos controladores. Verifique as [opções oficiais de segurança](https://rustdesk.com/docs/en/self-host/client-configuration/advanced-settings/).
- Exija autenticação por senha no RustDesk. Para teste acompanhado use uma senha temporária. Não aceite autorização por mero clique. Dê somente as permissões de tela, teclado e mouse necessárias. Desative transferência de arquivos, sincronização de área de transferência, túneis e configuração remota se dispensáveis.
- Use somente o IP Tailscale conferido. Acesso direto não desativa por si só servidores públicos de identificação ou relay do cliente. O firewall de entrada não controla todas as conexões de saída. Verifique a configuração da versão instalada, restrinja caminhos alternativos e teste que um cliente fora da tailnet não consegue entrar por ID. Se não puder garantir esse isolamento, mantenha acesso não supervisionado desativado.
- **Somente com consentimento**, instale o serviço pelo fluxo oficial do [RustDesk para Windows](https://rustdesk.com/docs/en/client/windows/). Se necessário, configure manualmente uma senha permanente forte e exclusiva no provedor. Não salve a senha do Windows. Autorize separadamente o [modo sem login do Tailscale](https://tailscale.com/docs/how-to/run-unattended). Verifique o estado dos dois serviços depois de reiniciar sem login local. Se o serviço não apresentar a tela segura, interrompa o teste e use acesso local.
- O cliente portátil pode depender de uma sessão aberta. Uma porta em escuta agora não garante retorno após reinicialização.

### RDP opcional

O [Windows Pro, Enterprise, Education e Server](https://learn.microsoft.com/windows-server/remote/remote-desktop-services/remotepc/remote-desktop-allow-access) pode hospedar RDP. No PC autorizado, abra Configurações → Sistema → Área de Trabalho Remota. Somente após consentimento, habilite, mantenha a autenticação em nível de rede (NLA), limite usuários e revise o firewall. Preserve os avisos de certificado. Confira a identidade por um canal confiável antes de prosseguir. NLA pode solicitar as credenciais antes de exibir a área de trabalho. Para uso anterior ao login também é necessária a VPN autorizada sem sessão iniciada.

## Pelo celular em 4G ou 5G

1. Desative o Wi-Fi, confirme os dados móveis e conecte o Tailscale. Deixe o JARVIS e o cliente remoto incluídos na VPN.
2. No JARVIS, entre em Computadores e toque em **Acesso remoto ao PC** no cartão do destino. Também pode pedir “Quero acessar meu computador” e confirmar. Confira o identificador, o IP, o serviço e a porta. O diagnóstico tenta novamente a cada 20 segundos se o PC estiver offline ou a porta ainda não estiver em escuta. Use Verificar novamente após corrigir VPN, versão ou pareamento.
3. Selecione RustDesk ou Windows RDP e toque em Conectar. Em [RustDesk Android](https://rustdesk.com/docs/en/client/android/), informe o IPv4 mostrado no JARVIS no campo de destino e confira a conexão direta. A abertura do aplicativo não seleciona o PC automaticamente. No cliente Microsoft compatível, confira o destino indicado pela [URI RDP](https://learn.microsoft.com/windows-server/remote/remote-desktop-services/remote-desktop-uri). Se o cliente não tratar a URI, abra-o manualmente e adicione o PC pelo IP.
4. Autentique-se diretamente no provedor e no Windows conforme solicitado. Use os controles de toque ou mouse e o teclado do cliente. Ajuste escala, qualidade e resolução no menu da sessão quando disponíveis. Para reduzir consumo móvel, comece com qualidade menor. Ao terminar, bloqueie ou saia do Windows e desconecte no cliente. Fechar o JARVIS não encerra a conexão.
5. Após reiniciar o PC, aguarde o diagnóstico e toque em Conectar de novo. A retomada é manual com nova autenticação. O JARVIS não reutiliza credenciais.

## Por outro Windows

Conecte o segundo PC ao Tailscale. Autorize seu IPv4 individualmente na política, firewall e lista do RustDesk. Confira o endereço privado do destino. No cliente RustDesk para Windows, digite o IPv4 do destino, conecte e autentique-se. Para RDP abra **Conexão de Área de Trabalho Remota** do Windows, informe o endereço privado, configure Exibição e Experiência e conecte sem salvar credenciais. Use a barra da sessão para desconectar. O segundo PC não precisa de chave do Android.

## Encerramento e revogação

Desconecte no provedor, verifique a sessão no PC e bloqueie ou encerre a conta. Revogue o vínculo em Computadores ou no painel Desktop. Para um dispositivo perdido, [remova o nó no Tailscale](https://tailscale.com/docs/features/access-control/device-management/how-to/remove), remova autorizações de rede, firewall e lista do RustDesk, revogue acessos no provedor e troque segredos que possam ter sido expostos. Desative o serviço remoto se dispensável. Confirme a recusa em nova tentativa. Revogar uma chave JARVIS não interrompe uma sessão externa.

## Roteiro de validação física pendente

Faça o primeiro ensaio com alguém de confiança junto ao PC. Registre hora, versão, provedor e resultado por etapa. Não registre credenciais, imagens da sessão ou códigos.

| Etapa | Evidência exigida |
| --- | --- |
| 1. PC desligado | Confirmar fisicamente o desligamento normal. Offline não prova ausência de energia. |
| 2. Tomada | Acionar ligarComputador com confirmação e ler o estado real. Se já estiver ligada, parar e conferir localmente. Nunca desligar a tomada para simular um boot. |
| 3. BIOS/UEFI | Verificar presencialmente o comportamento de retorno de energia configurado pelo proprietário. |
| 4. Login | Confirmar chegada à tela do Windows sem login automático. Se houver PIN BitLocker pré-boot, é necessária intervenção local. |
| 5. Serviços | Sem entrar localmente, conferir VPN, identidade JARVIS, serviço escolhido e porta. |
| 6. 5G | Com Wi-Fi desligado confirmar rede móvel, destino privado, autenticação do provedor e imagem. Repetir em 4G. |
| 7. Windows | Entrar normalmente, testar cursor, teclado, qualidade, indicador e desconexão. Repetir após reinício, revogar o cliente e comprovar a recusa. |

## Licença e possível visualização integrada

A [licença do repositório RustDesk](https://github.com/rustdesk/rustdesk/blob/master/LICENCE) é AGPL-3.0. A seção 5 distingue agregação de obra combinada. As seções 4 a 6 tratam da distribuição, avisos e fornecimento de fonte correspondente. A seção 13 exige que versões modificadas que admitam interação remota ofereçam aos usuários remotos acesso ao código-fonte correspondente. Um repositório privado não dispensa essas obrigações. Uma combinação sujeita ao copyleft poderia exigir licenciar e disponibilizar também código combinado aos destinatários, em conflito com o objetivo de mantê-lo fechado.

Esta versão não redistribui executáveis, bibliotecas, recursos ou código do RustDesk. Usa o [lançador padrão do Android](https://developer.android.com/reference/android/content/pm/PackageManager#getLaunchIntentForPackage(java.lang.String)) com o [identificador publicado](https://github.com/rustdesk/rustdesk/blob/master/flutter/android/app/build.gradle). Os [exemplos de URI do projeto](https://github.com/rustdesk/rustdesk/issues/616) descrevem conexões por ID. Não confirmam que substituir o ID pelo IPv4 Tailscale assegura acesso direto no Android. Por isso o proprietário informa o IP manualmente. Não foi estabelecido um contrato público de integração que forneça quadros, controle de entrada e ciclo de sessão dentro do Compose. Não há ponte para funções internas do cliente.

Para estudar uma visualização embutida, avaliar uma API pública com licença compatível e um protótipo isolado de renderização, latência, teclado, interrupção segura e ciclo de vida. Antes de vincular código nativo ou adaptar o cliente, revisar juridicamente a versão, o grau de acoplamento, as dependências e as obrigações de fonte. Nenhum componente pago ou proprietário foi incorporado.
