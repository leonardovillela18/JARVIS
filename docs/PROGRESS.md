# Progresso

## 23/12/2026 — JARVIS Intelligence Core em revisão local

- Preservado o trabalho anterior, inclusive as mudanças Windows pendentes. Nesta etapa somente Android, testes e documentação. Sem commit, push, OTA ou distribuição. [Auditoria, inventário, decisões, testes e limitações](INTELLIGENCE_CORE.md).
- Executado .\gradlew.bat testDebugUnitTest :app:assembleDebug --max-workers=2. Último build incremental bem-sucedido em 29 s, 539 tarefas, 15 executadas. XML agregados de 42 suítes, 175 testes, zero falhas, erros ou ignorados. O teste opcional livePublicHttpsAndOpenMeteo fica ignorado por padrão. A execução separada com JARVIS_INTERNET_SMOKE=1 e :engines:internet:testDebugUnitTest --rerun falhou inicialmente por Connection. Com o repositório de confiança Windows-ROOT na JVM de teste, passou com 8/8 e sem desativar a validação TLS. O último build reutilizou esse resultado. Um build intermediário usou o fallback do compilador Kotlin após falha de daemon.
- python scripts/test_organization_migration.py passou nos esquemas 1, 2 e 3, incluindo dados, histórico e reabertura. Nenhuma mudança de esquema nesta atualização. git diff --check passou.
- Primeiras passagens independentes de 232 e 216 frases detalhadas no relatório. Regressão final após ajustes, em três conjuntos sintéticos de 290, 232 e 216 casos, respectivamente. Intenções 290/290, 232/232 e 216/216. Parâmetros 195/195, 192/192 e 176/176. Contexto 29/29, 28/28 e 18/18. Avanços indevidos 0/94, 0/40 e 0/40. Esclarecimentos 7, 4 e 6. Mediana e p95 de interpretação na JVM em µs, respectivamente 47/181, 23/97 e 25/126. Recuperação 8/8 por conjunto. Os resultados após ajuste medem regressão, sem estimar precisão para fala livre.
- APK app/build/outputs/apk/debug/app-debug.apk com 197.486.829 bytes, aumento de 47.948 bytes sobre 197.438.881. SHA-256 D7511C670DB2515D1CF44704504EB3341990815B490234463CBEA2717304E30C. apksigner verify --verbose confirmou assinatura debug v2. aapt dump badging confirmou br.com.jarvis 0.1.0 (1), mínima 29, alvo 36.
- adb devices sem aparelho. Ainda validar no Galaxy A34 os controles Compose, migração Room e Keystore reais, voz local, não leitura de mensagens, revogação durante uso, contatos repetidos, integração PC, agendas, alertas e cancelamento. Medir RAM, bateria, aquecimento, latência e ausência de tráfego de inferência no modo local. Provedores com chaves reais e modelos instalados não foram testados nesta etapa.

## 23/12/2026 — Communication & Personal Assistant em revisão local

- Preservadas as alterações locais das três etapas anteriores. Nesta etapa não houve alterações no Windows, commit, push, OTA ou distribuição. A integração com Desktop Control reaproveita eventos do Android.
- Adicionado :engines:communication, CommunicationDb 1, acesso especial opcional, seleção de pacotes, prévias locais, contatos, WhatsApp e Agenda. Adicionados adaptadores de Gmail, mídia e localização, Integrações, modo dirigir, resumos e AlertWorker. OrganizerDatabase 3 com migração 2 → 3 para proteger campos e representar recorrências. Veja [matriz de revisão e OAuth](COMMUNICATION.md) e [agendamento e aceite](PERSONAL_SCHEDULE.md).
- Builds incrementais com JDK 17. Corrigidas referências incompletas durante a montagem dos adaptadores. Uma execução intermediária encontrou DirectoryNotEmptyException em backup temporário do daemon Kotlin e terminou com sucesso pelo fallback do compilador. A última execução de .\gradlew.bat testDebugUnitTest :app:assembleDebug --max-workers=2 passou em 50 s, 514 tarefas, 15 executadas, 499 atualizadas. Nos XML das 35 suítes há 161 testes, 160 aprovados, zero erros e falhas, livePublicHttpsAndOpenMeteo ignorado. São 13 testes adicionais de regras, roteamento, escopos e recorrência. python scripts/test_organization_migration.py passou com esquemas 1, 2 e 3 em SQLite, preservação e reabertura. A comparação estrutural não executa o Keystore nem o código Kotlin da migração em aparelho.
- APK local app/build/outputs/apk/debug/app-debug.apk com 197438881 bytes, SHA-256 CFB2B5ADA0C26FFB523AE24287EDD849201B37C9F9B6CD1403CA7A84F2E03DC8. apksigner verify --verbose confirmou assinatura v2 debug. aapt confirmou br.com.jarvis, 0.1.0 (1), mínimo 29, alvo 36, localização opcional e listener protegido por BIND_NOTIFICATION_LISTENER. git diff --check passou.
- adb devices sem aparelho. Nenhuma validação física desta etapa. Não houve disparo real de mensagens, envio de e-mail, alteração de eventos nem uso de APIs pagas em testes. Gmail sem cliente Android provisionado ou OAuth validado. Pendentes testes instrumentados, compatibilidade dos provedores e limitações listadas na matriz. Recursos avançados de mídia, Bluetooth, alertas e personalidade permanecem parciais.

## 23/12/2026 — Desktop Control em revisão privada

- Auditoria do canal privado, sessão, pareamento, instalador, Android, Planner e rotinas. A versão anterior restringia o comando a 96 caracteres e o resultado interativo a um byte. [Guia, limites e roteiro de aceite](DESKTOP_CONTROL.md). Preservados voz, expansão Android, Room, OTA, RustDesk, RDP e proteção da tomada.
- Windows com SDK .NET 10.0.405. A restauração precisou de acesso à configuração do NuGet. Corrigidos referência redundante de System.Drawing, tupla de organização e delimitação de mensagens. Após builds incrementais, .\desktop\build.ps1 passou com zero erros e avisos, 85 verificações e --verify com 474 arquivos. Validados executáveis Service, UI, SessionAgent e Installer 1.3.0.0, DLLs de NAudio e SDK, cópia das notas, tamanho e hashes contra desktop-update.json e arquivo .sha256. Instalador de 155115703 bytes em desktop/out/release-1.3.0, SHA-256 2A9DAA1B3726CA559C7E13814E5947A007A8A189997DB8D7ADE83911D08314D0. Notas SHA-256 1C8D1019A49A87B1409426D35B6968B778DEC0743FDE7403FCFC62AF5BE47C81. Sem assinatura de distribuição. Hash não autentica origem.
- Android com JDK 17. Corrigida referência ao painel em implementação e cinco falhas por nomes que o ToolRegistry recusava. .\gradlew.bat testDebugUnitTest :app:assembleDebug --max-workers=2 passou em 31 s, 484 ações. XML de 32 suítes com 148 testes, 147 aprovados e livePublicHttpsAndOpenMeteo ignorado. Cinco novos testes JVM de roteamento, modelos, envio, recebimento, corrupção, cancelamento e queda simulada. python scripts/test_organization_migration.py passou. aapt confirmou br.com.jarvis, mínimo 29, alvo 36, debug 0.1.0 (1). APK SHA-256 C62BC50203CEA51D77038994BA72F0BBA6225AC34620DA93070A8C2E0A5E0655.
- adb devices sem aparelhos. Sem teste físico Android–Windows, instalação ou execução de comandos reais nos dispositivos. TLS de laboratório em loopback, blocos JVM com par de teste e verificações de caminho em disco não cobrem o fluxo físico completo. Sem commit, push, OTA ou distribuição por esta execução. Durante a retomada a referência local main e origin/main já apontava para 73cb0ef.

