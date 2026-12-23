# JARVIS Desktop

A versão 1.3.0 acrescenta o [Desktop Control](DESKTOP_CONTROL.md). O painel WPF tem alvo Windows SDK 19041 e piso declarado 17763 para integração com mídia. Os demais projetos mantêm o alvo net10.0-windows.

A solução C# em `desktop/` usa .NET 10 LTS e WPF. O WPF é gratuito, tem controles nativos para teclado e automação de acessibilidade e dispensa um navegador incorporado. O painel usa o fundo #08090C e o ciano #64E9FF de JarvisTheme.kt. Não há dependência de Android, VPS ou API paga.

| Projeto Jarvis.Desktop | Responsabilidade |
| --- | --- |
| Core | Calcula CPU entre amostras de GetSystemTimes, descontando o tempo ocioso. Lê RAM física e espaço livre nas unidades fixas. |
| Service | Executa como LocalService na sessão 0. Inicia pelo SCM em modo automático. Publica métricas, nome, versão NT e tempo desde a inicialização. |
| Protocol | Define o retrato JSON, os dois pedidos válidos e a consulta ao Service Control Manager. |
| SessionAgent | Processo curto iniciado pelo painel sob o mesmo token. Usa WTSInfoEx na própria sessão x64 e devolve o estado pela saída redirecionada. Recusa sessão 0 e execução não interativa. |
| UI | Sete telas em pt-BR, consultas periódicas e ações com confirmação. Intervalo mantido até fechar. |
| Tests | Executável de testes com falha por código de saída. |
| Installer | Empacota os três processos e o runtime. Instala e remove sob autorização administrativa. |

## Limites de confiança

O pipe local `JarvisDesktop.Status.v1` tem uma instância, tempo limite por cliente e ACL que nega logons de rede. A conta do serviço controla o pipe. Usuários interativos podem consultar e revogar, inclusive em uma sessão RDP autenticada. A autorização vale para a conta interativa, sem distinguir processos dessa conta. A interface usa identificação sem delegação e confere o PID do servidor com o serviço em execução antes de enviar qualquer pedido.

Um byte seleciona consulta (1), revogação global (2) ou convite (3). A resposta é uma linha JSON. O convite exige o console físico ativo. O serviço verifica a sessão do cliente e o desbloqueio via WTS ou notificação do SCM. O painel solicita confirmação. O serviço não interage com a área de trabalho.

## Canal privado

O [guia de configuração](TAILSCALE.md) descreve a política da tailnet e o firewall. O serviço só escuta na interface Tailscale configurada, TCP 48321, com convite ou vínculo válido. Confere o IP de origem na lista administrativa. O TLS 1.2 ou 1.3 usa RSA 3072 persistente e não exportável no Windows CNG. O código inclui 128 bits do SHA-256 da chave pública SPKI e um segredo aleatório de 96 bits. O Android valida o prefixo antes de enviar o segredo e fixa a impressão completa após parear.

Cada conexão recebe um desafio aleatório de 32 bytes em Base64 e aceita uma requisição JSON com tamanho de quatro bytes em ordem de rede, limitada a 150.000 bytes. A assinatura ECDSA P-256 com SHA-256 cobre versão, desafio, operação, chave pública e código. O serviço aceita `pair`, `status`, `revoke` e `tool`. Em `tool`, o campo assinado `Code` combina um UUID de solicitação e uma ação da lista fechada. `Result` e `Done` informam o resultado sem inventário de pares. O prazo é de 32 segundos por conexão após o aceite. A autorização associa IP e chave pública por 90 dias no perfil de LocalService. Uma instalação nova invalida os vínculos anteriores.

O módulo Android `:engines:desktop` mantém as chaves privadas no Android Keystore e metadados públicos no Room. O monitor consulta os computadores com a tela ativa, em intervalos de 10 a 60 segundos. A conexão tem limite de quatro segundos e a leitura de seis segundos para ações clássicas ou 35 segundos para o Desktop Control. Pareamento e revogação exigem ação explícita e não são repetidos automaticamente.

O pedido local 4 permite ao painel do proprietário retirar uma ação pendente uma única vez e devolver um byte de resultado clássico ou marcador 254, comprimento Int32 little-endian e resultado UTF-8 limitado a 240.000 bytes. O pedido 5 identifica o celular a revogar por 16 caracteres hexadecimais e exige o console da conta vinculada. O serviço verifica a conta que pareou o celular e o console desbloqueado. O painel valida novamente a sessão pelo SessionAgent. O serviço guarda os 128 últimos IDs das ações interativas por chave e limita repetições clássicas com efeito por dez segundos em memória. Para os verbos novos o intervalo mínimo por aparelho e verbo é de 50 ms, exceto blocos sequenciais. O log de eventos registra identificador do aparelho, operação e desfecho, sem conteúdo dos resultados. Uma falha após entrega deixa o efeito incerto.

O histórico consulta os 25 eventos mais recentes de JarvisDesktop, incluindo início, parada e revogação. A retenção depende do Windows. Consultas periódicas de métricas não geram eventos. A auditoria não é imutável perante administradores locais.
