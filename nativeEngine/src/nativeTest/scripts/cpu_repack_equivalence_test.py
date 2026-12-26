#!/usr/bin/env python3
"""Compare the patched CPU repacker byte-for-byte with the pinned implementation.

Applies patch 0007 to a build-owned copy. The standalone CMake project uses the
upstream layout declarations without building the full engine or editing the pin.
"""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[4]


def extract(source, name):
    pattern = r"(?:template <[^\n]+>\n)?static [^\n]+\b" + re.escape(name) + r"\([^\n]+\) \{"
    matches = list(re.finditer(pattern, source))
    if len(matches) != 1:
        raise RuntimeError(f"Expected one function {name}, found {len(matches)}")
    start = matches[0].start()
    cursor = matches[0].end()
    depth = 1
    while depth:
        if cursor >= len(source):
            raise RuntimeError(f"Unterminated function {name}")
        depth += (source[cursor] == "{") - (source[cursor] == "}")
        cursor += 1
    return source[start:cursor]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--compiler", default="c++")
    parser.add_argument("--git", default="git")
    parser.add_argument("--sanitize", action="store_true")
    parser.add_argument("--keep-generated", type=Path)
    args = parser.parse_args()
    pinned = ROOT / "libraries/llama.cpp"
    relative = Path("ggml/src/ggml-cpu/repack.cpp")
    patch = ROOT / "libraries/patches/llama.cpp/0007-cpu-repack-constant-interleave.patch"
    harness = ROOT / "nativeEngine/src/nativeTest/cpp/cpu_repack_equivalence_test.cpp"
    original = (pinned / relative).read_text()
    build = ROOT / "nativeEngine/build/cpu-repack" / ("sanitize" if args.sanitize else "release")
    source = build / "source"
    target = source / relative
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(original)
    subprocess.run([args.git, "apply", "--directory", source.relative_to(ROOT).as_posix(), str(patch)],
                   cwd=ROOT, check=True)
    candidate = target.read_text()
    if candidate == original:
        raise RuntimeError("CPU repack patch did not change the reference source")
    names = ["make_block_q4_Kx8", "make_block_q6_Kx8", "repack_q4_K_to_q4_K_8_bl", "repack_q6_K_to_q6_K_8_bl"]
    translation = '''#include "repack.h"
#include <cassert>
#include <cstring>
#undef GGML_ASSERT
#define GGML_ASSERT(expression) assert(expression)
extern "C" int64_t ggml_nrows(const ggml_tensor * tensor) {
    return tensor->ne[1] * tensor->ne[2] * tensor->ne[3];
}
'''
    for namespace, source in (("reference", original), ("candidate", candidate)):
        translation += f"namespace {namespace} {{\n" + "\n".join(extract(source, name) for name in names) + "\n}\n"
    translation += harness.read_text()
    generated = build / "equivalence.cpp"
    generated.write_text(translation)
    if args.keep_generated:
        args.keep_generated.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(generated, args.keep_generated)
    cmake = os.environ.get("CMAKE_PATH") or "cmake"
    ctest = os.environ.get("CTEST_PATH") or "ctest"
    subprocess.run([cmake, "-S", str(harness.parent), "-B", str(build),
                    "-DCMAKE_BUILD_TYPE=Release", f"-DCMAKE_CXX_COMPILER={shutil.which(args.compiler) or args.compiler}",
                    f"-DGGML_SOURCE={pinned / 'ggml'}",
                    f"-DCARAML_REPACK_SANITIZE={'ON' if args.sanitize else 'OFF'}"], check=True)
    subprocess.run([cmake, "--build", str(build), "--config", "Release"], check=True)
    subprocess.run([ctest, "--test-dir", str(build), "-C", "Release", "--no-tests=error", "--verbose"], check=True)


if __name__ == "__main__":
    main()
