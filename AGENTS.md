# Regras de desenvolvimento do JARVIS

## Entrega Windows

- Para mudanças em `desktop/` ou no workflow Windows, execute `desktop/build.ps1` com .NET 10 no Windows. Confira os testes, executáveis, instalador, hashes e notas. Registre resultados e limites em `docs/PROGRESS.md`. Teste o Android pelo Wrapper antes de preparar qualquer publicação.
- Use o mesmo repositório privado. Preserve o workflow Android, a chave do APK, o OTA e a autorização Android abaixo. Todo push à main continua sujeito ao pipeline Android, inclusive alterações restritas ao Windows. Revise o conjunto completo antes do push.
- Avance a versão Windows em `desktop/Directory.Build.props` e atualize `desktop/RELEASE_NOTES.md` antes de distribuir. Respeite a franquia gratuita. Mantenha a chave privada de assinatura fora do Git, da CI e dos binários. Nunca aceite só o checksum como prova de origem.
- A autorização do Android não inclui distribuição pública Windows. Até haver autorização explícita, mantenha instaladores e assinaturas em revisão privada. Depois de autorizado, siga [o procedimento Desktop](docs/DESKTOP_RELEASES.md), publique apenas anexos e notas como pré-lançamento `desktop-vX.Y.Z` no JARVIS-Releases e confirme que a versão latest continua sendo Android. Não desative SmartScreen, UAC ou validação de assinatura.

## Desenvolvimento e entrega Android

- Use Kotlin, Gradle Kotlin DSL, Jetpack Compose e MVVM. Mantenha as versões no catálogo e execute o build pelo Wrapper.
- Mantenha a interface em português brasileiro com textos em recursos Android. Prefira componentes que respeitem o ciclo de vida e a acessibilidade.
- Exponha estados imutáveis com StateFlow. Deixe operações suspensas e acesso a dados nos repositórios e adaptadores. Preserve o cancelamento de coroutines.
- Mantenha cada engine atrás de uma fronteira estreita e crie módulos Gradle conforme forem implementados. Injete as dependências na composição do aplicativo.
- Persista dados locais com Room. Acompanhe o esquema no repositório e inclua migrações quando o esquema evoluir.
- Mantenha o uso básico independente de VPS e APIs pagas. Adicione permissões apenas quando a funcionalidade demandar e exija autorização e confirmação para ações sensíveis.
- Preserve Android 10 como versão mínima enquanto as dependências permitirem. Documente qualquer mudança de compatibilidade.
- Execute os testes e o build debug após alterações relevantes. Registre os comandos, resultados e bloqueios reais em `docs/PROGRESS.md`.
- Mantenha segredos, SDKs e caminhos específicos da máquina fora do controle de versão.
- Antes de preparar uma publicação, execute `testDebugUnitTest :app:assembleDebug` pelo Wrapper, revise os arquivos staged e atualize `RELEASE_NOTES.md` com as mudanças que podem acompanhar o APK. Registre testes e pendências reais no progresso.
- Preserve o identificador do app, a continuidade da assinatura, os códigos de versão crescentes e as migrações Room. Mantenha o código em repositório privado e use o repositório JARVIS-Releases exclusivamente para os anexos e notas de atualização.
- O usuário autorizou em 8 de dezembro de 2026 o push à `main` privada e a publicação OTA de futuras atualizações do JARVIS após testes e revisão. Use o pipeline existente, confirme o resultado e informe eventuais pendências. Essa autorização vale para o repositório e o canal de distribuição atuais. A tarefa interativa **Publicar atualização JARVIS** continua oferecendo revisão e confirmação de quem a executa.
