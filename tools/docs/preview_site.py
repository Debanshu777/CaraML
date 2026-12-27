"""Serve the production Pages artifact under its repository path on loopback."""

from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import argparse

SITE = Path(__file__).resolve().parents[2] / "build/site"


class PagesHandler(SimpleHTTPRequestHandler):
    def send_head(self):
        if self.path in {"/", "/CaraML"}:
            self.send_response(302)
            self.send_header("Location", "/CaraML/")
            self.end_headers()
            return None
        if not self.path.startswith("/CaraML/"):
            self.send_error(404)
            return None
        self.path = self.path.removeprefix("/CaraML")
        return super().send_head()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=8765)
    args = parser.parse_args()
    if not (SITE / "landing/home.js").is_file():
        parser.error("Build the Next.js export and run the strict MkDocs build first.")
    handler = partial(PagesHandler, directory=str(SITE))
    with ThreadingHTTPServer(("127.0.0.1", args.port), handler) as server:
        print(f"Preview at http://127.0.0.1:{args.port}/CaraML/", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
