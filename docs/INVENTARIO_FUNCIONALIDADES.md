# Inventário funcional 05.5

Unidade de contagem — uma família de uso. Uma linha pode envolver vários verbos, testes e adaptadores. O estado indica a evidência mais direta daquela família. B comprova o caminho exercitado no teste, sem certificar todo o hardware. A exige validação física, C aguarda aparelho, D indica parte implementada, E depende de configuração, F seria interface vazia, G indica ausência e H restrição da plataforma. Os nomes de teste por módulo indicam cobertura relacionada e podem não cobrir o fluxo completo. O painel manual não implica comando de voz. Os exemplos de comando são comuns à fala e ao teclado após transcrição. Para entradas de tela, use apenas o controle indicado.

82 famílias · A 0 · B 22 · C 33 · D 11 · E 11 · F 0 · G 4 · H 1

| Nº | Função | Engine | Arquivos principais | Voz / texto ou entrada manual | Tela | Requisitos, permissões e serviços | Testes relacionados | Estado | Limites |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Voz e reconhecimento pt-BR | voice | AndroidVoiceEngine | Que horas são? | Chat | Microfone e serviço local ou sistema autorizado | TranscriptionTest, VoiceSupportTest, WakePhraseTest | C | Reconhecimento depende do aparelho |
| 2 | Seleção de alternativas e confiança | voice | Transcription | Abra o zap | Diagnóstico de voz | Reconhecedor | TranscriptionTest, VoiceSupportTest, WakePhraseTest | B | Recusa hipóteses divergentes |
| 3 | Treino e perfil acústico | voice | WakePhrase, VoiceSession | Treinar na tela | Configurações | Microfone e Keystore | TranscriptionTest, VoiceSupportTest, WakePhraseTest | C | Um perfil |
| 4 | Escuta em segundo plano | voice | AssistantVoice | Ativar na tela | Configurações | Assistente padrão e serviço visível | TranscriptionTest, VoiceSupportTest, WakePhraseTest | C | Restrições One UI |
| 5 | Ativação com comando combinado | voice | AssistantVoice, Transcription | Olá Jarvis, que horas são? | Configurações | Android 13 e PCM | TranscriptionTest, VoiceSupportTest, WakePhraseTest | D | Dependência do provedor |
| 6 | Consultas bloqueadas | voice | SafeVoice | Bateria | Configurações | Consentimento e voz local | TranscriptionTest, VoiceSupportTest, WakePhraseTest | B | Hora, data, bateria, cálculo |
| 7 | Conversa contínua | voice | ChatViewModel | E amanhã? | Chat | Microfone | TranscriptionTest, VoiceSupportTest, WakePhraseTest | C | Janela configurável |
| 8 | Cancelamento de plano por voz | voice | ChatViewModel | Cancele a rotina | Organização | Microfone local | TranscriptionTest, VoiceSupportTest, WakePhraseTest | D | Escuta manual limitada |
| 9 | Interrupção de fala por voz | voice | ChatViewModel, SafeVoice | Jarvis, pare | Configurações | Opção e reconhecedor local | TranscriptionTest, VoiceSupportTest, WakePhraseTest | D | Janela limitada, possível eco |
| 10 | Síntese e efeitos | speech | AndroidSpeechEngine | Fale mais devagar | Configurações | Voz pt-BR local | SpeechChunksTest | C | Testar foco e Bluetooth |
| 11 | Laboratório e relatório | voice | VoiceLab, VoiceLabScreen | Testar na tela | Diagnóstico de voz | Microfone e seletor SAF | TranscriptionTest, VoiceSupportTest, WakePhraseTest, ExpansionTest, LabIntegrationTest | B | Métricas JVM, captura pendente |
| 12 | Conversa Llama | ai | ModelManager, LlamaPrompt | Explique fotossíntese | Chat | Importação de modelo | LlamaPromptTest | E | RAM e inferência física |
| 13 | Gemini e OpenAI | hybrid-ai | HybridAIEngine | Redija um resumo | Configurações | Chaves, internet, cotas | CloudProviderProtocolTest, GeminiVisionTest | E | Protocolos simulados |
| 14 | Alternância de provedores | hybrid-ai | Intelligence, AgentOrchestrator | Escolher modo | Inteligência | Modelo instalado ou chave | CloudProviderProtocolTest, GeminiVisionTest | D | Sem otimização dinâmica por custo |
| 15 | Contexto, aliases e negações | intelligence | Dialogue | Agora minimize ele | Chat | Regras locais | DialogueTest, HoldoutTest, ValidationTest | B | TTL de dois minutos |
| 16 | Modo consultivo e autonomia | intelligence | Intelligence, ToolExecutor | Escolher nível | Inteligência | Política do app | DialogueTest, HoldoutTest, ValidationTest | B | Painéis manuais independentes |
| 17 | Observação de pares de apps | intelligence | Intelligence | Pare de sugerir isso | Inteligência | Consentimento e PC | DialogueTest, HoldoutTest, ValidationTest | D | RAM, apenas pares do PC |
| 18 | Catálogo e execução validada | tool | ToolRegistry, ToolExecutor | Pesquisar catálogo | Inteligência | Permissões por ferramenta | AgentOrchestratorTest, GeminiAgentTest, IntelligencePolicyTest, LocalCommandEngineTest | B | Disponibilidade em execução |
| 19 | Chamadas de funções e proteção de dados | tool | AgentOrchestrator | Consultar bateria | Chat | Modelo | AgentOrchestratorTest, GeminiAgentTest, IntelligencePolicyTest, LocalCommandEngineTest | B | Propostas validadas |
| 20 | Histórico e exclusão | memory | RoomMemoryRepository | Gerenciar na tela | Memórias | Room e Keystore | MemoryPolicyTest, RetrievalEvaluationTest | C | Verificar em aparelho |
| 21 | Preferências e vínculos | memory | PersonalProfile, PersonalRouter | Prefiro respostas curtas | Organização | Confirmação | MemoryPolicyTest, RetrievalEvaluationTest | B | Relações enumeradas |
| 22 | Recuperação aproximada | memory | MemoryPolicy | Com o que eu trabalho? | Memórias | Registros autorizados | MemoryPolicyTest, RetrievalEvaluationTest | B | Sem vetores |
| 23 | Memória episódica | memory | RoomMemoryRepository, Organization | Consultar histórico | Memórias | Históricos autorizados | MemoryPolicyTest, RetrievalEvaluationTest | D | Sem linha do tempo global |
| 24 | Estilo e tratamento | utility | PersonalCommands, ChatViewModel | Me chame de Ana | Organização | Perfil | UtilityTest | D | Alguns textos fixos |
| 25 | Aritmética, datas e conversão | utility | Utility | Quanto é 15 vezes 20? | Chat | Local | UtilityTest | B | Gramática limitada |
| 26 | Senhas locais | utility | OrganizationTools | Gere uma senha | Organização | Local | UtilityTest | C | Exibição temporária |
| 27 | Almoço e retorno | utility | OrganizationTools | Saí para almoçar às 11h36 | Organização | Perfil e lembretes | UtilityTest | B | Saída da sessão |
| 28 | Tarefas, notas e compras | tasks | Organization, OrganizationTools | Crie uma tarefa estudar para hoje | Organização | Room | EntryTest, RecurrenceTest | B | Testar persistência |
| 29 | Lembretes recorrentes | tasks | Recurrence, ClockChange | Me lembre de pagar a faculdade todo dia 10 | Organização | Notificações e agenda do SO | EntryTest, RecurrenceTest | B | Horário sujeito ao Android |
| 30 | Rotinas editáveis | routines | Routine, Expansion | Execute minha rotina de Academia | Organização | Ações cadastradas | RoutineTest | B | Confirmações obrigatórias |
| 31 | Planos e falha parcial | planner | Planner, Expansion | Me diga a hora e depois abra o Discord no PC | Chat | Executor | GoalTest, PlannerTest, ExpansionTest, LabIntegrationTest | B | Dependências limitadas |
| 32 | Plano da manhã | planner | Expansion, PersonalAssistant | Organize minha manhã | Chat | Agenda e tarefas | GoalTest, PlannerTest | C | Eventos reais pendentes |
| 33 | Plano de projeto | planner | Expansion, WorkComputer | Prepare meu computador para trabalhar no projeto de oficinas | Chat | Desktop e autorização | GoalTest, PlannerTest | C | Um PC, Git e editor |
| 34 | Bateria, hora, data e lanterna | tool | AndroidNativeTools, AndroidTools | Consulte a bateria | Habilidades | Permissões do hardware | AgentOrchestratorTest, GeminiAgentTest, IntelligencePolicyTest, LocalCommandEngineTest | C | Fabricante |
| 35 | Controle de volume e brilho | tool | PhoneTools, AndroidNativeTools | Ajuste o volume para 30% | Habilidades | Áudio e janela | AgentOrchestratorTest, GeminiAgentTest, IntelligencePolicyTest, LocalCommandEngineTest | C | Restrições do sistema |
| 36 | Abrir apps e configurações | tool | AndroidTools, LocalCommandEngine | Abra o Chrome | Habilidades | Aplicativo instalado | AgentOrchestratorTest, GeminiAgentTest, IntelligencePolicyTest, LocalCommandEngineTest | C | Intent não comprova abertura |
| 37 | Alarme e timer desbloqueados | tool | LocalCommandEngine, AndroidNativeTools | Defina um alarme para 07:30 | Habilidades | Relógio Android | AgentOrchestratorTest, GeminiAgentTest, IntelligencePolicyTest, LocalCommandEngineTest | C | Confirmação no relógio |
| 38 | Contatos e discador | tool | AndroidNativeTools | Ligue para Ana | Integrações | Contatos e telefone | AgentOrchestratorTest, GeminiAgentTest, IntelligencePolicyTest, LocalCommandEngineTest | C | Homônimos exigem escolha |
| 39 | WhatsApp e rascunho | communication | PersonalAssistant, PersonalRouter | Abra a conversa da Ana | Integrações | App e contatos | PersonalRulesTest, ExpansionTest, LabIntegrationTest | C | Envio final pelo usuário |
| 40 | Prévias, filtro e histórico | communication | InboxService | Quem me chamou? | Integrações | Acesso especial | PersonalRulesTest | C | Apps autorizados |
| 41 | Resposta por notificação | communication | InboxService | Responda que vou chegar | Integrações | RemoteInput | PersonalRulesTest | C | Sem prova de entrega |
| 42 | Gmail e rascunhos | communication | Gmail, Integrations | Tenho emails? | Integrações | OAuth e conta | PersonalRulesTest | E | Escopos e revogação |
| 43 | Calendário, conflitos e edição | communication | Agenda, PersonalAssistant | Compromissos de hoje | Integrações | Calendário Android | PersonalRulesTest | C | Conta sincronizada pelo Android |
| 44 | Mídia Spotify e YouTube | communication | PersonalMedia | Pause o Spotify | Integrações | Apps e conta | PersonalRulesTest | E | Plano e sessão |
| 45 | Controles YouTube | tool | YouTubeAccessibilityService | Usar controles do YouTube | Configurações | Acessibilidade opcional | AgentOrchestratorTest, GeminiAgentTest, IntelligencePolicyTest, LocalCommandEngineTest | C | Varia com a interface |
| 46 | Rotas e endereço | communication | PersonalMedia | Me leve para casa | Integrações | Maps ou Waze | PersonalRulesTest | E | Destino cadastrado |
| 47 | Localização aproximada | communication | PersonalMedia | Onde estou? | Integrações | Permissão de localização | PersonalRulesTest | C | Sem rastreamento contínuo |
| 48 | Modo dirigir | communication | PersonalAssistant | Vou dirigir | Integrações | Sessão ativa | PersonalRulesTest | D | Restringe parte das ações |
| 49 | Resumo diário | communication | PersonalAssistant | Resumo do dia | Integrações | Fontes habilitadas | PersonalRulesTest | C | Pode faltar autorização |
| 50 | Alertas proativos | communication | AlertWorker | Configurar na tela | Integrações | WorkManager e notificações | PersonalRulesTest | C | Sem exatidão de horário |
| 51 | Pesquisa e páginas | internet | InternetEngine, InternetTools | Pesquise sobre Android | Configurações | SearXNG ou hosts permitidos | InternetEngineTest | E | Exige autorização |
| 52 | Clima e previsão | internet | InternetEngine, InternetTools | Clima em Franca | Chat | Open-Meteo | InternetEngineTest | B | Janela de três dias |
| 53 | Câmbio e criptoativos | internet | InternetEngine | Cotação do dólar | Chat | APIs públicas | InternetEngineTest | B | Cotação de referência |
| 54 | API cadastrada | internet | InternetEngine | Cadastrar na tela | Configurações | Cadastro e rede | InternetEngineTest | E | JSON limitado |
| 55 | Scanner, detecção e HUD | vision | VisionOverlay | Abra sua visão | Visão | Câmera | DocumentTest, VisionTest, VisualQueryTest | C | Ambiente físico |
| 56 | OCR, códigos e documentos | vision | VisionCommandHandler | Leia o QR Code | Visão | ML Kit e câmera | DocumentTest, VisionTest, VisualQueryTest | C | Validar leitura real |
| 57 | Consulta de imagem Gemini | vision | VisionCommandHandler | Pergunta na câmera | Visão | Chave e autorização | DocumentTest, VisionTest, VisualQueryTest | E | Imagem externa |
| 58 | Tomadas e dispositivos | smart-home | HomeAssistantProvider | Configurar na tela | Dispositivos | Home Assistant | HomeAssistantProviderTest | E | URL e token |
| 59 | Partida elétrica do PC | automation | AutomationEngine, WorkComputer | Prepare o computador | Dispositivos | Tomada e firmware | AutomationEngineTest | E | Não prova inicialização |
| 60 | Pareamento e revogação | desktop | SecureChannel, DesktopConnectionManager | Parear na tela | Computadores | Tailscale e TLS | ChannelTest, DesktopTransferTest, ControlTests.cs | B | Teste de laboratório |
| 61 | Serviço, sessão e permissões | desktop | Program, ControlPanel | Configurar no Windows | Windows | Serviço e sessão do proprietário | ChannelTest, DesktopTransferTest, ControlTests.cs | C | Analisar no PC instalado |
| 62 | Estado e diagnóstico de rede | desktop | HealthScreen, RemoteAccess | Testar conexão | Diagnóstico | VPN e par válido | ChannelTest, DesktopTransferTest, ControlTests.cs | C | Depende da versão |
| 63 | CPU, RAM, GPU, discos e sensores | desktop | Control, DesktopPanel | Como está meu computador? | Computadores | Grupo Desempenho | ChannelTest, DesktopTransferTest, ControlTests.cs | D | Sensores variáveis |
| 64 | Aplicativos e janelas | desktop | ControlCommands, ControlPanel | Abra o Discord no PC | Computadores | Catálogo autorizado | ChannelTest, DesktopTransferTest, ControlTests.cs | C | Sessão interativa |
| 65 | Som, mídia e microfone | desktop | ControlPanel, SessionControls | Silencie o PC | Computadores | NAudio, autorização | ChannelTest, DesktopTransferTest, ControlTests.cs | C | Dispositivo ativo |
| 66 | Arquivos e organização | desktop | SharedFiles, Documents | Organize minha pasta downloads | Computadores | Pastas e grupos | ChannelTest, DesktopTransferTest, ControlTests.cs | D | Limites de concorrência |
| 67 | Transferência por blocos | desktop | DesktopControl, Documents | Transferir no painel | Computadores | Transferências | ChannelTest, DesktopTransferTest, ControlTests.cs | B | Recomeça se interrompida |
| 68 | Sonda temporária e integridade | desktop | HealthScreen, SharedFiles | Testar no diagnóstico | Diagnóstico | Desktop 1.3.1 e confirmação | ChannelTest, DesktopTransferTest, ControlTests.cs | B | Ambas pontas físicas pendentes |
| 69 | Captura e área de transferência | desktop | Documents, DesktopPanel | Usar painel | Computadores | Autorização local | ChannelTest, DesktopTransferTest, ControlTests.cs | C | Não automatizar conteúdo |
| 70 | Energia e bloqueio | desktop | DesktopActions, SessionControls | Desligue meu computador — somente referência | Computadores | Permissões e aprovação | ChannelTest, DesktopTransferTest, ControlTests.cs | C | Não testado em máquina real |
| 71 | Modo gamer | desktop | Work, ControlPanel | Usar painel | Computadores | Catálogo de jogos | ChannelTest, DesktopTransferTest, ControlTests.cs | D | Falta validar restauração |
| 72 | Projetos, Git, build e testes | desktop | Work | Tenho alterações pendentes? | Computadores | Projetos autorizados | ChannelTest, DesktopTransferTest, ControlTests.cs | C | Sem terminal livre |
| 73 | Acesso remoto | remote-desktop | RemoteActivity | Configurar na tela | Computadores | RDP ou RustDesk | RemoteDesktopEngineTest | E | Cliente e rede |
| 74 | Atualização Android | update | UpdateEngine | Verificar na tela | Configurações | Canal OTA | UpdateReleaseTest | B | Sem instalação |
| 75 | Instalador e atualização Windows | desktop | Program, build.ps1 | Executar instalador em laboratório | Windows | .NET 10 e assinatura de distribuição | ChannelTest, DesktopTransferTest, ControlTests.cs | B | Sem distribuição |
| 76 | Saúde e relatório anônimo | intelligence | HealthScreen | Executar diagnóstico geral | Diagnóstico | Leituras locais | DialogueTest, HoldoutTest, ValidationTest | C | Sem certificação física |
| 77 | Busca de seções | intelligence | JarvisApp | Pesquisar em Mais | Mais | Índice local | DialogueTest, HoldoutTest, ValidationTest | C | Busca por temas |
| 78 | Troca da saída padrão | desktop | SessionControls | Não disponível | Computadores | Windows | — | G | Só enumeração |
| 79 | Retomada persistente por bloco | desktop | DesktopControl | Não disponível | Computadores | Novo acordo de sessão | — | G | Não implementada |
| 80 | Clima e temporizador bloqueados | voice | SafeVoice | Não disponível | Ativação | Política restrita | — | G | Requer fluxo autorizado |
| 81 | Embeddings opcionais | memory | MemoryPolicy | Não disponível | Memórias | Modelo local | — | G | Sem download |
| 82 | Captura invisível irrestrita | voice | AssistantVoice | Não disponível | Não oferecida | Restrições Android | — | H | Fora do escopo permitido |

