"""Publish only the static Next homepage and its browser assets alongside the guides."""

from pathlib import Path
import shutil


EXPORT = Path(__file__).resolve().parents[2] / "website/out"


def on_post_build(*, config):
    # Guide authors can still use MkDocs by itself before installing Node.
    # The release checker requires the complete export in the combined site.
    if not (EXPORT / "index.html").is_file():
        return
    site = Path(config.site_dir)
    shutil.copyfile(EXPORT / "index.html", site / "index.html")
    shutil.copytree(EXPORT / "landing", site / "landing", dirs_exist_ok=True)
    (site / ".nojekyll").touch()
