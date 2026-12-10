# YSP — You Save Play

Aplicativo multiplataforma (**Android** + **PC / Windows**) de **download de vídeos, áudios e playlists inteiras do YouTube** integrado com um **reprodutor de mídia completo**.

---

## Estrutura do Repositório

- **`app/` — YSP Android** (Kotlin + Jetpack Compose + Material 3 + AndroidX Media3 + Room + Hilt + `youtubedl-android`: `yt-dlp` / `FFmpeg` / `Aria2c`, inspirado no [deniscerri/ytdlnis](https://github.com/deniscerri/ytdlnis)).
- **`desktop/` — YSP Desktop (Windows)** (Electron + React + TypeScript + Tailwind + motor duplo `yt-dlp` / `youtube-dl` + `FFmpeg`).

---

## Recursos Principais (Android e PC)

- **Downloader estilo Snaptube (+1.000 sites)**
  - Download de **vídeos** (360p até 4K Ultra HD em MP4) e **somente áudio** (MP3 128/192/320 kbps, M4A, OPUS) com capa e metadados embutidos via FFmpeg.
  - **Download de playlists inteiras do YouTube / YouTube Music**: extração rápida (`--flat-playlist`), detecção de links híbridos (`watch?v=...&list=...`), seleção individual por checkbox, filtro de faixas, pulo automático de duplicados, subpasta dedicada e criação automática da playlist na Biblioteca.
  - Fila em segundo plano com progresso, ETA, isolamento de falhas e controles em lote (**Tentar falhas** / **Cancelar tudo**).
- **Descoberta & Navegador Embutido**
  - Busca integrada no YouTube sem exigir API Key, detecção automática de links/playlists na área de transferência e **Navegador embutido** com botão flutuante **Baixar / Stream** e **Baixar Playlist**.
- **Reprodutor de Mídia Integrado**
  - Streaming direto pré-download (vídeo HD + áudio sincronizados) com troca instantânea para **Somente Áudio** sem cortes.
  - **Picture-in-Picture (PiP)**, modo segundo plano, controle de velocidade, fila de reprodução, Mini-Player persistente e histórico com retomada automática.
- **Biblioteca Organizada**
  - Abas **Vídeos**, **Áudios**, **Playlists personalizadas** e **Histórico** (com importação de arquivos locais e integração com Windows Explorer no PC).

---

## Como Compilar

### Android (`app/`)
Requisitos: **JDK 17** e **Android SDK (API 35)**.
```bash
./gradlew testDebugUnitTest assembleDebug
```
APK gerado em `app/build/outputs/apk/debug/app-debug.apk`.

### Desktop / Windows (`desktop/`)
Requisitos: **Node.js 18+**, **`ffmpeg`** e **`yt-dlp`** (ou **`youtube-dl`**) no `PATH`.
```bash
cd desktop
npm install
npm test
npm start       # Executa o app localmente
npm run dist    # Gera YSP-Setup-1.0.0.exe e YSP-Portable-1.0.0.exe em desktop/release/
```
