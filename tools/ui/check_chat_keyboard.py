"""Check an `android` CLI JSON layout capture with the native keyboard open.

This checks window-space bounds, which JVM Compose fixtures cannot observe.
Capture only after the keyboard animation settles; inspect the screenshot too.
"""

import argparse
import json
import re
from pathlib import Path


def bounds(node):
    values = tuple(map(int, re.findall(r"-?\d+", node["bounds"])))
    if len(values) != 4:
        raise ValueError(f"Invalid bounds: {node['bounds']}")
    return values


def descendants(node):
    yield node
    for key in ("content", "children"):
        for child in node.get(key, []):
            yield from descendants(child)


def check_layout(windows):
    keyboard = next((w for w in windows if w.get("type") == "INPUT_METHOD"), None)
    app = next((w for w in windows if w.get("type") == "APPLICATION" and w.get("active")), None)
    if keyboard is None or app is None:
        return ["Capture must contain an active application and an open native keyboard"]
    keyboard_top = bounds(keyboard)[1]
    app_left, app_top, app_right, app_bottom = bounds(app)
    status_bottom = max((bounds(w)[3] for w in windows
                         if w.get("type") == "SYSTEM" and bounds(w)[1] == 0), default=0)
    nodes = {n.get("resource-id", "").split("/")[-1]: n for n in descendants(app)}
    errors = []
    required = ("chat-composer", "chat-model-picker", "chat-send")
    optional = ("chat-dictate",) if "chat-dictate" in nodes else ()
    for tag in required + optional:
        if tag not in nodes:
            errors.append(f"{tag} is missing from the visible native layout")
            continue
        left, top, right, bottom = bounds(nodes[tag])
        if not (app_left <= left < right <= app_right
                and max(app_top, status_bottom) <= top < bottom <= min(app_bottom, keyboard_top)):
            errors.append(f"{tag} {nodes[tag]['bounds']} must be between status bar "
                          f"({status_bottom}) and keyboard ({keyboard_top})")
    if "chat-message-list" in nodes:
        # FrostedPageScaffold intentionally fills behind the fixed header; list
        # content padding reserves its chrome. The native scroll-container bounds
        # therefore start at the app edge, unlike visible composer controls.
        left, top, right, bottom = bounds(nodes["chat-message-list"])
        if not (app_left <= left < right <= app_right
                and app_top <= top < bottom <= min(app_bottom, keyboard_top)):
            errors.append("Conversation viewport was moved outside the native app window above the keyboard")
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("layout", type=Path)
    args = parser.parse_args()
    errors = check_layout(json.loads(args.layout.read_text()))
    for error in errors:
        print(error)
    if errors:
        return 1
    print("Native chat composer is within the status bar and keyboard bounds.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
