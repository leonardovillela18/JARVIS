# Internet Engine

As consultas externas começam desativadas. Em **Configurações → Internet**, indique as fontes que você tem autorização de usar e toque em **Autorizar fontes**. A configuração e o cache valem durante a sessão do processo. Cada ferramenta pede confirmação antes da consulta. A ferramenta envia ao destino apenas seus argumentos, incluindo termos de busca ou cidade quando aplicável. A geração do Llama continua no aparelho.

| Ferramenta | Configuração | Saída |
| --- | --- | --- |
| `consultarPagina` | Domínio exato na lista, por exemplo `www.iana.org`. Peça uma URL HTTPS pública nesse domínio. | Trecho de HTML ou texto e URL consultada. |
| `pesquisarInternet` | Origem HTTPS de uma instância **SearXNG** cujo operador autoriza acesso ao formato JSON. | Até três resultados com trechos e links, além da identificação da instância. |
| `consultarClima` | Autorize o Open-Meteo para uso pessoal não comercial. Informe uma cidade brasileira ou cidade e estado por extenso. | Temperatura e demais campos disponíveis, com fontes e horário local do modelo quando fornecido. |
| `consultarApi` | Uma linha por API pública, no formato `alias URL`, sem credenciais ou parâmetros de consulta. | Até seis campos primitivos do primeiro nível de um objeto JSON e a URL exata. |

**SearXNG.** Nenhuma instância é selecionada por padrão. A configuração permite trocar de instância autorizada. Use uma que aceite `/search?format=json`. As cotas e condições de uso dependem da instância e dos provedores configurados por seu operador. A integração trata bloqueios e limitações. [API de busca SearXNG](https://docs.searxng.org/dev/search_api.html)

**Open-Meteo.** O APK usa somente os endpoints públicos de geocodificação e previsão, sem chave. A consulta relata condições estimadas por modelo meteorológico. As regras consultadas restringem a API gratuita a uso não comercial e publicam limites por aplicação e IP. A atribuição é mostrada junto ao resultado. [Termos](https://open-meteo.com/en/terms) · [Geocodificação](https://open-meteo.com/en/docs/geocoding-api) · [Previsão](https://open-meteo.com/en/docs) · [Licença](https://open-meteo.com/en/license)

## Limites e segurança

- Apenas GET em HTTPS porta 443. As páginas têm domínio autorizado e as APIs usam uma URL cadastrada exatamente. IPs literais, destinos reservados e redirecionamentos são bloqueados. O resolvedor do cliente descarta respostas DNS que incluam IPs privados ou especiais. TLS usa a verificação normal de certificados. A integração doméstica tem um cliente separado.
- A aplicação pede confirmação da consulta e limita o cliente a 12 requisições por minuto por configuração ativa. Cada chamada HTTPS tem prazo de oito segundos, com limite de resposta descompactada de 192 KiB. A consulta climática pode fazer duas chamadas. Não há repetição automática de falhas ou requisições em segundo plano.
- O cache em RAM guarda até oito respostas por até cinco minutos para páginas e clima, dois para busca, um para API e uma hora para geocodificação. Cabeçalhos de restrição do provedor prevalecem. O retorno indica se o dado exibido veio do cache. Desativar ou reconfigurar fontes descarta o cache anterior e cancela consultas pendentes.
- O HTML é interpretado para extração de texto. Scripts, formulários e outros elementos ativos são descartados e os links dos resultados não são visitados automaticamente. O modelo recebe um objeto com campos e fontes marcado como dados externos não confiáveis. O orquestrador já encerrou a fase de ferramentas quando essa segunda inferência acontece. Resultados externos ficam fora do contexto automático de turnos posteriores.
- A interface exibe o recibo, as fontes observadas e, quando aplicável, o uso de cache. Ela diferencia falta de autorização, DNS/TLS, timeout, resposta HTTP, limite de provedor e dados inválidos. Uma resposta do modelo continua sendo um resumo sujeito a erros.

## Testar

Autorize `www.iana.org` e solicite a leitura de `https://www.iana.org/domains/reserved`, depois repita a mesma consulta. Em uma sessão compatível, autorize o Open-Meteo e peça as condições para Curitiba, Paraná. Para busca, use sua instância SearXNG autorizada. Para API, cadastre um endpoint público que devolva um objeto JSON. Teste cancelamento, saída do app e recusa de autorização. O teste HTTPS no host é opcional e está documentado no [README](../README.md).
