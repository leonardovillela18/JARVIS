# JARVIS Intelligence Core

Revisão Android local de 23/12/2026. Os controles ficam em Mais → Inteligência. Nenhuma conta, chave ou dependência externa nova é necessária para as regras locais.

## Auditoria e decisões de arquitetura

Antes, o chat e a voz compartilhavam runTurn, mas Expansion testava rotinas, PersonalRouter, organização, PC e telefone antes de um segundo roteador local no AgentOrchestrator. Uma correspondência nativa podia passar primeiro pelo Gemini. O histórico recente não distinguia o aplicativo em foco, a pergunta de esclarecimento e o resultado de uma ação. O catálogo chegava amplo ao modelo e a filtragem de privacidade do esquema da Llama diferia da nuvem. A recuperação dependia de tokens iguais. O tratamento pessoal podia se repetir em cada resposta.

Agora Dialogue resolve a entrada antes dos interpretadores existentes. A classificação combina regras, aliases, comparação de edições e um estado temporário. O texto original é preservado na delegação. Intelligence compõe a política com o estado do Android. ChatViewModel encaminha esclarecimentos, consultas e planos, respeita o cancelamento e aplica apresentação ao resultado. HomeViewModel não ganha outro interpretador. A visão continua passando por seu adaptador e a saída externa não é reinterpretada como fala do usuário. O áudio bruto fica fora do diagnóstico.

O novo módulo intelligence contém somente o diálogo independente do Android. A recuperação permanece em memory e os planos em planner. Não foram adicionados serviços, permissões, bibliotecas de inferência ou tabelas. A área de Integrações e os painéis de controle manual conservam suas próprias autorizações.

## Conversas e escopo

- “Abre o zap” solicita abrir o WhatsApp. Para “Abra o Chrome”, escolha celular ou computador. A pergunta é conservadora mesmo que apenas um destino esteja instalado. O destino é validado pela ferramenta.
- “Entra no Discord”, “Agora minimize ele”, “Pode fechar também” usam o PC após uma operação bem-sucedida. O resultado é o retorno da ferramenta, sem verificação visual adicional.
- “Como está o clima em Ribeirão Preto?”, “E amanhã?”, “E em Franca?” reutilizam cidade ou tipo de consulta. A resposta filtra a data entre os três dias devolvidos pela ferramenta e sinaliza dias sem cobertura.
- “Ligue para Vitória” pode apresentar nomes distintos. “A segunda” seleciona o nome de uma lista recente para nova consulta e confirmação no discador. Não resolve homônimos idênticos ou vários números por conta própria. Uma nova solicitação consome as alternativas. Correção e cancelamento descartam o rascunho pessoal. Use cancelar para interromper uma ação em curso.
- “Como faço para desligar o computador?” oferece instruções. “Não desligue meu PC” interrompe a interpretação. “Desligue meu computador” passa pela autorização Desktop.
- “Meu horário de almoço mudou para uma hora e meia” propõe atualizar a mesma chave para 01:30. “Quanto tempo falta para eu voltar do almoço?” usa a saída informada nesta sessão. “Meu projeto de oficinas utiliza Python” e “Quais projetos meus utilizam Python?” usam relações explícitas no perfil. Uma segunda tecnologia substitui a anterior nessa chave. “Vitória é minha namorada” usa o cadastro de apelidos protegido. Estes exemplos não são cadastrados na instalação.
- “Quando eu disser modo gamer, abra Discord e Steam” propõe uma rotina editável. “Prefiro o Waze para dirigir” prioriza o Waze nas rotas reconhecidas. “Não quero que leia minhas mensagens em voz alta” propõe silenciar a apresentação pessoal e os pedidos falados de aprovação de mensagens. A preferência fica em Organização.
- “Como você sabe disso?” informa a origem disponível da última resposta, sem transcrição interna. A procedência é do turno. Não há verificação independente de todas as afirmações do modelo.

## Processamento, privacidade e autonomia

