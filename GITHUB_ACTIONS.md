# Compilar o Teclado BR pelo GitHub Actions

O workflow `.github/workflows/android.yml` executa automaticamente em `push` e `pull_request`, e também pode ser iniciado manualmente pela aba **Actions** com **Run workflow**.

## O que ele faz

1. Prepara o JDK 17 e o Android SDK no runner do GitHub.
2. Instala a plataforma Android 36.1 solicitada pelo projeto.
3. Restaura o `debug.keystore` a partir do secret `DEBUG_KEYSTORE_BASE64`, se configurado; caso contrário, cria uma chave temporária para aquela execução.
4. Executa `testDebugUnitTest`.
5. Gera o APK de depuração com `assembleDebug`.
6. Publica o APK como artefato chamado `teclado-br-debug-apk` por 14 dias.

## Baixar o APK

1. Abra o repositório no GitHub.
2. Entre na aba **Actions**.
3. Selecione a execução mais recente do workflow **Android APK**.
4. Na seção **Artifacts**, baixe `teclado-br-debug-apk`.
5. Extraia o ZIP baixado e instale o APK no Android para testar.

## Observações

- Esta primeira automação gera um APK **debug**, destinado a testes pessoais. Não é uma versão de lançamento.
- Para instalar atualizações do APK sem desinstalar a versão anterior, configure uma chave debug estável: gere um `debug.keystore` com alias `androiddebugkey` e senhas `android`, converta-o para Base64 (`base64 -w 0 debug.keystore`) e salve o resultado em **Settings > Secrets and variables > Actions** com o nome `DEBUG_KEYSTORE_BASE64`. Sem esse secret, cada execução cria uma chave temporária diferente; nesse caso, pode ser necessário desinstalar a versão anterior antes de instalar o novo APK.
- Nunca envie chaves privadas, arquivos `.jks`, senhas ou chaves de API diretamente ao repositório. Uma futura compilação `release` deverá usar GitHub Actions Secrets e um keystore de assinatura mantido em segurança.
- O workflow não altera os arquivos Kotlin nem a configuração funcional do aplicativo.
- A primeira execução também valida se a plataforma Android 36.1 e as dependências declaradas no projeto estão disponíveis para o build.
