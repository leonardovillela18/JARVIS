# Organização e comandos no Android

Abra **Mais → Organização**. Em telas amplas há uma entrada na navegação lateral. Texto no Chat e transcrições finais compartilham o mesmo interpretador. Os comandos locais abaixo não precisam de modelo de linguagem. Use o microfone desbloqueado. O reconhecimento e a síntese dependem do Android e das [opções de voz](VOICE_ENGINE.md).

## Guia de comandos e validação

| Função | Exemplos e controles | Implementação | Testes e limite físico |
| --- | --- | --- | --- |
| Utilidades | “Quanto é 35% de 312 reais?”, “Quanto fica R$ 312,40 com 35% de desconto?”, “15 vezes 20”, “Explique 20% de 100”, “100 com 5% de acréscimo” | Utility.kt, OrganizationTools.kt | UtilityTest e ExpansionTest. Verificar transcrição de reais e vírgulas. |
| Outras operações | “5 mais 3”, “3 menos 7”, “10 dividido por 2”, “2 elevado a 5”, “raiz quadrada de 49”, “regra de três 2 6 4”, “média de 1, 2 e 3” | BigDecimal, escala monetária de dois dígitos, raiz via Double | Uma operação por vez. A regra de três calcula segundo × terceiro ÷ primeiro. Até dez casas na saída comum. |
| Unidades e tempo | “Quantos quilômetros são 50 milhas?”, “32 Fahrenheit em Celsius”, “1 kg em g”, “1 GiB em MiB”, “2 horas em minutos”, “Que horas serão daqui a duas horas?”, “13:30 menos 45 minutos” | Utility.kt, java.time | KB decimal e KiB binário. A hora é local e volta a zero à meia-noite. |
| Datas | “Quantos meses se passaram desde março de 2024?”, “quantos dias faltam para meu aniversário?”, “minha idade”, “diferença entre 01/01/2025 e 10/01/2025”, “contagem regressiva para 01/01/2028” | Utility.kt, PersonalProfile.kt | Perfil com nascimento em DD/MM/AAAA. A contagem informa dias. O temporizador do Android continua disponível para durações. |
| Sorteio e senha | “Sorteie um número de 1 a 100”, “gere uma senha segura” | SecureRandom, OrganizationDialogs | Senha de 20 caracteres exibida em janela protegida, sem leitura ou histórico. Se copiar, o conteúdo passa ao clipboard do Android. |
| Perfil e diálogo | “Meu nome é Leonardo”, “me chame de Chefe”, “minha personalidade é casual”, “bom dia, Jarvis”, “quem sou eu?”, “obrigado, Jarvis” | PersonalCommands.kt, PersonalProfile.kt | PersonalCommandsTest. Cinco estilos nas respostas sociais locais. Não altera respostas numéricas, resultados de ferramentas ou o modelo externo. |
| Intervalo | “Jarvis, lembre que meu horário de almoço é de uma hora e trinta e seis minutos.” Depois, “saí para almoçar às 11h36”. Se ainda for futuro, “lembre meu retorno”. | OrganizationTools.kt, criarLembrete | Retorno às 13h12. A criação do aviso exige confirmação e notificações. O horário proposto é da sessão. |
| Tarefas e notas | “Anote que preciso comprar um cabo HDMI”, “crie uma tarefa academia para hoje”, “quais são minhas tarefas de hoje?”, “marque a academia como concluída”, “quais tarefas estão atrasadas?”, “me lembre de pagar a faculdade todo dia 10” | Organization.kt, DueWorker.kt, OrganizationScreen.kt | EntryTest e ExpansionTest. Validar persistência no aparelho, entregas, pausas de bateria e mudança de fuso. |
| Compras | “Adicione leite e pão à lista de compras”, “leia minha lista de compras” | OrganizationTools, Planner | Duplicatas pendentes são recusadas. A pesquisa usa título e categoria. |
| Celular | “temperatura da bateria”, “estado de carregamento”, “tipo de conexão”, “informações do Wi-Fi”, “armazenamento detalhado”, “informações do aparelho”, “ajuste o brilho para 40%”, “abra o brilho” | PhoneTools.kt | ACCESS_NETWORK_STATE e ACCESS_WIFI_STATE. Brilho na janela do app. Para o sistema, abre Tela. Wi-Fi usa sinal e velocidade quando fornecidos. |
| Mídia e ajustes | “pause a música”, “retome a música”, “próxima música”, “música anterior”, “qual música está tocando?”, “abra as configurações de notificações” | AudioManager, MediaSessionManager, Settings | O reprodutor pode ignorar teclas. Sem acesso à sessão, apenas atividade de áudio. Não se pede acesso amplo a notificações para ver títulos. |
| Favoritos | “Salve o site docs como https://example.org”, “abra o site docs”, “defina apelido de aplicativo vídeos como YouTube”, “abra vídeos”, “cadastre destino faculdade como Rua A”, “me leve para a faculdade” | PersonalProfile, PhoneTools, AndroidTools | Cadastre também no Perfil usando nome curto. Use HTTPS. Rotas dependem do Maps e enviam o destino ao abrir. |
| Visão | “Leia o QR Code”, “leia o código de barras”, “leia o texto” | VisionQueryEngine.kt, DocumentActions.kt, ML Kit | DocumentTest. Validar câmera, somas, PDF, área de transferência, compartilhamento e confirmação de links. [Guia de Visão](VISION_ENGINE.md). |
| Sequências | “Abra o YouTube e coloque o volume em 30%”, “ligue a lanterna e me diga a bateria do celular”, “abra o Maps e me leve para a faculdade”, “me diga a hora, a bateria e a previsão do tempo” | Expansion.kt, Planner.kt | PlannerTest. Configure cidade e acesso à internet para previsão. Ações externas podem tirar a Activity do primeiro plano. |
| Rotinas | “Crie uma rotina chamada Academia”, “altere minha rotina de Academia para hora e me diga a bateria”, “quais rotinas eu tenho?”, “execute minha rotina de Academia” | Routine.kt, Expansion.kt, WorkComputer.kt | RoutineTest, ExpansionTest. Validar permissões reais, integração residencial, PC pareado e cancelamento. |

