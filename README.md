# Meu Podcast (Android)

App de podcast em Kotlin + Jetpack Compose + Media3.

## Recursos
- Busca de podcasts (API pública do iTunes, sem chave)
- Inscrições e biblioteca de podcasts inscritos
- Página do podcast com lista de episódios (lê o feed RSS)
- Página do episódio: capa, título, data de publicação, descrição, reproduzir e baixar/remover download
- Player com seek, voltar 10s, avançar 30s e velocidade 0.5x–3x (a velocidade fica salva)
- Retoma o episódio de onde parou
- Notificação de mídia + tela de bloqueio
- Fones com ou sem fio: play/pause, próxima/anterior (= avançar 30s / voltar 10s), avançar/retroceder; pausa ao desconectar o fone

## Gerar o APK

### Opção A — GitHub (sem instalar nada)
1. Crie um repositório no GitHub e envie esta pasta (arrastar os arquivos no site funciona).
2. Aba **Actions** → "Build APK" (roda sozinho a cada push, ou clique em *Run workflow*).
3. Ao terminar, baixe o artefato **MeuPodcast-apk** → `app-debug.apk`.

### Opção B — Android Studio
1. Abra esta pasta no Android Studio (Ladybug ou mais novo).
2. Aguarde o sync do Gradle → **Build > Build APK(s)**.
3. O arquivo fica em `app/build/outputs/apk/debug/app-debug.apk`.

### Opção C — Linha de comando
Com JDK 17 e Android SDK (API 34) instalados: `gradle assembleDebug`.

## Instalar no celular
Copie o APK, abra-o e permita "instalar apps de fontes desconhecidas" quando o Android pedir.