## 22/12/2026 — Expansão Android em revisão local

- Adicionados utility, tasks, planner e routines. Chat e voz usam o registro de ferramentas e o executor com autorização. Mais → Organização integra perfil criptografado, tarefas, notas, compras e rotinas. A Visão ganhou leitura de códigos local com ML Kit Barcode Scanning 17.3.0, operações sobre OCR e exportação de página em PDF. [Guia e matriz de validação](ORGANIZATION.md).
- Compilações incrementais pelo Wrapper com JDK 17. Primeiro passaram os testes de utility e compilação de routines e vision. tasks gerou os esquemas Room 1 e 2. Falhas intermediárias de compilação na exportação (PdfDocument não aceitava use) e nos recursos Compose (R ambíguo) foram corrigidas com fechamento explícito e importação do R do app. O empacotamento informou bibliotecas nativas preservadas sem remoção de símbolos.
- .\gradlew.bat testDebugUnitTest :app:assembleDebug --max-workers=2 --console=plain passou na revisão final em 16 s, 484 ações, 15 executadas e 469 atualizadas. Nos XML das 30 suítes, 143 testes, 142 aprovados, nenhum erro ou falha e livePublicHttpsAndOpenMeteo ignorado. São 20 testes adicionais desde a atualização de voz. Integrações JVM usam repositórios de teste em memória. python scripts/test_organization_migration.py passou com SQLite em arquivo, migração 1→2, preservação da linha, comparação de colunas e reabertura. Não substitui teste instrumentado do Room.
- aapt confirmou br.com.jarvis, mínimo 29 e target 36. Corrigida a exigência implícita de hardware Wi-Fi. ACCESS_WIFI_STATE é normal, ACCESS_NETWORK_STATE já existia no manifesto mesclado. apksigner verify confirmou a assinatura v2 do APK debug de 196226459 bytes. git diff --check passou. Nenhuma mudança de assinatura de distribuição, pipeline, Windows, push ou OTA.
- adb devices sem aparelho. Ainda validar Room e Keystore reais, permissões, notificações, lembretes, mudanças de fuso, TTS, cancelamento falado, brilho na janela, Wi-Fi, mídia, leitor de códigos, seletor PDF, autorização Gemini e integrações Maps, PC e Home Assistant. O plano é sequencial, o cancelamento falado requer ativação manual, o PDF tem uma página e a recorrência é mensal. Personalidade aplicada a respostas sociais locais. A disponibilidade de mídia e a precisão do OCR variam.


## 22/12/2026 — Voz Android em validação privada

- [Auditoria, configuração, provedores e roteiro físico](VOICE_ENGINE.md). Reconhecimento com alternativas, perfil acústico opcional protegido no Room, exclusão mútua de áudio, recuperação limitada, foco, conversa contínua e serviço de microfone com políticas separadas para tela apagada e bloqueio. Sem migração, SDK novo, alteração de chave, canal OTA ou workflow.
- Wrapper com JDK 17 no Windows. O sandbox bloqueou o cache inicial. Depois do acesso autorizado, passaram :engines:voice:testDebugUnitTest e :engines:memory:compileDebugKotlin. Corrigidos o contexto da Activity, os diretórios dos novos testes e a recompilação após extrair os tickets. Em uma execução houve DirectoryNotEmptyException no diretório temporário do daemon Kotlin. O Gradle recompilou sem daemon com sucesso.
- .\gradlew.bat testDebugUnitTest :app:assembleDebug --console=plain --max-workers=2 passou em 29 s. Segunda verificação com .\gradlew.bat testDebugUnitTest :engines:voice:testDebugUnitTest --rerun :app:testDebugUnitTest --rerun :app:assembleDebug --max-workers=2 --console=plain passou em 6 s. XML de 23 suítes com 123 testes, 122 aprovados, zero falhas ou erros e livePublicHttpsAndOpenMeteo ignorado. Os 12 novos testes são de JVM, sem simular resultados físicos.
- aapt confirmou br.com.jarvis, minSdk 29, target 36, permissões de áudio, notificação e vibração. APK debug de 172758410 bytes em app/build/outputs/apk/debug/app-debug.apk. Nenhum push ou OTA.
- adb devices sem aparelho. Pendentes One UI, microfone e foco reais, entrada PCM opcional, recuperação do serviço, Room/Keystore físico, precisão, falsos positivos, latência e bateria. Um perfil por vez. Sem interrupção vocal simultânea ao TTS, previsão do tempo ou timer bloqueados. Não há validação de cumprimento das metas.

### Inventário desta etapa

Criados SafeVoice.kt, VoiceSession.kt e VoiceSessionTest.kt no app, Transcription.kt e TranscriptionTest.kt na engine de voz. Alterados AssistantVoice.kt, MainActivity.kt, ChatViewModel.kt, JarvisApplication.kt, VoiceControls.kt, strings.xml e AndroidManifest.xml do app, AndroidVoiceEngine.kt, VoiceEngine.kt, WakePhrase.kt, AndroidSpeechEngine.kt, RoomMemoryRepository.kt, RELEASE_NOTES.md e os documentos VOICE_ENGINE.md, REVISAO.md e PROGRESS.md.


## 21/12/2026 — Perguntas visuais com Gemini

