# Continuidade da assinatura Windows a partir de 1.2.0

## Modelo de confiança

O atualizador e o instalador aceitam uma assinatura P-256 válida por uma de duas chaves públicas fixadas no assembly. Ambas são capazes de autorizar uma versão. A operacional continua no Windows CNG com exportação proibida. A chave independente de recuperação permite assinar uma versão de transição depois da perda da estação. Ela não recupera os bytes da chave CNG nem credenciais dos dispositivos, da VPN ou do Android.

Um quórum 2 de 3 seria interessante com três responsáveis independentes. Para uma pessoa, controlar três segredos, desenvolver verificação de limiar e gerenciar eras de confiança aumenta o risco de perda operacional. Adotamos uma chave de emergência com duas cópias cifradas e frase guardada separadamente. Isso exige proteger tanto a chave de emergência quanto a operacional. Não há revogação instantânea de um pin em computadores offline. Em caso de comprometimento, suspenda a publicação e valide a nova base por um segundo canal.

Impressões SHA-256 dos arquivos públicos no Git, sem quebra de linha:

- release-public.b64, blob público CNG, `39CD05EE068F2BF61638F9BD2E24495F1E9C38F92195D1EA5672007E474B9E42`.
- recovery-public.b64, SubjectPublicKeyInfo, `D2C44D9E3F4DFAF7A67D72B156C3F39DEE74D33D746C1DEFE48E49C635708006`.

## Fazer agora, antes de formatar

A cópia inicial em %LOCALAPPDATA%\JARVIS\DesktopRecovery\bootstrap.dpapi é cifrada pelo Windows para o perfil que a gerou. Ela se destina a criar o backup portátil. Copiar esse arquivo para outro PC não basta. A saída de inicialização é protegida por CreateNew. Não execute init-recovery de novo.

1. Use a conta Windows que criou a chave, com a sessão protegida, sem gravação de tela ou console, sem transcrição e sem compartilhamento remoto. Verifique o código da ferramenta em uma cópia privada confiável com SDK .NET 10. Use PowerShell comum na raiz. Para uso offline faça antes a restauração das dependências e a compilação da ferramenta. Não execute em Actions.
2. Separe duas mídias confiáveis, por exemplo E: e F:. Confirme as letras antes de escrever. Use uma frase aleatória longa, exclusiva, no mínimo 20 caracteres, de preferência seis ou mais palavras sorteadas. Guarde a frase separada das mídias. A ferramenta lê sem eco no terminal. Não passe a frase em comandos, variáveis, chat, arquivos de texto ou Git.
3. Conecte uma mídia por vez. Use caminhos absolutos fora de qualquer checkout ou nuvem. O backup PKCS#8 usa PBES2, PBKDF2-SHA256 com 600 mil iterações e AES-256-CBC. A ferramenta confere a identidade pública e um desafio depois da gravação. Não sobrescreve arquivo existente.

```powershell
dotnet build desktop/Jarvis.Desktop.Release -c Release
$cli = (Resolve-Path '.\desktop\Jarvis.Desktop.Release\bin\Release\net10.0-windows\Jarvis.Desktop.Release.exe').Path
& $cli check-key
& $cli backup E:\JARVIS-Recuperacao.p8enc
& $cli restore-test E:\JARVIS-Recuperacao.p8enc
```

4. Ejete a primeira mídia. Repita backup e restore-test para a segunda. Faça o teste de leitura em outro Windows de confiança com a mesma revisão pública das chaves e ferramenta validada. O comando restore-test não abre o CNG operacional. Um código de saída diferente de zero exige investigação. Não formate nem apague a cópia inicial até confirmar as duas restaurações.
5. Depois de confirmar as cópias e o segundo computador, retire a cópia inicial do perfil online em uma operação manual revisada, se desejar manter a recuperação totalmente offline. Isso impede criar novas cópias com backup neste perfil. Guarde as duas mídias em locais diferentes, separadas da frase. Teste anualmente e antes de trocar de PC. Se perder os dois backups, a frase ou as duas chaves, o canal não consegue recuperar a confiança sozinho.

## Teste controlado realizado

O comando `drill` usou a chave de recuperação real deste perfil e uma senha aleatória efêmera. Criou um arquivo cifrado temporário, descartou o objeto de origem, recusou uma senha incorreta e restaurou a partir do arquivo. Conferiu a assinatura de um desafio e de um manifesto sintético 0.0.0 no verificador do atualizador. Removeu apenas a cópia efêmera. O desafio operacional separado confirmou a chave CNG original. A restauração controlada local foi aprovada. O teste não produz uma mídia permanente e não comprova recuperação física depois de uma formatação.

## Rotação operacional planejada ou após perda

1. Na estação substituta confiável, obtenha o repositório privado revisado. Compare as impressões por canal independente. Faça restore-test em mídia offline antes de alterar a confiança. A partir de agora, trabalhe em uma revisão separada até concluir os testes.
2. Crie outra chave CNG por usuário. O comando a seguir cria um novo identificador e salva apenas o blob público no caminho novo. A associação entre impressão pública e nome CNG fica no registro do usuário. Não apaga a chave anterior.

```powershell
& $cli rotate-operational "$env:LOCALAPPDATA\jarvis-proxima-publica.b64"
```

3. Após revisar o arquivo público, substitua **somente** desktop/release-public.b64 na revisão de transição. Mantenha recovery-public.b64 idêntico. Incremente a versão do Desktop e atualize suas notas. Execute desktop/build.ps1 e confira check-key na ferramenta recompilada da nova estação. Revise commit e hashes. Nenhum segredo é enviado ao runner.
4. O novo instalador verifica a própria assinatura. Portanto, assine a transição pela recuperação, comum ao cliente antigo 1.2.0 e ao novo. Exemplo ilustrativo para 1.3.0 em cópia separada do pacote já revisado, com os quatro arquivos produzidos pelo build:

```powershell
& $cli sign-recovery D:\Revisao\1.3.0 1.3.0 E:\JARVIS-Recuperacao.p8enc
& $cli verify D:\Revisao\1.3.0 1.3.0
```

5. Confirme as assinaturas antes e depois da transição e instale primeiro em VM. Só distribua publicamente com autorização específica. Guarde o pacote de transição para computadores que perderem essa versão. O cliente busca a maior versão, sem instalar versões intermediárias automaticamente. Uma estação com pin antigo pode precisar da transição manual assinada pela recuperação antes de aceitar a operacional nova.
6. Na versão seguinte use sign com a nova operacional. Para trocar a chave de recuperação, enquanto a operacional for confiável prepare outra raiz em estação limpa, crie os backups e assine a transição com a operacional comum. Nunca troque simultaneamente as duas chaves em um único salto. Clientes anteriores a 1.2.0 reconhecem apenas a operacional original.
