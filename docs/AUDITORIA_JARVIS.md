# Auditoria do JARVIS Mobile e Desktop • 14/12/2026

> Retrato anterior às correções de segurança, ao assistente 1.2.0 e à nova OTA. Para instalar e verificar as mudanças use [o roteiro atual](ACEITE_1_2.md).

**O candidato está pronto para teste acompanhado. Acesso antes do login por 4G/5G ainda não homologado.** O [roteiro neste PC](INSTALACAO_PC.md) começa pela versão Android que já existe. Mantenha uma pessoa junto ao computador até concluir a validação e os testes de recusa de acesso.

## Identidade das versões

| Componente | Evidência | Decisão |
| --- | --- | --- |
| Android público 0.1.1017, código 1017 | Última release jarvis-1017, pacote br.com.jarvis, certificado SHA-256 `d80daa31e67d435f8f6191500ffab2d024f01143641e9510b50bb8b50ab8218e`. Tag no commit 9098b08. APK baixado e verificado com apksigner, aapt, tamanho e digest do manifesto. | Tem Computadores, pair, status e revoke. Não inclui RemoteActivity nem as 14 ferramentas Desktop. Usar RustDesk diretamente. |
| Android local debug 0.1.0, código 1 | Mesmo pacote, certificado SHA-256 `28426e5eefdd4140e75e7b8be0bc83009a135977dff642afcb671a3dc605a732`, repositório OTA vazio. A tela remota está no manifesto. | Não substitui o APK oficial. Não desinstalar o oficial para testar. Para teste isolado, usar outro aparelho sem dados reais. |
| Desktop 1.1.0 win-x64 | Instalador de 138167479 bytes, manifesto com assinatura destacada, notas e checksum em desktop/out/review-1.1.0. A cópia em out/setup tem o mesmo hash. | Candidato local verificado. Sem Authenticode ou release Windows pública. |
| PC desta revisão | Windows 11 Pro x64, UAC e três perfis do firewall habilitados. Sem JarvisDesktop, RustDesk ou Tailscale registrados. RDP desativado. Sem escuta TCP observada em 48321, 21118 ou 3389. Nenhum dispositivo em adb devices. | Uma observação local de portas não mede exposição externa. Não houve instalação, alteração de rede, controle de energia ou autenticação remota. |

A versão do celular pessoal é desconhecida. A identificação acima descreve arquivos examinados. O estado do Git inclui código local fora do commit. A versão do executável e o SHA do commit base, isoladamente, não permitem reproduzir o pacote.

## Matriz funcional

“Implementada” indica código operacional identificado. “Parcialmente implementada” indica um limite técnico, dependência externa ou ausência no APK publicado. “Simulada” descreve a evidência de teste. “Pendente” exige implantação ou ensaio. “Validada fisicamente” exige o resultado observado no cenário real correspondente. Nenhuma cadeia de acesso remoto atingiu essa última classificação.