- Integração de consulta por voz e texto, localização e contagem locais, OCR embarcado, revisão do JPEG e aprovação de uso único. A foto e a pergunta anterior podem ser reaproveitadas durante o resultado. O Gemini recebe só a função de resposta visual. Ver [Visão](VISION_ENGINE.md).
- Depois de completar os recursos, o painel e a dependência coroutines-test, `.\gradlew.bat testDebugUnitTest :app:assembleDebug --console=plain --max-workers=2` terminou com sucesso em 5 min 32 s. Dos 111 testes, 110 passaram, zero falhas e livePublicHttpsAndOpenMeteo ignorado. Os testes de protocolo usam respostas locais e cobrem função indevida, regiões inválidas, roteamento, limites, aprovação, expiração e cancelamento.
- APK debug de 171733887 bytes, SHA-256 `2f1224edf7ad4be0a5452681457b7a91c90360852e9c0f67d19e38dc08bd3289`. AAPT confirmou br.com.jarvis e Android 10. apksigner verificou o certificado de desenvolvimento. Conferidas bibliotecas ARM64 de OCR, rostos, MediaPipe e ExecuTorch. O Gradle empacotou bibliotecas nativas sem remover símbolos.
- `adb devices` não encontrou dispositivo. Sem teste físico, envio real ao Gemini ou consumo intencional da franquia. Validar a experiência no Galaxy A34, a resposta do modelo configurado, a autorização de cada imagem, as caixas e a instalação OTA. Notas preparadas. Workflow, versão crescente e assinatura permanente preservados, sem publicação nesta etapa.

## 21/12/2026 — HUD da Visão

- Dois modos sobre a câmera real, seleção de categoria, confiança e posição, painel de contagens, histórico efêmero, comandos privados e animações no Canvas. [Uso e roteiro físico](VISION_ENGINE.md).
- `.\gradlew.bat testDebugUnitTest :app:assembleDebug --console=plain --max-workers=2` passou. Dos 103 testes, 102 passaram, nenhum falhou e livePublicHttpsAndOpenMeteo ficou ignorado. Foram testados os comandos, o filtro, as contagens sem duplicar rostos, a projeção normalizada, a expiração do histórico e a separação de etiquetas.
- AAPT confirmou br.com.jarvis e API mínima 29. APK debug de 129113818 bytes com assinatura Android Debug verificada por apksigner, EfficientDet e bibliotecas ARM64 presentes. As notas OTA estão preparadas, sem envio ou publicação. Versão e assinatura de distribuição continuam no workflow existente.
- ADB sem dispositivo conectado. O alinhamento físico, o visual da HUD, o áudio, a fluidez e a autonomia no A34 5G permanecem sem validação.

## 21/12/2026 — JARVIS Vision Engine

- Adicionado `:engines:vision`, com CameraX, MediaPipe, ML Kit embarcado e oito ferramentas privadas de voz e texto. Ver [operação, modelo e aceite físico](VISION_ENGINE.md).
- Após corrigir os recursos e a dependência camera-lifecycle, `.\gradlew.bat testDebugUnitTest :app:assembleDebug --console=plain --max-workers=2` concluiu com sucesso no Windows e JDK 17. Dos 98 testes, 97 aprovados, zero falhas e apenas livePublicHttpsAndOpenMeteo ignorado. Inclui testes de IDs, cadência adaptativa, estado, frases, confirmação e privacidade.
- APK debug de 129107582 bytes. AAPT confirmou br.com.jarvis e minSdk 29. Modelo, licença e bibliotecas ARM64 conferidos. O APK local usa assinatura debug e versão de desenvolvimento. As notas estão preparadas. A versão crescente e a assinatura permanente ficam no pipeline Android existente. Sem publicação nesta etapa.
- `adb devices` sem aparelho. Permanecem pendentes a validação de câmera e inferência no Galaxy A34 5G, desempenho, rotação, voz, permissões, bateria e instalação OTA sobre a versão anterior. Sem alterações no Windows ou nos workflows.

## Correção 1.2.1 e pareamento presencial

- Reproduzida ArgumentException em INetFwRules.Add no Windows 11 Pro com a DLL instalada. Guard ativo, sem pares gravados. O teste isolado rejeitou ::/0 e aceitou ::/1,8000::/1 e os intervalos IPv4 originais. A interface não executa scripts PowerShell.
- Aplicação autorizada do código corrigido. ActiveStore confirmou Allow do serviço somente no Tailscale com origem e destino individuais e Deny complementar. Serviço indicou rede privada configurada e tailscale ping recebeu resposta do Android. Ainda é necessário validar o primeiro convite presencial e a troca TLS com o APK.
- O campo não removia pontos no código original. Alterados teclado, validação imediata e envio. `.\gradlew.bat testDebugUnitTest :app:assembleDebug` passou com 92 aprovados, um ignorado. `desktop/build.ps1` passou 64 testes locais com o serviço instalado. Conferir a OTA assinada e o pareamento no aparelho.

## Desktop 1.2.0 e preparação da OTA — 14/12/2026

- `.\gradlew.bat testDebugUnitTest :app:assembleDebug` concluído. 91 testes passaram e livePublicHttpsAndOpenMeteo foi ignorado. Regressões cobrem exposição e despacho de funções locais e diagnóstico restrito.
- `desktop/build.ps1` e suíte Windows com 63 testes aprovados, sem erros ou avisos de compilação. actionlint no workflow Windows passou. Orçamento bloqueado confirmado pelo proprietário e variável conferida.
- Manifesto local assinado pela chave CNG original. Instalação autorizada retornou 0. Serviço automático em LocalService ativo e 411 arquivos conferidos. Ensaio local de restauração criptografada passou, inclusive rejeição de senha incorreta. Falta backup portátil e teste independente.
- [Configuração e testes físicos pendentes](ACEITE_1_2.md). Distribuição pública Windows não autorizada. Actions Android #18 publicou 0.1.1018. APK público verificado com apksigner e aapt, mesmo certificado da 1017, tamanho e SHA-256 conferidos contra o manifesto.
- Windows #1 passou 63 testes e falhou no publish com MSB1008. Corrigidos os argumentos PowerShell e seleção do SDK 10. Nova execução local de desktop/build.ps1 verificou o pacote de 411 arquivos e passou 62 testes com serviço instalado (o teste de pipe simulado depende da ausência do serviço). Reexecutar somente o workflow Windows por despacho manual.

## Auditoria sem recompilação — 14/12/2026

- [Relatório funcional, segurança e assinatura](AUDITORIA_JARVIS.md) e [instalação e ficha de aceite](INSTALACAO_PC.md). Código e pacotes de desenvolvimento preservados. Sem Gradle, build .NET, execução de workflow hospedado, envio de release ou instalação.
- Executados os binários existentes Jarvis.Desktop.Tests.exe (53 aprovações), Jarvis.Desktop.SessionAgent.exe (active), Jarvis.Desktop.Installer.exe --verify (411 entradas), Jarvis.Desktop.Release.exe check-key, verify e check (chave conferida, pacote 1.1.0 válido, sem versão Windows superior). Authenticode ausente. A chave de distribuição não foi alterada.
- Conferidos os APKs com apksigner verify --print-certs e aapt dump. Release jarvis-1017 preservada em dist/verified-release-1017, com tamanho e hash do manifesto. O APK oficial permite pareamento. A nova tela remota e o catálogo Desktop estão na árvore local. O APK debug usa certificado diferente e não configura OTA. Relatórios Android preexistentes com 88 aprovações e um ignorado.
- Consulta de serviços, firewall, escuta TCP, UAC e adb devices. Nenhum celular conectado ou serviço JarvisDesktop, RustDesk ou Tailscale registrado. Pendentes ensaio físico móvel, login após boot, revogação, recuperação real e correção da filtragem localOnly antes da próxima OTA com controle do PC.
- gh variable get JARVIS_WINDOWS_FREE_BUDGET_CONFIRMED retornou true. A API de faturamento recusou a consulta com o escopo disponível. Não confirmada a proteção financeira. Nenhuma alteração no GitHub. A distribuição Windows permanece sem autorização pública.

