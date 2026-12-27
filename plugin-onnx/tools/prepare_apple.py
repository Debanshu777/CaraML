#!/usr/bin/env python3
"""Fetch the pinned official Apple runtime and merge the small CaraML C bridge."""
import argparse
import hashlib
import io
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

VERSION = "1.30.0"
SHA256 = "30df119bd9164eaa187666d93147448fdd4a9a1a3caf83f1505daf7af2d1c5d2"


def verify(archive):
    with archive.open("rb") as source:
        digest = hashlib.sha256()
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    if digest.hexdigest() != SHA256:
        raise ValueError(f"Apple runtime hash mismatch: {archive}")


def prepare_runtime(root, output, slice_name, offline):
    # Microsoft's NuGet release includes the iOS XCFramework and its C headers.
    # Share only the verified download. Device and simulator tasks may run concurrently.
    root.mkdir(parents=True, exist_ok=True)
    archive = root / f"microsoft.ml.onnxruntime.{VERSION}.nupkg"
    if archive.exists():
        verify(archive)
    elif offline:
        raise FileNotFoundError(f"Run once online to cache {archive}")
    else:
        with tempfile.TemporaryDirectory(dir=root) as directory:
            temporary = Path(directory) / archive.name
            subprocess.run(["curl", "--fail", "--location", "--retry", "2",
                            f"https://api.nuget.org/v3-flatcontainer/microsoft.ml.onnxruntime/{VERSION}/{archive.name}",
                            "-o", str(temporary)], check=True)
            verify(temporary)
            temporary.replace(archive)
    prefix = f"onnxruntime.xcframework/{slice_name}/onnxruntime.framework/"
    headers = output / "Headers"
    headers.mkdir(exist_ok=True)
    binary = output / "onnxruntime"
    with zipfile.ZipFile(archive) as package, zipfile.ZipFile(
        io.BytesIO(package.read("runtimes/ios/native/onnxruntime.xcframework.zip"))
    ) as framework:
        for name in framework.namelist():
            if name.startswith(prefix + "Headers/") and name.endswith(".h"):
                (headers / Path(name).name).write_bytes(framework.read(name))
        with framework.open(prefix + "onnxruntime") as source, binary.open("wb") as target:
            shutil.copyfileobj(source, target)
    return binary


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=["iosArm64", "iosSimulatorArm64"], required=True)
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    module = Path(__file__).resolve().parents[1]
    root = module.parent / "build/onnx-apple-runtime"
    simulator = args.target == "iosSimulatorArm64"
    sdk = "iphonesimulator" if simulator else "iphoneos"
    slice_name = "ios-arm64_x86_64-simulator" if simulator else "ios-arm64"
    target = "arm64-apple-ios17.2" + ("-simulator" if simulator else "")
    sdk_path = subprocess.check_output(["xcrun", "--sdk", sdk, "--show-sdk-path"], text=True).strip()
    output = module / "build/apple" / args.target
    output.mkdir(parents=True, exist_ok=True)
    binary = prepare_runtime(root, output, slice_name, args.offline)
    subprocess.run(["xcrun", "--sdk", sdk, "clang++", "-std=c++17", "-O2", "-fvisibility=hidden",
                    "-target", target, "-isysroot", sdk_path, "-I" + str(output / "Headers"),
                    "-c", str(module / "src/iosMain/cpp/onnx_bridge.cpp"), "-o", str(output / "bridge.o")], check=True)
    runtime = output / "runtime.a"
    archs = subprocess.check_output(["xcrun", "lipo", "-archs", str(binary)], text=True).split()
    if len(archs) > 1:
        subprocess.run(["xcrun", "lipo", str(binary), "-thin", "arm64", "-output", str(runtime)], check=True)
    else:
        shutil.copyfile(binary, runtime)
    subprocess.run(["xcrun", "libtool", "-static", "-o", str(output / "libcaraml_onnx_apple.a"),
                    str(output / "bridge.o"), str(runtime)], check=True)


if __name__ == "__main__":
    main()