| Função | Classificação | Evidência e limite |
| --- | --- | --- |
| Interface Desktop | Implementada | WPF em Jarvis.Desktop.UI/Program.cs, painel, hardware, dispositivos, histórico, segurança, configurações. Sem ensaio visual da instalação. |
| Serviço antes do login | Implementada | Installer/Program.cs registra JarvisDesktop automático como LocalService. Service/Program.cs cria pipe e inicia o canal privado. Inicialização antes do login depende da rede e do vínculo, ainda sem ensaio de boot. |
| SessionAgent | Implementada | SessionAgent/Program.cs consulta WTS no contexto do usuário. A execução local retornou active. É uma consulta pontual. O painel aberto recebe e executa os pedidos interativos. Não há garantia de abertura do painel após login. |
| Pareamento Android ↔ PC | Implementada | SecureChannel.kt, RemoteAccess.cs e RemoteChannel.cs. Teste TLS local entre componentes de teste. Pareamento com aparelho real pendente. |
| Tailscale | Parcialmente implementada | PrivateNetwork.cs e Configure-PrivateNetwork.ps1 integram interface, IPs e firewall. Exige instalação e política externas. No Android, VPN ativa e pacote instalado não provam a identidade da VPN. |
| Comunicação em redes diferentes | Pendente | Existe transporte privado. Loopback local não exercita NAT, roteamento, 4G, 5G ou falha do provedor. |
| Gemini Function Calling | Implementada no código local | JarvisApplication.kt → ToolRegistry → AgentOrchestrator → HybridAIEngine/CloudProviders.kt. Declarações e respostas nativas. A release pública não contém as ferramentas do PC. |
| Conversação com o PC em teste | Simulada | DesktopToolsTest usa provedor e gateway de teste. Não houve chamada paga, nem chamada real ao Gemini. |
| Hardware | Implementada | Metrics.cs e DesktopActions.cs. Medições locais reais de CPU, RAM e discos nos testes, tempo ligado, arquitetura e processadores lógicos. Sem inventário completo de componentes. |
| Temperatura | Parcialmente implementada | Consulta ACPI via WMI condicionada a sensor e permissão. Uma zona térmica não identifica necessariamente CPU ou GPU. |
| Aplicativos | Implementada | Apenas VS Code instalado em Program Files e Bloco de Notas do Windows. Autorização individual da conta, confirmação no celular, console desbloqueado e painel aberto. Não há autorização genérica de arquivos. |
| Bloqueio | Implementada | LockWorkStation em sessão ativa. Não acionado nesta auditoria. |
| Desligamento e reinício | Implementada | Pedidos fixos ao Windows, sem forçar programas a fechar. A aceitação do pedido não comprova desligamento. Não acionados. |
| Tomada | Implementada | SmartHomeTools e AutomationEngine impedem desligar a entidade protegida. Ligar a tomada não comprova POST ou Windows iniciado. Validar mapeamento e ausência de aliases para o mesmo relé. |
| RustDesk e RDP | Parcialmente implementada | RemoteDesktopEngine.kt, RemoteActivity.kt e RemoteDiagnostics.cs. Em Android local, RustDesk abre pelo lançador e requer digitação do IP. RDP usa cliente externo compatível. Tela, mouse, teclado, término e indicador autenticado pertencem ao cliente. |
| Login remoto e reconexão | Pendente | Dependem de serviços oficiais, rede, credenciais e consentimento. O diagnóstico TCP não prova sessão. A reconexão é manual. Não há controle de BIOS ou BitLocker. |
| Atualizador Desktop | Implementada | DesktopUpdateEngine.cs, DesktopUpdater.cs, InstallSwap.cs e instalador. Consulta pública real sem candidato, manifesto verificado e recuperação simulada. Não houve substituição do serviço instalado. |
| OTA Android | Implementada e preservada no código | Workflow Android, scripts de publicação e engines/update sem alterações. Latest consultado, APK e assinatura verificados. Instalação OTA em aparelho pendente. |
| CI e distribuição Windows | Parcialmente implementada | Workflow local independente e Publicação assistida. Sem validação do runner hospedado ou envio ao destino. |

Os nomes dos arquivos Windows na tabela são relativos aos projetos Jarvis.Desktop.* na pasta desktop. Consulte também a [arquitetura Desktop](DESKTOP_ARCHITECTURE.md).

## Achados de segurança e decisões

