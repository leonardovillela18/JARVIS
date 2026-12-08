# Conversa por voz

1. Toque no centro do núcleo no **Início** ou em **Voz** no **Chat** e autorize o microfone. Comandos locais funcionam sem importar a Llama.
2. Fale em português brasileiro. A transcrição parcial aparece quando o provedor oferece esse recurso. Ao concluir, o JARVIS encerra o reconhecedor, interpreta a transcrição e lê a resposta com o sintetizador Android. Se o serviço de reconhecimento falhar ao se conectar, o JARVIS pode orientar você pela voz a digitar o comando no Chat.
3. Toque novamente no centro do núcleo ou em **Parar conversa por voz** no Chat para cancelar. No Início, a transcrição final fica abaixo dos anéis. Abra o Chat para ler a resposta.
4. Em **Configurações → Voz do JARVIS**, ajuste velocidade, tonalidade e voz. A leitura das respostas a comandos digitados e testes de habilidades vem ligada e pode ser desativada durante a sessão. Use **Consultar vozes instaladas** para listar as opções locais pt-BR. Se a lista estiver vazia, instale uma voz nas configurações de síntese de voz do Android. A resposta textual permanece no Chat se a leitura ficar indisponível. A fala é interrompida ao sair do JARVIS, inclusive quando uma ação abre outro aplicativo.

## Privacidade e disponibilidade

- No Android 12 ou superior, o Voice Engine consulta a disponibilidade de um serviço dedicado no dispositivo. A partir do Android 13, consulta também se o provedor informa pt-BR instalado. Se a consulta de idioma for inconclusiva, a interface informa que o serviço local existe e que o idioma ainda precisa ser confirmado.
- Se as palavras saírem erradas com o serviço local, ative **Preferir o reconhecimento do Android** em **Configurações** e toque novamente no microfone. Se houver falha do serviço local, **Início** e **Chat** também oferecem **Permitir alternativa do Android**. O serviço padrão pode enviar o novo áudio pela internet. Use **Voltar ao reconhecimento local** para comparar as duas rotas. O código do erro do Android aparece quando o provedor o informa. [SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer)
- O pedido de reconhecimento em pt-BR inclui sugestões opcionais para frases de abertura de aplicativos, como “abra o Instagram”. O efeito depende do reconhecedor. O texto transcrito segue para o mesmo fluxo de comandos.
- A sessão requer um toque e permissão de microfone. O reconhecedor é encerrado em resultado, erro, cancelamento ou após 30 segundos. Ao sair da tela visível do aplicativo, o ciclo de vida da Activity cancela a sessão com voz. O JARVIS não armazena o áudio. As preferências de voz e a autorização do serviço padrão vivem na sessão atual do app.
- O ChatViewModel aguarda o encerramento do reconhecedor antes da inferência e mantém o botão na função de parar até que o sintetizador também tenha sido encerrado. O microfone só abre com um novo toque. O núcleo usa eventos do reconhecedor, da inferência e do sintetizador para indicar escuta, processamento e fala. As ondas animadas representam a fase, sem medição do volume do áudio.

## Ativação “Olá, Jarvis”

1. Em **Configurações → Ativação por voz**, toque em **Definir JARVIS como assistente padrão** no Android 12 ou posterior. No Galaxy, abra **App de assistente digital** na tela de aplicativos padrão, escolha **JARVIS** e volte ao app.
2. Escolha **Olá, Jarvis** ou **Hello, Jarvis**, toque em **Cadastrar e ativar**, conceda microfone e notificações e repita a frase selecionada três vezes com pausas em um local silencioso. O contador mostra quantas amostras foram capturadas. O detector compara exemplos acústicos e a precisão varia com ambiente, distância e pronúncia.
3. Volte à tela inicial do Android com o telefone desbloqueado, diga a frase sozinha e aguarde o núcleo começar a escutar antes de falar o comando. O botão **Parar escuta** fica nas Configurações do JARVIS e na notificação.
4. O detector roda localmente e pausa quando a Activity está visível ou o aparelho está bloqueado. Os exemplos acústicos ficam só em memória. Após parar a escuta, reiniciar o aparelho ou perder o processo, é preciso cadastrar novamente. A frase aciona uma sessão normal, sujeita às mesmas permissões e confirmações de comandos.