## CI e atualizador Windows — 14/12/2026

- Criado o [canal Desktop](DESKTOP_RELEASES.md) independente na versão 1.1.0, superior aos assemblies locais 1.0.0.0. Workflow privado com caminhos filtrados, SDK .NET 10.0.405, testes, empacotamento e artefato por um dia. O workflow Android, scripts OTA e módulo update permanecem sem alterações.
- `powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File desktop/build.ps1` concluiu restauração, build Release sem erros ou avisos e 53 testes. Foram testados TLS em loopback, seleção de versões, manifesto e pacote adulterados, troca de diretórios, falha simulada e recuperação. Instalador verificado com 411 entradas, sem PDB. Os executáveis são gerados em out/stage-*.
- Cópia local em `desktop/out/review-1.1.0` com instalador de 138167479 bytes, SHA-256 `9B7A5E0E99D1C0E7E609F51F4A627A6CB8EE6F6C6F51B1BDE99301C30C22E0F8`, manifesto, assinatura destacada, checksum e notas. Criada chave CNG privada não exportável no perfil local. A ferramenta de release passou em check-key, sign e verify. Uma cópia com um bit alterado na assinatura foi recusada. `Publish-Desktop.ps1 -Folder desktop/out/review-1.1.0` executado apenas em verificação local. Get-AuthenticodeSignature confirmou NotSigned.
- `dotnet run --project desktop/Jarvis.Desktop.Release -c Release -- check` consultou a distribuição real sem versão Windows mais recente. Android latest observado em jarvis-1017. `actionlint .github/workflows/desktop-windows.yml` v1.7.12, análise sintática PowerShell e `git diff --check` sem erros. `gradlew.bat testDebugUnitTest :app:assembleDebug` aprovado com 354 tarefas atualizadas em cache, relatórios com 88 aprovações e 1 teste externo ignorado.
- A API de faturamento não permitiu consultar a franquia com o escopo atual. A execução hospedada depende de confirmar o bloqueio de gastos e definir JARVIS_WINDOWS_FREE_BUDGET_CONFIRMED. Nenhum push ou envio público. Sem execução no runner hospedado ou instalação real. Validar UAC, SmartScreen, atualização entre versões, preservação das credenciais e pares no serviço e recuperação física. Não há autorização pública Windows.

## Acesso remoto ao PC — 14/12/2026

- Adicionado módulo `:engines:remote-desktop`, contrato RemoteDesktopProvider, clientes independentes RustDesk e RDP, diagnóstico por vínculo autenticado e tela em Computadores. A ferramenta abrirAcessoRemoto solicita a tela após aprovação. [Guia de uso, licença e roteiro físico](REMOTE_DESKTOP.md).
- `gradlew.bat testDebugUnitTest :app:assembleDebug` aprovado. Relatórios incluindo módulos em cache com 88 aprovações, zero falhas e um teste externo ignorado (livePublicHttpsAndOpenMeteo). Validada a recusa de destinos inválidos, revogados e em segundo plano com provedores simulados.
- `powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File desktop/build.ps1` aprovado com 37 testes e pacote verificado de 416 arquivos. Após incluir o teste de diagnóstico simulado via TLS, `dotnet build desktop/Jarvis.Desktop.slnx --no-restore` e `dotnet run --no-build --project desktop/Jarvis.Desktop.Tests` aprovados, 38 testes. `git diff --check` sem erros.
- Windows 11 Pro, TermService parado, RDP desabilitado, sem serviços registrados para Tailscale, RustDesk ou JarvisDesktop. `adb devices` sem celular. Não houve configuração não supervisionada, instalação, mudança de firewall, teste de energia ou publicação OTA.
- Pendente o ensaio físico desde o PC desligado até a autenticação no Windows via 5G, incluindo confirmação visual da sessão, entrada, reconexão e revogação nos clientes reais. O sinal TCP não comprova login. A tela permanece no aplicativo externo.

## Ferramentas Desktop no assistente — 14/12/2026

- Registradas 14 ferramentas no catálogo compartilhado. O fluxo Gemini usa as declarações e respostas nativas existentes. O celular confirma ações vinculadas ao PC selecionado. A tomada continua protegida contra desligamento. Consulte [instalação e requisitos](DESKTOP_SETUP.md).
- `gradlew.bat testDebugUnitTest :app:assembleDebug` aprovado após corrigir conflito de recurso e recompilar o roteamento local do VS Code. Relatórios com 84 aprovações, zero falhas e uma consulta externa ignorada (`livePublicHttpsAndOpenMeteo`), incluindo tarefas em cache. APK debug gerado. Gemini e gateway simulados na integração do orquestrador.
- `powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File desktop/build.ps1` com SDK .NET 10 temporário, 35 testes aprovados, incluindo chamada assinada e troca TLS em loopback com despacho de teste. Instalador verificado com 416 arquivos.
- `adb devices` sem aparelho conectado. Pendentes validação física com Gemini, pareamento, serviço antes do login, bloqueio, ações do painel, sensor ACPI, RDP e Home Assistant. Nenhuma ação de energia executada. Sem publicação OTA ou alteração de assinatura, banco ou canal.

## Conexão Mobile e Desktop — 14/12/2026

- Adicionados Computadores, módulo desktop com esquema Room v1, pareamento presencial, canal TLS, revogação e script de configuração privada. [Configuração e roteiro em dados móveis](TAILSCALE.md).
- `gradlew.bat --offline testDebugUnitTest :app:assembleDebug` aprovado. Relatórios de 81 testes sem falhas, incluindo módulos em cache. Avisos do kapt sobre opções de processamento. APK debug gerado sem alterar assinatura permanente ou OTA.
- Em desktop, `.\build.ps1 -Offline` aprovado com 32 testes, incluindo TLS em loopback, falhas de autenticação, replay, expiração, revogação e conexão recusada. Instalador verificado com 415 arquivos. O cache do Gradle e o TLS do Windows exigiram execução fora do sandbox. O teste TLS passou usando a identidade CNG persistente do mesmo tipo do serviço.
- Pendentes instalação física, firewall, comunicação Galaxy–Windows, 4G/5G e início antes do login. Sem alteração da rede local ou publicação.

## JARVIS Desktop — 14/12/2026

