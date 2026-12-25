"""Offline checks for CppStudy instrumentation and paired Pixel results."""
from collections import Counter
import hashlib
from io import BytesIO
from itertools import permutations
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import cpp_study as study


PAIR = ("base", "all")
MODEL = "LFM2.5-350M-QAD-Q4_0.gguf"


def trial(variant, test="speed", block=1):
    load = dict(event="load", variant=variant, model=MODEL, engine="llama.cpp", layers=0, context=2048,
                init_ms=25, load_ms=100, start_c=29, thermal=0, pss_kib=500000)
    if variant in ("repack", "optimized"):
        load["repack"] = "KLEIDIAI_4x8"
    turns, history = [], []
    labels = (("warmup", 32), ("speed", 96), ("followup", 24)) if test == "speed" else (
        ("long", 32), ("followup", 32), ("cancel", 4), ("recovery", 24), ("reload", 16))
    for label, count in labels:
        cached = 12 if label in ("warmup", "speed", "long", "reload") else turns[-1]["used"]
        turns.append(dict(event="turn", label=label, tokens=count, stop=4 if label == "cancel" else 2,
                          used=cached + 28 + count, events_sha256="a" * 64, content_sha256="b" * 64,
                          reasoning_sha256="c" * 64, prefill_ms=80, first_ms=100, finish_ms=2,
                          decode_tps=100, reply_ms=102 + (count - 1) * 10, peak_pss_kib=510000, thermal=0))
        history.append(dict(cached=cached, reused=cached, decoded=28, buffers=int(variant in ("buffers", "all"))))
    return dict(variant=variant, block=block, load=load, turns=turns, history=history,
                memory=dict(event="memory", VmHWM=600000, gguf_rss_kib=100000),
                end=dict(event="complete", end_c=30, pss_kib=50000, thermal=0))


def output(row):
    records = [dict(row["load"], pid=123), *row["turns"], row["memory"], row["end"]]
    return "".join("CARAML_CPP " + json.dumps(r) + "\n" for r in records) + "INSTRUMENTATION_CODE: -1"


