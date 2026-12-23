# IA híbrida do JARVIS

## Intelligence Core em revisão local

O processamento automático considera modelo instalado, complexidade aproximada, pressão de memória e economia de energia. A configuração da nuvem continua explícita. Exclusivamente local impede a geração externa e a análise remota de imagens no HybridAIEngine, inclusive no diagnóstico. Não habilita modelos ausentes. A política é verificada antes de iniciar a chamada. Alterar o modo não desfaz transmissões anteriores. [Detalhes e limites](INTELLIGENCE_CORE.md).

## Configurar no Android

1. Em **Configurações → Inteligência artificial**, selecione **Gemini principal**. Crie uma chave no Google AI Studio em um projeto que permaneça na franquia gratuita e cole a chave no campo do app. Toque em **Aplicar provedor**. O modelo usado é `gemini-3.5-flash-lite`, via REST `generateContent`. A disponibilidade da franquia e seus limites dependem do projeto e da região. O JARVIS não altera o faturamento nem ativa busca paga do Google. [Chaves Gemini](https://ai.google.dev/gemini-api/docs/api-key) · [Preços e franquias](https://ai.google.dev/gemini-api/docs/pricing#gemini-3.5-flash-lite)
2. Habilite **Compartilhar histórico recente elegível** para conversas com continuidade. O aplicativo pode enviar até seis turnos com contexto autorizado. As consultas pessoais com comandos explícitos de agenda e memória ficam no aparelho. O texto que você enviar livremente por Chat ou voz no modo Gemini pode ser enviado ao Google. O compartilhamento de memórias para contexto tem um controle próprio e usa apenas a recuperação autorizada da Memory Engine. Dados retornados pela agenda e valores consultados em memórias protegidas ficam no aparelho.
3. **Llama local** usa o modelo já importado. **Comandos locais** dispensa modelos e chaves. Os dois modos ainda podem consultar as fontes públicas que você autorizar em **Internet**. Trocar para um modo local remove a chave ativa do armazenamento do app. O modo **OpenAI** é opcional e requer sua chave, a confirmação de custo e um projeto com acesso ao modelo. [API OpenAI](https://developers.openai.com/api/reference/resources/chat/subresources/completions/methods/create)
4. Use **Limite de chamadas de ferramentas por interação** para limitar o plano Gemini. Configurações mostra requisições iniciadas e tokens informados pelo provedor nesta sessão. **Memórias → Ferramentas** mostra o histórico técnico local com nome, horário e status. É possível suspender novos registros naquela sessão pelo controle em Inteligência artificial.

A [Visão](VISION_ENGINE.md) reutiliza o Gemini selecionado, a credencial salva e o contador de uso. Cada envio exige revisão de uma foto e do texto, inclusive perguntas seguintes sobre a mesma foto. A análise contínua não usa a API.

## Ferramentas e fontes

| Pedido de exemplo | Fonte ou execução |
| --- | --- |
| “Qual é a cotação do dólar?” ou “Qual é a cotação do euro?” | Banco Central Europeu. Referência diária em reais, com data. USD/BRL é calculado de EUR/BRL e EUR/USD. |
| “Cotação do Bitcoin” | Coinbase Exchange. BTC, ETH e SOL em dólares, com horário UTC do último negócio devolvido pela API. |
| “Previsão do tempo em Curitiba, Paraná” | Open-Meteo e GeoNames. Três dias, com datas locais, temperaturas e chance de chuva. |
| “Pesquise sobre o assunto” | Instância SearXNG configurada pelo usuário. |
| “Leia a página https://…” | URL HTTPS de domínio autorizado em Internet. |
| “Consulte a memória nome do projeto” | Busca local com confirmação, usando a chave da memória autorizada. |
| “Por que o céu é azul?” | Resposta direta do modelo selecionado. |

Autorize as fontes em **Configurações → Internet** e confirme cada acesso conforme o fluxo atual. O resultado mostra links e sinaliza o uso do cache. Uma cotação diária de referência pode ser de um dia útil anterior. A previsão informa as datas dos valores e o tempo atual informa o horário local do modelo. [Banco Central Europeu](https://www.ecb.europa.eu/stats/policy_and_exchange_rates/euro_reference_exchange_rates/html/index.en.html) · [Coinbase Exchange](https://docs.cdp.coinbase.com/api-reference/exchange-api/rest-api/products/get-product-ticker) · [Open-Meteo](https://open-meteo.com/en/docs)

## Arquitetura e limites

- Chat e voz usam a mesma entrada no AgentOrchestrator. Com Gemini ativo, o roteador prioriza a interpretação do modelo. O registro de funções Gemini é derivado do ToolRegistry. O ToolExecutor valida esquema, permissões, primeiro plano e confirmações. O resultado real retorna no protocolo nativo, com os IDs e as partes assinadas originais. O OpenAI recebe as funções de consulta explicitamente disponibilizadas a ele. A Llama mantém o mecanismo local existente.
- O Gemini pode solicitar várias ações até o limite escolhido. Leituras independentes marcadas no registro podem rodar em paralelo. Ações com confirmação e outras operações rodam em sequência. A interação recusa chamadas repetidas e encerra o planejamento após dados externos, resultado privado ou negação. Ao atingir a cota antes de executar ações, o JARVIS pode usar um comando local ou a Llama instalada. Se a API falhar após o início da execução, o app devolve os comprovantes e não reexecuta o pedido automaticamente. Os limites aplicam-se à interação atual. Uma nova solicitação explícita é um novo turno. Para alarmes, o adaptador do Relógio conserva o próximo horário, sem agendar datas arbitrárias.
- No uso pessoal, a chave fornecida no próprio aparelho fica cifrada com AES-GCM e uma chave do Android Keystore. A configuração cifrada fica no diretório privado excluído do backup. O app precisa decifrar a chave durante o uso. Um aparelho comprometido ou processo instrumentado pode expor dados em memória. Chaves de produção pertencem a um servidor, conforme a orientação dos provedores. A interface de transporte permite adicionar um adaptador de backend autenticado no futuro, com identidade do usuário, cotas e chaves armazenadas no servidor. O APK atual não exige backend. [Segurança da chave Gemini](https://ai.google.dev/gemini-api/docs/api-key) · [Segurança da chave OpenAI](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety)

## Validação

- Em **Configurações → Inteligência artificial**, **Testar conexão com Gemini** envia uma frase fixa ao modelo ativo pela mesma API do Chat, sem histórico, memórias ou funções. O painel também mostra o diagnóstico da última chamada do Chat, inclusive o código HTTP quando disponível. Ele distingue rede, chave, cota, modelo e rejeição da solicitação, sem mostrar detalhes privados enviados pelo servidor.
- A suíte JVM verifica o contrato REST e os controles do agente com respostas de teste, sem consultar uma conta Gemini ou OpenAI.
- O teste HTTPS opt-in verifica consultas ao BCE e ao Open-Meteo pelo Internet Engine, além da consulta existente à IANA. O acesso à Coinbase foi bloqueado pelo filtro de rede no Windows usado para validar.
- Para a validação no Galaxy, forneça sua chave em Configurações, faça uma pergunta geral por voz, ligue a lanterna e depois diga “Agora pode desligar” com o histórico elegível ativo. Teste também um pedido composto, negue uma autorização e tente um pedido de memória protegida. A chamada autenticada aos provedores, o Keystore e as ações físicas precisam ser validados no aparelho.