- Solução independente em C# com sete projetos. Consulte a [arquitetura](DESKTOP_ARCHITECTURE.md) e o [guia de instalação e validação](DESKTOP_SETUP.md).
- SDK 10.0.405 local com SHA-512 conferido. O acesso restrito ao NuGet exigiu restauração autorizada com `dotnet restore -r win-x64 --source https://api.nuget.org/v3/index.json`. Corrigido NETSDK1134 ao reservar o RID para restauração e publicação dos projetos.
- Em desktop, `.\build.ps1 -Offline` concluiu o build Release sem erros ou avisos. `dotnet run --project Jarvis.Desktop.Tests -c Release --no-build` aprovou 11 testes, incluindo métricas reais e recusa de servidor falso. `Jarvis.Desktop.SessionAgent.exe` retornou active. `Jarvis.Desktop.Installer.exe --verify` leu 415 arquivos do pacote x64.
- Sem instalação administrativa, teste visual do WPF ou validação de ponta a ponta do serviço. Pendências físicas detalhadas no guia. Android, Gradle, assinatura e OTA ficaram fora desta execução por solicitação explícita. Sem push à main, que dispararia o workflow Android.

## Controle do YouTube por voz

- O serviço de acessibilidade ativado pelo usuário responde a comandos locais no YouTube em primeiro plano. O JARVIS percorre o feed, abre o vídeo visível, solicita tela cheia e volta à lista pelos controles disponíveis no app oficial.
- O Wrapper concluiu `testDebugUnitTest :app:assembleDebug` com 77 testes aprovados, sem falhas ou ignorados. Os testes novos cobrem as frases e a rejeição de texto não reconhecido como comando. O ADB não listou aparelhos. A seleção e rolagem no YouTube oficial, a orientação do player e a fala durante a reprodução precisam ser validadas no Galaxy.

## Cadastro por voz e rota para casa

- Ajuste na captura local permite detectar trechos mais baixos e pausas mais longas. O treinamento informa se faltaram amostras ou se elas ficaram inconsistentes.
- O comando “me leve para casa” usa o endereço da memória local `casa` no Google Maps. Após abrir o Maps por voz, a ativação ligada pode reconhecer esse comando em um turno local de até 15 segundos. A consulta de visibilidade do pacote no manifesto permite localizar o Maps no Android 11 ou superior.
- O Wrapper concluiu `testDebugUnitTest :app:assembleDebug` com 75 testes aprovados, sem falhas ou ignorados. O teste novo cobre a interpretação do comando e a preservação de acentos no endereço. O ADB não listou o Galaxy nesta etapa. O cadastro com voz real, a abertura em segundo plano e o turno no Maps precisam de validação no aparelho.

## Gemini 3.5 Flash-Lite

- O teste autenticado no Windows devolveu HTTP 503 em duas tentativas com o Gemini 3.1 Flash-Lite. O mesmo teste no Gemini 3.5 Flash-Lite devolveu HTTP 200 e texto. A versão do app passou a usar o modelo que respondeu, com a seleção e credencial já salvas no Android.
- O Wrapper concluiu `testDebugUnitTest :app:assembleDebug`. O teste autenticado verificou geração de texto pela API oficial. A versão 0.1.1013 foi instalada no Galaxy via ADB. Após timeouts iniciais, o chat respondeu à pergunta de teste e Configurações confirmou a conexão com o Gemini.

## Diagnóstico do Gemini e da ativação por voz

- O adaptador Gemini omite a declaração de parâmetros das funções sem argumentos. Configurações mostra o diagnóstico seguro da última chamada e oferece um teste independente de histórico, memórias e ferramentas.
- A ativação mostra o progresso do cadastro de “Olá, Jarvis” ou “Hello, Jarvis”, aceita leituras parciais do microfone e oferece testes separados para reconhecimento e abertura pela sessão do Android. A notificação também permite abrir o app.
- O Wrapper concluiu `testDebugUnitTest :app:assembleDebug` com 74 testes aprovados, zero falhas e zero ignorados após ajustar a assinatura do callback de erro do Android. O ADB não listou aparelhos e a sondagem sem chave recebeu HTTP 403. As causas no Galaxy e na conta Gemini ainda dependem dos novos diagnósticos em uso real.

## IA híbrida e ferramentas do Gemini

- O módulo `hybrid-ai` integra Gemini, Llama e OpenAI opcional. O orquestrador prioriza Gemini quando ativo, mantém pedidos privados reconhecidos no aparelho e usa alternativas locais em falhas que antecedem a execução. Registra resultados reais, limita e deduplica chamadas e envia as partes e IDs exigidos pelo protocolo oficial.
- Configurações permite escolher o provedor, guardar a chave cifrada pelo Android Keystore, autorizar contexto e consultar contadores da sessão. O guia [IA híbrida](HYBRID_AI.md) descreve os modos, as fontes e o caminho para um backend autenticado.
- O Wrapper concluiu `testDebugUnitTest :app:assembleDebug` com 72 testes aprovados, zero falhas e zero ignorados, incluindo o teste HTTPS com BCE, Open-Meteo e IANA. Os testes de Gemini e OpenAI com respostas de teste validam o contrato local. Chamadas autenticadas e a proteção do Keystore ainda precisam de verificação no aparelho. A rede de validação bloqueou a Coinbase Exchange.

## Grade de habilidades com ícones

- Habilidades passou a usar uma grade adaptável com ícones, exemplos de voz e uma janela de controles por cartão. Ao testar, o resultado volta a ficar visível na tela. As permissões e confirmações usam o fluxo existente.
- O Wrapper concluiu `testDebugUnitTest :app:assembleDebug` no APK debug sem assinatura. A aparência e a interação da grade ainda precisam ser confirmadas no aparelho.

## Temas, cartões de habilidades e seleção do assistente

- A paleta de Mais é aplicada aos fundos, superfícies, bordas, diálogos e navegação. Habilidades oferece cartões expansíveis com uma frase de exemplo e controles de teste. Os cartões de contatos podem solicitar o acesso à agenda pelo diálogo do Android.
- O botão de assistente padrão tenta abrir a tela de aplicativos padrão do Android e oferece o caminho manual quando necessário. A seleção na One UI e a aparência dos temas continuam pendentes de teste físico.
- A primeira compilação encontrou um recurso Android novo enquanto a edição ainda estava em andamento. Após concluir os recursos, o Wrapper executou `testDebugUnitTest :app:assembleDebug` com sucesso no build debug sem assinatura.

## Assistente padrão e voz robótica

- No Android 12 ou superior, o JARVIS pode receber a função de assistente padrão. A ativação por frase compara três exemplos acústicos em memória, com escuta local opt-in, notificação de parada e suspensão da captura quando o aparelho está bloqueado ou o JARVIS está visível. A sessão do assistente encaminha um acionamento de uso único à Activity.
- A opção Voz robótica aplica modulação local ao áudio do sintetizador pt-BR. Comandos de voz para abrir outro app podem receber um anúncio antes da troca de Activity.
- `testDebugUnitTest :app:assembleDebug` pelo Wrapper concluiu com 60 testes aprovados, incluindo dois de comparação acústica e o teste HTTPS. O APK debug sem assinatura incluiu os serviços esperados, verificados com `aapt dump xmltree`. O ADB não listou aparelhos. O cadastro, a palavra de ativação e o áudio ainda precisam de validação no Galaxy A34 5G.

