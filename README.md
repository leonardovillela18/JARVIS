# JARVIS para Android e Windows

**JARVIS Intelligence Core em revisão local.** Abra Mais → Inteligência para escolher processamento, autonomia e sugestões, inspecionar ferramentas ou limpar referências. [Auditoria, conversas, testes e limitações](docs/INTELLIGENCE_CORE.md).

**Communication & Personal Assistant em revisão local.** Em Mais → Integrações, configure prévias autorizadas, WhatsApp, contatos, agenda, Gmail, mídia, localização, modo dirigir, resumos e alertas. [Guia de privacidade, comandos e configuração Google](docs/COMMUNICATION.md).

**JARVIS Desktop Control em revisão local.** Consulte o [guia de configuração, comandos, permissões e testes](docs/DESKTOP_CONTROL.md). Abra Desktop Control no Windows e Mais → Computadores no Android.

O JARVIS Desktop para Windows x64 inclui serviço local, painel, pareamento e acesso privado ao computador. Consulte [instalação](docs/DESKTOP_SETUP.md), [rede privada](docs/TAILSCALE.md), [acesso remoto](docs/REMOTE_DESKTOP.md) e [build, assinatura e recuperação](docs/DESKTOP_RELEASES.md).

O Windows tem versão e CI próprios. Execute `desktop/build.ps1` em Windows com .NET 10. Os pacotes para revisão ficam em `desktop/out/release-1.2.0/`. A atualização pelo painel exige manifesto assinado, confirmação e autorização administrativa. A publicação pública do Windows aguarda autorização separada.

Comece por [Configurar acesso e testar em casa](docs/ACEITE_1_2.md). Antes de trocar de computador, faça o [backup de recuperação de assinatura](docs/RECUPERACAO_DESKTOP.md).

## Android

Assistente pessoal em português brasileiro, com Kotlin, Jetpack Compose e Room. O Chat usa Llama 3.2 Instruct com ExecuTorch no próprio aparelho. O app requer Android 10 ou superior. O runtime de IA requer um sistema Android de 64 bits em ARM64 ou x86-64. Voz, internet e casa inteligente têm requisitos próprios.

Em **Mais → Organização**, configure seu perfil, registre tarefas e notas, consulte compras e edite rotinas. Experimente “Quanto é 35% de 312 reais?” e “Adicione leite e pão à lista de compras” pelo Chat ou microfone. Veja [comandos, restrições e validação da expansão](docs/ORGANIZATION.md) e [voz no Galaxy A34](docs/VOICE_ENGINE.md).

## 1. Preparar o VS Code no Windows

