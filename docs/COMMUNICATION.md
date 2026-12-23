# Communication & Personal Assistant

Versão Android em revisão local. A compilação não confirma permissões, conteúdo disponível, conexão OAuth ou comportamento do aparelho. Comece em **Mais → Integrações**. As permissões são separadas. Revogue as permissões comuns nas informações do aplicativo e o acesso especial em Acesso a notificações.

## Notificações e privacidade

1. Autorize o [NotificationListenerService](https://developer.android.com/reference/android/service/notification/NotificationListenerService) nas configurações do Android. Essa autorização é ampla. Só depois selecione e salve os pacotes que podem fornecer prévias. Nada é selecionado inicialmente. Para outro aplicativo informe o identificador exato, não o nome comercial.
2. Toque na categoria para alternar. Em Contatos informe os nomes prioritários separados por vírgulas, iguais ao título exibido. O nome de uma notificação não prova identidade. A prioridade também considera notificações de chamada.
3. Com retenção zero, consulte apenas as notificações ativas. Para histórico, escolha de 1 a 168 horas. A gravação exige aparelho desbloqueado. Uma atualização substitui a chave anterior. Há limite de 200 prévias históricas e até 50 linhas exibidas. O vencimento é aplicado no acesso ao banco. Salvar a seleção apaga o histórico anterior.
4. A pesquisa considera aplicativo, categoria, título e trecho. O resumo local agrupa por pacote e remetente. O resultado representa as prévias disponíveis e pode omitir grupos, notificações silenciosas, conteúdo protegido e mensagens já dispensadas. A filtragem de aplicativos e padrões sensíveis é conservadora e pode errar. Não cadastre bancos ou autenticadores.
5. Privacidade permite limpar dados de Integrações, desligar alertas e encerrar a sessão local. Perfil, agenda do Android, mensagens, tarefas e autorizações concedidas nas contas continuam separados. Desconecte o Gmail antes da limpeza para solicitar revogação também no servidor.

As configurações e o histórico ficam em Room com conteúdo criptografado. Respostas privadas não integram o histórico de conversação ou o catálogo da IA. Conteúdos externos são dados. Não há processamento automático de comandos presentes nas prévias, na agenda ou nos e-mails. Reconhecimento de voz pelo serviço do sistema continua sujeito às opções anteriores do usuário.

## WhatsApp e contatos

A consulta usa [Contacts Provider](https://developer.android.com/identity/providers/contacts-provider) com READ_CONTACTS, apelidos já existentes e preferência numérica local. Cadastre nomes completos. Homônimos ou mais de um número sem preferência interrompem o preparo. Em Contatos pesquise e escolha o número. Favoritos e relações são campos locais, independentes dos apelidos usados em ligações. “Lembre que Vitória é minha namorada” usa o cadastro de apelidos.

O [Click to Chat](https://faq.whatsapp.com/5913398998672934/) abre o WhatsApp pessoal com número internacional e texto. Números de 10 ou 11 dígitos sem prefixo internacional recebem 55. Use + e código do país para outros destinos. Prepare, revise, corrija ou descarte o rascunho temporário. O comando “mande” abre a conversa após aprovação. Confirme o envio no aplicativo. Quando o reconhecimento local está disponível, as solicitações simples de abertura e navegação feitas por voz podem aceitar “sim” ou “não” após a prévia falada.

A resposta via [RemoteInput](https://developer.android.com/reference/android/app/RemoteInput) exige aprovação, uma única prévia ativa elegível de WhatsApp ou Business, ação de resposta semântica compatível e revalidação do pacote, chave e conteúdo. O retorno confirma apenas a entrega da solicitação à ação. O compartilhamento usa seletor de arquivos e Sharesheet, com escolha final do aplicativo e destinatário. Não há API de leitura de conversas, disparo em massa ou integração empresarial de servidor com Business Platform.

## Gmail opcional

1. No Google Cloud crie ou selecione o projeto sob sua administração. Ative a Gmail API. Configure Google Auth Platform com nome, contato, público e usuários de teste. Não coloque senhas, chaves de servidor ou client secrets no código.
2. Execute .\gradlew.bat :app:signingReport e cadastre um cliente OAuth Android para br.com.jarvis e o SHA-1 do certificado do APK instalado. Debug e release precisam de clientes correspondentes. Preserve a chave de distribuição anterior.
3. Cadastre incrementalmente os [escopos de Gmail](https://developers.google.com/workspace/gmail/api/auth/scopes) gmail.readonly, gmail.compose e gmail.send. Leitura e composição são restritas. Envio é sensível. A composição permite mais ações do que criar rascunhos. Verifique as exigências de consentimento, revisão e políticas antes de ampliar o público.
4. Em um aparelho com Google Play Services, entre em Integrações → E-mail e autorize apenas a operação desejada. O [AuthorizationClient](https://developers.google.com/android/reference/com/google/android/gms/auth/api/identity/AuthorizationClient) pode solicitar escolha da conta. O aplicativo guarda um token somente em memória e limita a sessão a 45 minutos ou recusa HTTP 401. Uma nova autorização substitui a sessão anterior. Se necessário autorize leitura novamente. Desconectar tenta revogação. Confira também a Conta Google se a revogação falhar.
5. A busca aceita sintaxe Gmail, por exemplo **is:unread**, **from:dominio.example**, **subject:reunião**, **after:2026/12/01** ou **has:attachment**. Mostra até cinco resultados por consulta. O resumo é extrativo a partir de cabeçalhos e trechos. Datas encontradas são sugestões. Confirme destinatário, assunto e corpo. Preparar resposta gera nova mensagem, sem garantir encadeamento. Use o assunto para preparar tarefa ou evento, conferindo manualmente as datas. A criação de rascunho e o envio são ações diferentes. Em caso de erro confira a conta antes de repetir.

Nenhum cliente OAuth foi provisionado por esta atualização. Não há validação de chamadas reais. Consulte as [cotas e faixas de cobrança do Gmail](https://developers.google.com/workspace/gmail/api/guides/quotas) antes de ativar. O uso básico do assistente independe do Gmail e de VPS.

## Mídia, mapas e direção

[MediaSessionManager](https://developer.android.com/reference/android/media/session/MediaSessionManager) usa o acesso especial do listener. Ações exigem uma sessão identificável e suporte declarado pelo reprodutor. O progresso é a última posição informada. O volume anterior do sistema e o Desktop Control foram preservados. Use “no celular” ou “no computador” para remover ambiguidade. As saídas listadas são dispositivos de áudio Android.

Cadastre o ID de 22 caracteres de uma playlist Spotify ou uma URL HTTPS de vídeo ou canal do YouTube. Exemplos incluem “Toque minha playlist de academia” e “Abra aulas no YouTube”. Busca ou abertura não prova reprodução iniciada. Sem Spotify Web API, App Remote ou YouTube Data API nesta versão. Não há transferência entre dispositivos Spotify Connect, repetição, aleatório ou consulta automática do último vídeo. [Transferência pelo Spotify](https://developer.spotify.com/business/documentation/web-api/reference/transfer-a-users-playback) exige OAuth e Premium. Consulte [restrições de desenvolvimento](https://developer.spotify.com/blog/2026-02-06-update-on-developer-access-and-platform-security) e [cotas de busca do YouTube](https://developers.google.com/youtube/v3/docs/search/list).

[Localização aproximada](https://developer.android.com/develop/sensors-and-location/location/permissions) usa ACCESS_COARSE_LOCATION com o app aberto. Rede e geocodificador podem estar indisponíveis ou consultar o provedor do sistema. Distância em linha reta usa locais sem ambiguidade. Cadastre destinos no perfil. [Maps URLs](https://developers.google.com/maps/documentation/urls/get-started) e [Waze](https://developers.google.com/waze/deeplinks) recebem o destino após aprovação. Trânsito e tempo de viagem ficam no navegador de rotas.

Modo dirigir é manual, em memória. Encurta resumos, restringe prévias e operações pessoais, permite rascunho e suspende os novos alertas. Não bloqueia toda a interface nem controla alertas de outros apps. Configure antes de sair e estacione para interagir com a tela. Não há ativação Bluetooth. Veja também [agenda e proatividade](PERSONAL_SCHEDULE.md).

## Matriz de revisão

Em todas as linhas a validação física continua pendente. “Compilação” indica que o código entrou no APK, sem garantir a execução do serviço no aparelho. Os testes JVM não acionam contas ou aplicativos reais.

| Função e estado | Exemplo | Implementação | Acesso, dependência e custo | Teste disponível | Próxima verificação |
| --- | --- | --- | --- | --- | --- |
| Prévias e histórico, parcial | Quem me mandou mensagem? | InboxService.kt, Rules.kt, Vault.kt | Listener opcional e lista de pacotes, local | Deduplicação, prioridades, filtros, exclusão e conteúdo externo nas regras | Títulos reais, revogação, retenção, bloqueio |
| Contatos, parcial | Qual é o telefone do João? | PersonalAssistant.kt, AndroidNativeTools.kt | READ_CONTACTS, local | Homônimos e normalização | Múltiplos números, favoritos, apelidos e relacionamento |
| WhatsApp, parcial | Mande para o João que vou chegar | PersonalRouter.kt, PersonalAssistant.kt, ChatViewModel.kt | App instalado, internet do app e contatos. RemoteInput opcional | Texto, número e seleção de ferramenta com confirmação | Ditar, recusar, revisar, conferir destinatário e ação |
| Agenda, parcial | Estou livre sexta-feira às 15 horas? | Agenda.kt, PersonalAssistant.kt | READ_CALENDAR para consultas e formulário externo, sem API paga obrigatória | Datas e conflitos | Fuso, exceções e formulários da agenda real |
| Gmail, requer configuração | Tenho algum e-mail novo? | Gmail.kt, Integrations.kt | Google Cloud, OAuth Android, Play Services, cotas Google | Expiração local e escopos | Cadastro Android, conta e verificação de consentimento |
| Mídia, parcial | Pause o Spotify | PersonalMedia.kt, PhoneTools.kt, ControlCommands.kt | Listener e sessão compatível. Assinatura do provedor opcional para recursos próprios | Roteamento e regressão Desktop | Spotify, YouTube, controles reais, saída e metadados |
| Navegação, parcial | Onde estou? | PersonalMedia.kt | Localização aproximada, geocodificador, Maps ou Waze, sem chave de rotas | Compilação | Permissão, rede, rotas e ambiguidade |
| Modo dirigir, parcial | Vou dirigir | PersonalAssistant.kt, Integrations.kt | Manual e local | Compilação | Testar parado, interrupção e retorno ao app |
| Resumos, parcial | Resumo profissional | PersonalAssistant.kt, Expansion.kt | Fontes locais, Internet, Gmail e PC opcionais | Roteamento, Planner, rotinas | Fontes autorizadas e indisponíveis |
| Alertas, parcial | Ativar em Integrações | AlertWorker.kt, ComputersScreen.kt, DesktopPanel.kt | WorkManager e notificações, sem monitoramento adicional de rede | Compilação | Intervalos, bloqueio, canais e restrição de bateria |
| Tarefas, parcial | Todo sábado me lembre de lavar o carro às 9h | Organization.kt, Recurrence.kt, ClockChange.kt | Room, Keystore e WorkManager locais | Regras, datas e esquema em SQLite | Migração Android com chave real, fuso e reinício |
| Personalidade, parcial | Me chame de senhor | ChatViewModel.kt, PersonalCommands.kt | Perfil local. Provedores de IA existentes mantêm seus próprios custos | Preservação de resultado numérico | Fala, estilo, erros e confirmações |
| Dados pessoais, parcial | Privacidade em Integrações | MemoryCipher.kt, Vault.kt, Organization.kt | Keystore e Room, local | Esquemas, política de memória e regras sensíveis | Rotação de aparelho, limpeza e perda da chave |

O estilo é aplicado na apresentação local de respostas finais. Não há garantia de tom e extensão uniformes em streaming, erros, alertas ou confirmações. O modo dirigir não substitui a atenção no trânsito. Aplicativos externos podem alterar os dados fornecidos pelas suas ações oficiais.