Automático usa a Llama instalada para entradas simples em condições favoráveis. Priorizar local considera pressão de memória. Econômico prefere a instalação local e limita o ciclo de funções do Gemini a uma chamada. Priorizar nuvem usa o provedor configurado. Maior qualidade também pede análise de consistência. Esses modos não contratam um segundo provedor nem trocam a chave. Exclusivamente local força a rota local e bloqueia geração remota, análise de imagem externa, pesquisas da Internet Engine e reconhecimento de voz alternativo no chat. Não é um modo avião do aparelho. Aplicativos abertos, dispositivos pareados e operações manuais independentes têm seus próprios canais. A indisponibilidade do Gemini admite a alternativa local antes de efeitos. Não há repetição de ações para trocar de modelo.

Consultivo limita o executor a consultas explicitamente permitidas. Assistido é o padrão e pede aprovação de rotinas. Personalizado respeita a política da rotina. Todos preservam esquema, autorização específica, permissões, primeiro plano e confirmação de etapas protegidas. Diagnóstico mostra dados técnicos do último turno e até quatro falhas, sem parâmetros. Tempos de ferramentas incluem espera por aprovação e podem se sobrepor. A área informa o tamanho de filesDir, sem incluir APK, banco e cache. Limpar contexto não apaga conversas salvas. Para isso use Memórias.

O aprendizado de padrões e as sugestões são optativos. A contagem de pares consecutivos de apps do computador ocorre em RAM. Após três ocorrências pode haver uma sugestão. “Pare de sugerir isso” desativa sugestões contextuais. Os avisos anteriores têm controles independentes de frequência, silêncio e autorização em Integrações. Sem treinamento de pesos ou coleta contínua nova.

## Memória e desempenho

O estado de trabalho contém referências e resultados recentes. A conversa e o curto prazo continuam no Room. Perfil, relações e preferências usam registros protegidos. Históricos de tarefas, rotinas e ferramentas cumprem parte da função episódica. Não há uma linha do tempo geral, grafo arbitrário ou metadados novos de confiança e último acesso. A consulta recupera até três trechos autorizados, com filtros de expiração e credenciais. O envio de memória ao Gemini ainda depende da opção específica. O perfil privado não integra essa busca. Só as opções de estilo enumeradas entram no prompt.