## Núcleo interativo e aparência

- O núcleo animado do Início recebe o toque para iniciar ou interromper a voz. A tela mantém a transcrição e os avisos da sessão. Em Mais, oito cores alteram o núcleo e os destaques. A preferência fica na tabela `preferences` do Room v3, com gravação transacional e sem alteração do esquema.
- O Chat mostra a conversa e o campo de envio. Modelo, métricas e limpeza da conversa ficam em Opções do chat. Os títulos e textos redundantes da navegação foram reduzidos.
- A primeira execução de `testDebugUnitTest :app:assembleDebug` compilou o APK, mas o teste novo de preferência falhou ao encerrar as corrotinas após remover o dispatcher de teste. Após corrigir a ordem de encerramento, o Wrapper concluiu os mesmos alvos com 58 testes aprovados, incluindo o teste HTTPS, zero falhas e zero ignorados. O debug sem assinatura passou no `zipalign -c -P 16 4`.
- `adb devices -l` não encontrou aparelho. A aparência, a restauração da cor no Android e o toque no núcleo precisam ser validados no celular.

## Transcrição imprecisa em comandos de voz

- O serviço padrão do Android pode ser escolhido explicitamente em Configurações quando a transcrição local vier errada, mesmo com o reconhecedor local disponível. A captura seguinte exige novo toque no microfone, e a interface informa o possível uso de rede.
- A solicitação pt-BR inclui sugestões opcionais de abertura de aplicativos, como “abrir Instagram”. O efeito depende do provedor e precisa ser comparado no celular com os demais comandos de voz.
- `gradlew.bat --console=plain --init-script <script temporário> testDebugUnitTest :app:assembleDebug`, com `JARVIS_INTERNET_SMOKE=1`, concluiu com 57 testes aprovados, zero falhas e zero ignorados. O APK debug foi gerado sem assinatura e a validação da transcrição no celular segue pendente.
- A verificação pelo Wrapper foi repetida para preparar a atualização OTA e concluiu com `BUILD SUCCESSFUL`, reutilizando os resultados de teste e build já validados.

## Validação no novo Windows em 8 de dezembro de 2026

- `git ls-remote origin refs/heads/main` confirmou que `main`, `origin/main` e a referência no GitHub apontavam para `9ba446e`. O commit `2c06488`, já incluído nesse histórico, adicionou a recuperação de falhas de reconhecimento. O manifesto do canal OTA confirma a versão `0.1.1005` (código `1005`) e as notas da release incluem a alternativa de voz.
- Instalados Microsoft OpenJDK 17.0.10, Android SDK Platform 36, Build Tools 35.0.0 e Platform Tools 37.0.3. `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT` e o `PATH` foram configurados no perfil de usuário. `gradlew.bat --version` confirmou o Gradle 8.13. O download inicial precisou usar o repositório de certificados do Windows para resolver a falha TLS do Java.
- `gradlew.bat --console=plain --init-script <script temporário> testDebugUnitTest :app:assembleDebug`, com `JARVIS_INTERNET_SMOKE=1`, concluiu com 57 testes aprovados, incluindo HTTPS, e zero falhas, erros ou ignorados. O script desabilitou a assinatura somente para o build debug local, evitando a criação de uma keystore. O APK `app/build/outputs/apk/debug/app-debug-unsigned.apk` passou no `zipalign -c -P 16 4`. O `aapt dump badging` confirmou `br.com.jarvis`, versão `0.1.0` (código `1`), API mínima 29 e API alvo 36.
- `adb devices -l` retornou uma lista vazia. A validação do reconhecedor local pt-BR, da alternativa do Android e da versão instalada continua pendente no celular.

## Recuperação de falha no reconhecimento de voz

- O serviço local continua sendo a primeira escolha. Após uma falha recuperável, **Início** e **Chat** oferecem o serviço padrão do Android quando disponível. A opção exige consentimento e um novo toque no microfone. Uma falha de permissão, áudio ou ausência de fala não dispara essa alternativa.
- A tela distingue desconexão de erro de rede e mostra o código do Android quando informado. São evitadas consultas de capacidade simultâneas e o resultado da ferramenta anterior é limpo ao iniciar a próxima tentativa.
- A suíte do Wrapper registrou 57 testes aprovados. Dois testes novos cobrem seleção da alternativa e classificação das falhas. O comportamento do provedor de reconhecimento no celular precisa de validação física.
- Os builds debug e release passaram. O APK de teste `dist/jarvis-0.1.1004-local.3.apk` foi assinado com o certificado permanente e passou na verificação de alinhamento. O ADB não encontrou aparelho conectado.

## Respostas faladas e abertura direta de aplicativos

- O JARVIS lê por padrão as respostas de voz, de comandos digitados e dos testes manuais, inclusive o resultado das ações. Há controle para a leitura de texto e testes em **Configurações → Voz do JARVIS** durante a sessão. Se o reconhecimento falhar ao se conectar, o sintetizador pode orientar a usar o teclado.
- Comandos explícitos de abertura de aplicativos resolvem um nome único e abrem a tela sem confirmação. Uma abertura proposta pela Llama continua sujeita à aprovação. Falas são canceladas ao sair da atividade.
- O Wrapper registrou 55 testes aprovados, incluindo o novo caso de abertura explícita e o teste HTTPS existente. A síntese e a abertura de aplicativos ainda precisam de teste físico.
- Os builds debug e release passaram. O APK local `dist/jarvis-0.1.1004-local.2.apk` teve assinatura permanente e alinhamento verificados. O ADB não listou aparelho.

## Comandos locais e controle nativo do Android

- Voz e texto passaram a aceitar comandos explícitos em pt-BR sem Llama. Chamadas locais usam o executor comum com permissões, confirmação, checagem de primeiro plano e bloqueio. A tela Habilidades lista ações e oferece testes individuais.
- Implementados CameraManager para lanterna, ContactsContract para agenda, discagem padrão e direta opcional, aliases no Room, Intents para câmera, Relógio e configurações, controles de áudio e consulta OTA. O esquema Room e o canal OTA foram preservados.
- O Wrapper registrou 54 testes aprovados, incluindo seis novos de interpretação, fallback e confirmação, e o teste HTTPS existente. A verificação de sensores, permissões, voz, ligações e comportamento dos Intents depende de aparelho físico. [Comandos e roteiro de validação](LOCAL_COMMANDS.md)
- Os builds debug e release concluíram. O APK local `dist/jarvis-0.1.1003-local.1.apk` passou por verificação de assinatura com o certificado permanente e alinhamento de 16 KiB. Usa o código 1003 para teste por ADB sobre a release pública 1003. A próxima publicação deve usar código superior. O ADB não listou aparelho conectado.

