# JARVIS Desktop Control

Revisão privada de 23/12/2026. Comece com arquivos descartáveis e aplicativos sem trabalho aberto. Validação física pendente.

## Como começar

1. Configure o [Tailscale](TAILSCALE.md) e faça o [pareamento presencial](DESKTOP_SETUP.md). Abra o painel da mesma conta Windows no console desbloqueado. O serviço roda como LocalService. O painel interage com janelas e arquivos e usa SessionAgent para conferir a sessão.
2. Em **Desktop Control**, identifique o celular por endereço e ID. Marque somente os grupos necessários. Depois de novo pareamento reabra a página. Desmarque permissões ou use **Revogar este celular**. A revogação global continua disponível.
3. Autorize programas detectados em App Paths ou escolha um executável instalado. Defina apelidos únicos, de preferência sem acentos para a voz. O catálogo é comum aos celulares autorizados da mesma conta. Para trocar apelido, favorito ou caminho remova a entrada e cadastre novamente.
4. No Android, em **Mais → Computadores**, abra **Desktop Control** no PC online. Versões antigas precisam ser atualizadas para o painel novo. Com vários computadores use a seleção visual. Voz e rotinas de ação direta exigem um único vínculo.
5. Confirme os pedidos no celular e confira o painel Windows nos pedidos presenciais. A autorização expira em cerca de 25 segundos. Cancelar interrompe etapas futuras. Um efeito já entregue pode ocorrer mesmo sem resposta. Confira o estado antes de repetir.

## Permissões por aparelho e exemplos

| Grupo no Windows | Pedido ou controle | Alcance |
| --- | --- | --- |
| Desempenho | Como está meu computador? Qual programa está consumindo mais memória? Rede do PC | WMI, processos acessíveis, discos e tráfego medido. Latência ICMP para IP configurado localmente. |
| Aplicativos | Abra o Discord no computador. Minimize o Chrome. Feche o Spotify. | Apelido local. Controle de janela exige uma janela principal identificável. O Windows pode impedir o foco. |
| Forçar fechamento + Aplicativos | Force o fechamento de Discord | Aprovação extra no PC e verificação de processo crítico. Pode perder dados. |
| Áudio | Coloque o volume do PC em 30%. Qual música está tocando? Silencie meu microfone. | Dispositivo multimídia padrão. Reativação do microfone exige confirmação no PC. Sem gravação. |
| Arquivos | Liste os arquivos de downloads. Procure meu currículo no computador. | Busca de currículo na pasta com apelido documentos. |
| Editar arquivos | Organize minha pasta Downloads. Crie uma pasta chamada Projetos 2027. | Criação por voz usa downloads. Prévia no Windows para organização. Alterações exigem autorização local. |
| Transferências | Envie essa foto para meu computador. Traga meu currículo para o celular. | Seleção visual. Indique o caminho inteiro, inclusive nome. Também aceita Compartilhar no Android para tipos registrados. |
| Captura | Mostre meu segundo monitor. | O principal é 1. Autorização local por imagem, aviso visível e sessão desbloqueada. Ampliar, salvar, compartilhar ou analisar a prévia. Compartilhamento e Gemini exigem nova confirmação. |
| Energia | Desligue meu computador daqui a 30 minutos. Cancele o desligamento. | Um agendamento em memória de 1 a 1440 minutos. Revalida sessão, permissão e vínculo no vencimento. Suspensão e hibernação dependem de suporte. |
| Projetos | Abra meu projeto JARVIS no VS Code. Tenho alterações pendentes? Execute os testes do projeto Jarvis. | Pasta cadastrada, site HTTPS opcional, Git para Windows e tarefas fixas. |
| Jogos | Vamos jogar Valorant. | Executável autorizado. Ajuste e restauração de volume exigem Áudio. |
| Texto | Traga o texto que selecionei no computador. | Copie primeiro no Windows. Troca manual no painel. Limite de 2048 caracteres sem quebras de linha. |
| Energia clássica e Aplicativos clássicos | Bloqueie meu computador. Abra o VS Code no computador. | Habilitados inicialmente para preservar o uso anterior, com autorização clássica de programas. Consultas clássicas continuam disponíveis aos aparelhos pareados. |

Grupos novos começam desativados. Nunca envie senhas ou tokens. As permissões não classificam o conteúdo de documentos ou imagens. Autorize apenas pastas dedicadas e projetos confiáveis. Uma pasta de projeto não vira automaticamente um compartilhamento.

## Arquivos e transferências