## Perfil e organização

Os campos de perfil usam a categoria de preferências protegidas por Keystore, sem recuperação automática pelo modelo. Nome, apelido, nascimento, cidade, endereços, faculdade, horários, intervalo, pessoas, favoritos e comunicação são editáveis e removíveis. Para os atalhos, use os campos individuais de site, destino ou aplicativo. Listas de favoritos em texto são descritivas. Uma alteração ditada passa por confirmação. Para configurar o modo personalizado, defina também Saudação e Tratamento.

O banco privado organization.db é separado do banco criptografado de memória. Não armazene senhas em notas ou ações. A migração 1→2 adiciona Event e mantém Entry. O histórico limita-se aos 100 eventos mais recentes e não arquiva o conteúdo de notas. O teste scripts/test_organization_migration.py executa o SQL no SQLite local, compara as colunas com o esquema 2 e reabre os dados. Ainda é preciso validar o Room no Android.

Use Novo item e preencha título, categoria, prioridade de 1 a 3 e vencimento local em AAAA-MM-DD HH:mm. Para recorrência mensal escolha o dia. Dias inexistentes pulam para o próximo mês válido. O lembrete ditado mensal usa 09h. Com aviso ativo, o agendamento avança no vencimento ou quando a tarefa é concluída antes. Sem aviso, a conclusão avança a recorrência. O WorkManager usa atraso aproximado e não garante pontualidade. Verifique o canal de lembretes e POST_NOTIFICATIONS no Android 13+.

## Sequências e rotinas

O plano tem ordem, dependência, argumentos, ferramenta, permissões, confirmações, transições e resultado. A execução é sequencial e um plano só inicia uma vez. Uma etapa obrigatória com falha interrompe as demais. A previsão nas rotinas é opcional. Uma nova solicitação explícita cria outro plano. Cancelamento não desfaz efeitos já recebidos pelo sistema ou por um servidor.

Para o par abrir app e ajustar volume, o volume vem antes da abertura para manter as confirmações visíveis. Abrir Maps e navegar usa uma única intenção de rota. No painel do plano ou na confirmação, toque em **Dizer “cancele a rotina”** e fale a frase. A escuta de cancelamento usa a rota local por até seis segundos e nunca aprova operações. Há também cancelamento manual e recusa de autorização.

Os modelos são editáveis e só entram na lista ao salvar. Separe ações e frases por ponto e vírgula. Use manhã, tarde, noite ou vazio. As frases são comandos depois da ativação normal do assistente. Uma rotina nova sem ações começa desativada. A confirmação da rotina é adicional às confirmações obrigatórias das ferramentas.

- **Bom dia** usa saudação, hora, data, previsão da cidade, tarefas, lembretes associados às tarefas e bateria.
- **Boa noite** lê tarefas de amanhã e solicita volume e silencioso. Para controlar uma tomada autorizada acrescente “ligue a tomada switch.luz”. Se desejar alarme, coloque “configure um alarme para as 07:15” por último.
- **Trabalho** requer um único PC pareado. Após aprovação, tenta consultar o Desktop e, se não responder, consulta a tomada configurada. Só solicita energia quando ela informa estar desligada. A rotina aguarda uma resposta autenticada antes de solicitar o VS Code e listar tarefas. Energizar a tomada não garante boot. Confira Tailscale, Home Assistant e autorização no Windows.

## Teste no aparelho

1. Compare Chat e microfone com rede desligada. Verifique cálculos, nomes próprios, cancelamento antes de autorizar e ausência de senha no histórico.
2. Cadastre um perfil, crie e edite os três tipos de item, reinicie o processo e confira dados e exclusão. Teste lembrete futuro, alteração, cancelamento e canal bloqueado.
3. Teste brilho, Wi-Fi, mídia com dois reprodutores, lanterna, Maps, encerramento da Activity e retorno da ativação de voz. Confirme que o modo bloqueado não executa os novos pedidos.
4. Teste QR HTTPS e esquemas desconhecidos, códigos comerciais, documento com números e PDF. Cancele a tradução e confirme ausência de envio.
5. Teste recusa da segunda ação, comando repetido, cancelamento por voz, queda de rede, tomada desconhecida e PC indisponível. Compare o resumo com o estado físico.
