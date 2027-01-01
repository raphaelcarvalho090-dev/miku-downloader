# Miku Downloader (Android)

Versão nativa para Android (Kotlin + `youtubedl-android` com **yt-dlp** e **FFmpeg** embutidos) com a mesma estética rosa minimalista e o ícone oficial da Hatsune Miku (`Miku.jpg`) da versão Windows.

## Como gerar o `Miku Downloader.apk` pelo GitHub Actions (grátis, sem instalar nada no PC)

1. Crie uma conta (ou entre) no [GitHub](https://github.com).
2. Crie um **novo repositório** (pode ser público ou privado), por exemplo `miku-downloader-android`.
3. Envie **todo o conteúdo desta pasta `android/`** para a raiz do repositório — **importante**: certifique-se de incluir a pasta oculta `.github/workflows/build-apk.yml`!
   - Dica: usando o app **GitHub Desktop** ou `git push`, a pasta `.github` vai automaticamente (pelo navegador do GitHub pode ser preciso criar o arquivo `.github/workflows/build-apk.yml` manualmente se o navegador ocultar pastas com ponto).
4. Assim que enviar os arquivos, vá na aba **Actions** do repositório.
5. O workflow **Build Miku Downloader APK** iniciará automaticamente (ou clique nele → **Run workflow**).
6. Após concluir (cerca de 3–5 minutos), abra a execução concluída, role até **Artifacts** e baixe **Miku-Downloader-APK**.
7. Extraia o `.zip`, transfira o **`Miku Downloader.apk`** para o celular Android e instale!

## Funcionalidades
- Mesma paleta rosa pastel e ícone oficial `Miku.jpg` no app e no launcher do Android (adaptive icon).
- Colar link do YouTube e baixar em **Vídeo completo (MP4)** ou **Somente áudio (MP3 192 kbps)**.
- Detecção automática das qualidades disponíveis ao colar o link.
- Barra de progresso e status (`Aguardando`, `Baixando...`, `Concluído`, `Erro`).
- Salva automaticamente na pasta **Downloads** do celular (compatível com Android 7.0 até Android 15 via `MediaStore`).
- Tratamento de erros amigável em português e downloads em segundo plano sem travar a tela.
