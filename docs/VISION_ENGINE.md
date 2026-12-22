# JARVIS Vision Engine

## Códigos e documentos

Com a câmera aberta, use **Perguntar** ou a voz e diga “leia o QR Code”, “leia o código de barras” ou “leia o texto”. A captura local consulta ML Kit Barcode Scanning ou OCR latino. O primeiro código com conteúdo aparece na tela. Só há ação de abrir para HTTPS sem credenciais, mediante revisão e confirmação. Nenhum código executa um comando automaticamente.

Após OCR, confira os dados antes de copiar, ouvir, salvar como nota ou compartilhar pelo seletor do Android. O PDF contém uma página com a imagem amostrada, sem correção de perspectiva. Escolha o destino pelo seletor. A soma usa os valores reconhecidos em notação brasileira, exibindo as parcelas. O total impresso pode ser contado novamente. A leitura de números inclui datas e identificadores. Verifique a seleção visualmente. A tradução usa a mesma foto e o fluxo de revisão do Gemini. A câmera não grava a prévia em segundo plano.


Em **Visão**, autorize a câmera quando solicitado. A tela usa a traseira inicialmente. Use Inverter para trocar a lente, o controle de zoom para aproximar e Lanterna na traseira com flash. O foco contínuo fica a cargo do CameraX e do aparelho. Pausar análise mantém a prévia. Fechar ou Voltar encerra a sessão. Sair do primeiro plano interrompe a captura.

O botão Voz usa o mesmo reconhecimento do Início. A opção de reconhecimento do Android pode transmitir áudio conforme as configurações existentes. A prévia e a detecção contínua ficam no aparelho. O envio de uma foto ao Gemini exige confirmação em cada consulta. Os comandos de abertura pedem confirmação antes de exibir a tela, inclusive se o Android já tiver autorizado a câmera.

| Frase após “Jarvis” | Ferramenta |
| --- | --- |
| Abra sua visão, ative o scanner ou abra a câmera inteligente | abrirScannerVisual |
| Desative a visão | fecharScannerVisual |
| Troque a câmera | alternarCamera |
| Ative a lanterna da câmera | ativarLanternaCamera |
| O que você vê? | consultarObjetosVisiveis |
| Conte os objetos | contarObjetos |
| Analise o ambiente | iniciarAnaliseAmbiente |
| Pare a análise do ambiente | pararAnaliseAmbiente |

## Perguntas sobre a câmera

Abra Visão e toque em **Voz** ou **Perguntar**. Os comandos do scanner continuam disponíveis. As perguntas digitadas em Perguntar são tratadas como consultas visuais, mesmo se tiverem a forma de uma instrução para uma ferramenta do telefone.