1. Instale o VS Code e um [JDK 17](https://learn.microsoft.com/java/openjdk/download). Defina `JAVA_HOME` como a raiz do JDK e inclua `%JAVA_HOME%\bin` no PATH.
2. Baixe as [Android SDK Command-line Tools](https://developer.android.com/studio#command-tools) e extraia o conteúdo da pasta interna `cmdline-tools` para `<SDK>\cmdline-tools\latest`. O arquivo `sdkmanager.bat` deve ficar em `<SDK>\cmdline-tools\latest\bin`. Defina `ANDROID_HOME` como a raiz do SDK. Se precisar indicar o SDK apenas para o Gradle, use uma linha como `sdk.dir=C:/Android/Sdk` em `local.properties`.
3. Abra a pasta que contém `gradlew.bat` com `code .`. Em um terminal PowerShell integrado, verifique o Java, revise as licenças do SDK e instale os pacotes:

```powershell
& "$env:JAVA_HOME\bin\java.exe" -version
$sdkmanager = "$env:ANDROID_HOME\cmdline-tools\latest\bin\sdkmanager.bat"
& $sdkmanager "--sdk_root=$env:ANDROID_HOME" --licenses
& $sdkmanager "--sdk_root=$env:ANDROID_HOME" "platforms;android-36" "build-tools;35.0.0" "platform-tools"
.\gradlew.bat --version
```

O Wrapper baixa o Gradle 8.13 e verifica o checksum da distribuição. O primeiro build também precisa acessar os repositórios de dependências. No Linux ou macOS, use `bash ./gradlew` e binários do Android SDK sem `.bat` ou `.exe`.

## 2. Testar e compilar o APK

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

O APK fica em `app/build/outputs/apk/debug/app-debug.apk`. As suítes JVM incluem testes de componentes e integração com implementações de teste. O teste HTTPS ao vivo é opt-in e exige rede:

```powershell
$env:JARVIS_INTERNET_SMOKE = "1"
.\gradlew.bat :engines:internet:testDebugUnitTest --rerun --tests "*.livePublicHttpsAndOpenMeteo"
Remove-Item Env:JARVIS_INTERNET_SMOKE
```

## 3. Conectar o celular e instalar por ADB

1. Em **Configurações → Sobre o telefone**, toque várias vezes em **Número da versão** para habilitar as opções do desenvolvedor. Em **Opções do desenvolvedor**, ative **Depuração USB**.
2. Conecte um cabo USB de dados, desbloqueie o celular e aprove a chave RSA do computador no diálogo. No Windows, instale o driver USB do fabricante se o ADB não detectar o aparelho.
3. Verifique se o estado é `device` e instale o APK. Se aparecer `unauthorized`, confirme a autorização no celular. Se houver mais de um aparelho, use `-s SERIAL` após `$adb`.

```powershell
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
& $adb devices -l
& $adb shell getprop ro.product.cpu.abilist
& $adb install -r app/build/outputs/apk/debug/app-debug.apk
& $adb shell am start -n br.com.jarvis/.MainActivity
```

Em Android 11 ou superior, a depuração sem fio também é possível por pareamento ADB. [Guia oficial de ADB](https://developer.android.com/tools/adb) · [Conectar aparelho físico](https://developer.android.com/studio/run/device)

## 4. Baixar ou importar o Llama

Para conversar sem baixar a Llama, abra **Configurações → Inteligência artificial** e configure o Gemini com uma chave do seu próprio projeto gratuito. O JARVIS também oferece um modo de comandos locais e consultas públicas autorizadas. [Configuração, privacidade e ferramentas](docs/HYBRID_AI.md)

1. Abra **Chat**, escolha **1B** para começar e abra **Licença e acesso Meta**. Revise a licença e faça o login exigido pelo provedor.
2. Obtenha um Llama 3.2 Instruct SpinQuant INT4 exportado como `.pte` para XNNPACK e o `tokenizer.model` tiktoken original. O botão **Exportações para download** lista variantes publicadas. Transfira os arquivos ao telefone se baixar no computador. O 3B requer mais armazenamento e RAM.
3. Volte ao Chat, confirme que tem autorização para usar os arquivos, selecione ambos pelo seletor Android e toque em **Importar modelo**. A importação cria uma cópia privada. Envie uma mensagem e, com um modelo compatível já importado, repita em modo avião para verificar inferência local. Os pesos não são distribuídos no APK. [Variante, exportação e teste físico](docs/AI_ENGINE.md)

## 5. Permissões e comandos de voz

Comandos como “Jarvis, ligue a lanterna” funcionam por voz ou texto sem importar a Llama. A tela **Habilidades** oferece testes nativos individuais. [Comandos locais, contatos e validação](docs/LOCAL_COMMANDS.md)

- **Microfone.** Toque no centro do núcleo no **Início** ou em **Voz** no **Chat** e conceda a permissão do Android. No Início, acompanhe a transcrição abaixo dos anéis e toque novamente no centro para interromper. No Chat, as respostas ficam no histórico.
- **Aparência.** Em **Mais → Cor do JARVIS**, escolha a cor dos anéis e dos destaques. A preferência é salva no aparelho.
- **Reconhecimento e síntese.** Em **Configurações**, consulte vozes locais pt-BR e ajuste a reprodução. Se a transcrição local estiver imprecisa ou indisponível, ative **Preferir o reconhecimento do Android** e toque novamente no microfone. Esse serviço pode transmitir áudio pela internet. A rota da transcrição é diferente da inferência local do Llama.
- **Notificações.** Em Android 13 ou superior, autorize notificações na confirmação de um lembrete. A entrega usa alarmes aproximados.
- **Arquivos.** O seletor do Android concede acesso aos documentos escolhidos para importação e exportação. [Guia de voz](docs/VOICE_ENGINE.md) · [Ferramentas e confirmações](docs/TOOL_ENGINE.md)

## 6. Configurar uma Tapo P110

1. Cadastre a tomada no Tapo e adicione-a à integração **TP-Link Smart Home** de um Home Assistant que permaneça ligado com o computador desligado.
2. Obtenha a entidade `switch.*` da tomada e, quando disponíveis, os sensores `sensor.*`. Configure o acesso HTTPS ao Home Assistant, gere um token nessa instância e preencha **Dispositivos → Integração real**. O token fica em memória durante a sessão.
3. Configure **Restore AC Power Loss → Power On** na BIOS, se houver suporte. Teste primeiro a tomada e depois o computador em condições seguras. Desative o Wi-Fi do celular para validar a rota 4G/5G. O comando só energiza a tomada se o estado conhecido for desligado. [Configuração, alternativas e teste remoto](docs/SMART_HOME.md)

## 7. Autorizar fontes externas

Em **Configurações → Internet**, autorize domínios públicos, uma instância SearXNG com JSON, URLs de APIs públicas associadas a aliases ou o Open-Meteo para uso pessoal não comercial. Cada consulta solicita confirmação. O Chat informa fontes e uso de cache. [Internet Engine](docs/INTERNET_ENGINE.md)

Veja também a [arquitetura](docs/ARCHITECTURE.md), o [Memory Engine](docs/MEMORY_ENGINE.md), o [roteiro](docs/ROADMAP.md), a [revisão geral](docs/REVISAO.md) e o [progresso](docs/PROGRESS.md).

## 8. Publicar no GitHub e testar OTA

Confirme que o `origin` é privado, autentique o GitHub CLI e selecione as mudanças revisadas no VS Code. Use a tarefa **Publicar atualização JARVIS**. O workflow testa os pushes na `main` e, quando configurado, publica o APK com a assinatura permanente.

Em **Configurações → Atualizações**, um APK com o canal público configurado pode verificar, baixar e solicitar instalação de versões maiores. Se o canal público ficar desativado, use os anexos do GitHub Releases privado e instale pelo ADB. Compare os certificados antes da primeira instalação e exporte os dados recuperáveis caso a chave tenha mudado. O [guia de CI/CD e OTA](docs/UPDATE_ENGINE.md) contém o passo a passo de configuração, assinatura e teste no celular.