A busca é lexical aproximada com conceitos manuais e pesos de raridade. Não há embeddings ou compreensão semântica geral. [FTS5 e BM25](https://sqlite.org/fts5.html) exigiriam outra representação pesquisável dos campos criptografados. A escolha atual evita persistir tais índices e dispensa assumir FTS5 no Android 10. [ONNX Runtime Mobile](https://onnxruntime.ai/docs/tutorials/mobile/) suporta Android. O [MiniLM multilíngue em ONNX](https://huggingface.co/sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2/blob/main/onnx/model.onnx) tem licença Apache 2.0 e o arquivo padrão ocupa 470 MB. Incorporá-lo excederia o orçamento do APK. ONNX e LiteRT ficam para uma avaliação com download opcional, tokenizador, licença, integridade, RAM, tempo e bateria no A34. Não houve instalação nem medição física desses runtimes.

## Planejamento e limites

“Organize minha manhã” consulta hora, agenda, tarefas e lembretes em paralelo. A agenda verifica sobreposições e blocos livres. “Prepare meu computador para trabalhar no projeto de oficinas” usa verificação de energia, espera autenticada, editor do projeto autorizado, Git e tarefas pendentes gerais. Um erro obrigatório impede as etapas dependentes. O plano recebe UUID, é de uso único e aceita até vinte etapas, dezoito na entrada de Expansion. Só hora, data e bateria admitem uma repetição por timeout. Histórico de sequências resume os estados. Não há replanejamento geral ou criação automática de compromissos.

Persistem limites em variações regionais, ambiguidades fora dos fluxos modelados, intenções delegadas ao roteador anterior, validação de fatos livres, descoberta de disponibilidade em tempo real, personalidade dos textos fixos, recomendações de SSD e seleção específica de anexos. O catálogo mostra as definições registradas, não garante que cada dispositivo ou permissão esteja disponível. A classificação de risco é parcial. O diagnóstico não mede consumo, cota nem disponibilidade real da rede. O assistente pode pedir reformulação.

## Arquivos desta etapa

Novos arquivos em engines/intelligence incluem build.gradle.kts, Dialogue.kt, DialogueTest.kt, ValidationTest.kt e HoldoutTest.kt. Também foram criados Intelligence.kt, ui/IntelligenceScreen.kt, IntelligencePreferenceTest.kt, RetrievalEvaluationTest.kt, GoalTest.kt, IntelligencePolicyTest.kt e este documento.

Modificados nesta etapa — settings.gradle.kts, app/build.gradle.kts, JarvisApplication.kt, ChatViewModel.kt, Expansion.kt, OrganizationTools.kt, PersonalRouter.kt, PersonalCommands.kt, PersonalAssistant.kt, AlertWorker.kt, InternetTools.kt, ui/JarvisApp.kt, strings.xml, ExpansionTest.kt, HybridAIEngine.kt, MemoryPolicy.kt, RoomMemoryRepository.kt, Planner.kt, AgentOrchestrator.kt, AgentOrchestratorTest.kt, AndroidNativeTools.kt, ToolExecutor.kt, ToolRegistry.kt, LocalCommandEngine.kt, README.md, RELEASE_NOTES.md, PROGRESS.md, ARCHITECTURE.md, AI_ENGINE.md, HYBRID_AI.md, MEMORY_ENGINE.md, TOOL_ENGINE.md e LOCAL_COMMANDS.md.

Veja [resultados e roteiro de validação](PROGRESS.md).

## Avaliação de português brasileiro

Os testes constroem frases por combinações de modelos textuais e verificam unicidade dentro de cada conjunto. São testes sintéticos executados na JVM. A amostra separada usa combinações diferentes com vocabulário parcialmente compartilhado. Não é uma amostra aleatória de conversas reais. Os indicadores abaixo medem a saída de Dialogue antes da delegação ao roteador anterior, Llama ou Gemini. Uma frase que passa adiante e esperava identificação direta conta como erro. Parâmetros exigem acerto simultâneo de entidade e destino quando aplicáveis.

| Indicador | HoldoutTest antes de ajustes | Regressão DialogueTest |
| --- | ---: | ---: |
| Frases | 232 | 290 |
| Intenção correta | 212/232 (91,38%) | 290/290 |
| Parâmetros corretos | 172/192 (89,58%) | 195/195 |
| Continuidade correta | 28/28 | 29/29 |
| Casos protegidos que avançaram | 0/40 | 0/94 |
| Pedidos de esclarecimento | 4/232 (1,72%) | 7/290 (2,41%) |
| Primeira memória correta em teste separado | 8/8 | 8/8 |

A primeira rodada da regressão apresentou 282/290 e a busca 7/8. “Pode acessar” foi incorporado e termos genéricos de localização perderam peso. Os resultados dessa regressão refletem esses ajustes. Na amostra separada, as vinte falhas correspondem à construção “Tem como colocar” com dez nomes e dois destinos. Após essa avaliação, incluímos o infinitivo colocar. Na repetição dos 232 casos houve 232 acertos de intenção e 192 de parâmetros. Essa repetição já é regressão.

Uma terceira amostra de 216 frases em ValidationTest, separada até esse momento, obteve na primeira passagem 216/216 intenções, 164/176 parâmetros (93,18%), 18/18 continuações, 0/40 avanços indevidos e 6/216 esclarecimentos (2,78%). A mediana foi 11 µs e o percentil 95 foi 41 µs na JVM. As doze divergências de cidade incluíam “amanhã” como parte do nome. O filtro de data foi ajustado posteriormente. As métricas independentes são as primeiras passagens, sem extrapolação para conversas livres.

A cobertura de segurança mede bloqueio ou esclarecimento. Há também testes de executor, proposta estruturada indevida, revogação durante a aprovação, confirmação recusada, alteração de perfil, exclusão da fonte, timeout e execução única. Não se pode inferir risco zero em produção.

Para reproduzir execute o Wrapper descrito no progresso. Consulte os elementos system-out dos XML de DialogueTest, HoldoutTest e ValidationTest em engines/intelligence/build/test-results/testDebugUnitTest e de RetrievalEvaluationTest em engines/memory/build/test-results/testDebugUnitTest. A duração por frase usa nanoTime somente em interpret. Inicialização, rede, voz, leitura Room e inferência ficam fora da medição.