## Provisionamento do CI/CD e do ambiente Windows

- GitHub CLI autenticado no Gerenciador de Credenciais. O repositório fonte foi confirmado como privado e o repositório público `leonardovillela18/JARVIS-Releases` foi criado com README inicial. A variável do destino OTA foi cadastrada no repositório privado.
- A chave permanente foi gerada fora do Git. A senha local fica protegida pelo DPAPI da conta Windows. A keystore e os segredos de assinatura foram cadastrados no repositório privado. O APK candidato local com o endereço OTA passou por assinatura e alinhamento.
- JDK 17 e Android SDK foram copiados para pastas permanentes em `%LOCALAPPDATA%`. `JAVA_HOME`, `ANDROID_HOME`, `ANDROID_SDK_ROOT` e o PATH de usuário foram configurados. Depois de fechar e reabrir o VS Code, o terminal herda essas variáveis. Foram conferidos Java 17, ADB e Gradle 8.13.

## Preparação do primeiro canal OTA

- Canal público autorizado pelo usuário para `leonardovillela18/JARVIS-Releases`. A versão candidata local `0.1.1001` incorporou esse endereço no manifesto. A inspeção das 140 entradas do APK não encontrou arquivos sensíveis nem os padrões verificados de tokens GitHub e chaves privadas. A publicação também passou a auditar esses padrões antes de gerar os metadados.
- Git 2.55 e GitHub CLI 2.106.1 verificados. O CLI foi instalado na pasta ignorada `.local-tools`. `gh auth status` informou que a conta não estava autenticada. A visibilidade do remoto ainda depende da autenticação. O ADB não encontrou aparelho.
- O Wrapper concluiu os builds debug e release com 48 testes aprovados, incluindo o teste HTTPS existente. A tarefa **Publicar atualização JARVIS** e o script de configuração de assinatura foram preparados. Criação do repositório, chave permanente, Secrets, push e primeira release continuam pendentes da sessão autenticada e da escolha da chave. [Guia de publicação](UPDATE_ENGINE.md)

## CI/CD e Update Engine

- Implementados workflow para pushes na `main` e execução manual, assinatura com Secrets, verificação do certificado e versionamento monotônico, metadados e publicação em GitHub Releases. O canal público é opcional e separado do repositório privado. A tarefa do VS Code revisa o índice antes de criar o commit e enviar.
- Implementada a seção Atualizações com WorkManager, verificação ao abrir, histórico local, download consentido e restrição de Wi-Fi, integridade e confirmação via PackageInstaller. A estrutura atual do banco Room foi preservada.
- A validação pelo Wrapper concluiu `testDebugUnitTest :app:assembleDebug :app:assembleRelease`. Foram 47 testes aprovados na execução padrão. A integração HTTPS preexistente com IANA e Open-Meteo passou numa execução separada, totalizando 48. Os seis testes novos cobrem metadados, redirecionamentos, tamanho do fluxo, SHA-256, progresso, cancelamento, versão e compatibilidade de certificado. O workflow passou no actionlint e o script foi exercitado com GitHub simulado para publicação privada, espelho público, código antigo e commit superado.
- O APK debug em `app/build/outputs/apk/debug/app-debug.apk` passou em `apksigner verify` com assinatura v2 e em `zipalign -c -P 16 4`. O build release também passou por alinhamento, assinatura e verificação local com uma chave descartável removida após o teste. O certificado do APK debug local é Android Debug. O ADB retornou lista vazia e a visibilidade de `origin` não pôde ser confirmada sem autenticação. Nenhum push, release, instalação ou desinstalação foi executado. Segredos, chave permanente e teste de duas releases no celular estão pendentes. [Guia de configuração e validação](UPDATE_ENGINE.md)

## Internet Engine e revisão geral

- Implementadas consultas a páginas públicas autorizadas, busca via instância SearXNG configurável, meteorologia via Open-Meteo e leitura de APIs JSON cadastradas por alias. As ferramentas exigem consentimento e retornam fontes e dados estruturados. O cliente tem cotas locais, cache em RAM, prazo e cancelamento.
- A etapa do agente que recebe dados externos só pode compor a resposta. Um teste de regressão cobre instruções externas que pedem outra ferramenta. O APK bloqueia HTTP em texto puro e a IA verifica se o processo é de 64 bits antes de carregar o ExecuTorch.
- O Gradle Wrapper concluiu `testDebugUnitTest :app:assembleDebug`. Foram 42 testes aprovados, incluindo uma integração HTTPS na JVM com a IANA e o Open-Meteo. `apksigner` confirmou assinatura v2 e `zipalign` aprovou a verificação com 16 KiB.
- O ADB retornou lista vazia. A validação física, a busca SearXNG ao vivo e a API cadastrada ao vivo continuam pendentes. Veja a [revisão geral](REVISAO.md), o [guia de consultas externas](INTERNET_ENGINE.md) e o [tutorial de instalação](../README.md).

## Smart Home Engine e Automation Engine

- Implementados `SmartHomeProvider`, o adaptador HTTPS do Home Assistant, cinco ferramentas de casa inteligente e a configuração explícita na tela Dispositivos. A tomada protegida só recebe um comando de ligar após leitura de estado desligado. A interface reporta a leitura do Home Assistant e mantém separada a verificação do boot do computador.
- O modo de demonstração usa um provedor em memória isolado. O atalho Android do Tapo permite apenas o pacote autorizado, com confirmação. O APK não declara AccessibilityService.
- O Gradle concluiu `testDebugUnitTest :app:assembleDebug`. Os 34 testes unitários passaram, incluindo nove novos de controle protegido e integração REST com transporte de teste. A assinatura do APK foi verificada.
- O ADB não encontrou aparelho conectado. A autenticação com uma instância real, a compatibilidade da P110 e o controle por 4G/5G dependem de configuração externa e de teste físico. O [guia de casa inteligente](SMART_HOME.md) registra a investigação das alternativas e o procedimento de BIOS, conexão e teste remoto.

## Memory Engine persistente

- Room v3 registra conversas, curto prazo, longo prazo, preferências, memórias autorizadas e histórico de ferramentas. O conteúdo é criptografado com AES-GCM e chave do Android Keystore. As migrações preservam a preferência de apresentação e movem as memórias anteriores para a categoria Autorizadas.
- Memórias permite listar, pesquisar nos itens carregados, editar registros manuais, excluir e exportar categorias em JSON após confirmação. O Chat restaura o histórico. O orquestrador seleciona no máximo três trechos relevantes e informa o nome e o status das ferramentas à auditoria local.
- O Gradle concluiu os testes de Memory, Tool, AI, Voice, Speech e app e gerou o APK debug. Os 25 testes passaram, incluindo seleção textual, detecção de credenciais, AES-GCM com chave de teste e integração de recuperação e auditoria. O esquema Room v3 foi gerado e a assinatura do APK foi verificada.
- O ADB não encontrou aparelho conectado. A migração em uma instalação anterior, o Android Keystore, a exportação pelo seletor e a persistência após reinicialização ainda precisam ser exercitados em hardware. O [guia de memória](MEMORY_ENGINE.md) inclui o roteiro.

