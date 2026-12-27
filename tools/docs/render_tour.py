"""Render a silent landing-page tour from Compose test frames and public captures."""

from pathlib import Path
import subprocess

import cairosvg
import imageio_ffmpeg

from render_readme import ASSETS, ROOT, grain_pattern, lettering

WORK = ROOT / "build/website-tour"
FRAMES = WORK / "chat-motion"
SCREENS = ASSETS / "screenshots"
FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()
DISPLAY = "bricolage_grotesque_700.ttf"
BODY = "dm_sans_400.ttf"
CREAM = "#faf7ef"
CORAL = "#ff805e"


def run(*args):
    subprocess.run([FFMPEG, "-loglevel", "error", "-y", *map(str, args)], check=True)


def stage(number, heading, copy):
    """Use the site's vector horizon and the same local font outlines as the README."""
    art = (ROOT / "website/art/horizon.svg").read_text()
    ribbon = art.split(">", 1)[1].split("</svg>")[0]
    pal = (ASSETS / "pal.svg").read_text().split(">", 1)[1].split("</svg>")[0]
    svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="720">
      <defs>
        {grain_pattern()}
        <radialGradient id="sky" cx="75%" cy="60%" r="62%">
          <stop stop-color="#604334"/><stop offset=".58" stop-color="#30342b"/>
          <stop offset="1" stop-color="#191a18"/>
        </radialGradient>
      </defs>
      <rect width="1280" height="720" fill="url(#sky)"/>
      <g transform="scale(.8)" fill="none">{ribbon}</g>
      <rect width="1280" height="720" fill="url(#grain)"/>
      <g transform="translate(74 65) scale(.46)" fill="none">{pal}</g>
      {lettering("CaraML", DISPLAY, 33, 100, CREAM, left=130, spacing=-1)}
      {lettering(heading[0], DISPLAY, 82, 277, CREAM, left=78, spacing=-3)}
      {lettering(heading[1], DISPLAY, 82, 362, CORAL, left=78, spacing=-3)}
      {lettering(copy[0], BODY, 28, 436, CREAM, left=80)}
      {lettering(copy[1], BODY, 28, 475, CREAM, left=80)}
      <circle cx="748" cy="167" r="5" fill="#c4d2a2"/>
      <path d="M710 106q1 22 17 23-16 1-17 23-1-22-17-23 16-1 17-23" fill="{CREAM}"/>
      <rect x="791" y="39" width="330" height="642" rx="49" fill="#0f0f0e" stroke="#aaa99c" stroke-width="3"/>
    </svg>'''
    path = WORK / f"stage-{number}.png"
    cairosvg.svg2png(bytestring=svg.encode(), write_to=str(path))
    return path


def scene(number, duration, heading, copy, captures):
    background = stage(number, heading, copy)
    sources = ["-loop", 1, "-framerate", 30, "-i", background,
               "-loop", 1, "-framerate", 30, "-i", WORK / "mask.png"]
    fit = ("scale=312:616:force_original_aspect_ratio=decrease,"
           "pad=312:616:(ow-iw)/2:(oh-ih)/2:color=0x1c1c1b,setsar=1,fps=30")
    filters = []
    if captures:
        # Normalize the different phone aspect ratios before joining the scenes.
        offset = 0
        for i, (name, seconds) in enumerate(captures):
            sources.extend(["-loop", 1, "-framerate", 30, "-t", seconds + .24,
                            "-i", SCREENS / (name + ".png")])
            filters.append(f"[{i + 2}:v]{fit},format=yuv444p[shot{i}]")
            if i:
                filters.append(f"[{screen}][shot{i}]xfade=duration=0.24:offset={offset}[joined{i}]")
                screen = f"joined{i}"
            else:
                screen = "shot0"
            offset += seconds
    else:
        sources.extend(["-framerate", 20, "-i", FRAMES / "frame-%03d.png"])
        filters.append(f"[2:v]{fit},tpad=stop_mode=clone:stop_duration=3[chat]")
        screen = "chat"
    filters.extend([f"[{screen}]format=rgba[screen]", "[1:v]format=gray[mask]",
                    "[screen][mask]alphamerge[rounded]",
                    "[0:v][rounded]overlay=800:52:shortest=1,format=yuv420p"])
    output = WORK / f"scene-{number}.mp4"
    run(*sources, "-filter_complex", ";".join(filters), "-t", duration,
        "-an", "-c:v", "libx264", "-crf", 16, output)
    return output


def main():
    if not (FRAMES / "frame-143.png").is_file():
        raise SystemExit("Capture chat-motion first. See docs/maintaining-docs.md.")
    mask = b'''<svg xmlns="http://www.w3.org/2000/svg" width="312" height="616">
      <rect width="312" height="616" fill="black"/>
      <rect width="312" height="616" rx="40" fill="white"/></svg>'''
    cairosvg.svg2png(bytestring=mask, write_to=str(WORK / "mask.png"))
    chat = scene(1, 8.4, ("Chat on", "your device."),
                 ("Ask for a tiny story and watch", "the reply appear as you read."), [])
    image = scene(2, 5.4, ("Turn words", "into images."),
                  ("Describe a scene and see a preview", "as your image takes shape."),
                  [("starter-images", 1.4), ("chat-image-projection", 1.6), ("chat-image-result", 2.4)])
    history = scene(3, 6, ("Follow the", "conversation."),
                    ("Search saved chats or pick a topic", "to find a related idea."),
                    [("all-chats", 2), ("graph-phone", 2), ("graph-branch", 2)])
    movie = ASSETS / "caraml-tour.mp4"
    run("-i", chat, "-i", image, "-i", history, "-filter_complex",
        "[0:v][1:v]xfade=transition=fade:duration=0.4:offset=8[first];"
        "[first][2:v]xfade=transition=fade:duration=0.4:offset=13,format=yuv420p",
        "-c:v", "libx264", "-crf", 19, "-an", "-movflags", "+faststart", movie)
    run("-ss", "0.8", "-i", movie, "-frames:v", 1, "-vf", "crop=1280:672,scale=1200:630",
        "-q:v", 2, ASSETS / "tour-preview.jpg")


if __name__ == "__main__":
    main()
