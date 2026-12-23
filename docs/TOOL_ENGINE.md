# Tool Engine

## Intelligence Core em revisão local

No aplicativo, pedidos reconhecidos passam antes da inferência. Funções privadas e locais ficam fora da seleção do modelo. Mais de 16 candidatas públicas ativam classificação lexical e limite de 12. O executor reaplica a política após autorização e antes da execução. O modo consultivo usa uma lista positiva. Uma autorização não vale para outra etapa. [Detalhes e limites](INTELLIGENCE_CORE.md).

O Chat, por texto ou voz, tenta primeiro as [operações locais e sequências](ORGANIZATION.md). As etapas usam o mesmo registro e executor. Os demais pedidos seguem para o `AgentOrchestrator`. Ele fornece ao Llama um catálogo compacto de funções no prompt de sistema. O modelo pode responder em texto ou devolver um único objeto JSON com exatamente `name` e `parameters`. Por exemplo, para consultar a hora, a chamada esperada é `{"name":"consultarHora","parameters":{}}`. A convenção de JSON é do JARVIS sobre o template conversacional Llama 3.2 e mantém o mecanismo de funções personalizadas em prompt da Meta. [Formato de prompt Llama 3.2](https://dev.meta.ai/llama/docs/model-cards-and-prompt-formats/llama3_2#tool-calling-1b3b)

## Limites e autorização

- O `ToolRegistry` é fechado e reúne nome, descrição, parâmetros, esquema, permissões e implementação. `ToolCallJson` usa leitura JSON estrita, rejeitando chaves duplicadas, tipos inesperados, argumentos extras e conteúdo após o objeto. Código, arrays e blocos Markdown não são formatos de execução.
- O `ToolExecutor` valida a chamada antes de solicitar confirmação. A caixa de diálogo contém o nome e os argumentos validados. O `PermissionManager` verifica as permissões do Android antes da execução. Cada confirmação vale para uma chamada e tem prazo de 60 segundos. A execução exige o JARVIS em primeiro plano e tem prazo cooperativo de 5 segundos.
- O turno permite **uma chamada**, com até duas inferências. A primeira usa temperatura zero e reserva pelo menos 128 tokens para decidir entre texto e chamada. A segunda usa os parâmetros de geração do usuário e recebe a decisão e o resultado real em uma mensagem de ferramenta. Ela não pode executar funções. Cada inferência tem prazo de 90 segundos. Cancelar encerra o trabalho pendente. Uma operação que o Android já aceitou pode permanecer efetiva após o cancelamento.
- O resultado da ferramenta aparece separadamente no aplicativo. Falhas, recusas e timeouts são informados pelo status real. O modelo pode errar ao interpretar a intenção ou resumir o resultado. A resposta gerada não é usada como autorização.
- As ferramentas não executam comandos, scripts, URLs arbitrárias ou chamadas fora do registro. Os argumentos são dados, inclusive os valores de memória que retornam à Llama. Turnos com ferramentas protegidas permanecem visíveis na sessão, mas ficam fora do contexto inferido dos próximos turnos.

## Ferramentas disponíveis

| Ferramenta | Argumentos | Comportamento |
| --- | --- | --- |
| `consultarHora` | Nenhum | Lê a hora e o fuso local do aparelho. |
| `consultarData` | Nenhum | Lê a data local e formata em pt-BR. |
| `abrirAplicativo` | `nome` | Após confirmação, envia ao Android a abertura de uma atividade de launcher com nome ou pacote exato e sem ambiguidade. |
| `consultarBateria` | Nenhum | Lê o percentual informado pelo Android. |
| `consultarArmazenamento` | Nenhum | Lê capacidade e espaço disponível no volume interno do app, em GiB. |
| `ajustarVolume` | `percentual` de 0 a 100 | Após confirmação, ajusta somente o volume de mídia e devolve o valor lido de volta. |
| `consultarMemoria` | `chave` | Após confirmação, recupera a memória exata no Room. |
| `salvarMemoria` | `chave`, `valor` | Após confirmação, insere uma chave nova no Room. Preserva valores já existentes. A migração do banco mantém a confirmação de apresentação anterior. |
| `criarLembrete` | `titulo`, `quando` | Após confirmação e autorização de notificações, agenda uma notificação local aproximada para até 30 dias. Aceita hora local `AAAA-MM-DDTHH:mm` ou `+N` minutos a partir da confirmação. |

Lembretes usam um alarme inexato. O Android pode atrasar a entrega. Esta versão não restaura alarmes após reinicialização ou encerramento forçado. Em Android 13 ou posterior, a caixa de confirmação permite solicitar a permissão de notificações antes de confirmar o agendamento. [Alarmes inexatos](https://developer.android.com/develop/background-work/services/alarms) · [Permissão de notificações](https://developer.android.com/develop/ui/views/notifications/notification-permission)

As cinco ferramentas da integração Home Assistant estão documentadas no [guia de casa inteligente](SMART_HOME.md). Elas usam um prazo de execução de 15 segundos, com limites próprios de conexão e leitura.

As quatro ferramentas de consulta externa estão no [guia do Internet Engine](INTERNET_ENGINE.md). Elas pedem confirmação e têm prazo de execução de 20 segundos.

## Validar no aparelho

1. Importe o 1B ou o 3B conforme o [guia de IA](AI_ENGINE.md). Peça a hora e a bateria. Verifique o resultado separado e a resposta natural.
2. Peça para abrir um aplicativo pelo nome exibido e recuse. Repita e confirme. Peça um app ausente e verifique a mensagem de indisponibilidade.
3. Ajuste o volume de mídia e confira o valor do Android. Salve uma memória, reinicie o aplicativo e consulte a mesma chave. Confirme que negar a consulta não revela o valor.
4. Peça um lembrete em cinco minutos. Em aparelho com Android 13+, exercite a recusa e a concessão de notificações. Confirme o agendamento permitido e verifique a entrega no aparelho.
5. Inicie por voz, crie uma chamada sensível e cancele a confirmação. Repita deixando a caixa de diálogo aberta até o timeout. Confira que nenhuma ação foi aplicada.