class InstrumentationTest(unittest.TestCase):
    def test_requires_an_unambiguous_success_and_exactly_one_record_per_stage(self):
        text = output(trial("base"))
        self.assertEqual(study.parse_trial(text, "base", "speed", 0, 2048)["load"]["pid"], 123)
        for bad in (text.split("INSTRUMENTATION_CODE")[0], text + "\nINSTRUMENTATION_CODE: 0",
                    text + "\nINSTRUMENTATION_FAILED: crash", text.replace('"complete"', '"error"'),
                    text.replace('"pid": 123', '"pid": -1'), text.replace('"turn"', '"other"', 1),
                    text.split("\n", 1)[1], text.splitlines()[0] + "\n" + text):
            with self.assertRaises(ValueError):
                study.parse_trial(bad, "base", "speed", 0, 2048)

    def test_checks_requested_configuration_and_gpu_placement(self):
        text = output(trial("base"))
        for args in (("kv", "speed", 0, 2048), ("base", "speed", 99, 2048), ("base", "speed", 0, 4096),
                     ("base", "speed", 0, 2048, "other.gguf"), ("base", "lifecycle", 0, 2048)):
            with self.subTest(args=args), self.assertRaises(ValueError):
                study.parse_trial(text, *args)
        row = trial("base")
        row["load"]["layers"] = 12
        study.parse_trial(output(row), "base", "speed", 99, 2048, MODEL)

    def test_rejects_nonfinite_or_invalid_measurements_at_every_stage(self):
        for stage, key in (("load", "init_ms"), ("load", "load_ms"), ("load", "start_c"), ("end", "end_c"),
                           ("memory", "gguf_rss_kib"), ("end", "pss_kib"), ("turn", "prefill_ms"),
                           ("turn", "first_ms"), ("turn", "decode_tps"), ("turn", "finish_ms"),
                           ("turn", "reply_ms"), ("turn", "peak_pss_kib"), ("turn", "thermal")):
            for value in (float("inf"), float("nan"), True, None):
                with self.subTest(stage=stage, key=key, value=value), self.assertRaises(ValueError):
                    row = trial("base")
                    record = row["turns"][1] if stage == "turn" else row[stage]
                    record[key] = value
                    study.parse_trial(output(row), "base", "speed", 0, 2048)

    def test_rejects_impossible_turns_and_malformed_digests(self):
        for updates in (dict(label="warmup"), dict(tokens=97), dict(tokens=1, stop=1, decode_tps=0),
                        dict(tokens=0), dict(stop=4), dict(used=2049), dict(events_sha256="bad"),
                        dict(first_ms=0), dict(prefill_ms=110), dict(reply_ms=101), dict(decode_tps=0),
                        dict(decode_tps=150), dict(reply_ms=1100)):
            with self.subTest(updates=updates), self.assertRaises(ValueError):
                row = trial("base")
                row["turns"][1].update(updates)
                study.parse_trial(output(row), "base", "speed", 0, 2048)

    def test_one_token_eog_is_valid_outside_timed_decode_but_must_have_zero_tps(self):
        row = trial("base")
        row["turns"][-1].update(tokens=1, stop=1, decode_tps=0, reply_ms=102)
        study.parse_trial(output(row), "base", "speed", 0, 2048)
        row["turns"][-1]["decode_tps"] = 10
        with self.assertRaises(ValueError):
            study.parse_trial(output(row), "base", "speed", 0, 2048)

    def test_lifecycle_requires_four_token_cancellation_recovery_and_reload(self):
        rows = [trial(v, "lifecycle") for v in PAIR]
        self.assertEqual(study.summarize(rows, PAIR, 1, "lifecycle"), {"status": "matched"})
        for updates in (dict(stop=1), dict(tokens=3), dict(tokens=5), dict(label="recovery")):
            row = trial("base", "lifecycle")
            row["turns"][2].update(updates)
            with self.assertRaises(ValueError):
                study.parse_trial(output(row), "base", "lifecycle", 0, 2048)
        for row in rows:
            row["turns"].pop()
            row["history"].pop()
        with self.assertRaises(ValueError):
            study.summarize(rows, PAIR, 1, "lifecycle")


