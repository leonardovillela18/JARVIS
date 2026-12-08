# Roteiro

1. **Fundação.** Build reproduzível pelo Wrapper, tela inicial em pt-BR, ViewModel e a primeira preferência local.
2. **Comandos em texto.** Implementar interpretação determinística em português e ferramentas locais com validação, autorização e confirmação. Adicionar histórico e exclusão de dados.
3. **Voz e fala.** Captura por botão, transcrição e síntese implementadas. Validar o suporte offline em aparelhos e avaliar a palavra de ativação como extensão com consentimento separado.
4. **Conversação.** Avaliar modelos locais gratuitos quanto a licença, qualidade em pt-BR, memória e desempenho. Integrar ao fluxo de propostas de ação.
5. **Integrações.** Smart Home via Home Assistant e atalho autorizado para o Tapo implementados. Validar a P110 em redes móveis e avaliar Google Home quando o SDK e a configuração OAuth estiverem disponíveis. O agente Windows para desligamento normal fica para uma etapa futura.
6. **Distribuição.** Pipeline e Update Engine implementados. Configurar o GitHub privado e a chave permanente, decidir se os APKs podem ser públicos e validar duas releases sucessivas no celular. [CI/CD e OTA](UPDATE_ENGINE.md)
