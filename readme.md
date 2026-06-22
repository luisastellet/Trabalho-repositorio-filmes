Catálogo RTSP/RTP com seleção dinâmica de filmes e conversor de filmes MP4→MJPEG.

**Como rodar:**
```
Compilar: javac *.java
Terminal 1: java Server 1025
Terminal 2: java Client localhost 1025
```

O cliente abre um select para seleção do filme.

**Converter MP4 para MJPEG:**
```
python3 prepare_mjpeg.py filme.mp4
python3 prepare_mjpeg.py filme.mp4 --width 380 --height 280 --quality 10 --start-seconds 1800 --duration-seconds 50
```

**Parâmetros disponíveis:**
- `--fps 10` — Frames por segundo (padrão 10)
- `--width 320 --height 240` — Resolução (380×280)
- `--quality 7` — Compressão JPEG (12, maior = mais comprimido)
- `--start-seconds N` — Pular primeiros N segundos do filme
- `--duration-seconds N` — Converter apenas N segundos
- `--max-frame-bytes 15000` — Limite por frame (padrão 15000)

**Restrições técnicas:**
- VIDEO_LENGTH = 500 frames @ 10 fps = 50 segundos máximos de playback
- Cada frame ≤ 15000 bytes.
- FRAME_PERIOD = 100ms 