class StudyTest(unittest.TestCase):
    def test_complete_williams_square_balances_positions_and_ordered_pairs(self):
        for size in (2, 4, 6, 8):
            variants = study.VARIANTS[:size]
            square = [study.order(variants, i) for i in range(size)]
            for sequence in [*square, *zip(*square)]:
                self.assertCountEqual(sequence, variants)
            self.assertEqual(Counter(pair for row in square for pair in zip(row, row[1:])),
                             Counter(permutations(variants, 2)))

    def test_partial_blocks_wrong_order_and_invalid_design_are_rejected(self):
        rows = [trial("base"), trial("all"), trial("all", block=2), trial("base", block=2)]
        for bad in (rows[:-1], rows + rows[:1], rows[:2] + rows[2:][::-1], rows[:2] * 2):
            with self.assertRaises(ValueError):
                study.summarize(bad, PAIR, 2, "speed")
        for variants in ([], ["base"], ["all", "base"], ["base", "base"], ["base", "unknown"]):
            self.assertFalse(study.valid_design(variants, 2))
        for blocks in (0, 31, True):
            self.assertFalse(study.valid_design(PAIR, blocks))

    def test_paired_changes_use_same_block_even_when_order_reverses(self):
        rows = [trial("base"), trial("all"), trial("all", block=2), trial("base", block=2)]
        for row, ms in zip(rows, (100, 80, 400, 200)):
            row["load"]["load_ms"] = ms
        del rows[-1]["memory"]["gguf_rss_kib"]
        result = study.summarize(rows, PAIR, 2, "speed")
        metric = result["metrics"]["load_ms"]
        self.assertEqual(metric["medians"], {"base": 150, "all": 240})
        self.assertAlmostEqual(metric["all"]["paired_percent"], 40)
        self.assertEqual(metric["all"]["lower"], 1)
        self.assertNotIn("gguf_rss_kib", result["metrics"])

    def test_finite_inputs_cannot_produce_an_infinite_paired_change(self):
        rows = [trial(v) for v in PAIR]
        rows[0]["load"]["load_ms"] = 1e-320
        with self.assertRaises(ValueError):
            study.summarize(rows, PAIR, 1, "speed")

    def test_parity_includes_configuration_every_turn_and_history_but_not_timings(self):
        for stage, key, value in (("load", "engine", "other"), ("load", "model", "other.gguf"),
                                  ("load", "context", 4096), ("load", "layers", 1),
                                  ("history", "cached", 13), ("history", "reused", 11), ("history", "decoded", 27),
                                  ("turns", "used", 73), ("turns", "events_sha256", "f" * 64),
                                  ("turns", "content_sha256", "e" * 64), ("turns", "reasoning_sha256", "d" * 64)):
            with self.subTest(stage=stage, key=key):
                row = trial("all")
                record = row[stage] if stage == "load" else row[stage][0]
                record[key] = value
                self.assertEqual(study.summarize([trial("base"), row], PAIR, 1, "speed"),
                                 {"status": "parity_failed"})
        row = trial("all")
        row["end"]["thermal"] = 1
        self.assertEqual(study.summarize([trial("base"), row], PAIR, 1, "speed"), {"status": "thermal_change"})

    def test_history_is_required_and_extra_or_malformed_lines_cannot_be_silently_trimmed(self):
        log = "I LlamaRunner: native stage=HISTORY cached=12 reused=12 decoded=28 buffers=1\n"
        row = trial("all")
        self.assertEqual(study.parse_history("unrelated\n" + log), row["history"][:1])
        with self.assertRaises(ValueError):
            study.parse_history(log.replace("decoded=28", "decoded=?"))
        for history in (None, [], row["history"][:-1], study.parse_history(log * 4)):
            with self.assertRaises(ValueError):
                study.summarize([trial("base"), dict(row, history=history)], PAIR, 1, "speed")
        for variant in study.VARIANTS:
            row = trial(variant)
            study.validate_history(row)
            row["history"][-1]["buffers"] ^= 1
            with self.assertRaises(ValueError):
                study.validate_history(row)

    def test_repack_hit_is_specific_to_cpu_lfm_and_selected_variants(self):
        for variant in ("repack", "optimized"):
            row = trial(variant)
            for kernel in ("KLEIDIAI_4x4", "KLEIDIAI_4x8", "CPU_REPACK_4x4", "CPU_REPACK_4x8"):
                row["load"]["repack"] = kernel
                result = study.summarize([trial("base"), row], ("base", variant), 1, "speed")
                self.assertEqual(result["status"], "matched")
            for invalid in ("", "unknown", True):
                row["load"]["repack"] = invalid
                with self.assertRaises(ValueError):
                    study.parse_trial(output(row), variant, "speed", 0, 2048)
        row = trial("base")
        row["load"]["repack"] = "CPU_REPACK_4x8"
        with self.assertRaises(ValueError):
            study.parse_trial(output(row), "base", "speed", 0, 2048)

    def test_unsupported_repack_must_be_consistently_unavailable(self):
        variants = ("base", "repack")
        rows = [trial(v, block=b + 1) for b in range(2) for v in study.order(variants, b)]
        for row in rows:
            row["load"].update(model="Qwen3-Q8_0.gguf")
            row["load"].pop("repack", None)
        rows[1]["load"]["repack"] = ""
        self.assertEqual(study.summarize(rows, variants, 2, "speed")["status"], "matched")
        rows[1]["load"]["repack"] = "CPU_REPACK_4x4"
        with self.assertRaises(ValueError):
            study.summarize(rows, variants, 2, "speed")

    def test_apk_hashes_cover_arm64_runner_and_every_cpu_backend(self):
        apk = BytesIO()
        names = ["libllama_runner.so", "libllama.so", "libggml-base.so", "libggml-cpu.so", "libggml-cpu-android_v8.2.so"]
        with ZipFile(apk, "w") as z:
            for name in names + ["libother.so"]:
                z.writestr("lib/arm64-v8a/" + name, name.encode())
            z.writestr("lib/x86_64/libggml-cpu.so", b"other ABI")
        self.assertEqual(study.native_hashes(apk), {n: hashlib.sha256(n.encode()).hexdigest() for n in names})


