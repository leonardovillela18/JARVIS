# Conversa por voz

1. Toque em **Falar com o JARVIS** no Início ou no Chat e autorize o microfone no diálogo do Android. Comandos locais funcionam sem importar a Llama.
2. Fale em português brasileiro. A transcrição parcial aparece quando o provedor oferece esse recurso. Ao concluir, o JARVIS encerra o reconhecedor, interpreta a transcrição e lê a resposta com o sintetizador Android. Se o serviço de reconhecimento falhar ao se conectar, o JARVIS pode orientar você pela voz a digitar o comando no Chat.
3. Use **Parar conversa por voz** para cancelar a escuta, a geração ou a leitura. Para iniciar outro turno, toque novamente no microfone após o encerramento.
4. Em **Configurações → Voz do JARVIS**, ajuste velocidade, tonalidade e voz. A leitura das respostas a comandos digitados e testes de habilidades vem ligada e pode ser desativada durante a sessão. Use **Consultar vozes instaladas** para listar as opções locais pt-BR. Se a lista estiver vazia, instale uma voz nas configurações de síntese de voz do Android. A resposta textual permanece no Chat se a leitura ficar indisponível. A fala é interrompida ao sair do JARVIS, inclusive quando uma ação abre outro aplicativo.

## Privacidade e disponibilidade

- No Android 12 ou superior, o Voice Engine consulta a disponibilidade de um serviço dedicado no dispositivo. A partir do Android 13, consulta também se o provedor informa pt-BR instalado. Se a consulta de idioma for inconclusiva, a interface informa que o serviço local existe e que o idioma ainda precisa ser confirmado.
- O serviço padrão do Android exige autorização e um novo toque no microfone. Se o serviço local falhar apesar de ver o idioma instalado, **Início** e **Chat** oferecem **Permitir alternativa do Android**. O toque seguinte usa a alternativa disponível. Use **Voltar ao reconhecimento local** para repetir o teste local. A alternativa pode enviar o novo áudio pela internet e não reaproveita a sessão que falhou. O código do erro do Android aparece quando o provedor o informa. [SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer)
- A sessão requer um toque e permissão de microfone. O reconhecedor é encerrado em resultado, erro, cancelamento ou após 30 segundos. Ao sair da tela visível do aplicativo, o ciclo de vida da Activity cancela a sessão com voz. O JARVIS não armazena o áudio. As preferências de voz e a autorização do serviço padrão vivem na sessão atual do app.
- O ChatViewModel aguarda o encerramento do reconhecedor antes da inferência e mantém o botão na função de parar até que o sintetizador também tenha sido encerrado. O microfone só abre com um novo toque. O núcleo usa eventos do reconhecedor, da inferência e do sintetizador para indicar escuta, processamento e fala. As ondas animadas representam a fase, sem medição do volume do áudio.

## Extensão futura para “Jarvis”

A ativação por botão entra no orquestrador da sessão através de `startVoice()`. Os adaptadores de reconhecimento e leitura são independentes da origem do acionamento. Uma implementação de palavra de ativação deverá usar um detector separado, com consentimento específico, indicador de captura, forma de desligamento e exclusão mútua com o TTS. O `SpeechRecognizer` seguirá limitado a sessões curtas. Para qualquer captura fora da Activity, avalie as permissões em uso e os limites de início de serviços em primeiro plano do tipo microfone. Nesta versão a captura fica vinculada à Activity e a palavra de ativação é uma extensão futura. [Restrições de execução em segundo plano](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start) · [Tipos de serviço em primeiro plano](https://developer.android.com/develop/background-work/services/fgs/service-types)

## Validar em aparelho

- Negue a permissão e confirme que a captura não começa. Autorize-a e teste um comando local com a Llama ausente.
- Em Android 13+ com o pacote pt-BR instalado, habilite modo avião, fale uma pergunta e valide a transcrição, o envio e a leitura com uma voz local. A presença de resultados parciais depende do provedor.
- Em aparelho que não oferece a rota local, confira que a gravação permanece desativada até autorizar o serviço do sistema. Confira a indicação de possível processamento pela internet.
- Se o serviço local informar falha ou desconexão com pt-BR instalado, verifique o código do Android na interface. Toque em **Permitir alternativa do Android** e confirme que o microfone só volta a captar com outro toque. Confira a indicação da rota alternativa. Use **Voltar ao reconhecimento local** para repetir o teste.
- Cancele em escuta, processamento e fala. Durante a resposta, verifique que o indicador do microfone fica desligado. Saia do app durante a escuta e confirme que ela termina. Volte e inicie um novo turno explicitamente.
- Altere velocidade, tonalidade e voz e inicie uma nova conversa. Teste também sem voz pt-BR instalada e verifique que a resposta ainda aparece em texto.
