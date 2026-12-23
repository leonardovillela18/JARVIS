# Arquitetura

## Intelligence Core em revisão local

Texto e voz entram por ChatViewModel.runTurn. Dialogue mantém referências temporárias e Intelligence aplica política e diagnóstico. Expansion continua responsável por organização e planos. O roteador nativo e AgentOrchestrator atendem o restante. A composição em JarvisApplication injeta as políticas no executor e nos adaptadores de inferência e consulta. O estado de Home continua voltado à apresentação. [Detalhes e limites](INTELLIGENCE_CORE.md).

## Comunicação e assistente pessoal

O módulo :engines:communication contém regras puras, InboxService, Agenda e o banco CommunicationDb. PersonalAssistant é composto em JarvisApplication e expõe as ferramentas privadas consultarPessoal e autorizarPessoal ao ToolExecutor. PersonalRouter é chamado pela Expansion antes do fallback de IA e também ao resolver etapas de rotinas. Conteúdo recebido não passa pelo interpretador de comandos. A interface Compose observa IntegrationModel, que usa fluxos de estado e o mesmo assistente. Gmail, mídia e geolocalização são adaptadores do app. AlertWorker reutiliza as consultas locais. Evitamos módulos vazios para cada provedor.

OrganizerDatabase 3 migra a versão 2 em transação. MemoryCipher protege título, categoria, ações, gatilhos e rótulos de histórico usando AES-GCM e a chave já existente do Keystore. Datas, tipo, IDs, prioridade, estado e recorrência permanecem consultáveis. A migração preserva o caminho 1 → 2. Não há fallback destrutivo. Veja [Comunicação](COMMUNICATION.md) e [Agenda e alertas](PERSONAL_SCHEDULE.md).

## Organização e comandos compostos

O ChatViewModel encaminha texto e a transcrição final a Expansion. Ela resolve cálculos e preferências, carrega rotinas por nome ou frase e cria o plano sequencial. O Planner usa o mesmo ToolExecutor e as mesmas aprovações da aplicação. O AgentOrchestrator continua atendendo o restante. As ferramentas privadas da expansão ficam fora dos catálogos de IA. O fluxo bloqueado da voz permanece isolado.

OrganizationModel observa o repositório Room do módulo tasks e o perfil da Memory Engine. A composição de dependências, o registro e a ponte com o OCR ficam em JarvisApplication. Ver [guia de organização](ORGANIZATION.md).

## Implementação atual

`:app` contém Compose, a Activity, o ViewModel e a composição manual das dependências em `JarvisApplication`. O ViewModel expõe um `StateFlow<HomeState>`. A tela coleta o fluxo com `collectAsStateWithLifecycle` e encaminha ações ao ViewModel.

`:engines:memory` contém o contrato `MemoryRepository`, uma implementação Room e seu banco privado. A primeira tela grava uma chave de aceite idempotente. O Room emite o estado após a gravação e o ViewModel atualiza a tela. O manifesto desativa o backup para manter os dados desta etapa no aparelho.

```text
Compose → HomeViewModel → MemoryRepository ← RoomMemoryRepository → Room
```

O pacote `br.com.jarvis.ui` contém o tema, as telas, a navegação adaptável e os componentes visuais reutilizáveis. A aba Mais oferece a escolha de cor em janelas compactas e amplas. A preferência é observada pelo ViewModel e armazenada na tabela `preferences` existente do Room. A Activity fornece o estado e os callbacks para a interface.

O núcleo Compose recebe um `CoreState` e a preferência de animação da sessão. No Início, os eventos reais de reconhecimento, geração e leitura controlam o núcleo. O Diagnóstico mantém a prévia identificada dos seis estados. A tela de Memórias e o indicador de armazenamento no Diagnóstico refletem o estado que o ViewModel obtém do Room.

## Fronteiras para expansão