## Índice de implementação por módulo

- **ai** · AIEngine.kt, ExecuTorchAIEngine.kt, LlamaPrompt.kt, LlamaTokenCounter.kt, ModelManager.kt
- **automation** · AllowedAppLauncher.kt, AutomationEngine.kt
- **communication** · Agenda.kt, InboxService.kt, Rules.kt, Vault.kt
- **desktop** · Computers.kt, DesktopConnectionManager.kt, DesktopControl.kt, SecureChannel.kt
- **hybrid-ai** · CloudProviders.kt, CredentialStore.kt, GeminiVisionProvider.kt, HybridAIEngine.kt, OfficialAITransport.kt, ProviderDiagnostic.kt
- **intelligence** · Dialogue.kt
- **internet** · InternetEngine.kt, InternetPolicy.kt, InternetTransport.kt
- **memory** · MemoryCipher.kt, MemoryEngine.kt, MemoryPolicy.kt, MemoryRecord.kt, MemoryRepository.kt, PersonalProfile.kt, RoomMemoryRepository.kt
- **planner** · Planner.kt
- **remote-desktop** · RemoteDesktopEngine.kt
- **routines** · Routine.kt
- **smart-home** · HomeAssistantProvider.kt, SmartHomeProvider.kt
- **speech** · AndroidSpeechEngine.kt, RoboticPlayback.kt, SpeechChunks.kt, SpeechEngine.kt
- **tasks** · ClockChange.kt, DueWorker.kt, Organization.kt, Recurrence.kt
- **tool** · AgentOrchestrator.kt, AndroidNativeTools.kt, AndroidTools.kt, AppLaunchAnnouncement.kt, LocalCommandEngine.kt, LocalReminders.kt, RequestRouter.kt, ToolCallJson.kt, ToolDefinition.kt, ToolExecutor.kt, ToolRegistry.kt
- **update** · ReleaseClient.kt, UpdateEngine.kt, UpdateRelease.kt
- **utility** · Utility.kt
- **vision** · CameraController.kt, DocumentActions.kt, FrameAnalyzer.kt, PhotoApproval.kt, QueryPanel.kt, Scene.kt, VisionEngine.kt, VisionOverlay.kt, VisionQueryEngine.kt, VisualObjectMatcher.kt
- **voice** · AndroidVoiceEngine.kt, Transcription.kt, VoiceEngine.kt, WakePhrase.kt

## Superfície Windows por grupo de permissão

- **Desempenho** · overview, gpu, network, disks, topcpu, topram, topdisk, hung
- **Aplicativos** · catalog, running, launch, minimize, maximize, restore, focus, close, usage
- **Forçar fechamento** · force
- **Áudio** · audio, media, endgame, outputs, louder, quieter, gamervolume, volume, mute, unmute, mic, micoff, micon, pause, play, next, previous
- **Arquivos** · folders, list, search, today, biggest, info
- **Editar arquivos** · mkdir, rename, copy, move, trash, organize, preview, view
- **Transferências** · download, upload, chunk, finish, cancel, probe
- **Captura** · capture, frame, verified, discard
- **Energia** · sleep, hibernate, schedule, abort
- **Projetos** · projects, editor, folder, branch, changes, commit, repo, build, test
- **Jogos** · game
- **Texto** · sendtext, gettext
