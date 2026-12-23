# Agenda, lembretes, resumo e alertas

## Agenda

O adaptador Agenda usa [Calendar Provider e intents de calendário](https://developer.android.com/identity/providers/calendar-provider). Conceda READ_CALENDAR em Integrações → Agenda. Visualiza calendários sincronizados e visíveis no aparelho, que podem incluir contas Google. O conteúdo local pode estar desatualizado se a sincronização estiver suspensa. Criar abre o formulário do calendário. Editar abre o editor. Cancelar abre o compromisso para exclusão manual. Nenhuma dessas ações confirma alteração no provedor ou envia convites pelo JARVIS. Não há WRITE_CALENDAR.

- “Meus calendários”, “Quais compromissos tenho amanhã?”, “Agenda de semana”, “Agenda entre 10/01/2027 e 20/01/2027” e “Quando é meu próximo compromisso?”. Busca de próximo evento limitada a 90 dias. A consulta semanal usa sete dias corridos.
- “Estou livre sexta-feira às 15 horas?” considera blocos de uma hora e qualquer evento visível sobreposto. “Horários livres hoje” considera inícios das 8 às 18 horas. Não é consulta de disponibilidade compartilhada.
- “Marque uma reunião amanhã às 14h por 30 minutos local escritório”. Duração inicial de uma hora e máximo de 24 horas. Confira a prévia. O calendário externo pode ignorar extras e regras. Configure lembretes e confirme a gravação no formulário.
- “Adicione academia de segunda a sexta às 18h”, “Agende estudo todo dia às 19h” e “Agende revisão toda semana às 9h”. Conflitos verificados no primeiro horário quando há permissão. O fuso é o do dispositivo. Revise eventos de dia inteiro e horários em transições de fuso.
- “Edite a reunião de amanhã” e “Cancele a reunião de amanhã” exigem uma única correspondência. Não há exclusão automática.

## Organização

Use Mais → Organização → Tarefa. Informe data e hora local de início. Para mensal use o campo de dia mensal. Deixe-o vazio para **diária**, **semanal**, **anual**, **úteis**, **1,3,5** ou **intervalo 2**. Segunda é 1 e domingo é 7. Intervalos são contados em dias. A primeira ocorrência é a data escolhida. A regra governa as seguintes. Datas inexistentes são puladas. Ao concluir um item recorrente ou processar seu lembrete, a próxima ocorrência é calculada. Adiar muda a referência das próximas ocorrências.

Exemplos de voz e Chat incluem “Todo dia às 8 horas me lembre de bater o ponto”, “De segunda a sexta me lembre de ir para a academia às 18 horas”, “Todo sábado me lembre de lavar o carro às 9h”, “Todo dia 10 me lembre de pagar a faculdade às 9h”, “Adie o lembrete estudo por 15 minutos” e “Cancele o lembrete estudo”. Para adiar ou cancelar use o título exato após a palavra lembrete. Cancelar o aviso mantém a tarefa. Para aniversário informe a data de início no editor e escolha anual. Para aviso antes do retorno do almoço configure a duração no perfil e diga “Saí para almoçar às 11h36, me avise cinco minutos antes de voltar”.

O [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) mantém trabalho persistente. O receptor de ajuste do relógio e fuso solicita reagendamento. A execução é aproximada e depende das políticas de energia, permissões e canais. Não use para obrigações que exijam horário exato.

## Resumo e alertas

Configure as fontes por nome em Integrações → Resumo diário. O resumo usa hora local, tratamento do perfil e fontes disponíveis. São aceitos agenda, tarefas, lembretes, prioridade, bateria, aniversarios, clima, pc e email. Clima usa a cidade do perfil e Internet previamente ativada. E-mail requer autorização ativa. PC requer um vínculo. Contagens de tarefas são pendências totais. Aniversários contam registros de contatos com mês e dia compatíveis.

“Bom dia, Jarvis”, “Resumo da manhã”, “Resumo da tarde”, “Resumo da noite”, “Resumo rápido”, “Resumo pessoal”, “Resumo profissional” e “Resumo completo” usam o mesmo agregador com limites, rótulos e filtros. Uma rotina existente com gatilho idêntico mantém precedência. Em Organização, use as mesmas frases em etapas separadas. O plano pede aprovação para ações sensíveis. Ações que abrem outro app podem interromper etapas seguintes por perda de primeiro plano.

Em Alertas inteligentes escolha dias, janela no mesmo dia, intervalo mínimo de 30 a 1440 minutos, limite de bateria, hora do almoço, hora do resumo e canal. Desligado inicialmente. Um único trabalho periódico local avalia a cada 30 minutos, sujeito a atraso. Prioriza compromisso nos próximos 30 minutos, prévias prioritárias, bateria, resumo, almoço e atrasos, nessa ordem. Aplica intervalo global e compara com o último alerta. Uma regra prioritária pode adiar outra. O resumo agendado exclui Gmail, clima e PC.

Bloqueio, modo dirigir, Não perturbe ou compromisso visível em andamento suprimem essa verificação. O modo dirigir não persiste após reiniciar o processo. Avisos de tarefas existentes continuam em canal próprio. Os alertas de PC são opcionais e usam eventos do painel Android, sem consultas adicionais. Detectam Offline → Online durante a atualização em Computadores e integridade verificada da transferência, antes de salvar a cópia recebida no local final. Não há fala proativa, integração Bluetooth, detecção de jogos ou regra automática para chuva.

## Aceite em dispositivo de teste

1. Atualizar uma instalação de teste com dados conhecidos e a mesma assinatura. Conferir títulos, rotinas, notas, lembretes e histórico após migração e após reinício. Testar alteração do fuso e recuperação de lembretes.
2. Revogar cada permissão, bloquear a tela e verificar que prévias e alertas privados não são anunciados. Usar apenas conteúdo fictício. Verificar retenção e limpeza.
3. Validar contas de calendário, ambiguidade, evento recorrente, ações canceladas e recusa de permissões. Não confirmar alterações reais durante o teste.
4. Conferir escolhas de contato, resposta remota, microfone, mídia, Maps e Waze com o aparelho parado. Em Gmail validar separadamente o consentimento, a expiração e a revogação com conta autorizada de teste.