1. **Prioridade alta, antes da primeira atualização Android com controle de PC.** ToolRegistry.cloudFunctions(true) inclui também definições com localOnly e privateTurn. O ramo Gemini procura chamadas pelo nome no catálogo completo. Há tratamento privado e confirmação em ferramentas específicas, mas a marca localOnly sozinha não restringe esse ramo. Rever a política de exposição, criar uma lista explícita por provedor e validar também no despacho. Testar que funções excluídas nunca executam, inclusive quando solicitadas pelo modelo. Não foram alteradas regras ou recompilados clientes nesta auditoria.
2. **Prioridade alta, antes do acesso não supervisionado.** O RustDesk é independente. Firewall em 48321 protege somente JARVIS. IP direto não garante que outros caminhos do cliente estejam desativados. Restringir as demais portas e provar recusa via LAN, nó não autorizado e ID externo. Não habilitar acesso permanente enquanto o isolamento não for comprovado. Uma segunda conta interativa local tem acesso ao pipe de consulta e revogação. O convite depende do console físico desbloqueado, sem lista administrativa de proprietários. Em PC multiusuário, restringir produtores de convite a SIDs autorizados antes de uso contínuo.
3. **Confirmações e privilégios.** DesktopTools.kt fixa o alvo antes da confirmação. ToolExecutor.kt valida nomes, tipos e esquema, primeiro plano e desbloqueio. O servidor aceita apenas os comandos enumerados em DesktopCommand.Valid. A UI usa destinos e argumentos fixos. Não foi encontrado campo para shell, PowerShell, CMD, caminho, script ou argumentos livres no canal Desktop. A assinatura comprova o dispositivo e o pedido. A aprovação humana está no cliente Android, sem prova criptográfica separada de presença no servidor. Não confiar em telefone comprometido ou painel executado como administrador.
4. **Identidade e repetição.** TLS 1.2/1.3, chave RSA CNG do serviço, prefixo de impressão de 128 bits no pareamento, impressão completa após vínculo, segredo de convite de 96 bits por dois minutos e cinco tentativas. Android Keystore P-256 assina desafio aleatório único e dados do pedido. A associação inclui IP, chave e validade de 90 dias. O orquestrador evita chamadas iguais no turno. O serviço guarda 128 IDs recentes por dispositivo para pedidos interativos e limita repetições da mesma ação por dez segundos em memória. Um novo pedido gera novo UUID. O limite temporal é perdido na reinicialização. Em timeout, verificar o efeito antes de repetir.
5. **Privacidade.** O Windows recebe autenticação no cliente remoto. Não há integração que leia credenciais de Winlogon para o Gemini. O fluxo de ferramentas usa identificadores opacos e resultados textuais. DesktopConnectionManager.request aceita texto limitado do servidor pareado. Isso não constitui filtro contra dados sensíveis de um servidor comprometido. Preferir respostas tipadas e formatadas no Android. MemoryPolicy.kt reconhece padrões, mas uma senha avulsa não é detectável com garantia. Nunca ditar ou inserir segredos no chat. Desativar histórico, memórias compartilhadas e captura de voz durante o login.
6. **Revogação e logs.** Revogar no Android remove o próprio acesso no serviço se confirmado. Desvincular só limpa o celular. O painel pode revogar todos. Para perda de aparelho, revogar também no Tailscale, no provedor e nas regras de origem. Encerrar a sessão em andamento. O log de eventos registra ações, identificadores e alguns dados da conta e rede. O histórico Android depende de opção local. Não são registros imutáveis.
7. **Privilégios e firmware.** Consultas são possíveis sem iniciar sessão quando a rede e o serviço já estiverem ativos. Ações interativas verificam a conta que pareou, o console e a sessão. Medidas de segurança pré-boot permanecem obrigatórias. Falta de resposta não autoriza cortar energia.

## Assinatura e continuidade