| Pedido | Como é processado |
| --- | --- |
| Onde está meu controle remoto? | O detector local procura a categoria e informa o terço da tela. Não identifica propriedade. |
| Quantos carros aparecem na imagem? | Conta carros no quadro local recente. |
| Leia esse documento. | OCR local com [ML Kit para escrita latina](https://developers.google.com/ml-kit/vision/text-recognition/v2/android), limitado a 3.000 caracteres. A leitura pode ser falada em voz alta. |
| Encontre uma garrafa vermelha. Procure uma chave de carro. | Atributos específicos e categorias ausentes pedem revisão de uma foto para o Gemini. |
| Identifique essa peça mecânica. Traduza essa placa. Descreva o ambiente. | Perguntas complexas usam a mesma revisão e a chave do Gemini selecionado. |

### Privacidade e contexto

O aplicativo mostra o JPEG e a pergunta antes de cada envio. Confira a imagem inteira, inclusive o fundo. A autorização vale somente para essa consulta e menciona expressamente documentos, credenciais e outros dados sensíveis. Não há detecção ou ocultação automática de todos os segredos. Se não quiser compartilhar algum dado, cancele e reenquadre. A confirmação expira em 60 segundos. Cancelar após iniciar a transmissão interrompe a chamada, mas não recupera bytes já recebidos pelo Google.

O painel mostra a foto analisada com marcadores numerados quando há coordenadas válidas. **Perguntar sobre a foto** reutiliza essa imagem e inclui a pergunta anterior visível na revisão. Para uma cena diferente, toque em **Voltar à câmera** e faça outra pergunta. A foto sai do contexto após 60 segundos de exibição do resultado, ao fechar ou ao sair da tela. Nenhuma foto é salva pelo JARVIS. Para encerrar uma busca local, diga “Cancelar busca” ou limpe o filtro. A busca local pode acompanhar o objeto nos quadros seguintes. A resposta falada é por consulta.

### Integração

VisionQueryEngine coordena VisualSearchSession, VisualObjectMatcher e OCR. O aplicativo injeta a ponte para HybridAIEngine. GeminiAIProvider usa o mesmo transporte e credencial de [IA híbrida](HYBRID_AI.md). GeminiVisionProvider envia uma imagem JPEG de até 1.280 pixels no lado maior e até 1.000.000 de bytes, sem EXIF da câmera ou histórico geral. Há um limite local de quatro envios por minuto e vinte por processo, somados ao contador de uso do provedor. A cota e o faturamento do projeto Google continuam valendo.

A requisição usa [Function Calling](https://ai.google.dev/gemini-api/docs/function-calling) com uma única função terminal, informarResultadoVisual. A resposta aceita texto e até doze objetos com nome, descrição e região opcional. O formato [box_2d](https://ai.google.dev/gemini-api/docs/image-understanding) traz mínimo vertical, mínimo horizontal, máximo vertical e máximo horizontal entre 0 e 1.000. A conversão normaliza os quatro valores sobre o JPEG já orientado e espelhado como a prévia. Não há pontuação sintética, distância estimada ou transferência de caixas antigas à prévia. Texto OCR e resultados do modelo não são interpretados como comandos. Não são oferecidas ferramentas de ação ou identificação de pessoas.

## HUD e comandos por voz

Toque no nome do modo na parte superior para alternar sem trocar a câmera. O ponto ao lado de Voz fica preenchido durante a escuta. A interface usa a prévia ao vivo em toda a tela. Os elementos gráficos são desenhados no Compose. A varredura luminosa é uma animação de estado e não representa a posição da inferência.

**Normal** inicia sem destaques. Toque em Buscar objeto, filtre a lista e escolha uma categoria, ou peça “Jarvis, procure uma garrafa na imagem”. Também são aceitos “localize” e “encontre” com o complemento “na câmera” ou “na visão”. O filtro mostra apenas a categoria pedida. A posição indica o terço horizontal onde fica o centro da caixa na tela. A porcentagem é a pontuação retornada pelo modelo. Limpar busca remove os destaques.

**Máquina de combate** é o nome do scanner ambiental informativo. O painel mostra pessoas, animais e outros objetos como grupos separados. Rostos usam cantos brancos, sem pontuação, identificação ou contagem duplicada. O histórico local exibe até três categorias recentes, uma em telas baixas, e expira após 15 segundos sem nova observação. A troca para Normal recupera a busca anterior. Fechar limpa a sessão.

As etiquetas ocupam até cinco espaços disponíveis, priorizando confiança e evitando sobreposição. As demais caixas permanecem visíveis. A rotação de análise e prévia acompanha a tela. Durante o ajuste de zoom os resultados anteriores são descartados. A câmera usa um recorte comum antes do giro e do espelhamento. O painel exibe FPS da análise apenas depois de medir um intervalo real.

| Comando após “Jarvis” | Efeito |
| --- | --- |
| Ativar modo máquina de combate | Solicita confirmação e ativa o scanner |
| Voltar ao modo normal | Volta ao filtro de busca |
| Iniciar varredura | Solicita confirmação e inicia a análise ambiental |
| Parar varredura | Pausa inferência e mantém a câmera aberta |
| Quantas pessoas estão aqui? | Conta caixas da categoria pessoa no quadro recente |
| Identifique os objetos presentes | Lê as categorias e quantidades do quadro recente |

O reconhecimento e a fala usam os turnos existentes. O scanner não narra mudanças a cada quadro. As consultas consideram todo o quadro, mesmo quando houver filtro visual. Não há classificação de risco ou direcionamento.

## Funcionamento

O módulo `:engines:vision` expõe VisionEngine, o estado de controle e a tela Compose. JarvisApplication injeta a mesma instância na interface e no VisionCommandHandler. O registro marca as ações como localOnly e privateTurn. LocalCommandEngine reconhece frases explícitas, e AgentOrchestrator usa o executor com validação de primeiro plano. As ferramentas não entram no esquema da IA e o resultado não vira memória de conversa.

CameraController vincula Preview e ImageAnalysis ao mesmo recorte. FrameAnalyzer gira os pixels e normaliza as caixas, com espelhamento na frontal. VisionOverlay desenha apenas resultados do quadro recente. ObjectTrackingEngine associa por categoria e interseção sobre união de pelo menos 0,30 entre quadros consecutivos. IDs são descartáveis e podem mudar após cruzamentos, oclusão, pausa ou troca de lente. Não há identificação de pessoas, reconhecimento biométrico, avaliação de ameaça, seleção de alvos ou persistência de imagens e características faciais.

### Escolha dos modelos

- O [detector padrão do ML Kit](https://developers.google.com/ml-kit/vision/object-detection) oferece categorias amplas. Para objetos usamos MediaPipe Tasks com [EfficientDet-Lite0](https://ai.google.dev/edge/mediapipe/solutions/vision/object_detector) em formato LiteRT. A API de tarefas cuida do pré e pós-processamento que seria necessário implementar com [LiteRT direto](https://ai.google.dev/edge/litert/android).
- [Modelo FP16 v1](https://storage.googleapis.com/mediapipe-models/object_detector/efficientdet_lite0/float16/1/efficientdet_lite0.tflite) de Google/MediaPipe, [Apache 2.0](https://huggingface.co/litert-community/MediaPipe-ObjectDetector-EfficientDet-Lite0). O APK inclui o arquivo original como vision.tflite e a licença em Apache-2.0.txt. SHA-256 do modelo `4b59100025bea1235a84c1038879a6cccc9f6c49f5e41144e91e74d99e780993`.
- 80 categorias COCO, incluindo pessoas, animais, veículos, celulares, notebooks, garrafas, cadeiras, mesas de jantar e mochilas. Computador de mesa completo não é categoria específica. Limiar de 0,45 e até 20 objetos por inferência. A contagem exclui rostos e pode errar ou omitir objetos.
- [ML Kit Face Detection embarcado](https://developers.google.com/ml-kit/vision/face-detection/android) opera em modo rápido sem classificação, contornos ou pontos faciais. Os modelos funcionam sem download durante a sessão.

### Desempenho

Um executor serial mantém o detector na mesma thread, tenta GPU para objetos e recorre à CPU se o delegado falhar. CameraX descarta quadros antigos. VisionPerformanceMonitor mede a cadência de análise e a duração do processamento em milissegundos. O primeiro quadro ainda não tem intervalo para calcular FPS. O teto normal é 8 análises/s e o intervalo cresce com a latência. O lado maior da imagem de análise cai de até 640 para 480 pixels acima de 180 ms, em economia de energia, com bateria até 15% ou aquecimento moderado. Nessas três condições de energia ou temperatura o teto cai para 2 análises/s. Calor severo suspende a inferência. A prévia continua ativa. Após dois segundos os resultados expiram. Ausência de análise é diferente de um quadro analisado sem detecções.

## Aceite físico pendente no Galaxy A34 5G

1. Negar, conceder e revogar a câmera. Verificar confirmação por voz, indicador do sistema, retorno, bloqueio, troca de app e disponibilidade da câmera em outro app.
2. Em modo avião, experimentar ambas as lentes, zoom, foco perto e longe, flash e giro em ambos os sentidos. Conferir caixas nas bordas e espelhamento da frontal.
3. Comparar rótulos e contagens com a cena, incluindo duas instâncias iguais, rostos e objetos parcialmente ocultos. Testar as oito ações por voz, pausa e retomada.
4. Medir FPS, latência, memória, temperatura e bateria durante uso prolongado. Conferir GPU e fallback CPU, economia de energia e liberação após várias aberturas.
5. Repetir os seis comandos, fazer uma busca, retornar ao modo Normal e conferir se a fala ocorre somente em resposta ao usuário. Medir o alinhamento após giros de 90° e 180° e ao ajustar o zoom. Conferir legibilidade em paisagem, cenas lotadas e expiração do histórico.
6. Em modo avião, verificar leitura local, localização e contagem. Com Gemini configurado e uma foto sem dados pessoais, testar recusa, aceite único, cancelamento, perda de rede e nova pergunta sobre a mesma foto. Comparar o contador antes e depois. Testar uma placa com texto de comando inofensivo e confirmar que nenhuma ferramenta é acionada. Conferir marcadores nas duas lentes e a expiração do contexto.
7. Para distribuição, seguir [Atualizações](UPDATE_ENGINE.md). Conferir assinatura, instalação sobre a versão anterior e preservação de memória, Gemini, voz e pareamento. Nunca instalar o debug sobre uma instalação assinada com outra chave.