LIVE = ("base", "production")


def production(test="speed", block=1):
    row = trial("production", test, block)
    del row["history"]
    return row


class ProductionTest(unittest.TestCase):
    def test_only_base_can_be_paired_with_production_and_only_base_has_diagnostics(self):
        self.assertTrue(study.valid_design(LIVE, 2))
        self.assertFalse(study.valid_design(["base", "production", "memory", "kv"], 2))
        self.assertNotIn("production", study.VARIANTS)
        for rows in ([trial("base"), trial("production")], [trial("base"), production(block=2)]):
            with self.assertRaises(ValueError):
                study.summarize(rows, LIVE, 1, "speed")
        for update in (dict(repack=""), dict(repack="CPU_REPACK_4x8")):
            row = production()
            row["load"].update(update)
            with self.assertRaises(ValueError):
                study.parse_trial(output(row), "production", "speed", 0, 2048)
        rows = [trial("base"), production(), production(block=2), trial("base", block=2)]
        rows[-1]["history"][0]["decoded"] -= 1
        self.assertEqual(study.summarize(rows, LIVE, 2, "speed"), {"status": "parity_failed"})
        rows[-1]["history"][0]["buffers"] = 1
        with self.assertRaises(ValueError):
            study.summarize(rows, LIVE, 2, "speed")

    def test_lifecycle_compares_placement_and_full_output_after_cancellation(self):
        rows = [trial("base", "lifecycle"), production("lifecycle")]
        self.assertEqual(study.summarize(rows, LIVE, 1, "lifecycle"), {"status": "matched"})
        for stage, changes in (("load", dict(engine="different")), ("load", dict(layers=8)),
                               ("load", dict(context=4096)), ("load", dict(model="other.gguf")),
                               ("turn", dict(content_sha256="f" * 64)), ("turn", dict(reasoning_sha256="f" * 64)),
                               ("turn", dict(used=201)), ("turn", dict(events_sha256="f" * 64)),
                               ("turn", dict(stop=1, tokens=2, reply_ms=112))):
            rows[-1] = production("lifecycle")
            record = rows[-1]["load"] if stage == "load" else rows[-1]["turns"][3]
            record.update(changes)
            self.assertEqual(study.summarize(rows, LIVE, 1, "lifecycle"), {"status": "parity_failed"})
        rows[-1] = production("lifecycle")
        rows[-1]["end"]["thermal"] = 2
        self.assertEqual(study.summarize(rows, LIVE, 1, "lifecycle"), {"status": "thermal_change"})

    @patch("cpp_study.time.sleep")
    @patch("cpp_study.subprocess.check_output")
    def test_live_cli_alternates_packages_and_verifies_both_apks_and_models_before_and_after(self, shell, _sleep):
        with TemporaryDirectory() as temp:
            root = Path(temp)
            model, base, prod = root / MODEL, root / "study.apk", root / "production.apk"
            model.write_bytes(b"model")
            for apk in (base, prod):
                with ZipFile(apk, "w") as z:
                    z.writestr("lib/arm64-v8a/libllama_runner.so", apk.name.encode())
            checks = ["package:/data/app/a.apk", study.digest(base), study.digest(model),
                      "package:/data/app/b.apk", study.digest(prod), study.digest(model)]
            responses = [*checks, "Pixel 9", "17"]
            rows = [trial("base"), production(), production(block=2), trial("base", block=2)]
            for pid, (row, load_ms) in enumerate(zip(rows, (100, 80, 400, 200)), 123):
                row["load"]["load_ms"] = load_ms
                logs = "\n".join("stage=HISTORY cached={cached} reused={reused} decoded={decoded} buffers={buffers}".format(**h)
                                 for h in row.get("history", []))
                responses.extend(["Thermal Status: 0", "temperature: 310",
                                  output(row).replace('"pid": 123', f'"pid": {pid}'), logs])
            shell.side_effect = [*responses, *checks]
            args = ["--serial", "test", "--apk", str(base), "--model", str(model),
                    "--production-apk", str(prod), "--blocks", "2", "--output"]
            dest = root / "paired.json"
            with patch("builtins.print"):
                self.assertEqual(study.main([*args, str(dest)]), 0)
            result = json.loads(dest.read_text())
            self.assertEqual(result["samples"], rows)
            self.assertEqual(result["variants"], list(LIVE))
            self.assertEqual(result["apk_sha256"], study.digest(base))
            self.assertEqual(result["native_sha256"], study.native_hashes(base))
            self.assertEqual(result["production_apk_sha256"], study.digest(prod))
            self.assertEqual(result["production_native_sha256"], study.native_hashes(prod))
            self.assertAlmostEqual(result["metrics"]["load_ms"]["production"]["paired_percent"], 40)
            commands = [call.args[0][-1] for call in shell.call_args_list]
            launches = [cmd for cmd in commands if cmd.startswith("am instrument")]
            self.assertEqual(len(launches), 4)
            for command, variant in zip(launches, ("base", "production", "production", "base")):
                package = study.PACKAGE if variant == "base" else study.PRODUCTION_PACKAGE
                self.assertIn(f"-e variant {variant} ", command)
                self.assertTrue(command.endswith(f"{package}/com.debanshu777.caraml.benchmark.CppStudy"))
            self.assertEqual(commands[:6], commands[-6:])
            for package in (study.PACKAGE, study.PRODUCTION_PACKAGE):
                self.assertEqual(commands.count(f"run-as {package} sha256sum files/benchmarks/{MODEL}"), 2)
            for name in ("a", "b"):
                self.assertEqual(commands.count(f"sha256sum /data/app/{name}.apk"), 2)

            for index in (1, 2, 4, 5):
                changed = checks.copy()
                changed[index] = "0" * 64
                shell.side_effect = [*responses, *changed]
                dest = root / f"changed-{index}.json"
                with patch("builtins.print"), self.assertRaises(ValueError):
                    study.main([*args, str(dest)])
                self.assertEqual(json.loads(dest.read_text())["status"], "incomplete")