A ferramenta existente confirmou, com desafio aleatório, que a chave CNG Jarvis.Desktop.Release.v1 corresponde à chave pública incorporada. A política [CngExportPolicies.None](https://learn.microsoft.com/dotnet/api/System.Security.Cryptography.CngExportPolicies) impede exportar a chave privada. A chave existente foi preservada. A prova assinou apenas um desafio aleatório, sem emitir nova assinatura de release. A identidade TLS do serviço, as chaves Android de pareamento e a assinatura do APK são independentes.

| Situação | Procedimento |
| --- | --- |
| Troca planejada de PC | Manter a estação antiga acessível e assinar nela os pacotes revisados. Antes de desativá-la, distribuir uma versão de transição aprovada que introduza a nova confiança. Validar a próxima versão em outra máquina. |
| Formatação | Adiar até concluir a transição e confirmar recuperação. Copiar a chave pública, o Git ou o perfil não garante restaurar a chave privada. Planejar separadamente novo pareamento e revisão do firewall. |
| GitHub Actions | Runner compila, testa e produz pacote privado sem chave. Revisar SHA do commit, execução, artefato e notas. Transferir os arquivos exatos à estação confiável para assinatura. Nunca importar a chave no runner. |
| Perda da chave atual sem transição | Não existe recuperação criptográfica implementada. Suspender o canal, autenticar uma nova base por canal independente e fazer migração presencial revisada. O instalador atual não autentica uma cadeia sucessora por conta própria. |
| Comprometimento | Suspender publicação, bloquear credenciais de distribuição, avisar usuários e estabelecer confiança fora do canal comprometido. Não confiar apenas em uma nova chave anunciada pela chave suspeita. |

**Proposta gratuita para uma próxima versão, sujeita a autorização.** Separar a raiz de recuperação offline da chave operacional. Usar metadados de raiz versionados, com limiar de duas assinaturas entre três chaves independentes, conforme os princípios do [The Update Framework](https://theupdateframework.github.io/specification/latest/). Delegar a assinatura diária a uma chave CNG de estação confiável, revogável pela raiz. Proteger contra regressão de versão e metadados vencidos. Exigir as assinaturas da raiz anterior e da nova para rotação.

Criar somente as futuras chaves de recuperação em ambiente offline confiável. Se precisarem de portabilidade, guardar cada uma em [PKCS#8 criptografado](https://learn.microsoft.com/dotnet/api/system.security.cryptography.asymmetricalgorithm.exportencryptedpkcs8privatekey) com proteção forte, cópias em mídias separadas e frases secretas em custódia independente. Não guardar duas chaves e suas senhas no mesmo local. Ensaiar restauração sem rede com desafios de teste antes de confiar nas cópias. Não há mensalidade de assinatura. Exigem cuidado operacional e mídias disponíveis.

A versão 1.1.0 contém uma chave fixa. O plano exige alteração futura no painel, verificador e instalador. Para evitar que a transição assine a si mesma com chave incompatível, o pacote de transição deve continuar verificável pela chave atual nos dois lados. Só depois de a nova raiz ser aceita deve ser distribuído o pacote assinado pela sucessora. Manter o pacote de transição disponível para clientes que perderam uma versão. O atualizador atual escolhe diretamente a maior versão e não percorre versões intermediárias.

## Testes, Git e publicação

- Reexecução de Jarvis.Desktop.Tests.exe Release preexistente, com 53 aprovações. Inclui métricas do host, TLS loopback, rejeição de assinatura, repetição, revogação e troca de pastas com falha simulada. SessionAgent.exe indicou active. Não houve ação de energia ou sessão externa.
- Verificador preexistente com check-key, verify e check. Instalador com --verify, 411 entradas legíveis. Get-AuthenticodeSignature retornou NotSigned. O manifesto assinado autentica o hash. Isso não concede reputação ao executável no Windows.
- Android, leitura dos relatórios anteriores com 89 casos, 88 aprovações e 1 teste externo ignorado. Sem nova execução Gradle. Verificação dos dois APKs com ferramentas Android e inspeção de manifesto. Nenhuma solicitação ao Gemini.
- Repositório privado leonardovillela18/JARVIS, main e main remota no commit 9098b085d65efeb6d0faec19a4de150c446bec1d. Antes da auditoria havia 33 arquivos modificados, 26 novos e nenhum staged. O conjunto local ainda não está publicado. Rever todos os arquivos antes de associação definitiva do instalador a um commit. Não enviar a main agora, pois isso aciona o Android e pode publicar uma OTA.
- JARVIS_WINDOWS_FREE_BUDGET_CONFIRMED consultada no GitHub com valor true. A API de uso recusou a consulta com a permissão atual. Não foi possível comprovar o bloqueio financeiro. Conferir em Billing and licensing → Budgets and alerts o escopo de Actions, franquia e [interrupção de gastos excedentes](https://docs.github.com/en/billing/how-tos/set-up-budgets). Se houver dúvida, manter os workflows parados. Nenhum disparo ou alteração de variável.
- Distribuição pública leonardovillela18/JARVIS-Releases. Tag proposta desktop-v1.1.0 ausente na consulta. Cinco arquivos locais conferidos em review-1.1.0. O [procedimento de distribuição](DESKTOP_RELEASES.md) exige autorização Windows separada, revisão do commit e hashes, rascunho e pré-lançamento. Confirmar o latest Android antes e depois e verificar os anexos baixados. Nenhum upload, rascunho, tag, commit ou push realizado.