## Tool Engine

- Chat e voz passam pelo `AgentOrchestrator`, com nove ferramentas registradas, JSON estrito, limite de uma chamada por turno, confirmação de operações sensíveis, verificação de permissões, timeout e cancelamento. O resultado real aparece no aplicativo e volta ao Llama para a explicação.
- O banco Room foi atualizado da versão 1 para a 2 com uma migração que preserva as preferências. Memórias podem ser consultadas ou inseridas após confirmação. Os lembretes usam um alarme inexato e uma notificação local.
- O Gradle concluiu os testes de Tool, AI, Voice, Speech e app e gerou o APK debug. Os relatórios registraram 20 testes aprovados, incluindo nove do Tool Engine com um modelo substituto. Foram cobertos o fluxo completo, chamadas inválidas, ações desconhecidas, recusa, permissões, cancelamento e timeout.
- A assinatura do APK e o manifesto empacotado foram verificados. O receiver de lembrete ficou não exportado. O ADB não encontrou aparelho conectado, portanto a aderência do Llama ao protocolo e os efeitos Android ainda precisam de validação física. O [guia de ferramentas](TOOL_ENGINE.md) descreve os comandos e os testes em aparelho.

## Voice Engine e Speech Engine

- Implementados reconhecimento pt-BR por botão e leitura das respostas do Llama via TextToSpeech. A interface mostra transcrições parciais conforme o provedor, reflete a fase no núcleo e permite cancelar o turno.
- A rota local usa o reconhecedor dedicado e, a partir da API 33, consulta o idioma instalado. O serviço padrão só pode ser usado com autorização explícita em Configurações e a interface indica a possibilidade de uso de rede. Velocidade, tonalidade e escolha de voz local estão disponíveis na sessão.
- A captura termina antes da geração e da fala. O app cancela sessões de voz quando a Activity deixa de estar visível. O [guia de voz](VOICE_ENGINE.md) detalha a validação física e a extensão futura para a palavra de ativação.
- O Gradle concluiu `:engines:voice:testDebugUnitTest :engines:speech:testDebugUnitTest :engines:ai:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug`. Os relatórios registram 10 testes aprovados, incluindo cinco novos de seleção do reconhecedor e do limite de texto do sintetizador. A assinatura do APK foi verificada com `apksigner` e o manifesto mantém minSdk 29. O ADB retornou uma lista vazia, portanto captura, fala e transcrição offline ainda precisam de teste em aparelho.

## AI Engine local

- Integrado o ExecuTorch 1.5.1 com XNNPACK ao Chat. O contrato `AIEngine` fornece um fluxo de texto incremental e métricas. O Chat suporta ajuste de geração, cancelamento, contexto por turnos e gestão das instalações 1B e 3B.
- O gerenciador recebe programas PTE e tokenizers pelo seletor Android. O download é aberto no navegador e as credenciais ficam com o provedor. Os pesos ficam fora do APK.
- O Gradle executou `:engines:ai:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug` com sucesso. Foram quatro testes do AI Engine e um teste do app, todos aprovados. O APK tem bibliotecas ExecuTorch para ARM64 e x86-64. A inspeção do pacote não encontrou PTE nem `tokenizer.model`.
- O ADB iniciou e retornou uma lista vazia de aparelhos. A geração real com os dois modelos, o desempenho e o comportamento sob falta de RAM ainda não foram verificados em hardware. O [guia do AI Engine](AI_ENGINE.md) registra a decisão técnica e o roteiro de validação física.

## Interface futurista

- Implementadas sete telas Compose com tema escuro em preto, azul-marinho e ciano. A navegação usa abas e o menu Mais em janelas compactas, e uma barra lateral em janelas amplas.
- O núcleo diferencia Aguardando, Ouvindo, Processando, Falando, Executando ação e Erro por rótulo, cor e movimento. A simulação do Início exibe ondas durante a escuta e a fala. O Diagnóstico permite selecionar todos os estados e também exibe o resultado da leitura das preferências locais.
- O histórico de exemplo e as prévias de voz estão identificados na interface. A simulação não usa o microfone. A tela de Dispositivos exibe o estado vazio. Memórias consulta o aceite da apresentação no Room, e o controle de animações vale para a sessão da interface.

A validação executou `:app:testDebugUnitTest` e `:app:assembleDebug` pelo Gradle Wrapper em modo offline. O teste unitário existente passou e o APK debug foi gerado e teve sua assinatura v2 verificada com `apksigner`. Neste ambiente, o daemon Kotlin não conseguiu escrever no perfil do Windows. A opção `'-Pkotlin.compiler.execution.strategy=in-process'` no PowerShell permitiu concluir o build sem mudar a configuração do projeto. A interface ainda não foi verificada em aparelho ou emulador.

## 7 de dezembro de 2026

O repositório estava vazio. Git, VS Code e PowerShell estavam disponíveis. JDK, Gradle e Android SDK não apareceram no PATH, nas variáveis de ambiente nem nas pastas padrão consultadas. Para validar o projeto, extraímos o Microsoft OpenJDK 17.0.21.1 e as ferramentas Android para pastas em `%TEMP%`. O SDK Manager instalou `platforms;android-36`, `build-tools;35.0.0` e `platform-tools`. O Wrapper baixou e verificou a distribuição Gradle 8.13.

A primeira versão inclui a tela em português brasileiro, MVVM com StateFlow e o módulo Memory com Room. A apresentação registra a confirmação local. O esquema Room v1 foi gerado pelo build e está em `engines/memory/schemas`.

| Verificação | Resultado |
| --- | --- |
| `gradlew.bat :app:testDebugUnitTest` | 1 teste executado e aprovado, com 0 falhas e 0 ignorados. Valida as transições do ViewModel com um repositório em memória. |
| `gradlew.bat :app:assembleDebug` | APK debug gerado em `app/build/outputs/apk/debug/app-debug.apk`. |
| `aapt dump badging` | Confirmou `br.com.jarvis`, versão 0.1.0, API mínima 29, API alvo 36 e a Activity inicial. |

Os dois alvos Gradle foram executados juntos. O build emitiu avisos sobre a versão do XML de metadados do SDK e o empacotamento de `libandroidx.graphics.path.so` com seus símbolos. O build terminou com sucesso. A renderização e a persistência Room em execução ainda precisam de teste em um emulador ou aparelho. Para configurar um ambiente durável, use os passos do [README](../README.md).
