# JARVIS Desktop 1.3.1

Revisão privada 05.5. Proteção adicional dos caminhos de documentos durante cópia, movimentação e transferência. Diagnóstico de versão no canal pareado.

## 1.3.0

Revisão local do Desktop Control. O novo painel permite autorizar recursos por celular, cadastrar programas, jogos, pastas e projetos e limitar transferências.

- Consultas de desempenho, janelas, áudio e ações de sessão.
- Transferências em blocos e captura pontual com aprovação local.
- Comandos antigos mantidos. Para as novas ações, atualize também o Android e mantenha o painel aberto com a sessão desbloqueada.
- Confira os limites de segurança em docs/DESKTOP_CONTROL.md antes de ativar em equipamento de uso diário.

# JARVIS Desktop 1.2.1

- Corrige gravação do bloqueio IPv6 no firewall e verifica o escopo das regras antes de remover a barreira temporária.
- Diferencia indisponibilidade de rede e recusa de autorização presencial. Adiciona diagnóstico ao histórico.

## 1.2.0

- Assistente Configurar acesso para instalação, Tailscale, pareamento, diagnóstico e bloqueio de conexões.
- Listas separadas para o JARVIS, o RustDesk padrão e o RDP. Ações administrativas exigem UAC e confirmação local. O assistente não ativa acesso permanente.
- Verificação de política privada antes de liberar a abertura do cliente remoto no Android. RDP exige autenticação em nível de rede e porta padrão.
- Consulta de versão com assinatura operacional e chave pública independente de recuperação. O instalador ainda não tem Authenticode.

O acesso pelo celular antes do login e a recuperação após falha real do serviço exigem validação física. Não desative proteções do Windows.