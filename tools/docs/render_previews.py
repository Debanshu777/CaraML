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


def clip(name, *args, crf=21):
    encode(*args, "-an", "-map_metadata", "-1", "-c:v", "libx264", "-preset", "slow",
           "-crf", str(crf), "-pix_fmt", "yuv420p", "-movflags", "+faststart", OUT / f"{name}.mp4")


# Crop out the system bars and keep the Pixel's aspect ratio inside the phone.
# Match the web stills' sRGB transfer curve while retaining the BT.709 matrix.
PIXEL = ("crop=1080:2200:0:164,scale=364:740:flags=lanczos,setsar=1,"
         "pad=376:740:6:0,fillborders=left=6:right=6:mode=smear,setparams=color_trc=iec61966-2-1")


def phone(intro, reply, downloads, private):
    # Join the two takes while the same prompt is in the composer, before Send.
    # Derive both stills from the encoded stream so the palette and crop match.
    clip("reply", "-t", "3.54", "-i", intro, "-ss", "0.65", "-t", "1.88", "-i", reply,
         "-filter_complex", "[0:v]setpts=PTS-STARTPTS[a];[1:v]setpts=PTS-STARTPTS[b];"
         "[a][b]concat=n=2:v=1:a=0," + PIXEL + ",fps=14,hqdn3d=3:2:4:3",
         "-g", "14", "-bf", "0", crf=28)
    for position, name in [(("-ss", "0"), "pixel-welcome"), (("-sseof", "-0.1"), "chat-moon")]:
        encode(*position, "-i", OUT / "reply.mp4", "-frames:v", "1", ASSETS / f"screenshots/{name}.png")
    for name, source, duration in [("downloads", downloads, "5.2"), ("incognito", private, "2.54")]:
        clip(name, "-t", duration, "-i", source, "-vf", PIXEL + ",fps=15,hqdn3d=3:2:4:3")
        encode("-i", OUT / f"{name}.mp4", "-frames:v", "1", "-quality", "86", OUT / f"{name}.webp")
        encode("-sseof", "-0.12", "-i", OUT / f"{name}.mp4", "-frames:v", "1",
               "-quality", "86", OUT / f"{name}-end.webp")


def lighthouse(source):
    clip("lighthouse", "-i", source, "-t", "4.9", "-vf", "fps=12")
    # An optional small GIF for sharing. The site uses the controllable video.
    encode("-i", OUT / "lighthouse.mp4", "-vf",
           "fps=4,scale=180:-2:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle",
           "-loop", "-1", OUT / "lighthouse.gif")


def graph(folder):
    with Image.open(folder / "botany/0.png") as poster:
        poster.save(OUT / "overview.webp", quality=86, method=6)
    for topic in ("botany", "space", "ocean", "cinema"):
        frames = folder / topic
        clip(topic, "-framerate", "20", "-i", frames / "%d.png", "-frames:v", "98",
             "-vf", "tpad=start_duration=1:start_mode=clone:stop_duration=1:stop_mode=clone")
        with Image.open(frames / "57.png") as poster:
            poster.save(OUT / f"{topic}.webp", quality=88, method=6)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--phone", nargs=4, type=Path, metavar=("INTRO", "REPLY", "DOWNLOADS", "INCOGNITO"),
                        help="Reviewed Pixel recordings, with the sample prompt in both chat takes")
    parser.add_argument("--image", type=Path, help="390 × 756 Compose lighthouse recording")
    parser.add_argument("--graph", type=Path, help="graph-motion directory from KnowledgeGraphUiTest")
    options = parser.parse_args()
    if not any(vars(options).values()):
        parser.error("Select at least one of --phone, --image or --graph")
    OUT.mkdir(exist_ok=True)
    if options.phone:
        phone(*options.phone)
    if options.image:
        lighthouse(options.image)
    if options.graph:
        graph(options.graph)