| Engine | Módulo Gradle | Responsabilidade planejada |
| --- | --- | --- |
| AI | `:engines:ai` | Gerar respostas locais com Llama 3.2 Instruct via ExecuTorch. A interpretação de ações estruturadas fica para a etapa de ferramentas. |
| Voice | `:engines:voice` | Reconhecer fala pt-BR por sessão com SpeechRecognizer e informar a rota disponível. |
| Speech | `:engines:speech` | Ler respostas com TextToSpeech, usando vozes locais pt-BR e parâmetros de reprodução. |
| Memory | `:engines:memory` | Persistir seis categorias no Room, proteger conteúdo com Android Keystore e recuperar trechos relevantes. |
| Tool | `:engines:tool` | Registrar funções, validar chamadas JSON, solicitar confirmação e executar operações locais do Android e do Room. |
| Comandos locais | `:engines:tool` | Interpretar comandos pt-BR e encaminhar chamadas pelo mesmo executor antes de considerar a Llama. |
| Automation | `:engines:automation` | Coordenar transições seguras de energia e abrir aplicativos autorizados por Intent. |
| Smart Home | `:engines:smart-home` | Expor o contrato SmartHomeProvider e o adaptador opcional Home Assistant por HTTPS. |
| Internet | `:engines:internet` | Consultar destinos HTTPS públicos autorizados, estruturar dados externos e controlar quotas, cache e cancelamento. |
| Update | `:engines:update` | Consultar o canal GitHub, validar e preparar o APK para o instalador do Android. |
| Security | `:engines:security` | Aplicar autorização, confirmação de operações sensíveis e proteção de segredos. |

Os módulos planejados serão incluídos no Gradle quando tiverem implementação. A camada de aplicação coordenará os engines por seus contratos. A saída da IA será uma proposta e passará pela validação de ferramentas e pelas regras de segurança antes de acionar qualquer integração.

Atualizações usa um `StateFlow` compartilhado pela tela de Configurações e por um Worker periódico único. O Worker só verifica o manifesto. Depois do toque do usuário, o motor baixa para o cache privado, valida SHA-256 e os certificados com `apksig`, compara o pacote e a versão e prepara a sessão do `PackageInstaller`. Um receiver interno encaminha o estado e a confirmação do sistema. O app e as migrações Room conservam sua identidade. O canal e as credenciais do pipeline são separados. [Guia de CI/CD e OTA](UPDATE_ENGINE.md)

O Chat usa `ChatViewModel → AIEngine`. O módulo AI encapsula o runtime, o template, o orçamento de contexto e os arquivos de modelo. A importação usa o seletor Android e a operação nativa é serializada com alterações nos arquivos. Veja [AI Engine](AI_ENGINE.md).

O mesmo ViewModel coordena cada turno de voz na ordem `VoiceEngine → AgentOrchestrator → SpeechEngine`. A Activity solicita permissão e cancela o turno de voz quando deixa de estar visível. Veja [conversa por voz e validação](VOICE_ENGINE.md).

O `AgentOrchestrator` usa o contrato `AIEngine` para decidir e explicar. O Tool Engine resolve a chamada no registro e verifica autorização antes de invocar o adaptador. A segunda inferência recebe o resultado real sem acesso a execução de funções. Veja [Tool Engine](TOOL_ENGINE.md).

O `MemoryRetriever` fornece trechos autorizados ao orquestrador. O AI Engine aplica o orçamento do prompt antes de encaminhar os trechos ao Llama. A Activity compõe a tela de gestão com o mesmo repositório Room usado no Chat. Veja [Memory Engine](MEMORY_ENGINE.md).

As ferramentas de casa inteligente usam a instância real autorizada na sessão. O Automation Engine verifica o estado antes de gravar, bloqueia o desligamento da tomada protegida e confirma a leitura após o comando. O modo de demonstração tem seu próprio provedor, fora do registro de ferramentas. Veja [Smart Home e Automation](SMART_HOME.md).

O Internet Engine devolve dados estruturados e as fontes. Resultados externos chegam ao Llama somente na inferência de composição, após a fase executável do orquestrador. Veja [Internet Engine](INTERNET_ENGINE.md).

## Decisões de build

JDK 17, AGP 8.13.2, Gradle 8.13 e Kotlin 2.2.21. O plugin do compilador Compose acompanha a versão do Kotlin. A BOM fixa as dependências Compose compatíveis entre si. A compilação e o target usam API 36, com execução a partir da API 29. O Room 2.7.2 usa processamento de anotações via KAPT nesta etapa.

Referências oficiais: [compatibilidade do AGP 8.13](https://developer.android.com/build/releases/agp-8-13-0-release-notes), [BOM do Compose](https://developer.android.com/develop/ui/compose/bom), [Room](https://developer.android.com/jetpack/androidx/releases/room).
