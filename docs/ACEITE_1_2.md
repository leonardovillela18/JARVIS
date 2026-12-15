# Configuração e aceite do JARVIS Desktop 1.2

## Preparar no console local

1. Faça o [backup de recuperação](RECUPERACAO_DESKTOP.md) antes de trocar ou formatar o PC. Em instalação nova, confira a assinatura do manifesto e o hash conforme [distribuição](DESKTOP_RELEASES.md). O pacote inclui o runtime. Execute o instalador verificado com `--install` e confira o UAC. A assinatura do manifesto não é Authenticode. Não desative SmartScreen.
2. Abra JARVIS Desktop → Configurar acesso. Confira JarvisDesktop ativo e automático em services.msc. No Android, atualize pelo canal oficial mantendo os dados. Selecione Gemini nas configurações de IA com sua própria credencial. Não inclua senhas em pedidos.
3. Use Instalar Tailscale no Windows e instale o cliente oficial no celular. Entre na mesma rede pessoal com MFA. Em Revisar dispositivos autorizados confira a identidade de cada aparelho. Restrinja as permissões da rede a origens aprovadas e ao PC destino nas portas abaixo. Remova permissões gerais sobrepostas. Não redirecione portas no roteador.
4. Informe no assistente apenas os IPv4 Tailscale dos celulares, separados por vírgula. Escolha Restringir JARVIS aos celulares indicados (TCP 48321). Confira o UAC e a confirmação. Cada aplicação substitui a lista completa daquele canal. Se um endereço mudar, revise as regras.
5. No PC desbloqueado use Abrir pareamento presencial → Autorizar novo celular. Em Mais → Computadores no Android informe o IPv4 Tailscale **do PC** e o código temporário (dois minutos). Confira o vínculo e consulte o estado. Não compartilhe o código.

## Escolher um provedor

Restrinja primeiro o canal aos IPv4 dos clientes aprovados. Confira o resultado e teste a recusa dos demais antes de autorizar acesso permanente.

- **Windows 11 Pro**. Use Restringir RDP (TCP 3389), abra as configurações da Área de Trabalho Remota, mantenha NLA e autorize apenas a conta necessária. Se decidir habilitar o recurso, revise as regras após a ativação. No Android use o cliente oficial Microsoft ou em outro Windows abra mstsc. Informe o IP Tailscale do PC e autentique-se sem salvar a senha. O console local pode ficar bloqueado.
- **RustDesk**. Para controlar a sessão visual existente, use Restringir RustDesk padrão (TCP 21118). Instale o cliente independente oficial no caminho padrão em Arquivos de Programas. Verifique o caminho do serviço. Use IP direto, a mesma lista de IPs e senha obrigatória. Prefira aprovação presencial. As regras do executável padrão restringem também saídas, inclusive relays e atualizações. Verifique atualizações manualmente. Outras cópias não estão cobertas. No celular ou em outro PC abra o cliente e informe o IP Tailscale. Autentique-se normalmente no Windows.
- No Android, abra Acesso remoto ao PC, selecione o PC e o provedor, atualize o diagnóstico e conecte. A sessão e seu encerramento ficam no cliente externo. Uma porta disponível não comprova autenticação.
- Somente com consentimento específico do proprietário para uso sem supervisão, configure Run unattended no Tailscale e o serviço oficial do provedor antes do login. Mantenha UAC, firewall, senha e BitLocker. Um PIN de pré-inicialização pode exigir presença física.
- Para revogar, encerre a sessão, bloqueie o canal no assistente, revogue o vínculo JARVIS e remova o aparelho do Tailscale e do provedor. Troque segredos compartilhados e reaplique somente os IPs restantes. Repita o teste negativo.

## Evidências a coletar

Todos os casos abaixo estão pendentes. Registre data, versões, rede, resultado esperado e observado sem credenciais. Use uma conta e arquivos de teste.

| Caso | Critério |
|---|---|
| Wi-Fi e depois 4G e 5G com Wi-Fi desligado | Estado e RAM conferem com o PC. Cliente autorizado mostra tela, mouse e teclado funcionam, sessão pode ser encerrada. |
| Isolamento | Outro dispositivo na rede privada e outro na LAN não conectam. Verificar também tentativa por ID público RustDesk e após revogação. |
| Gemini | Consultar RAM, abrir aplicativo autorizado e recusar outro. Cancelar desligamento e confirmar que nada aconteceu. |
| Bloqueio e reinício | Salvar trabalho. Bloquear e repetir após reinício antes do login local. Confirmar diagnóstico, recusa de ações de sessão indisponíveis e login remoto normal. |
| Tomada | Após desligamento normal comprovado, testar energização com partida ao retorno da energia configurada na BIOS. Aguardar Windows e serviços, conectar via 5G e autenticar. Nunca cortar energia de PC ligado ou com estado incerto. |
| Desligamento | Confirmar no celular e observar desligamento normal no PC. |
| Atualização em VM | Com snapshot e duas versões assinadas, testar recusa, adulteração, interrupção e restauração. Conferir serviço, pares e configurações. |
| Recuperação de chave | Restaurar cópia criptografada em outro Windows confiável e conferir assinatura conforme o guia. |