Use **Testar reconhecimento da frase aqui** para verificar a captura sem sair do app. **Testar abertura pelo Android** verifica a sessão de assistente sem depender da frase. Se a abertura automática falhar com a escuta ativa, a notificação oferece acesso direto ao app.

### Continuar por voz no Maps

1. Diga “salve o endereço de casa como”, seguido do endereço completo, e confirme. Você também pode usar uma memória existente com a chave `casa`. O endereço fica na memória local do JARVIS.
2. Com a ativação por frase ligada e a tela desbloqueada, diga “abra o Maps”. Depois que o Maps abrir, diga “me leve para casa” em até 15 segundos. Esse turno extra usa o reconhecedor local pt-BR, quando disponível, e termina ao ouvir uma frase ou ao atingir o limite. A escuta pela frase de ativação volta em seguida.
3. Se o turno extra não estiver disponível, invoque o assistente pelo gesto do Android ou pela frase cadastrada e peça “me leve para casa”. O mesmo comando funciona pelo Chat. O JARVIS envia o endereço ao Google Maps para iniciar a rota. [Intents do Google Maps para Android](https://developer.android.com/guide/components/google-maps-intents)

**Voz robótica.** Em **Configurações → Voz do JARVIS**, ative a opção para aplicar um efeito digital à voz local pt-BR. A voz original precisa estar instalada no Android. Para testar a diferença, diga “consulte a bateria” com a opção desligada e depois ligada.

### Navegar no YouTube por voz

1. Em **Configurações → JARVIS — controle do YouTube**, abra os ajustes de acessibilidade do Android e ative o serviço com o mesmo nome. O serviço interage com os controles que o YouTube oficial oferece ao Android.
2. Com a ativação por voz ligada e o reconhecimento local em pt-BR disponível, diga **“abra o YouTube”**. Quando aparecer a indicação de escuta, diga **“próximo vídeo”** ou **“vídeo anterior”** para navegar no feed, e **“sim, iniciar esse vídeo”** para selecionar o vídeo visível mais acima e pedir tela cheia. O YouTube decide a orientação do player. A quantidade que o feed avança depende dos controles de rolagem expostos na tela.
3. Diga **“sair do vídeo”** para retornar à lista ou **“parar controle do YouTube”** para encerrar a escuta. A sessão também termina ao sair do YouTube, bloquear a tela ou após 30 minutos. As frases são processadas no celular. O JARVIS não guarda o áudio nem o conteúdo da tela.

O fluxo é para a lista de vídeos e o player convencional. As ações dependem dos controles acessíveis na versão instalada do YouTube. Valide no Galaxy a navegação, a abertura em tela cheia e o retorno ao feed, inclusive com o som do vídeo ativo.

## Validar em aparelho

- Negue a permissão e confirme que a captura não começa. Autorize-a e teste um comando local com a Llama ausente.
- Em Android 13+ com o pacote pt-BR instalado, habilite modo avião, fale uma pergunta e valide a transcrição, o envio e a leitura com uma voz local. A presença de resultados parciais depende do provedor.
- Em aparelho que não oferece a rota local, confira que a gravação permanece desativada até autorizar o serviço do sistema. Confira a indicação de possível processamento pela internet.
- Se o serviço local informar falha ou desconexão com pt-BR instalado, verifique o código do Android na interface. Toque em **Permitir alternativa do Android** e confirme que o microfone só volta a captar com outro toque. Confira a indicação da rota alternativa. Use **Voltar ao reconhecimento local** para repetir o teste.
- Compare a transcrição em **Início** para “abrir Instagram”, “abra o YouTube” e “ligue a lanterna”. Repita com o serviço padrão autorizado e observe se cada frase foi transcrita corretamente e acionou o comando esperado.
- Cancele em escuta, processamento e fala. Durante a resposta, verifique que o indicador do microfone fica desligado. Saia do app durante a escuta e confirme que ela termina. Volte e inicie um novo turno explicitamente.
- Altere velocidade, tonalidade e voz e inicie uma nova conversa. Teste também sem voz pt-BR instalada e verifique que a resposta ainda aparece em texto.
