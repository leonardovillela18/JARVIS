# CI/CD e atualizações OTA

## Escolha do canal

O código-fonte fica no repositório privado. O workflow valida todo push na `main` e também pode rodar manualmente nessa branch. Se a publicação estiver habilitada, anexa o APK assinado e os metadados à release privada. Você pode baixar por sessão autenticada no navegador ou pela CLI e instalar via ADB.

Para OTA automática, o canal público autorizado é `leonardovillela18/JARVIS-Releases`, separado do código privado. Ele pode conter um README inicial, os APKs, os metadados e as notas públicas. O workflow aponta as tags desse repositório para a própria branch pública. O código privado e o token de publicação ficam fora do APK. Qualquer pessoa pode baixar o binário e ler as notas.

## Confirmar o GitHub privado

O workspace tem `origin` apontando para `https://github.com/leonardovillela18/JARVIS.git`. Não havia commit local quando começou a implementação. A API anônima retornou 404. Esse resultado é compatível com repositório privado ou inexistente.

Instale o [GitHub CLI](https://cli.github.com/) e autentique a conta proprietária. Compare as referências antes do primeiro envio:

```powershell
$gh = ".\.local-tools\github-cli\bin\gh.exe"
# Se o GitHub CLI estiver no PATH, $gh pode ser 'gh'.
& $gh auth login --hostname github.com --web --git-protocol https
& $gh auth status --hostname github.com
& $gh auth setup-git
& $gh repo view leonardovillela18/JARVIS --json nameWithOwner,visibility,defaultBranchRef
git ls-remote --symref origin HEAD
```

Confirme `"visibility": "PRIVATE"`. Se o remoto realmente não existir, crie-o como **Private**, sem adicionar README remoto se o histórico estiver vazio. Se já houver commits remotos, revise e integre esse histórico antes do push. Se a autenticação recusar a inclusão de um workflow, confira as permissões da credencial e, quando aplicável, rode `gh auth refresh --hostname github.com --scopes workflow`. Preserve a proteção da `main` de acordo com sua política.

## Comparar o certificado e escolher a chave

O APK debug local desta máquina apresentou o certificado Android Debug com SHA-256 `a5376122440e4e573860b3451602645cecb94b04b609e2ea5137d1c6c190cc06`. Isso identifica o arquivo inspecionado. Para identificar a assinatura do APK que realmente está no telefone:

```powershell
$adb = "$env:ANDROID_HOME\platform-tools\adb.exe"
$signer = "$env:ANDROID_HOME\build-tools\35.0.0\apksigner.bat"
& $adb devices -l
& $adb shell pm path br.com.jarvis
& $adb pull "/CAMINHO/DO/base.apk" "$env:TEMP\jarvis-instalado.apk"
& $signer verify --print-certs "$env:TEMP\jarvis-instalado.apk"
& $signer verify --print-certs ".\jarvis.apk"
```

Use o caminho retornado por `pm path`, sem o prefixo `package:`. Para preservar os dados, a release deve usar o mesmo pacote e a mesma chave de assinatura da instalação, com código de versão maior. Se quiser continuar com uma chave existente sob seu controle, localize a chave privada original e verifique se o certificado coincide. Só o APK ou o certificado público são insuficientes para assinar. A chave debug costuma ter senha padrão e uma chave nova exclusiva é preferível para distribuição pública.

Para uma nova chave, crie a keystore em local fora do Git. O comando solicita a senha interativamente:

```powershell
& "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -storetype PKCS12 `
  -keystore "$env:USERPROFILE\jarvis-release.p12" -alias jarvis `
  -keyalg RSA -keysize 3072 -validity 10000
& "$env:JAVA_HOME\bin\keytool.exe" -list -v -keystore "$env:USERPROFILE\jarvis-release.p12" -alias jarvis
```

Guarde duas cópias protegidas da keystore e a senha separadamente em um gerenciador de senhas. Converta o fingerprint público SHA-256 exibido pelo `keytool` para 64 dígitos hexadecimais sem separadores.

O script abaixo cria a chave e oferece o cadastro dos Secrets somente após confirmar a visibilidade privada. Forneça a senha pelo prompt oculto e use o gerenciador para guardar a mesma senha. Para importar uma chave existente de produção, omita `-Criar` e informe o fingerprint que extraiu do celular em `-CertificadoInstalado`.

```powershell
.\scripts\configurar-assinatura.ps1 -Criar -Keystore "$env:USERPROFILE\jarvis-release.p12"
```

**Se os certificados diferirem**, uma instalação por cima será recusada pelo Android. Antes de qualquer desinstalação, exporte as categorias disponíveis em **Memórias**, verifique os arquivos exportados e guarde os arquivos originais do modelo e tokenizer para reimportação. O JSON é legível e não há restauração integral automatizada. A desinstalação apaga o banco privado, chaves do Android Keystore, configurações e modelos copiados para o app. Anote a configuração de dispositivos separadamente. O token Home Assistant e a autorização de fontes Internet já são de sessão. O ideal é testar a assinatura nova em um aparelho secundário antes de decidir se aceita a perda dos dados não restauráveis.

## Configurar Actions Secrets e variáveis

No repositório privado, abra **Settings → Secrets and variables → Actions**. Cadastre em **Secrets**:

| Nome | Valor |
| --- | --- |
| `JARVIS_KEYSTORE_BASE64` | Keystore codificada em Base64. O comando abaixo envia diretamente ao GitHub. |
| `JARVIS_STORE_PASSWORD` | Senha da keystore. |
| `JARVIS_KEY_PASSWORD` | Senha da chave, normalmente igual à da keystore PKCS#12. |
| `JARVIS_KEY_ALIAS` | Alias da chave, por exemplo `jarvis`. |
| `JARVIS_DISTRIBUTION_TOKEN` | Só para o canal público autorizado. Use um token fine-grained com **Contents: Read and write**, limitado ao repositório público de distribuição. |

```powershell
$repo = 'leonardovillela18/JARVIS'
$key = "$env:USERPROFILE\jarvis-release.p12"
[Convert]::ToBase64String([IO.File]::ReadAllBytes($key)) | gh secret set JARVIS_KEYSTORE_BASE64 --repo $repo
gh secret set JARVIS_STORE_PASSWORD --repo $repo
gh secret set JARVIS_KEY_PASSWORD --repo $repo
gh secret set JARVIS_KEY_ALIAS --repo $repo
```

Informe os valores nas solicitações ocultas da CLI ou no campo **New repository secret** do GitHub. Não cole segredos em arquivos, no histórico do terminal ou em mensagens. Crie o repositório público com um README inicial e mantenha o token apenas no repositório privado. Em **Settings → Developer settings → Personal access tokens → Fine-grained tokens**, conceda acesso a **Only select repositories → JARVIS-Releases**, **Contents: Read and write**, com prazo de expiração. Outros repositórios, permissões de workflow e permissões administrativas não são necessárias para o token de espelhamento.

Em **Variables**, configure:

| Nome | Valor |
| --- | --- |
| `JARVIS_ENABLE_RELEASES` | `true` após cadastrar e revisar a assinatura. Sem esse valor, executa apenas a validação. |
| `JARVIS_CERT_SHA256` | SHA-256 público do certificado esperado, sem dois-pontos. |
| `JARVIS_VERSION_BASE` | Opcional. Padrão `1000`. Escolha valor que, somado ao número da execução, supere todos os APKs anteriores desse pacote. |
| `JARVIS_DISTRIBUTION_REPO` | `leonardovillela18/JARVIS-Releases` para habilitar o canal OTA. Vazio mantém a release só no repositório privado. |

O job de publicação exige fonte privada. O GitHub pode consumir a franquia do repositório privado. Confira **Billing and licensing** e desative cobranças por excedente se quiser limitar o projeto à franquia gratuita. [Uso e cobrança do Actions](https://docs.github.com/en/actions/concepts/billing-and-usage) · [Segredos do GitHub Actions](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets)

## Publicar, auditar e corrigir uma falha

1. Atualize `RELEASE_NOTES.md` com o que é adequado publicar. Revise e selecione os arquivos pelo painel **Controle do Código-Fonte** do VS Code ou com `git add -- caminho`. A tarefa **Publicar atualização JARVIS** valida o remoto privado e o índice, mostra o diff staged e pede confirmação antes de criar o commit e executar o push.
2. No GitHub privado, abra **Actions → JARVIS Android** e confira a execução do push. Para execução manual, escolha **Run workflow → main**. O job de validação roda JDK 17, SDK 36, testes JVM e build debug; o job de release monta o build release não depurável, alinha o APK, assina, confere assinatura, pacote, versão e SHA-256. Mantém os segredos de assinatura somente no passo que os usa.
3. Em **Releases** procure a tag `jarvis-<versionCode>` e confira os três anexos `jarvis.apk`, `jarvis.apk.sha256` e `jarvis-update.json`. O JSON tem esquema 1, pacote, código e nome da versão, tamanho, checksum e notas.
4. O código é a base mais o número da execução do workflow e o nome segue `0.1.<versionCode>`. As execuções compartilham um grupo de concorrência. A fila padrão do GitHub pode substituir uma execução pendente por uma mais nova. Versões publicadas não são substituídas. O script barra códigos antigos nos repositórios de destino e pula execuções de commits superados na `main`. Os anexos são carregados como rascunho antes de a release virar pública para seu público de destino. Se uma publicação tiver concluído no privado e falhado no público, corrija a configuração e dispare **Run workflow** para obter novo código. [Variáveis do workflow](https://docs.github.com/en/actions/reference/workflows-and-actions/variables) · [Publicação no GitHub Releases](https://cli.github.com/manual/gh_release_create)

## Primeira atualização no telefone

1. Depois de publicar, baixe uma release assinada com o canal público configurado. Compare SHA-256 e certificado. Com os dados preservados conforme a seção de assinatura, faça a instalação inicial com `adb install -r .\jarvis.apk` quando os certificados coincidirem. Se a chave for diferente, decida sobre a reinstalação depois da exportação e da revisão do que pode ser recuperado. O primeiro APK debug local desta etapa usa assinatura debug e canal vazio.
2. Abra o JARVIS, confira a versão em **Configurações → Atualizações** e crie uma memória e uma conversa de teste. Se possível, importe o modelo e anote as preferências. Publique uma segunda release com a mesma assinatura e código superior.
3. No celular, volte a **Atualizações → Verificar atualizações**. Veja a nova versão e o histórico. Toque em **Baixar atualização** e acompanhe o progresso. Teste primeiro com Wi-Fi desligado e a opção Wi-Fi ativada, depois em Wi-Fi. Teste cancelamento e nova tentativa.
4. Toque em **Instalar atualização**. Se o Android pedir, autorize instalações desta fonte, volte e toque no botão novamente. Confirme no diálogo do instalador do Android. Se recusar, a versão instalada permanece. Ao reabrir depois do sucesso, confirme o código e revise memória, conversa, preferências e modelo. Registre o aparelho e a versão Android.
5. Para checagem periódica, mantenha **Verificação automática** habilitada. O WorkManager solicita uma verificação a cada 24 horas com rede, sujeita ao agendamento do Android. A abertura do app também confere o canal, com intervalo de 15 minutos após a última consulta bem-sucedida. O download depende do toque do usuário e o instalador depende de sua confirmação. [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) · [PackageInstaller](https://developer.android.com/reference/android/content/pm/PackageInstaller) · [Assinatura de aplicativos](https://developer.android.com/studio/publish/app-signing)

O motor limita o manifesto a 24 KiB e o APK a 250 MiB. Verifica SHA-256, assinatura criptográfica do APK, certificado igual ao do app atual, nome do pacote e versões. Redirecionamentos são limitados aos hosts de distribuição GitHub aceitos. Preferências e até cinco releases observadas ficam no armazenamento privado. Downloads intermediários ficam no cache. Evoluções futuras de banco exigem migrações Room explícitas e novas verificações em Android. O fluxo foi projetado para distribuição direta, e uma eventual distribuição pela Play Store deve seguir seu mecanismo de atualização. [Política do Google Play](https://support.google.com/googleplay/android-developer/answer/12085295)
