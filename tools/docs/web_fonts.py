"""Serve the app's typefaces and licenses without a second copy in Git."""

from pathlib import Path

from mkdocs.structure.files import File


RESOURCES = Path(__file__).resolve().parents[2] / "app/composeApp/src/commonMain/composeResources"


def on_files(files, *, config):
    for family, weights in (("bricolage_grotesque", (700,)), ("dm_sans", (400, 600))):
        sources = [RESOURCES / "font" / f"{family}_{weight}.ttf" for weight in weights]
        sources.append(RESOURCES / "files/fonts" / f"{family}_OFL.txt")
        for source in sources:
            files.append(File.generated(config, f"assets/fonts/{source.name}", abs_src_path=str(source)))