- Exemplo de caminho **downloads/relatorio.pdf**. Para pesquisa use **downloads>.pdf** ou **documentos>currículo**. Para renomear, copiar e mover informe dois caminhos completos separados por >. Arquivos existentes bloqueiam a gravação. Escolha outro nome.
- PDF, PNG, JPG, JPEG, WebP, MP4, MOV, MP3, DOCX, XLSX e PPTX em unidade fixa. Há bloqueios de nomes sensíveis, caminhos absolutos, componentes inválidos, atributos ocultos e de sistema, pontos de nova análise e arquivos com múltiplos vínculos. Não compartilhe locais alteráveis por outras contas. A validação por caminho não elimina corridas com outro processo local entre conferência e uso.
- Busca não recursiva nos primeiros 2.000 itens, com até 100 resultados. Hoje usa última modificação local. Organização de até 25 arquivos por lote, sem desfazer automaticamente movimentos concluídos. A lixeira usa a interface do Windows. Recuse qualquer aviso de exclusão definitiva.
- Uma transferência por celular. Cada bloco de até 64 KiB tem deslocamento e nova requisição autenticada. Limite inicial de 32 MiB configurável de 1 a 1024 MiB. A conclusão compara SHA-256 nos dois lados. Interrupções exigem novo início. O Windows fecha temporários inativos após 90 a 120 segundos. O Android usa cache privado e limpa ao sair ou ao voltar para a tela após uma hora. Uma interrupção abrupta durante a gravação pode deixar arquivo parcial.
- Capturas usam memória no PC. Conteúdo protegido pode aparecer em branco ou falhar. Análise opcional envia JPEG reduzido ao Gemini já configurado.

## Rotinas e desenvolvimento

Em **Organização**, escolha um modelo, ajuste ações, gatilhos e horários e salve. Modelos não sobrescrevem rotinas existentes. Trabalho usa a integração anterior de energia, espera autenticada, VS Code, projeto único, site, Git e tarefas. Gamer usa Discord, Steam, volume 40 e Valorant como valores editáveis. “Vamos jogar Valorant” abre só o jogo. “Encerre o modo gamer” restaura volume e silêncio salvos no mesmo dispositivo de áudio durante a sessão. Encerrar expediente consulta Git e programas, solicita fechamento normal do VS Code e confirmação separada do desligamento. O Planner interrompe dependências após falha e não reexecuta efeitos incertos automaticamente.

Projetos suportam um site e VS Code. Cadastre Code.exe se instalado por usuário. Git usa o executável em Program Files e repositório com diretório .git. Apenas build e test do .NET com --no-restore e prazo de 12 segundos são cadastrados pelo painel. Podem executar código do projeto e gerar artefatos. Exigem autorização no cadastro e no momento da execução. Não há comando livre, commit, push ou deploy pelo protocolo.

## Limitações e aceite físico

O protocolo original só admitia verbos fixos e respostas interativas de um byte. A [arquitetura](DESKTOP_ARCHITECTURE.md) descreve os limites atuais. ControlVersion 1 anuncia o conjunto de ações, sem garantir permissões ou sensores. O serviço serializa pedidos e pode ficar ocupado durante a aprovação. Logs registram ID, verbo e desfecho, omitindo parâmetros e blocos de dados. Histórico visual Android temporário.

A leitura ACPI não identifica necessariamente a CPU. A carga da GPU é o maior contador de motor por processo. A VRAM reportada pelo WMI pode estar truncada. Não há temperatura específica de GPU ou CPU garantida. O [LibreHardwareMonitor](https://github.com/LibreHardwareMonitor/LibreHardwareMonitor) usa MPL 2.0 e parte dos sensores exige privilégios. Ficou fora do pacote. Nenhum driver instalado. Disco observado por unidade, sem ranking por processo. O áudio usa NAudio.Wasapi 2.2.1 com [Core Audio](https://learn.microsoft.com/en-us/windows/win32/api/endpointvolume/nn-endpointvolume-iaudioendpointvolume) e a sessão de mídia do Windows. Troca da saída padrão pendente. Wake-on-LAN dependeria de firmware, placa e um emissor alcançável na LAN. Permanece a integração anterior da tomada, sem corte de energia.

Antes de distribuir, testar em PC e celular de laboratório o pareamento antigo e novo, recusa por grupo, revogação e bloqueio durante aprovação. Validar programas instalados por usuário, janela com edição pendente, mídia e microfone, sensores, arquivo repetido, junction, queda entre blocos, cancelamento e limpeza. Conferir dois monitores com DPI diferentes, tela protegida, aviso de captura, análise opcional, recuperação de conexão e rotinas. Testar energia apenas com trabalho salvo. Validar instalação, atualização e restauração no Windows de teste. O pacote local não foi assinado para distribuição.
