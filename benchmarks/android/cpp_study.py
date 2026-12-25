"""Measure balanced C++ study blocks or pair two installed APKs on a dedicated arm64 device."""
import argparse
import hashlib
import json
from math import isclose, isfinite
from pathlib import Path
import re
import shlex
from statistics import median
import subprocess
import time
from zipfile import ZipFile

PACKAGE = "com.debanshu777.caraml.cppstudy"
PRODUCTION_PACKAGE = PACKAGE + "prod"
RUNNER_CLASS = "com.debanshu777.caraml.benchmark.CppStudy"
REPACK_VARIANTS = ("repack", "optimized")
REPACK_KERNELS = ("KLEIDIAI_4x8", "KLEIDIAI_4x4", "CPU_REPACK_4x8", "CPU_REPACK_4x4")
VARIANTS = ("base", "weights", "kv", "buffers", "jni", "memory", "all", *REPACK_VARIANTS)
HASHES = ("events_sha256", "content_sha256", "reasoning_sha256")
IDENTITY = ("label", "tokens", "stop", "used", *HASHES)
LIMITS = {
    "speed": (("warmup", 32), ("speed", 96), ("followup", 24)),
    "lifecycle": (("long", 32), ("followup", 32), ("cancel", 4), ("recovery", 24), ("reload", 16)),
}
CONTEXTS = (2048, 4096, 8192)
PRODUCTION = "production"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def native_hashes(apk):
    with ZipFile(apk) as z:
        return {name.split("/")[-1]: hashlib.sha256(z.read(name)).hexdigest() for name in z.namelist()
                if re.fullmatch(r"lib/arm64-v8a/lib(?:llama_runner|llama|ggml-base|ggml-cpu[^/]*)\.so", name)}


