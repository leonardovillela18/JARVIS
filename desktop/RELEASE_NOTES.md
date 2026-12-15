# JARVIS Desktop 1.2.1

- Corrige gravação do bloqueio IPv6 no firewall e verifica o escopo das regras antes de remover a barreira temporária.
- Diferencia indisponibilidade de rede e recusa de autorização presencial. Adiciona diagnóstico ao histórico.

## 1.2.0

- Assistente Configurar acesso para instalação, Tailscale, pareamento, diagnóstico e bloqueio de conexões.
- Listas separadas para o JARVIS, o RustDesk padrão e o RDP. Ações administrativas exigem UAC e confirmação local. O assistente não ativa acesso permanente.
- Verificação de política privada antes de liberar a abertura do cliente remoto no Android. RDP exige autenticação em nível de rede e porta padrão.
- Consulta de versão com assinatura operacional e chave pública independente de recuperação. O instalador ainda não tem Authenticode.

O acesso pelo celular antes do login e a recuperação após falha real do serviço exigem validação física. Não desative proteções do Windows.