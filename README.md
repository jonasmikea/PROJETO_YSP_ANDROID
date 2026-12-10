# YSP — You Save Play (Android)

<p align="center">
  <strong>Downloader de vídeos, músicas e playlists inteiras + Reprodutor de mídia integrado + Navegador embutido para Android.</strong><br/>
  100% gratuito · Zero anúncios · Sem limites · Código aberto.
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026%E2%80%9335)-22C55E?style=flat-square&logo=android&logoColor=white" />
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.1.10-7F52FF?style=flat-square&logo=kotlin&logoColor=white" />
  <img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-FF3B5C?style=flat-square&logo=jetpackcompose&logoColor=white" />
  <img alt="Media3" src="https://img.shields.io/badge/AndroidX%20Media3-ExoPlayer-FFB020?style=flat-square" />
  <img alt="Engine" src="https://img.shields.io/badge/Engine-yt--dlp%20%2B%20FFmpeg-15151A?style=flat-square" />
</p>

---

## Por que o YSP Mobile é diferente?

A maioria dos downloaders de vídeo para Android (como Snaptube, VidMate e similares) enche a tela de anúncios em tela cheia, limita a qualidade máxima sem assinatura, trava na hora de baixar playlists ou obriga você a usar outro app para ouvir suas músicas em segundo plano.

O **YSP (You Save Play)** reúne tudo em um único aplicativo Android nativo, leve e direto ao ponto:

| Diferencial | Como funciona no YSP Mobile |
|---|---|
| **Zero anúncios e zero paywalls** | Sem banners, sem pop-ups antes de baixar, sem contagem regressiva e sem recursos bloqueados em plano pago. 100% local e privado. |
| **Playlists inteiras convertidas de uma vez** | Cole ou abra uma playlist do YouTube / YouTube Music, escolha as faixas e baixe tudo já convertido em **MP3 / M4A / OPUS** ou **MP4** em um único toque — com a playlist criada automaticamente na sua Biblioteca offline. |
| **Reprodutor de Música & Vídeo integrado** | Player nativo com **AndroidX Media3 (ExoPlayer)**: gestos de brilho/volume, **Picture-in-Picture (PiP)**, áudio em segundo plano com tela desligada, controles na notificação e **streaming antes de baixar**. |
| **Navegador embutido inteligente** | Navegue em sites de vídeo e redes sociais dentro do próprio app com botão flutuante automático **Baixar / Stream** ou **Baixar Playlist**. |
| **Motor de +1.000 sites sempre atualizado** | Alimentado por **`yt-dlp` + `FFmpeg` + `Aria2c`** (`youtubedl-android`, inspirado no [YTDLnis](https://github.com/deniscerri/ytdlnis)), com atualização automática do motor dentro do próprio aplicativo. |

---

## Recursos em Detalhe

### 1. Zero Anúncios, Sem Rastreamento e 100% Offline-First
- **Nenhum SDK de anúncios ou telemetria**: o app se comunica apenas com os sites de mídia que você escolhe acessar/baixar e com o atualizador oficial do `yt-dlp`.
- **Qualidade liberada de verdade**: vídeos de **360p até 4K Ultra HD (2160p)** e áudios em **MP3 até 320 kbps**, **M4A (AAC)** e **OPUS**, sem marca d'água nem travas artificiais.
- **Armazenamento transparente**: arquivos salvos diretamente no `MediaStore` do Android em `Movies/YSP` e `Music/YSP`, acessíveis tanto pelo YSP quanto pela Galeria ou qualquer player do celular.

---

### 2. Download de Playlists Inteiras Convertidas de Uma Vez
Baixe álbuns, coletâneas de estudo, podcasts ou playlists inteiras do **YouTube** e **YouTube Music** sem precisar copiar link por link:

- **Detecção inteligente de links**:
  - Links diretos (`/playlist?list=...`) abrem imediatamente o **PlaylistSheet**.
  - Links híbridos (`watch?v=...&list=...`) exibem uma escolha rápida: **"Apenas este vídeo"** ou **"Baixar playlist inteira"** (ignorando mixes automáticos infinitos `RD...`).
- **Carregamento ultrarrápido**: utiliza `--flat-playlist --dump-single-json` para listar dezenas ou centenas de faixas em poucos segundos, filtrando automaticamente vídeos removidos (`[Deleted video]`) ou privados (`[Private video]`).
- **Seleção sob medida + conversão em lote**:
  - Checklist com **Selecionar tudo / Desmarcar tudo** e campo de **filtro rápido** por nome ou canal.
  - Escolha única para o lote inteiro: **Somente Áudio** (`MP3 320k`, `MP3 192k`, `MP3 128k`, `M4A`, `OPUS`) ou **Vídeo** (`1080p`, `720p`, `480p`, `360p`).
  - Conversão automática com **FFmpeg**, embutindo título, artista e capa em JPEG (`--convert-thumbnails jpg --embed-thumbnail --add-metadata`).
- **Sincronização automática com a Biblioteca**:
  - **Criar playlist na Biblioteca**: cria (ou reutiliza) automaticamente uma playlist local com o mesmo nome e adiciona cada faixa na ordem original conforme os downloads terminam.
  - **Pular duplicados**: se uma faixa já foi baixada anteriormente, o YSP pula o download repetido e apenas vincula o arquivo existente à playlist.
  - **Subpasta organizada**: salva o lote em `Music/YSP/<Nome da Playlist>` ou `Movies/YSP/<Nome da Playlist>`.
- **Fila resiliente em segundo plano**:
  - Controle de concorrência configurável (**1 · Sequencial seguro** ou **2 · Paralelo**) para não travar a CPU nem tomar limite de requisições do YouTube.
  - **Isolamento de falhas**: se um vídeo indisponível/privado falhar no meio do lote, os demais continuam baixando normalmente.
  - Opção **Baixar playlists apenas no Wi-Fi** nas Configurações e ações em lote (**Tentar falhas** / **Cancelar tudo**) na aba Downloads.

---

### 3. Reprodutor Integrado de Música e Vídeo (AndroidX Media3)
Assista, ouça offline ou faça streaming antes de decidir baixar — tudo sem sair do YSP:

- **Streaming pré-download**: toque em **Assistir agora** ou **Ouvir áudio** direto no `DownloadSheet` para conferir o conteúdo antes de ocupar espaço no celular (com botão rápido **Baixar** dentro do próprio player).
- **Player de Vídeo Full-Screen**:
  - **Gestos táteis**: deslize na metade esquerda para ajustar o **brilho** da tela e na metade direita para controlar o **volume**, com HUD visual em tempo real.
  - **Duplo toque nas laterais**: retrocede ou avança **±10 segundos** instantaneamente.
  - **Controles completos**: velocidade de reprodução (**0.5x, 0.75x, 1.0x, 1.25x, 1.5x, 2.0x**), proporção da imagem (**Fit / Zoom / Fill**), rotação para tela cheia em paisagem e **trava de tela** contra toques acidentais.
- **Modo Picture-in-Picture (PiP)**:
  - Transforme qualquer vídeo em janela flutuante com um toque ou automaticamente ao sair do app (configurável).
- **Player de Música e Vídeo em Segundo Plano (`MediaSessionService`)**:
  - Converta qualquer vídeo em **Somente Áudio** com um toque para continuar ouvindo com a tela bloqueada ou usando outros apps.
  - Controles completos na **notificação do Android**, tela de bloqueio e fones Bluetooth.
  - Interface dedicada para áudio com gradiente dinâmico extraído das cores da capa (**AndroidX Palette**), **Fila de Reprodução**, modo **Aleatório** e **Repetir (Lista / Faixa)**.
- **Mini-Player persistente**: barra discreta fixa acima da navegação inferior em todas as abas, com linha de progresso, play/pause e expansão com um toque.

---

### 4. Navegador Embutido, Busca Integrada e Compartilhamento
Três formas rápidas de encontrar qualquer mídia:

1. **Busca integrada na aba Início**: pesquise diretamente no YouTube (`ytsearch`) sem precisar de conta Google ou chave de API, com histórico de buscas e detecção automática de links copiados na área de transferência.
2. **Navegador embutido (`WebView`)**:
   - Atalhos rápidos para **YouTube**, **YouTube Music**, **Instagram**, **TikTok**, **SoundCloud** e **Vimeo**, além de barra de endereço/busca livre.
   - Detecção inteligente de páginas de vídeo, playlists e streams diretos (`.mp4`, `.m3u8`, `.mp3`), destacando automaticamente o botão flutuante **Baixar / Stream** ou **Baixar Playlist**.
3. **Menu Compartilhar do Android (`ACTION_SEND`)**: em qualquer app (YouTube, Instagram, TikTok, X, Reddit, navegador), toque em **Compartilhar → Baixar ou Reproduzir no YSP** para abrir o seletor instantaneamente.

---

### 5. Biblioteca Organizada & Histórico com Retomada
- **Vídeos**: lista dedicada com thumbnail, duração, formato, tamanho, opção de ouvir em segundo plano, adicionar a playlists ou excluir o arquivo.
- **Áudios**: todas as músicas e podcasts baixados prontos para reprodução contínua offline.
- **Playlists**: crie, gerencie e reproduza playlists manuais ou geradas automaticamente pelo downloader de playlists.
- **Histórico**: salva automaticamente a posição exata da reprodução para você continuar vídeos longos e podcasts exatamente de onde parou.

---

### 6. Motor `yt-dlp` + `FFmpeg` + `Aria2c` Sempre Atualizado
- **Auto-atualização inteligente**: o app detecta versões antigas do `yt-dlp` na inicialização e atualiza automaticamente em segundo plano; também permite atualização manual pelos canais **Estável** ou **Nightly** nas Configurações.
- **Recuperação automática de falhas**: se o embutimento de capa falhar em algum site ou container específico, o `DownloadWorker` repete automaticamente sem capa para garantir que você receba o arquivo; se detectar bloqueio de extrator desatualizado, atualiza o motor e tenta novamente.
- **Aceleração multi-conexão (`Aria2c`)**: opção ativável nas Configurações para downloads paralelos em até 8 conexões.

---

## Interface e Navegação

Tema escuro **Obsidian Cinema** desenhado especificamente para consumo de mídia, com opção de ativar cores dinâmicas **Material You** no Android 12+:

- **Paleta base**: Canvas `#0C0C0F` · Superfícies `#15151A` / `#1F1F27` · Acento Primário/Vídeo `#FF3B5C` (Crimson Coral) · Acento Áudio `#FFB020` (Amber Gold) · Concluído `#22C55E` (Mint Emerald).
- **4 abas principais**: `Início` · `Navegador` · `Downloads` · `Biblioteca` + acesso rápido às `Configurações`.

---

## Arquitetura Técnica

```mermaid
flowchart TD
    UI["Jetpack Compose UI (Material 3)\nInício · Navegador · Downloads · Biblioteca · Player · Configurações"]
    VM["ViewModels (Hilt + StateFlow / SharedFlow)"]
    DL["DownloadRepository + DownloadWorker (WorkManager + ForegroundService)"]
    ENG["YoutubeDLEngine\nyt-dlp + FFmpeg + Aria2c (youtubedl-android 0.18.1)"]
    PLY["PlaybackService (Media3 MediaSessionService) + PlayerController"]
    DB["Room Database v2 + DataStore + MediaStore\nDownloads · Media · Playlists · Histórico · Preferências"]

    UI --> VM
    VM --> DL
    VM --> ENG
    VM --> PLY
    VM --> DB
    DL --> ENG
    DL --> DB
    PLY --> DB
```

### Estrutura de Pacotes (`app/src/main/java/com/ysp/player/`)
```text
com.ysp.player/
├── MainActivity.kt               # Edge-to-edge, ACTION_SEND, permissões e ciclo de vida PiP
├── YspApplication.kt             # HiltWorkerFactory, canais de notificação e pré-init/auto-update yt-dlp
├── YspApp.kt                     # Shell de navegação, Mini-Player, Player Overlay e DownloadSheet global
├── core/
│   ├── database/                 # Room v2 (MIGRATION_1_2): Entities, DAOs, DatabaseModule
│   ├── datastore/                # Preferências persistentes (qualidade, Wi-Fi, concorrência, PiP, Material You)
│   ├── designsystem/             # Tema Obsidian Cinema + Material You dinâmico
│   ├── download/                 # DownloadWorker, DownloadRepository (lanes de playlist) e MediaStorageHelper
│   ├── engine/                   # YoutubeDLEngine, UrlDetector (vídeo/playlist/híbrido) e FormatMapper
│   ├── model/                    # Modelos de domínio (FormatOption, ExtractedPlaylistInfo, PlayableItem...)
│   ├── player/                   # PlaybackService (Media3) e PlayerController (fila + histórico)
│   └── util/                     # FormatUtils (duração, tamanho, views, sanitização de nomes)
└── feature/
    ├── home/                     # Busca ytsearch, colar link, banner de área de transferência e atalhos
    ├── browser/                  # Navegador WebView embutido com detecção de mídia e FAB contextual
    ├── downloadsheet/            # BottomSheet unificado: Vídeo, Áudio, Streaming, Escolha Híbrida e PlaylistSheet
    ├── downloads/                # Fila ativa, ações em lote, detalhes de erro e concluídos
    ├── library/                  # Abas Vídeos, Áudios, Playlists e Histórico com retomada
    ├── player/                   # FullPlayerScreen (Vídeo com gestos/PiP + Áudio com Palette) e MiniPlayerBar
    └── settings/                 # Atualizador yt-dlp, qualidade padrão, playlists Wi-Fi, Aria2c e cache
```

---

## Permissões Utilizadas

| Permissão | Finalidade |
|---|---|
| `INTERNET` / `ACCESS_NETWORK_STATE` | Busca, navegação, extração de links, streaming, downloads e detecção de Wi-Fi. |
| `FOREGROUND_SERVICE` (`dataSync` / `mediaPlayback`) | Manter downloads e reprodução em segundo plano estáveis mesmo com o app minimizado. |
| `POST_NOTIFICATIONS` | Exibir progresso/ETA dos downloads e controles de mídia na barra de notificações (Android 13+). |
| `WAKE_LOCK` | Evitar interrupções de rede durante downloads longos e streaming em segundo plano. |
| `READ_MEDIA_VIDEO` / `READ_MEDIA_AUDIO` *(ou `READ/WRITE_EXTERNAL_STORAGE` até Android 12)* | Salvar e organizar arquivos baixados em `Movies/YSP` e `Music/YSP` via `MediaStore`. |

---

## Requisitos e Como Compilar

### Pré-requisitos
- **JDK 17**
- **Android SDK** com `compileSdk = 35` (`minSdk = 26` / Android 8.0+)
- **Gradle 8.13** *(já incluso via Wrapper `./gradlew`)*

### Comandos (a partir da raiz do repositório)

```bash
# Rodar os testes unitários (UrlDetector, FormatMapper, FormatUtils e extração de erros)
./gradlew testDebugUnitTest

# Compilar o APK Debug (universal: arm64-v8a, armeabi-v7a e x86_64)
./gradlew assembleDebug
```

No Windows (PowerShell):
```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

O APK gerado fica disponível em:
`app/build/outputs/apk/debug/app-debug.apk`

> **Nota técnica sobre o empacotamento:** `packaging.jniLibs.useLegacyPackaging = true` em `app/build.gradle.kts` é obrigatório para que os binários nativos embutidos pelo `youtubedl-android` (`libpython.so`, `libffmpeg.so`, `libaria2c.so` e `libqjs.so`) possam ser executados no Android.

---

## Créditos e Referências
- Inspirado na arquitetura de motor do **[deniscerri/ytdlnis](https://github.com/deniscerri/ytdlnis)**.
- Motor nativo Android via **[junkfood02/youtubedl-android](https://github.com/junkfood02/youtubedl-android)** (`yt-dlp`, `FFmpeg`, `Aria2c`, `QuickJS`).
- Reprodução de mídia construída com **[AndroidX Media3](https://developer.android.com/media/media3)**.
