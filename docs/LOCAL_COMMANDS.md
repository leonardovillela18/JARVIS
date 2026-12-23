# Comandos locais no Android

## Intelligence Core em revisão local

O diálogo resolve aliases, negação, perguntas de orientação e correções antes dos interpretadores anteriores. Exemplo de continuação após sucesso no PC — “Abra o Discord no computador”, “Agora minimize ele”, “Pode fechar também”. Uma referência sem antecedente válido pede esclarecimento. O contexto estruturado expira em dois minutos. [Detalhes e limites](INTELLIGENCE_CORE.md).

## Comunicação e assistência pessoal

- “Quem me mandou mensagem?”, “Tenho alguma notificação importante?”, “Resuma minhas notificações das últimas duas horas” e “Leia minhas mensagens prioritárias”.
- “Prepare uma mensagem para a Vitória dizendo que estou chegando”, “Corrija a mensagem para estou saindo”, “Confirme a mensagem” e “Cancele a mensagem”. Para ação de notificação, “Responda que já estou indo”.
- “Quais compromissos tenho hoje?”, “Agenda entre 10/01/2027 e 15/01/2027”, “Marque uma reunião amanhã às 14h por 30 minutos local escritório” e “Todo sábado me lembre de lavar o carro às 9h”.
- “Tenho algum e-mail novo?”, “Liste e-mails com anexos”, “Pesquise vídeos sobre Python no YouTube”, “Pause o Spotify” e “Qual música está tocando no celular?”.
- “Onde estou?”, “Distância entre Curitiba e Florianópolis”, “Me leve para casa no Waze”, “Vou dirigir”, “Encerre o modo dirigir”, “Resumo rápido” e “Resumo completo”.

Veja [pré-requisitos e limites](COMMUNICATION.md). Para ações pendentes de confirmação no outro aplicativo, confira a conclusão lá.

Para comandos no Windows, veja [Desktop Control](DESKTOP_CONTROL.md). Exemplos locais incluem “Minimize o Chrome”, “Quais aplicativos estão abertos?”, “Qual música está tocando?” e “Vamos jogar Valorant”. Pedidos de arquivo e captura podem abrir uma etapa visual de seleção ou confirmação.

Antes da interpretação nativa, o Chat e a voz reconhecem as operações de organização, perfil, contas, celular e sequências. Ações disponíveis em uma sequência passam pelo executor de ferramentas. [Comandos e validação](ORGANIZATION.md)

O microfone e o envio de texto funcionam sem importar a Llama. O `LocalCommandEngine` interpreta frases explícitas em pt-BR, normaliza acentos e encaminha chamadas tipadas ao orquestrador. O mesmo executor aplica esquema, confirmação, permissões e presença em primeiro plano. Uma frase desconhecida só chega ao modelo quando a variante selecionada está instalada. A escuta por voz ainda depende do reconhecedor do aparelho e a resposta falada da voz disponível em TextToSpeech. A rota de reconhecimento do sistema, quando habilitada pelo usuário, pode enviar áudio ao provedor.

| Comando de exemplo | Comportamento |
| --- | --- |
| “Jarvis, ligue a lanterna”; “apague a lanterna”; “a lanterna está ligada?” | Usa CameraManager e espera confirmação do Android. Uma câmera em uso pode tornar a lanterna indisponível. |
| “Consulte o contato Maria Silva”; “ligue para Mamãe” | A leitura da agenda pede permissão. Após identificar um telefone compatível e único, a chamada pede confirmação específica. A opção padrão abre o discador preenchido. |
| “Defina o apelido mamãe para Maria Silva”; “remova o apelido mamãe” | Usa preferências criptografadas do Room, sem persistir o telefone. |
| “Abra o discador”; “abra o aplicativo Calendário”; “abra a câmera” | Abre a tela diretamente. Aplicativos são procurados pelo nome e precisam ter uma correspondência única. |
| “Configure um alarme para as 07:15”; “inicie um temporizador de 5 minutos” | Envia horário ou duração ao app Relógio após confirmação. Confirme lá o registro. |
| “Ajuste o volume para 30%”; “ative o modo silencioso” | Ajusta mídia; para silencioso, conceda o acesso ao modo Não perturbe e repita o comando. O app confere o nível ou modo informado pelo Android. |
| “Consultar bateria”; “quanto espaço livre tenho” | Lê percentual e espaço interno por APIs locais. |
| “Abra as configurações de Wi-Fi”; “verifique as atualizações do JARVIS” | Abre uma tela da lista permitida ou consulta o canal OTA configurado, sem baixar ou instalar por voz. |
| “Me leve para casa” | Envia ao Google Maps o endereço da memória local `casa`. |

Para “ligue para”, dê o complemento “para Maria Silva” na próxima interação em até 30 segundos. Se vários contatos corresponderem, repita com o nome completo. Se houver vários telefones, tente “ligue para Maria Silva celular”, com os tipos celular, casa ou trabalho cadastrados na agenda. A confirmação mostra o contato e os quatro últimos dígitos. Contatos não entram no histórico de ferramentas ou de conversas do JARVIS. Apelidos ficam no Room com recuperação pelo modelo desativada.

A opção separada de ligação direta só é solicitada por “faça uma ligação direta para Maria Silva” ou pelo teste equivalente. Ela usa a permissão Telefone e ainda exige confirmar o contato encontrado. Para testar sem discar, use a opção padrão. [CameraManager](https://developer.android.com/reference/android/hardware/camera2/CameraManager) · [Agenda](https://developer.android.com/reference/android/provider/ContactsContract.CommonDataKinds.Phone) · [AlarmClock](https://developer.android.com/reference/android/provider/AlarmClock)

## Validar no celular

1. Com a Llama ainda ausente, abra **Chat** e envie “consulte a bateria” pelo teclado. Depois use o microfone e teste ligar, consultar e desligar a lanterna. Confira a resposta falada em pt-BR e o estado físico da lanterna. Repita em modo avião para testar a rota de voz local.
2. Abra **Habilidades** e use os botões de teste. Confira câmera, discador, aplicativos, Relógio, volume, silencioso, armazenamento, configurações e OTA. A consulta OTA precisa de rede.
3. Teste a agenda com um contato autorizado, um nome duplicado e um contato com dois telefones. Cancele na confirmação de consulta e na confirmação depois da resolução. Depois permita o fluxo padrão e confira o número preenchido no discador. A rede telefônica e as regras do Android afetam a modalidade direta.
4. Confira o bloqueio sem permissão, saia do JARVIS com uma confirmação aberta e verifique que ela é descartada. Confira que uma conversa livre ainda funciona após selecionar uma Llama compatível.
