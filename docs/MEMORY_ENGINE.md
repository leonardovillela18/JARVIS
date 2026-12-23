# Memory Engine

## Intelligence Core em revisão local

A busca em candidatos autorizados combina raridade de termos, campos, famílias de conceitos, aproximação por trigramas e recência. As representações derivadas só existem durante a consulta. A exclusão remove a fonte da próxima busca. Preferências pessoais continuam fora da recuperação geral. A gravação verifica duplicatas entre até 256 itens recentes da categoria. Estrutura Room inalterada. [Detalhes e limites](INTELLIGENCE_CORE.md).

Perfil pessoal usa preferências com prefixo reservado, criptografia do repositório e recuperação automática desativada. Os campos são editáveis em Mais → Organização. A agenda de tarefas, notas e rotinas fica em outro banco privado, sem a camada de criptografia do perfil. [Comandos e validação](ORGANIZATION.md)

Abra **Mais → Memórias** em uma janela compacta ou **Memórias** na barra lateral de uma janela ampla. Escolha uma categoria para consultar os registros, pesquisar nos itens carregados ou carregar mais. Ações de exclusão e exportação mostram uma confirmação. As categorias editáveis aceitam novos registros e alterações de título e conteúdo. Conversas e resultados de ferramentas são registros do que ocorreu e podem ser consultados, exportados ou excluídos.

| Categoria | Origem e uso |
| --- | --- |
| Conversas | Turnos completos de texto e voz. O Chat restaura as últimas 30 trocas. A geração consulta até oito trocas recentes e mantém fora do prompt os turnos protegidos. |
| Curto prazo | Trechos de turnos elegíveis e registros manuais. Expiram após 48 horas. Excluir uma conversa remove o trecho automático correspondente. |
| Longo prazo | Registros manuais duráveis, como projetos, nomes de dispositivos e descrições de comandos personalizados. |
| Preferências | Registros manuais, como nome preferido ou preferências de conversa. |
| Autorizadas | Registros salvos explicitamente pela tela ou pela ferramenta `salvarMemoria`. O conteúdo fica fora da recuperação automática. A ferramenta `consultarMemoria` exige confirmação. |
| Ferramentas | Registro local com nome, status e horário. Inclui recusas e falhas identificadas, sem argumentos nem respostas das ferramentas. |

Para o assistente usar uma preferência ou memória manual automaticamente, ative **Permitir uso como contexto do assistente**. Por exemplo, crie uma preferência com título “Nome preferido” e conteúdo “Marcos” e pergunte “Como devo ser chamado?”. Para um projeto, use o nome do projeto no título. O armazenamento de uma descrição de comando ou dispositivo fornece contexto ao Llama. A execução continua limitada às ferramentas cadastradas.

## Seleção e segurança

O `AgentOrchestrator` consulta `MemoryRetriever`. A implementação inicial compara palavras sem distinção de caixa ou acento e dá peso maior a títulos. A busca local avalia até 64 registros recentes por categoria de curto prazo e preferências, além de até 256 de longo prazo. Envia até três trechos ao AI Engine. O orçamento do prompt pode excluir esses trechos quando a mensagem e as instruções consumirem a janela. A interface `MemoryRetriever` aceita uma implementação futura com embeddings locais sob as mesmas regras de autorização.

O banco Room v3 separa categorias por tipo e guarda título e conteúdo em BLOBs AES-256-GCM, usando uma chave do Android Keystore. Identificador, tipo, datas e indicação de recuperação permanecem disponíveis para consultas SQL e são autenticados pelo GCM. A migração preserva a confirmação de apresentação e migra os pares da tabela antiga para a categoria Autorizadas. O app mantém o banco em armazenamento privado e desativa backup pelo manifesto. [Criptografia Android](https://developer.android.com/privacy-and-security/cryptography)

O filtro de credenciais recusa padrões conhecidos, como senhas identificadas no texto, cabeçalhos Bearer e formatos comuns de tokens. Turnos que acionam esse filtro não são gravados. A filtragem é heurística e a criptografia também protege dados que não correspondam aos padrões. Credenciais reconhecíveis em registros legados permanecem protegidas, ficam fora de exportação e das consultas do assistente e podem ser excluídas pela tela.

O arquivo JSON exportado é **legível** e pode incluir dados pessoais da categoria escolhida. A exportação usa o seletor de arquivos do Android e pode criar uma cópia em um provedor externo se o usuário escolher esse destino. Excluir um item no app não exclui cópias que já foram exportadas. [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files)

## Validar em aparelho

1. Instale a versão sobre uma instalação v2 com memórias autorizadas e apresentação já confirmada. Confirme que os dados e a preferência seguem disponíveis.
2. Crie uma preferência de nome ou projeto, habilite seu uso como contexto e pergunte sobre ela no Chat. Desabilite a opção e confirme que a recuperação deixa de sugerir o registro.
3. Salve uma informação via ferramenta ou pela categoria Autorizadas. Reinicie o aparelho e consulte conversas, a memória autorizada e o histórico da ferramenta. Solicite a mesma consulta no Chat e recuse a confirmação, então repita e autorize.
4. Edite uma memória manual, exporte a categoria para um arquivo local e confira o JSON. Exclua um item e verifique que ele deixou de aparecer no app. Teste que uma entrada marcada como senha é recusada.
5. Limpe o histórico do Chat e confirme que conversas e curto prazo foram excluídos, enquanto as demais categorias continuam disponíveis.
