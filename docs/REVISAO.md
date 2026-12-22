# Revisão geral

## Implementação e riscos por componente

| Componente | Verificado no código e no build | Limitações e pendências |
| --- | --- | --- |
| App e arquitetura | Compose em português, ViewModels, módulos Gradle separados e contratos para IA, voz, persistência e casa inteligente. O catálogo exibido ao Llama foi compactado para reduzir a pressão sobre a janela de contexto. | Verificar interface, rotação, fontes grandes e ciclo de vida em aparelhos de API 29 e posteriores. |
| AI Engine | Pesos fora do APK, operação local via ExecuTorch, estimativa de RAM, mmap, cancelamento cooperativo, fechamento do módulo e verificação de que o processo é de 64 bits antes de carregar o runtime nativo. | Medir RAM, temperatura, energia e latência com 1B e 3B. O Android pode encerrar o processo sob pressão extrema. A compatibilidade de um `.pte` importado só é confirmada por inferência real. |
| Voice Engine | Permissão em tempo de uso, preferência pelo serviço dedicado e sessão com timeout. Captura é liberada antes da fala. O serviço padrão exige autorização separada. | Reconhecimento pt-BR, transcrição parcial e rota offline variam por provedor e versão. Validar em aparelhos, inclusive em modo avião. |
| Speech Engine | Uso de vozes locais pt-BR com velocidade, tonalidade, cancelamento e encerramento do sintetizador. | Validar vozes instaladas, roteamento a fones de ouvido e comportamento quando a Activity sai de tela. |
| Memory Engine | Room v3, esquema exportado, criptografia AES-GCM, pesquisa limitada e exportação por seletor. | Validar migração v1/v2, Keystore, exportação e reinício no Android. O arquivo exportado é legível. A detecção de credenciais é heurística. |
| Tool Engine | Registro fechado, JSON estrito, confirmação, verificação de permissões, no máximo uma chamada por turno e timeout. Dados externos só aparecem após a fase executável. | Validar aderência ao protocolo com os modelos reais. Conferir lembretes inexatos em Doze, entrega após mudança de permissão e relatórios de erros do Android. |
| Automation Engine | Proteção da tomada do PC e atalho Tapo permitido por Intent com confirmação. | Validar launcher e resposta Android em aparelho. O agente Windows para desligamento normal permanece futuro. |
| Smart Home Engine | Validação de endpoints HTTPS e testes do adaptador Home Assistant e da transição de relé. | Validar token, P110 e caminho 4G/5G. Confirmação do relé não confirma boot. Outros IDs configurados devem representar cargas independentes. |
| Internet Engine | Política HTTPS pública, consulta explícita, cache limitado, filtros de fontes, rate limiting e cancelamento de chamadas pendentes ao sair da Activity. | Confirmar execução Android e integração com o Llama. SearXNG depende de uma instância autorizada. O resultado exibido depende da disponibilidade da fonte. |
| Segurança transversal | Manifesto bloqueia tráfego HTTP em texto puro e backup do app. Autorizações e permissões são verificadas na execução. | A arquitetura ainda não reúne esses controles em um módulo Security Engine dedicado. Inspecionar em aparelho as permissões e as superfícies exportadas antes de distribuição. |

## Bateria, permissões e ciclo de vida

A ativação por voz e o controle de acessibilidade do YouTube são opcionais. Consulte o [guia de voz](VOICE_ENGINE.md). O reconhecedor e o sintetizador encerram seus recursos por sessão. Ao sair da tela visível, o app cancela o turno de voz, as consultas externas e as confirmações pendentes. Uma geração iniciada por texto pode continuar até sua conclusão ou timeout. Uma ação aceita por um servidor pode produzir efeito mesmo se a resposta não chegar. O alarme de lembrete usa o agendamento inexato do Android.

O APK usa microfone, notificações, ajuste de áudio, internet e uma permissão interna de receivers inserida pelo AndroidX. Microfone e notificações exigem consentimento em tempo de execução onde aplicável. Os arquivos são obtidos pelo seletor do sistema. A atividade principal é o ponto de entrada do launcher. A inspeção de build e a revisão de código não medem consumo real.

Para medir em hardware, compare idle, inferência 1B/3B e uma sessão de voz em condições equivalentes. Registre tempo, RAM, temperatura e descarga. Use `adb shell dumpsys meminfo br.com.jarvis` e `adb shell dumpsys batterystats br.com.jarvis` para coletar diagnósticos do aparelho. O roteiro de modo avião e os passos de instalação constam no [README](../README.md).

## Evidências de validação

- O comando `gradlew.bat testDebugUnitTest :app:assembleDebug` terminou com sucesso. Os relatórios registraram 42 testes, zero falhas, zero erros e zero ignorados. O teste HTTPS da JVM consultou uma página pública da IANA e os endpoints de geocodificação e condições do Open-Meteo. O teste registrou um aviso do OkHttp sobre o stub Android de logging no ambiente JVM.
- Os testes de contrato usam transporte de teste para busca SearXNG e APIs cadastradas. O teste do orquestrador valida o bloqueio de novas ferramentas após conteúdo externo hostil.
- O APK em `app/build/outputs/apk/debug/app-debug.apk` passou em `apksigner verify` com assinatura v2 e em `zipalign -c -P 16 4`. A inspeção confirmou o pacote `br.com.jarvis`, API mínima 29 e API alvo 36. As bibliotecas do runtime ExecuTorch são de 64 bits.
- O ADB retornou lista vazia e o projeto não contém uma suíte `androidTest`. Instalação, ciclo de vida, permissões em uso, medições de RAM e bateria, Room/Keystore, inferência em modo avião, voz e controle remoto da P110 permanecem na validação física. Busca SearXNG e APIs cadastradas dependem de endpoints autorizados do usuário.
