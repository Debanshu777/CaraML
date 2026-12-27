"""Measure one native backend at a time with fresh processes on an isolated Android package."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shlex
from statistics import median
import subprocess
import time
from zipfile import ZipFile

from cpp_study import IDENTITY, PRODUCTION, PRODUCTION_PACKAGE, RUNNER_CLASS, digest, number, order, parse_trial, validate_trial

TUNED_PACKAGE = "com.debanshu777.caraml.cppstudytune"
STARTER_SHA256 = "3d10b6ab8fc91a919534b9558e266255aca0bbc7f6d015963599aa9e74e05b1d"
CONFIG_KEYS = ("threads", "batchThreads", "batch", "microbatch", "mask", "mmap", "capabilities")
PHASES = ("start", "loaded", "warm", "generated", "unloaded", "shutdown")
CPU = ("pin3", "two", "three", "five", "chunk1", "chunk8", "barrier", "pinAtomic", "concat", "both", "cluster")
UPSTREAM_VK = {"noReplay": "GGML_VK_DISABLE_GRAPH_REPLAY", "noReuse": "GGML_VK_DISABLE_DESCRIPTOR_REUSE",
               "noOpt": "GGML_VK_SPIRV_OPT", "mmvq": "GGML_VK_FORCE_MMVQ"}
VK = (*UPSTREAM_VK, "submit", "short", "sync", "sparse", "release", "vk8", "vk0", "vkfew", "vkcombined",
      "micro4", "micro8", "micro16", "pin4", "pin8", "rows1", "rows4")
BOTH = ("stock", "pin", "app", "unpin")
# Reject no-op selections against an APK built without the experimental patches.
SELECTORS = {
    "barrier": ("CPU_ATOMIC_BARRIER",), "pinAtomic": ("CPU_ATOMIC_BARRIER",),
    "concat": ("FAST_CONCAT",), "both": ("CPU_ATOMIC_BARRIER", "FAST_CONCAT"),
    "cluster": ("CPU_CLUSTER",), "sparse": ("VK_SPARSE_EMBEDDING",), "release": ("VK_RELEASE_POOL",),
    "vk8": ("VK_SUBMIT_DIVISOR",), "vk0": ("VK_SUBMIT_DIVISOR",), "vkfew": ("VK_SUBMIT_DIVISOR",),
    "vkcombined": ("VK_SUBMIT_DIVISOR", "VK_SPARSE_EMBEDDING"), "rows1": ("VK_ROWS",), "rows4": ("VK_ROWS",),
}


def native_metadata(apk, profiles):
    required = {f"CARAML_{key}".encode() for name in profiles for key in SELECTORS.get(name, ())}
    required.update(UPSTREAM_VK[name].encode() for name in profiles if name in UPSTREAM_VK)
    hashes = {}
    with ZipFile(apk) as z:
        for entry in z.namelist():
            if entry.startswith(("lib/arm64-v8a/libggml", "lib/arm64-v8a/libllama")) and entry.endswith(".so"):
                data = z.read(entry)
                hashes[Path(entry).name] = hashlib.sha256(data).hexdigest()
                required = {marker for marker in required if marker not in data}
    if required or "libllama_runner.so" not in hashes:
        raise ValueError("APK lacks the arm64 runner or a requested experimental selector")
    return hashes


PROFILE_KEYS = ("sample_us", "decode_submit_us", "wait_us", "parse_us", "parse_calls", "tokens")


def parse_profile(logs):
    pattern = "stage=GENERATION_PROFILE " + " ".join(k + r"=(\d+)" for k in PROFILE_KEYS)
    result = []
    for line in logs.splitlines():
        if "stage=GENERATION_PROFILE" in line:
            match = re.search(pattern + r"\s*$", line)
            if not match:
                raise ValueError("Malformed native generation profile")
            result.append(dict(zip(PROFILE_KEYS, map(int, match.groups()), strict=True)))
    return result


def validate_memory(rows, test):
    if not isinstance(rows, list) or any(not isinstance(r, dict) for r in rows):
        raise ValueError("Missing memory diagnostics")
    phases = tuple(r.get("phase") for r in rows)
    expected = PHASES
    if test == "lifecycle" and "beforeReload" in phases:
        expected = PHASES[:3] + ("beforeReload",) + PHASES[3:]
    if "idle" in phases or "released" in phases:
        expected = (*expected[:-2], "idle", "unloaded", "released", "shutdown")
    if phases not in (expected, expected + ("settled",)):
        raise ValueError("Incomplete memory diagnostics")
    for row in rows:
        number(row, "total", integer=True, minimum=1)
        pss = row.get("pss")
        if not isinstance(pss, dict) or not sum(number(pss, k, integer=True) for k in pss):
            raise ValueError("Invalid PSS breakdown")
        if "LIVE_BYTES" in row:
            values = {k: number(row, k, integer=True) for k in (
                "LIVE_BYTES", "PEAK_BYTES", "ALLOC_BYTES", "FREE_BYTES", "SHADER_COUNT", "SPIRV_BYTES")}
            if (values["ALLOC_BYTES"] - values["FREE_BYTES"] != values["LIVE_BYTES"]
                    or values["LIVE_BYTES"] > values["PEAK_BYTES"]):
                raise ValueError("Inconsistent Vulkan allocation counters")


def memory_records(output, test="speed"):
    rows = [json.loads(line.split("CARAML_MEMORY ", 1)[1]) for line in output.splitlines() if "CARAML_MEMORY " in line]
    validate_memory(rows, test)
    return rows


def valid_design(names, blocks, gpu, candidate):
    presets = BOTH + (VK if gpu else CPU)
    allowed = presets + (tuple("candidate:" + p for p in presets) if candidate else ())
    return (type(blocks) is int and 1 <= blocks <= 30 and type(gpu) is int and gpu in (0, 99)
            and bool(names) and (len(names) == 1 or len(names) % 2 == 0)
            and all(name in allowed for name in names) and len(set(names)) == len(names))


def validate_capture(row, name, test, diagnostic):
    probe = row["load"].get("probe")
    if not isinstance(probe, dict) or probe.get("preset") != name.removeprefix("candidate:"):
        raise ValueError("Unexpected trial preset")
    if probe["preset"] in ("sparse", "vkcombined") and probe.get("sparseHit") is not True:
        raise ValueError("Vulkan embedding experiment did not activate")
    if not 0 < number(row, "battery_before_c") <= 37:
        raise ValueError("Invalid starting battery temperature")
    native = row.get("native")
    if not isinstance(native, list) or len(native) != len(row["turns"]):
        raise ValueError("Expected one native profile per turn")
    for profile, turn in zip(native, row["turns"], strict=True):
        if not isinstance(profile, dict) or profile.get("tokens") != turn["tokens"]:
            raise ValueError("Native and instrumented token counts differ")
        for key in PROFILE_KEYS:
            number(profile, key, integer=True)
    if diagnostic:
        validate_memory(row.get("snapshots"), test)
    elif "snapshots" in row:
        raise ValueError("Unexpected diagnostic snapshots")
    elif test == "speed":
        number(row["memory"], "VmHWM", integer=True, minimum=1)


def check_packages(names, hashes):
    if any("candidate:" + n in names for n in names):
        if not hashes.get(PRODUCTION_PACKAGE) or not hashes.get(TUNED_PACKAGE):
            raise ValueError("Missing paired APK library hashes")
        if hashes[PRODUCTION_PACKAGE] == hashes[TUNED_PACKAGE]:
            raise ValueError("Paired profiles have identical native libraries. Check APK inputs")


def validate_engine_pair(names, pair):
    controls = {name for name in names if not name.startswith("candidate:")}
    candidates = {name.removeprefix("candidate:") for name in names if name.startswith("candidate:")}
    if (not isinstance(pair, list) or len(pair) != 2
            or not all(isinstance(v, str) and re.fullmatch(r"llama\.cpp-[\w.+-]+", v) for v in pair)
            or pair[0] == pair[1] or not controls or controls != candidates):
        raise ValueError("Engine comparisons require two distinct versions and matching APK presets")


def summarize(record):
    names, blocks, test = record["profiles"], record["blocks"], record["test"]
    rows = record["samples"]
    if (not valid_design(names, blocks, record["gpu_requested"], TUNED_PACKAGE in record.get("apk_sha256", {}))
            or type(record["diagnostic"]) is not bool or len(rows) != len(names) * blocks):
        raise ValueError("Incomplete design")
    check_packages(names, record["native_sha256"])
    engines = record.get("expected_engines")
    if engines is not None:
        validate_engine_pair(names, engines)
    cache = record.get("candidate_shader_cache")
    if cache is not None and (cache not in ("empty", "populated") or not record["gpu_requested"]
                              or not any(p.startswith("candidate:") for p in names)):
        raise ValueError("Shader cache checks require a Vulkan candidate")
    configurations = {}
    by_name = {p: [] for p in names}
    signatures = set()
    thermal = False
    for i, row in enumerate(rows):
        block, idx = divmod(i, len(names))
        name = order(names, block)[idx]
        if not isinstance(row, dict) or number(row, "block", integer=True) != block + 1 or row.get("profile") != name:
            raise ValueError("Unexpected trial order")
        validate_trial(row, PRODUCTION, test, record["gpu_requested"], record["ctx"], record["model"])
        validate_capture(row, name, test, record["diagnostic"])
        if cache is not None and name.startswith("candidate:"):
            before = number(row["load"], "shader_files", integer=True)
            number(row["end"], "shader_files", integer=True, minimum=1)
            if (before == 0) != (cache == "empty"):
                raise ValueError("Unexpected candidate shader cache state")
        if record["gpu_requested"] and record["model_sha256"] == STARTER_SHA256 and row["load"]["layers"] != 17:
            raise ValueError("Expected all 17 starter layers on Vulkan")
        probe = row["load"]["probe"]
        settings = tuple(probe[key] for key in CONFIG_KEYS)
        if configurations.setdefault(probe["preset"], settings) != settings:
            raise ValueError("Probe configuration changed between packages or blocks")
        thermal |= any(item["thermal"] for item in [row["load"], *row["turns"], row["end"]])
        version = row["load"]["engine"]
        if engines is not None:
            if version != engines[int(name.startswith("candidate:"))]:
                raise ValueError("Unexpected engine version for study APK")
            version = tuple(engines)
        signatures.add((row["load"]["layers"], version,
                        tuple(tuple(t[k] for k in IDENTITY) for t in row["turns"])))
        by_name[name].append(row)
    if thermal:
        return {"status": "thermal_change"}
    if len(signatures) != 1:
        return {"status": "parity_failed"}
    result = {"status": "matched"}
    if record["diagnostic"] or test != "speed":
        return result
    def metrics(r):
        warmup, speed, follow = r["turns"]
        # Preserve the original summaries when replaying older archives.
        startup = {}
        if engines is not None or record.get("measure_startup"):
            startup = {"init_ms": r["load"]["init_ms"], "cold_first_ms": warmup["first_ms"]}
        if record.get("measure_startup"):
            startup["init_to_first_ms"] = r["load"]["init_ms"] + r["load"]["load_ms"] + warmup["first_ms"]
        return {"load_ms": r["load"]["load_ms"], "loaded_pss_kib": r["load"]["pss_kib"],
                **startup,
                "followup_ms": follow["reply_ms"], "followup_first_ms": follow["first_ms"],
                "high_water_rss_kib": r["memory"]["VmHWM"], "unloaded_pss_kib": r["end"]["pss_kib"],
                **{key: speed[key] for key in ("first_ms", "reply_ms", "decode_tps", "peak_pss_kib")}}
    data = {}
    for key in metrics(rows[0]):
        values = {name: [metrics(r)[key] for r in group] for name, group in by_name.items()}
        data[key] = {"medians": {p: median(v) for p, v in values.items()}}
        for p in names[1:]:
            changes = [100 * (b / a - 1) for a, b in zip(values[names[0]], values[p], strict=True)]
            data[key][p] = {"paired_percent": median(changes), "lower": sum(x < 0 for x in changes)}
    result["metrics"] = data
    return result


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--apk", required=True, type=Path)
    parser.add_argument("--candidate", type=Path)
    parser.add_argument("--expected-engines", nargs=2, metavar=("CONTROL", "CANDIDATE"),
                        help="Require these exact engine labels for matched presets across two APKs")
    parser.add_argument("--candidate-shader-cache", choices=("empty", "populated"),
                        help="Check the candidate's private Vulkan shader directory before each trial")
    parser.add_argument("--model", required=True, type=Path)
    parser.add_argument("--output", required=True, type=Path)
    parser.add_argument("--profiles", required=True, nargs="+",
                        help="Use candidate: for the second APK. Common: " + ", ".join(BOTH)
                        + ". CPU: " + ", ".join(CPU) + ". Vulkan: " + ", ".join(VK))
    parser.add_argument("--blocks", type=int, default=2)
    parser.add_argument("--gpu", type=int, choices=(0, 99), default=0)
    parser.add_argument("--ctx", type=int, choices=(2048, 4096, 8192), default=2048)
    parser.add_argument("--test", choices=("speed", "lifecycle"), default="speed")
    parser.add_argument("--diagnostic", action="store_true")
    args = parser.parse_args(argv)
    names = args.profiles
    if args.candidate_shader_cache and (not args.gpu or not any(p.startswith("candidate:") for p in names)):
        parser.error("Shader cache checks require a Vulkan candidate")
    if args.expected_engines:
        validate_engine_pair(names, args.expected_engines)
    if (args.output.exists() or args.model.suffix != ".gguf"
            or not valid_design(names, args.blocks, args.gpu, args.candidate)):
        parser.error("Use a new output file, local GGUF, and one or an even number of distinct compatible profiles")
    if not args.model.is_file() or not args.apk.is_file() or (args.candidate and not args.candidate.is_file()):
        parser.error("Missing local GGUF or APK")

    def shell(*words):
        return subprocess.check_output(["adb", "-s", args.serial, "shell", shlex.join(words)], timeout=240, text=True).strip()

    apks = {PRODUCTION_PACKAGE: args.apk}
    if args.candidate:
        apks[TUNED_PACKAGE] = args.candidate
    sha = {k: digest(p) for k, p in apks.items()}
    model_sha = digest(args.model)

    def verify():
        for pkg, expected in sha.items():
            remote = shell("pm", "path", "--user", "0", pkg)
            if not remote.startswith("package:/") or shell("sha256sum", remote[8:]).split()[:1] != [expected]:
                raise ValueError("Study APK mismatch")
            if shell("run-as", pkg, "sha256sum", "files/benchmarks/" + args.model.name).split()[:1] != [model_sha]:
                raise ValueError("GGUF mismatch")

    native = {}
    for pkg, path in apks.items():
        selected = [n.removeprefix("candidate:") for n in names if n.startswith("candidate:") == (pkg == TUNED_PACKAGE)]
        native[pkg] = native_metadata(path, selected)
    check_packages(names, native)
    verify()
    result = dict(status="incomplete", profiles=names, blocks=args.blocks, test=args.test, diagnostic=args.diagnostic,
                  gpu_requested=args.gpu, ctx=args.ctx, model=args.model.name, model_sha256=model_sha,
                  apk_sha256=sha, native_sha256=native, device=shell("getprop", "ro.product.model"),
                  android=shell("getprop", "ro.build.version.release"), samples=[])
    if args.expected_engines:
        result["expected_engines"] = args.expected_engines
    result["measure_startup"] = True
    if args.candidate_shader_cache:
        result["candidate_shader_cache"] = args.candidate_shader_cache
    args.output.parent.mkdir(parents=True, exist_ok=True)
    def save():
        args.output.write_text(json.dumps(result, indent=2, allow_nan=False) + "\n")
    save()
    pids = set()
    for block in range(args.blocks):
        for name in order(names, block):
            for _ in range(120):
                thermal = re.search(r"Thermal Status: (\d+)", shell("dumpsys", "thermalservice"))
                battery = re.search(r"temperature: (\d+)", shell("dumpsys", "battery"))
                if thermal and thermal[1] == "0" and battery and 0 < int(battery[1]) <= 370:
                    break
                time.sleep(5)
            else:
                raise RuntimeError("Device did not cool down")
            pkg = TUNED_PACKAGE if name.startswith("candidate:") else PRODUCTION_PACKAGE
            print(block + 1, name, flush=True)
            output = shell("am", "instrument", "-w", "--user", "0", "-e", "variant", "production",
                           "-e", "preset", name.split(":")[-1], "-e", "diagnostic", str(int(args.diagnostic)),
                           "-e", "model", args.model.name, "-e", "test", args.test, "-e", "ctx", str(args.ctx),
                           "-e", "gpu", str(args.gpu), f"{pkg}/{RUNNER_CLASS}")
            if '"event":"error"' in output:
                print(next(l for l in output.splitlines() if '"event":"error"' in l))
            row = parse_trial(output, PRODUCTION, args.test, args.gpu, args.ctx, args.model.name)
            pid = row["load"].pop("pid")
            if pid in pids:
                raise ValueError("Reused trial process")
            pids.add(pid)
            logs = shell("logcat", "-d", "--pid", str(pid), "-s", "LlamaRunner:I")
            if args.diagnostic:
                row["snapshots"] = memory_records(output, args.test)
            row.update(block=block + 1, profile=name, battery_before_c=int(battery[1]) / 10,
                       native=parse_profile(logs))
            validate_capture(row, name, args.test, args.diagnostic)
            result["samples"].append(row)
            save()
    verify()
    result.update(summarize(result))
    save()
    print(result["status"])
    return int(result["status"] != "matched")