def order(variants, block):
    # Even Williams square. Each variant occupies each position once and
    # follows each other variant once in a complete set of blocks.
    n = len(variants)
    return [variants[(block + (i + 1) // 2 * (1 if i % 2 else -1)) % n] for i in range(n)]


def valid_design(variants, blocks):
    return (type(blocks) is int and 1 <= blocks <= 30 and len(variants) >= 2
            and variants[0] == "base" and len(variants) % 2 == 0
            and (tuple(variants) == ("base", PRODUCTION) or all(v in VARIANTS for v in variants))
            and len(set(variants)) == len(variants))


def number(record, key, *, integer=False, minimum=0):
    value = record.get(key)
    if (type(value) not in ((int,) if integer else (int, float))
            or not minimum <= value < 2**63 or not isfinite(value)):
        raise ValueError(f"Invalid measurement for {key}")
    return value


def validate_trial(row, variant, test, gpu=None, ctx=None, model=None):
    # Recheck saved rows too. Two identically truncated trials must never pass parity.
    load, turns, memory, end = (row.get(k) for k in ("load", "turns", "memory", "end"))
    if (test not in LIMITS or not isinstance(turns, list) or len(turns) != len(LIMITS[test])
            or any(not isinstance(r, dict) for r in (load, *turns, memory, end))
            or load.get("event") != "load" or memory.get("event") != "memory" or end.get("event") != "complete"):
        raise ValueError("Missing successful instrumentation records")
    layers = number(load, "layers", integer=True)
    context = number(load, "context", integer=True)
    if (variant not in (*VARIANTS, PRODUCTION) or row.get("variant") != variant or load.get("variant") != variant
            or context not in CONTEXTS or (ctx is not None and context != ctx)
            or (gpu is not None and (gpu not in (0, 99) or (layers > 0) != (gpu == 99)))
            or any(not isinstance(load.get(k), str) or not load[k].strip() for k in ("model", "engine"))
            or (model is not None and load["model"] != model)):
        raise ValueError("Placement or configuration changed")
    kernel = load.get("repack", "")
    if ((variant == PRODUCTION and "repack" in load)
            or (kernel != "" and (variant not in REPACK_VARIANTS or kernel not in REPACK_KERNELS))):
        raise ValueError("Unexpected repack kernel")
    if (variant in REPACK_VARIANTS and test == "speed" and layers == 0
            and load["model"].lower().startswith("lfm") and not kernel):
        raise ValueError("Missing CPU repack hit")
    for r in (load, *turns, end):
        number(r, "thermal", integer=True)
    for r, temperature in ((load, "start_c"), (end, "end_c")):
        number(r, "pss_kib", integer=True, minimum=1)
        number(r, temperature, minimum=-1)  # -1 means the battery sensor was unavailable.
    for key in ("init_ms", "load_ms"):
        if number(load, key) == 0:
            raise ValueError(f"Invalid measurement for {key}")
    for key in ("VmRSS", "VmHWM", "RssAnon", "RssFile", "gguf_rss_kib"):
        if key in memory:
            number(memory, key, integer=True)
    for r, (label, limit) in zip(turns, LIMITS[test], strict=True):
        if r.get("event") != "turn" or r.get("label") != label:
            raise ValueError("Unexpected turn order")
        count = number(r, "tokens", integer=True, minimum=1)
        stop = number(r, "stop", integer=True)
        if (count > limit or (stop == 2 and count != limit)
                or ((stop, count) != (4, 4) if label == "cancel" else stop not in (1, 2))):
            raise ValueError("Incomplete reply")
        if number(r, "used", integer=True, minimum=count) > context:
            raise ValueError("Invalid context usage")
        if any(not isinstance(r.get(k), str) or not re.fullmatch("[0-9a-f]{64}", r[k]) for k in HASHES):
            raise ValueError("Invalid turn digest")
        tps = number(r, "decode_tps")
        if (count == 1) != (tps == 0) or (label == "speed" and count < 2):
            raise ValueError("Too few timed tokens")
        number(r, "peak_pss_kib", integer=True, minimum=1)
        first = number(r, "first_ms")
        # CppStudy measures all four intervals with the same monotonic clock.
        decode = 1000 * (count - 1) / tps if count > 1 else 0
        elapsed = first + decode + number(r, "finish_ms")
        if (first == 0 or number(r, "prefill_ms") > first
                or not isclose(elapsed, number(r, "reply_ms"), abs_tol=1e-6)):
            raise ValueError("Inconsistent turn timing")


def parse_trial(output, variant, test, gpu, ctx, model=None):
    lines = output.splitlines()
    rows = [json.loads(line.split("CARAML_CPP ", 1)[1]) for line in lines if "CARAML_CPP " in line]
    if (len(rows) < 3 or [s for s in lines if s.startswith("INSTRUMENTATION_CODE:")] != ["INSTRUMENTATION_CODE: -1"]
            or any(s.startswith(("INSTRUMENTATION_FAILED:", "INSTRUMENTATION_ABORTED:")) for s in lines)):
        raise ValueError("Missing successful instrumentation records")
    row = {"variant": variant, "load": rows[0], "turns": rows[1:-2], "memory": rows[-2], "end": rows[-1]}
    validate_trial(row, variant, test, gpu, ctx, model)
    number(row["load"], "pid", integer=True, minimum=1)
    return row


def parse_history(logs):
    history = []
    for line in logs.splitlines():
        if "stage=HISTORY" not in line:
            continue
        match = re.search(r"stage=HISTORY cached=(\d+) reused=(\d+) decoded=(\d+) buffers=(\d+)\s*$", line)
        if not match:
            raise ValueError("Malformed history counters")
        history.append(dict(zip(("cached", "reused", "decoded", "buffers"), map(int, match.groups()), strict=True)))
    return history


def validate_history(row):
    if row["variant"] == PRODUCTION:
        if "history" in row:
            raise ValueError("Unexpected production history counters")
        return
    history = row.get("history")
    if not isinstance(history, list) or len(history) != len(row["turns"]):
        raise ValueError("Expected one history record per turn")
    expected_buffers = int(row["variant"] in ("buffers", "all"))
    for turn, counters in zip(row["turns"], history, strict=True):
        if not isinstance(counters, dict) or number(counters, "buffers", integer=True) != expected_buffers:
            raise ValueError("Unexpected buffer selection")
        cached = number(counters, "cached", integer=True)
        reused = number(counters, "reused", integer=True)
        decoded = number(counters, "decoded", integer=True, minimum=1)
        if reused > cached or cached > row["load"]["context"] or reused + decoded + turn["tokens"] > turn["used"]:
            raise ValueError("Invalid history counters")


def summarize(samples, variants, blocks, test):
    if not valid_design(variants, blocks) or test not in LIMITS or len(samples) != len(variants) * blocks:
        raise ValueError("Incomplete study")
    by_variant = {v: [] for v in variants}
    for index, row in enumerate(samples):
        block, pos = divmod(index, len(variants))
        if (not isinstance(row, dict) or number(row, "block", integer=True) != block + 1
                or row.get("variant") != order(variants, block)[pos]):
            raise ValueError("Unbalanced sample order")
        validate_trial(row, row["variant"], test)
        validate_history(row)
        by_variant[row["variant"]].append(row)
    if len({bool(r["load"].get("repack")) for r in samples if r["variant"] in REPACK_VARIANTS}) > 1:
        raise ValueError("Inconsistent repack availability")
    def identity(r):
        return (r["load"]["layers"], r["load"]["engine"], r["load"]["model"], r["load"]["context"],
                tuple(tuple(turn[key] for key in IDENTITY) for turn in r["turns"]))
    # The production binary omits study diagnostics. Still require every
    # instrumented turn, including repeated baseline runs, to agree on reuse.
    histories = {tuple((h["cached"], h["reused"], h["decoded"]) for h in r["history"])
                 for r in samples if "history" in r}
    if len({identity(r) for r in samples}) != 1 or len(histories) != 1:
        return {"status": "parity_failed"}
    if any(e["thermal"] != 0 for r in samples for e in [r["load"], *r["turns"], r["end"]]):
        return {"status": "thermal_change"}
    if test == "lifecycle":
        return {"status": "matched"}
    def metrics(r):
        _, speed, followup = r["turns"]
        return {"init_ms": r["load"]["init_ms"], "load_ms": r["load"]["load_ms"],
                "loaded_pss_kib": r["load"]["pss_kib"], "gguf_rss_kib": r["memory"].get("gguf_rss_kib"),
                "high_water_rss_kib": r["memory"].get("VmHWM"), "unloaded_pss_kib": r["end"]["pss_kib"],
                "followup_first_ms": followup["first_ms"], "followup_ms": followup["reply_ms"],
                **{k: speed[k] for k in ("first_ms", "decode_tps", "reply_ms", "peak_pss_kib", "finish_ms")}}
    results = {}
    for key in metrics(samples[0]):
        vals = {v: [metrics(r)[key] for r in rows] for v, rows in by_variant.items()}
        if any(x is None for values in vals.values() for x in values):
            continue
        results[key] = {"medians": {v: median(values) for v, values in vals.items()}}
        if all(x > 0 and isfinite(x) for x in vals["base"]):
            for v in variants[1:]:
                changes = [100 * (b / a - 1) for a, b in zip(vals["base"], vals[v], strict=True)]
                if not all(isfinite(x) for x in changes):
                    raise ValueError(f"Invalid paired comparison for {key}")
                results[key][v] = {"paired_percent": median(changes), "lower": sum(x < 0 for x in changes)}
    return {"status": "matched", "metrics": results}


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--model", required=True, type=Path)
    parser.add_argument("--apk", required=True, type=Path, help="Reference study APK from 68a2afe8")
    parser.add_argument("--output", type=Path, required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--variants", nargs="+", choices=VARIANTS,
                      default=["base", "weights", "kv", "buffers", "jni", "all"])
    mode.add_argument("--production-apk", type=Path, help="Pair base on --apk with production on the separate cppstudyprod package")
    parser.add_argument("--blocks", type=int, default=6)
    parser.add_argument("--gpu", choices=(0, 99), type=int, default=0)
    parser.add_argument("--ctx", choices=CONTEXTS, type=int, default=2048)
    parser.add_argument("--test", choices=tuple(LIMITS), default="speed")
    args = parser.parse_args(argv)
    variants = ["base", PRODUCTION] if args.production_apk else args.variants
    if (args.output.exists() or not valid_design(variants, args.blocks) or not args.model.is_file()
            or args.model.suffix != ".gguf" or not args.apk.is_file()):
        parser.error("Use a fresh output, local APK and GGUF, 1–30 blocks, and an even number of distinct variants starting with base")
    if args.production_apk and not args.production_apk.is_file():
        parser.error("Missing production APK")

    def shell(*words):
        return subprocess.check_output(["adb", "-s", args.serial, "shell", shlex.join(words)],
                                       timeout=240, text=True).strip()

    apks = {PACKAGE: args.apk}
    if args.production_apk:
        apks[PRODUCTION_PACKAGE] = args.production_apk
    apk_hashes = {package: digest(path) for package, path in apks.items()}
    if len(set(apk_hashes.values())) != len(apks):
        parser.error("The study and production APKs must be distinct")
    model_hash = digest(args.model)

    def check_installed():
        for package, expected in apk_hashes.items():
            remote = shell("pm", "path", "--user", "0", package)
            if not remote.startswith("package:/") or shell("sha256sum", remote[8:]).split()[:1] != [expected]:
                raise ValueError(f"Installed APK does not match {package}")
            if shell("run-as", package, "sha256sum", "files/benchmarks/" + args.model.name).split()[:1] != [model_hash]:
                raise ValueError(f"Installed model does not match {package}")

    check_installed()
    libraries = {package: native_hashes(path) for package, path in apks.items()}
    if any("libllama_runner.so" not in hashes for hashes in libraries.values()):
        parser.error("Missing arm64 runner")
    samples = []
    result = {"device": shell("getprop", "ro.product.model"), "android": shell("getprop", "ro.build.version.release"),
              "model": args.model.name, "model_sha256": model_hash,
              "apk_sha256": apk_hashes[PACKAGE], "native_sha256": libraries[PACKAGE],
              "variants": variants, "blocks": args.blocks, "test": args.test, "gpu_requested": args.gpu,
              "ctx": args.ctx, "threads": 4, "batch": 256, "microbatch": 64, "temperature": 0,
              "status": "incomplete", "samples": samples}
    if args.production_apk:
        result.update(production_apk_sha256=apk_hashes[PRODUCTION_PACKAGE],
                      production_native_sha256=libraries[PRODUCTION_PACKAGE])
    seen_pids = set()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    def save():
        args.output.write_text(json.dumps(result, indent=2, allow_nan=False) + "\n")
    save()
    for block in range(args.blocks):
        for variant in order(variants, block):
            for _ in range(120):
                thermal = re.search(r"Thermal Status: (\d+)", shell("dumpsys", "thermalservice"))
                battery = re.search(r"temperature: (\d+)", shell("dumpsys", "battery"))
                if thermal and thermal[1] == "0" and battery and int(battery[1]) <= 355:
                    break
                time.sleep(5)
            else:
                raise RuntimeError("Device did not cool down within ten minutes")
            print(block + 1, variant, flush=True)
            output = ""
            try:
                package = PRODUCTION_PACKAGE if variant == PRODUCTION else PACKAGE
                output = shell("am", "instrument", "-w", "--user", "0", "-e", "model", args.model.name,
                               "-e", "variant", variant, "-e", "gpu", str(args.gpu), "-e", "ctx", str(args.ctx),
                               "-e", "test", args.test, f"{package}/{RUNNER_CLASS}")
                row = parse_trial(output, variant, args.test, args.gpu, args.ctx, args.model.name)
                pid = row["load"].pop("pid")
                if pid in seen_pids:
                    raise ValueError("Paired trial process was reused")
                seen_pids.add(pid)
                history = parse_history(shell("logcat", "-d", "--pid", str(pid), "-s", "LlamaRunner:I"))
                if variant != PRODUCTION or history:
                    row["history"] = history
                validate_history(row)
                samples.append({"block": block + 1, **row})
            except (ValueError, KeyError, OSError, subprocess.SubprocessError) as error:
                result["failure"] = {"variant": variant, "block": block + 1, "error": type(error).__name__,
                                     "log": output[-2400:]}
                save()
                raise
            save()
            time.sleep(1)
    check_installed()
    result.update(summarize(samples, variants, args.blocks, args.test))
    save()
    print(result["status"])
    return int(result["status"] != "matched")
