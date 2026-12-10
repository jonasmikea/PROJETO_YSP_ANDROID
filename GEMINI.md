# YSP (You Save Play) — Contexto e Arquitetura do Projeto

> **Conversa original de desenvolvimento:** `1d5e918b-9d62-4f7f-adf7-6d59cac5d658`
> **Localização do projeto:** `c:\projetos\ysp-2.0`

## Visão Geral
**YSP (You Save Play)** é um aplicativo multiplataforma (**Android nativo** + **Desktop Windows**) que combina um **downloader estilo Snaptube** (vídeos, somente áudio e playlists inteiras do YouTube/+1.000 sites) com um **reprodutor de mídia integrado** (streaming pré-download, segundo plano, PiP, biblioteca e histórico com retomada).

### Identidade Visual (compartilhada entre Android e PC)
- **Tema escuro Obsidian Cinema**: Canvas `#0C0C0F`, Surface 1 `#15151A`, Surface 2 `#1F1F27`, Surface 3 `#2A2A35`, Bordas `#2A2A36`.
- **Acentos**: Crimson Coral `#FF3B5C` (primário/vídeo), Amber Gold `#FFB020` (áudio/MP3), Mint Emerald `#22C55E` (concluído).
- **4 abas principais**: `Início` (Busca + colar link + área de transferência), `Navegador` (WebView/Chromium embutido com FAB flutuante), `Downloads` (fila em lote) e `Biblioteca` (`Vídeos`, `Áudios`, `Playlists`, `Histórico`), além de `Configurações` e `Mini-Player` persistente.

---

## 1. App Android (`c:\projetos\ysp-2.0\app`)
- **Stack**: Kotlin `2.1.10`, Jetpack Compose (Material 3), Gradle `8.13`, AGP `8.9.1`, Hilt `2.55`, Room `2.6.1` (schema v2 com `MIGRATION_1_2`), WorkManager `2.10.0`, DataStore, Coil, Palette, AndroidX Media3 `1.5.1`.
- **Motor**: `io.github.junkfood02.youtubedl-android:0.18.1` (`library`, `ffmpeg`, `aria2c`), inspirado no `deniscerri/ytdlnis`.
- **Package / ID**: `com.ysp.player` (`minSdk = 26`, `compileSdk = 35`, `targetSdk = 35`, ABIs `arm64-v8a`, `armeabi-v7a`, `x86_64`).
- **Arquivos-chave**:
  - `app/src/main/java/com/ysp/player/core/engine/YoutubeDLEngine.kt` — Inicialização, auto-update do binário `yt-dlp` (corrige o binário empacotado antigo `2025.11.12`), busca `ytsearch`, extração de mídia/playlist (`--flat-playlist --dump-single-json`) e filtro de erro `extractCleanError`.
  - `app/src/main/java/com/ysp/player/core/engine/UrlDetector.kt` & `FormatMapper.kt` — Classificação de links (`SINGLE_MEDIA`, `PURE_PLAYLIST`, `VIDEO_IN_PLAYLIST` ignorando mixes `RD...`) e mapeamento de formatos.
  - `app/src/main/java/com/ysp/player/core/download/DownloadWorker.kt`, `DownloadRepository.kt`, `MediaStorageHelper.kt` — Fila WorkManager (lanes sequencial/paralela de 1–2, isolamento de falhas em playlists, pulo de duplicados, subpastas `Movies/YSP/<Playlist>` e `Music/YSP/<Playlist>`, auto-vínculo em Playlists Room, fallback automático sem capa se `--embed-thumbnail` falhar).
  - `app/src/main/java/com/ysp/player/core/player/PlaybackService.kt` & `PlayerController.kt` — Media3 `MediaSessionService` com segundo plano, fila e salvamento automático da posição no histórico.
  - `app/src/main/java/com/ysp/player/feature/` — `home/`, `browser/`, `downloadsheet/`, `downloads/`, `library/`, `player/` (gestos brilho/volume, duplo toque ±10s, velocidade, trava, PiP, modo áudio com Palette), `settings/`.
- **Build & Testes**:
  - `./gradlew.bat testDebugUnitTest assembleDebug` (7 testes unitários em `app/src/test/.../YspEngineUtilsTest.kt`).
  - APK debug gerado em: `app/build/outputs/apk/debug/app-debug.apk`.
- **Decisões/Armadilhas importantes**:
  - `packaging.jniLibs.useLegacyPackaging = true` no `app/build.gradle.kts` é obrigatório para executar `libpython.so`, `libffmpeg.so`, `libaria2c.so` e `libqjs.so`.
  - Sempre usar `--convert-thumbnails jpg` com `--embed-thumbnail` no Android (thumbnails `.webp` do YouTube podem falhar no FFmpeg).

---

## 2. App Desktop Windows (`c:\projetos\ysp-2.0\desktop`)
- **Stack**: Electron `33`, React `18`, TypeScript `5.7`, Vite `6`, Tailwind CSS `3.4`, `lucide-react`, Vitest `2.1`, `electron-builder` `25`.
- **Motor duplo**: usa **`yt-dlp`** como padrão e permite trocar para **`youtube-dl` (`ytdl-org/youtube-dl`)** ou um `.exe` personalizado nas Configurações, com `ffmpeg` detectado no `PATH`.
- **Arquivos-chave**:
  - `desktop/shared/types.ts` & `desktop/shared/utils.ts` — Modelos, `UrlDetector`, `FormatMapper` (filtra rigorosamente manifestos `.m3u8`/`.mpd` incompatíveis com Chromium e escolhe streams HTTPS diretos) e `FormatUtils`.
  - `desktop/electron/engine.ts` — Execução de `yt-dlp` / `youtube-dl` com adaptação automática de flags entre os dois motores e fallback de thumbnail.
  - `desktop/electron/store.ts` & `desktop/electron/downloadManager.ts` — Banco JSON atômico em `app.getPath('userData')/ysp-db.json` e gerenciador de fila concorrente (1–3 simultâneos) com deduplicação e sincronização de playlists.
  - `desktop/electron/main.ts` & `desktop/electron/preload.ts` — Janela frameless, ponte IPC `window.ysp` e protocolo local `ysp-media://local?path=...` com suporte completo a **HTTP Range Requests (`206 Partial Content`)** para seek instantâneo em vídeos locais.
  - `desktop/src/components/MediaPlayer.tsx` — Player integrado com **sincronização HD dual-stream** (vídeo 1080p/720p `<video muted>` + áudio dedicado `<audio>` como relógio mestre para vídeos DASH do YouTube), troca instantânea para **Somente Áudio** sem cortes, **PiP**, fila lateral, Mini-Player e atalhos de teclado (`Espaço`, `←/→`, `↑/↓`, `M`, `F`, `Esc`).
  - `desktop/src/components/` — `HomeView.tsx`, `BrowserView.tsx` (`<webview>` Chromium), `DownloadModal.tsx`, `DownloadsView.tsx`, `LibraryView.tsx` (com importação do PC e Windows Explorer), `SettingsView.tsx`.
- **Build, Testes & Executáveis**:
  - `npm test` (6 testes unitários em `desktop/tests/yspUtils.test.ts`), `npm run build`, `npm start`, `npm run dist`.
  - Executáveis gerados em `desktop/release/`:
    - `YSP-Setup-1.0.0.exe` (instalador NSIS `x64`)
    - `YSP-Portable-1.0.0.exe` (portátil `x64`)
