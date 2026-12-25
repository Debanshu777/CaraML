#!/usr/bin/env python3
"""Compare the Android Q4_0 packers against the pinned KleidiAI implementation.

Run after an arm64 Android native build, or pass --kleidiai pointing to the
unmodified KleidiAI source tree. No model or Android device is required.
"""
import argparse
from pathlib import Path
import shutil
import subprocess
import tempfile

from cpu_repack_equivalence_test import ROOT, extract

KAI_PACK = Path("kai/ukernels/matmul/pack/kai_rhs_pack_nxk_qsi4c32pscalef16_qsu4c32s16s0.c")
CPU = Path("ggml/src/ggml-cpu")


def candidate_sources(temp):
    base = ROOT / "libraries/llama.cpp"
    for relative in (CPU / "repack.cpp", CPU / "kleidiai/kernels.cpp"):
        (temp / relative).parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(base / relative, temp / relative)
    for name in ("0007-cpu-repack-constant-interleave.patch", "0010-android-specialize-q4-repack.patch"):
        patch = ROOT / "libraries/patches/llama.cpp" / name
        subprocess.run(["git", "apply", str(patch)], cwd=temp, check=True)

    # Only the portable packing loops and their dispatch need to run on the host.
    kai = (temp / CPU / "kleidiai/kernels.cpp").read_text()
    start = kai.rindex("#ifdef __ANDROID__", 0, kai.index("static void pack_q4_0_neon("))
    end = kai.index("\n}", kai.index("static inline void rhs_pack_fn12(", start)) + 2
    code = kai[start:end] + "\n"
    cpu = (temp / CPU / "repack.cpp").read_text()
    for name in ("make_block_q4_0x4", "repack_q4_0_to_q4_0_4_bl"):
        code += extract(cpu, name) + "\n"
    for width in (4, 8):
        signature = f"template <> int repack<block_q4_0, {width}, 4>"
        start = cpu.index(signature)
        end = cpu.index("\n}", start) + 2
        code += cpu[start:end].replace(signature, f"static int repack{width}") + "\n"
    return code.replace("#ifdef __ANDROID__", "#if 1")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--kleidiai", type=Path)
    parser.add_argument("--sanitize", action="store_true")
    parser.add_argument("--cc", default="cc")
    parser.add_argument("--cxx", default="c++")
    args = parser.parse_args()
    kai = args.kleidiai
    if not kai:
        roots = (ROOT / "nativeEngine/.cxx").glob("*/*/arm64-v8a/_deps/kleidiai-src")
        kai = next((path for path in roots if (path / KAI_PACK).is_file()), None)
    if not kai or not (kai / KAI_PACK).is_file():
        parser.error("Supply --kleidiai or build the arm64 Android native engine first")
    with tempfile.TemporaryDirectory(prefix="caraml-q4-") as directory:
        temp = Path(directory)
        (temp / "packers.inc").write_text(candidate_sources(temp))
        flags = ["-O2", "-I", str(kai)]
        if args.sanitize:
            flags += ["-fsanitize=address,undefined", "-fno-omit-frame-pointer"]
        obj = temp / "kai.o"
        subprocess.run([args.cc, "-std=c11", *flags, "-c", str(kai / KAI_PACK), "-o", str(obj)], check=True)
        ggml = ROOT / "libraries/llama.cpp/ggml"
        test = ROOT / "nativeEngine/src/nativeTest/cpp/android_q4_repack_test.cpp"
        binary = temp / "equivalence"
        subprocess.run([args.cxx, "-std=c++17", "-Wall", "-Wextra", "-Werror", *flags, "-I", str(temp),
                        "-isystem", str(ggml / "src/ggml-cpu"), "-isystem", str(ggml / "src"),
                        "-isystem", str(ggml / "include"), str(test), str(obj), "-o", str(binary)], check=True)
        subprocess.run([str(binary)], check=True)


if __name__ == "__main__":
    main()
