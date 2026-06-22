#!/usr/bin/env python3
import argparse
import glob
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path


def run_ffmpeg(
    input_path: Path,
    frames_dir: Path,
    fps: int,
    width: int,
    height: int,
    quality: int,
    start_seconds: float | None,
    duration_seconds: float | None,
) -> None:
    output_pattern = str(frames_dir / "frame_%06d.jpg")
    vf = (
        f"fps={fps},"
        f"scale={width}:{height}:force_original_aspect_ratio=decrease,"
        f"pad={width}:{height}:(ow-iw)/2:(oh-ih)/2"
    )

    cmd = ["ffmpeg", "-y"]

    if start_seconds is not None:
        cmd.extend(["-ss", str(start_seconds)])

    cmd.extend(["-i", str(input_path)])

    if duration_seconds is not None:
        cmd.extend(["-t", str(duration_seconds)])

    cmd.extend([
        "-vf",
        vf,
        "-q:v",
        str(quality),
        output_pattern,
    ])

    completed = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if completed.returncode != 0:
        raise RuntimeError(
            "Falha no ffmpeg ao converter o video.\n"
            f"Comando: {' '.join(cmd)}\n"
            f"Saida de erro:\n{completed.stderr}"
        )


def pack_frames_to_mjpeg(frames_dir: Path, output_file: Path, max_frame_bytes: int) -> int:
    frame_paths = sorted(glob.glob(str(frames_dir / "frame_*.jpg")))
    if not frame_paths:
        raise RuntimeError("Nenhum frame JPG foi gerado. Verifique o arquivo de entrada.")

    with output_file.open("wb") as out:
        for frame_path in frame_paths:
            data = Path(frame_path).read_bytes()
            size = len(data)
            if size > max_frame_bytes:
                raise RuntimeError(
                    "Frame acima do limite suportado pelo servidor.\n"
                    f"Arquivo: {frame_path}\n"
                    f"Tamanho: {size} bytes\n"
                    f"Limite: {max_frame_bytes} bytes\n"
                    "Dica: reduza resolucao (ex.: --width 320 --height 240) ou aumente compressao (ex.: --quality 10)."
                )
            out.write(f"{size:05d}".encode("ascii"))
            out.write(data)

    return len(frame_paths)


def convert_one(
    input_path: Path,
    output_dir: Path,
    fps: int,
    width: int,
    height: int,
    quality: int,
    max_frame_bytes: int,
    start_seconds: float | None,
    duration_seconds: float | None,
) -> Path:
    if not input_path.exists() or not input_path.is_file():
        raise FileNotFoundError(f"Arquivo nao encontrado: {input_path}")

    output_dir.mkdir(parents=True, exist_ok=True)
    output_file = output_dir / f"{input_path.stem}.mjpeg"

    temp_dir = Path(tempfile.mkdtemp(prefix="mjpeg_frames_"))
    try:
        run_ffmpeg(input_path, temp_dir, fps, width, height, quality, start_seconds, duration_seconds)
        frame_count = pack_frames_to_mjpeg(temp_dir, output_file, max_frame_bytes)
        print(f"OK: {input_path.name} -> {output_file.name} ({frame_count} frames)")
    finally:
        shutil.rmtree(temp_dir, ignore_errors=True)

    return output_file


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Converte MP4 (ou outros formatos suportados pelo ffmpeg) para .mjpeg compativel com este projeto."
    )
    parser.add_argument("inputs", nargs="+", help="Arquivos de entrada, ex.: video1.mp4 video2.mp4")
    parser.add_argument("--output-dir", default=".", help="Diretorio de saida para os .mjpeg (padrao: diretorio atual)")
    parser.add_argument("--fps", type=int, default=10, help="FPS de saida (padrao: 10)")
    parser.add_argument("--width", type=int, default=320, help="Largura alvo (padrao: 320)")
    parser.add_argument("--height", type=int, default=240, help="Altura alvo (padrao: 240)")
    parser.add_argument("--quality", type=int, default=7, help="Qualidade JPEG do ffmpeg (menor = melhor qualidade/maior tamanho, padrao: 7)")
    parser.add_argument("--max-frame-bytes", type=int, default=15000, help="Limite maximo por frame em bytes (padrao: 15000)")
    parser.add_argument(
        "--start-seconds",
        type=float,
        default=None,
        help="Segundo inicial para recortar o video antes da conversao (ex.: 60 para comecar em 01:00)",
    )
    parser.add_argument(
        "--duration-seconds",
        type=float,
        default=None,
        help="Duracao em segundos do trecho a converter (ex.: 50)",
    )
    return parser.parse_args()


def main() -> int:
    args = parse_args()

    try:
        subprocess.run(["ffmpeg", "-version"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=True)
    except Exception:
        print("Erro: ffmpeg nao encontrado no PATH. Instale o ffmpeg primeiro.", file=sys.stderr)
        return 1

    output_dir = Path(args.output_dir)
    failures = 0

    for input_str in args.inputs:
        try:
            convert_one(
                input_path=Path(input_str),
                output_dir=output_dir,
                fps=args.fps,
                width=args.width,
                height=args.height,
                quality=args.quality,
                max_frame_bytes=args.max_frame_bytes,
                start_seconds=args.start_seconds,
                duration_seconds=args.duration_seconds,
            )
        except Exception as exc:
            failures += 1
            print(f"ERRO: {input_str}\n{exc}\n", file=sys.stderr)

    if failures > 0:
        print(f"Concluido com {failures} falha(s).", file=sys.stderr)
        return 1

    print("Concluido sem falhas.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
