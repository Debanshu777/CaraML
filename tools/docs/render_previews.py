"""Encode reviewed app captures for the landing page. Raw recordings stay local."""

import argparse
from pathlib import Path
import subprocess

import imageio_ffmpeg
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "docs/assets"
OUT = ASSETS / "previews"


def encode(*args):
    subprocess.run([imageio_ffmpeg.get_ffmpeg_exe(), "-v", "error", "-y", *map(str, args)], check=True)


def clip(name, *args):
    encode(*args, "-an", "-map_metadata", "-1", "-c:v", "libx264", "-preset", "slow",
           "-crf", "21", "-pix_fmt", "yuv420p", "-movflags", "+faststart", OUT / f"{name}.mp4")


def chat(source):
    # Pixel 9 portrait, 1080 × 2424. Remove system bars before publishing.
    # Slow down the short reply and keep at most eight frames between seek points.
    crop = "crop=1080:2200:0:164,scale=364:740:flags=lanczos,setsar=1,pad=376:740:6:0,fillborders=left=6:right=6:mode=smear"
    clip("reply", "-ss", "0.26", "-t", "2.36", "-i", source, "-vf", crop + ",setpts=2*(PTS-STARTPTS),fps=20,hqdn3d=3:2:4:3",
         "-g", "8", "-bf", "0")
    encode("-sseof", "-0.1", "-i", OUT / "reply.mp4", "-frames:v", "1", ASSETS / "screenshots/chat-moon.png")


def lighthouse(source):
    clip("lighthouse", "-i", source, "-t", "4.9", "-vf", "fps=12")
    # An optional small GIF for sharing. The site uses the controllable video.
    encode("-i", OUT / "lighthouse.mp4", "-vf",
           "fps=4,scale=180:-2:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle",
           "-loop", "-1", OUT / "lighthouse.gif")


def graph(folder):
    for topic in ("botany", "space", "ocean", "cinema"):
        frames = folder / topic
        clip(topic, "-framerate", "20", "-i", frames / "%d.png", "-frames:v", "58")
        with Image.open(frames / "57.png") as poster:
            poster.save(OUT / f"{topic}.webp", quality=88, method=6)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--chat", type=Path, help="Pixel screen recording with Send at one second")
    parser.add_argument("--image", type=Path, help="390 × 756 Compose lighthouse recording")
    parser.add_argument("--graph", type=Path, help="graph-motion directory from KnowledgeGraphUiTest")
    options = parser.parse_args()
    if not any(vars(options).values()):
        parser.error("Select at least one of --chat, --image or --graph")
    OUT.mkdir(exist_ok=True)
    if options.chat:
        chat(options.chat)
    if options.image:
        lighthouse(options.image)
    if options.graph:
        graph(options.graph)
