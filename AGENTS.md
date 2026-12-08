# Regras de desenvolvimento do JARVIS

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