class ArchivedPixelTest(unittest.TestCase):
    def test_pixel_reports_reproduce_from_fresh_process_records(self):
        results = Path(__file__).with_name("results")
        for name in ("screen", "packing", "context", "vulkan", "lifecycle", "qwen-lifecycle",
                     "final", "final-lifecycle", "final-qwen", "final-vulkan"):
            with self.subTest(study=name):
                data = json.loads((results / f"pixel9-cpp-{name}-2026-12-26.json").read_text())
                self.assertEqual(data["status"], "matched")
                self.assertNotIn("failure", data)
                self.assertEqual((data["threads"], data["batch"], data["microbatch"], data["temperature"]),
                                 (4, 256, 64, 0))
                for row in data["samples"]:
                    study.validate_trial(row, row["variant"], data["test"], data["gpu_requested"],
                                         data["ctx"], data["model"])
                summary = study.summarize(data["samples"], data["variants"], data["blocks"], data["test"])
                self.assertEqual(summary["status"], data["status"])
                self.assertEqual(summary.get("metrics"), data.get("metrics"))
                if name.startswith("final"):
                    self.assertEqual(data["variants"], ["base", "production"])
                    self.assertNotEqual(data["apk_sha256"], data["production_apk_sha256"])
                    self.assertNotEqual(data["native_sha256"]["libllama_runner.so"],
                                        data["production_native_sha256"]["libllama_runner.so"])
