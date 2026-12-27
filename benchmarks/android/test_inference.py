"""Offline regression checks for Android inference screens."""
from contextlib import redirect_stderr
from io import StringIO
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import inference


SCREEN = Path(__file__).with_name("results") / "pixel9-inference-cpu-screen-2026-12-26.json"
PHASES = ("start", "loaded", "warm", "generated", "unloaded", "shutdown")


def pair():
    record = json.loads(SCREEN.read_text())
    record.pop("metrics")
    record["profiles"] = ["stock", "pin"]
    record["samples"] = [r for r in record["samples"] if r["profile"] in record["profiles"]]
    return record


def snapshots():
    return [dict(phase=phase, total=400, pss=dict(code=150, anonymous=250)) for phase in PHASES]


class InferenceTest(unittest.TestCase):
    def test_saved_studies_reproduce_including_rejected_configurations(self):
        studies = sorted(SCREEN.parent.glob("pixel9-inference-*-2026-12-26.json"))
        self.assertIn(SCREEN, studies)
        for path in studies:
            with self.subTest(path=path.name):
                record = json.loads(path.read_text())
                saved = {key: record[key] for key in ("status", "metrics") if key in record}
                self.assertEqual(inference.summarize(record), saved)

    def test_balanced_blocks_and_selected_presets_are_required(self):
        for change in ("missing", "swap", "block", "preset", "duplicate"):
            with self.subTest(change=change), self.assertRaises(ValueError):
                record = pair()
                rows = record["samples"]
                if change == "missing":
                    rows.pop()
                elif change == "swap":
                    rows[2], rows[3] = rows[3], rows[2]
                elif change == "block":
                    rows[-1]["block"] = 1
                elif change == "preset":
                    rows[-1]["load"]["probe"]["preset"] = "pin"
                else:
                    record["profiles"] = ["stock", "stock"]
                inference.summarize(record)

    def test_metrics_pair_within_blocks_before_taking_the_median(self):
        record = pair()
        rows = record["samples"]
        self.assertEqual([r["profile"] for r in rows], ["stock", "pin", "pin", "stock"])
        for row, ms in zip(rows, (100, 80, 400, 200), strict=True):
            row["load"]["load_ms"] = ms
        metric = inference.summarize(record)["metrics"]["load_ms"]
        self.assertEqual(metric["medians"], {"stock": 150, "pin": 240})
        self.assertAlmostEqual(metric["pin"]["paired_percent"], 40)  # median of -20% and +100%
        self.assertEqual(metric["pin"]["lower"], 1)

    def test_startup_is_measured_from_the_first_prompt_and_excluded_on_drift(self):
        record = pair()
        self.assertNotIn("cold_first_ms", inference.summarize(record)["metrics"])
        record["measure_startup"] = True
        for row in record["samples"]:
            row["load"].update(init_ms=10, load_ms=20)
        metrics = inference.summarize(record)["metrics"]
        for name in record["profiles"]:
            cold = [r["turns"][0]["first_ms"] for r in record["samples"] if r["profile"] == name]
            self.assertAlmostEqual(metrics["cold_first_ms"]["medians"][name], sum(cold) / len(cold))
            self.assertAlmostEqual(metrics["init_to_first_ms"]["medians"][name], 30 + sum(cold) / len(cold))
        record["samples"][0]["turns"][0]["events_sha256"] = "0" * 64
        self.assertEqual(inference.summarize(record), {"status": "parity_failed"})

    def test_shader_cache_requires_the_expected_initial_state_and_published_files(self):
        record = json.loads((SCREEN.parent / "pixel9-inference-upstream-vk-final-2026-12-26.json").read_text())
        record["candidate_shader_cache"] = "empty"
        rows = [r for r in record["samples"] if r["profile"].startswith("candidate:")]
        with self.assertRaisesRegex(ValueError, "shader_files"):
            inference.summarize(record)
        for row in rows:
            row["load"]["shader_files"] = 0
            row["end"]["shader_files"] = 36
        self.assertEqual(inference.summarize(record), {"status": "parity_failed"})
        record["candidate_shader_cache"] = "populated"
        with self.assertRaisesRegex(ValueError, "shader cache state"):
            inference.summarize(record)
        for row in rows:
            row["load"]["shader_files"] = 36
        self.assertEqual(inference.summarize(record), {"status": "parity_failed"})
        rows[-1]["end"]["shader_files"] = 0
        with self.assertRaisesRegex(ValueError, "shader_files"):
            inference.summarize(record)

    def test_candidate_needs_its_own_apk_and_uses_unprefixed_preset(self):
        record = pair()
        record["profiles"][1] = "candidate:pin"
        for row in record["samples"]:
            if row["profile"] == "pin":
                row["profile"] = "candidate:pin"
        with self.assertRaises(ValueError):
            inference.summarize(record)
        record["apk_sha256"][inference.TUNED_PACKAGE] = "a" * 64
        self.assertEqual(inference.summarize(record)["status"], "matched")

    def test_cross_package_comparisons_check_settings_and_native_code(self):
        record = pair()
        record["profiles"] = ["stock", "candidate:stock"]
        pkg = inference.TUNED_PACKAGE
        record["apk_sha256"][pkg] = "1" * 64
        record["native_sha256"][pkg] = {"libllama.so": "2" * 64}
        for row in record["samples"]:
            if row["profile"] == "pin":
                row["profile"] = "candidate:stock"
                row["load"]["probe"].update(preset="stock", mask="", sparseHit=False)
        self.assertEqual(inference.summarize(record)["status"], "matched")
        record["samples"][1]["load"]["probe"]["mask"] = "4-7"
        with self.assertRaisesRegex(ValueError, "configuration changed"):
            inference.summarize(record)
        record["native_sha256"][pkg] = record["native_sha256"][inference.PRODUCTION_PACKAGE]
        with self.assertRaisesRegex(ValueError, "identical native libraries"):
            inference.summarize(record)

    def test_starter_vulkan_rejects_same_partial_placement_in_every_sample(self):
        record = pair()
        record["gpu_requested"] = 99
        for row in record["samples"]:
            row["load"]["layers"] = 1
        with self.assertRaisesRegex(ValueError, "17 starter layers"):
            inference.summarize(record)

    def test_engine_upgrade_requires_explicit_labels_and_identical_outputs(self):
        record = pair()
        record["profiles"] = ["stock", "candidate:stock"]
        record["apk_sha256"][inference.TUNED_PACKAGE] = "1" * 64
        record["native_sha256"][inference.TUNED_PACKAGE] = {"libllama.so": "2" * 64}
        control = record["samples"][0]["load"]
        for row in record["samples"]:
            if row["profile"] == "pin":
                row["profile"] = "candidate:stock"
                row["load"].update(engine="llama.cpp-new", probe=control["probe"].copy())
        self.assertEqual(inference.summarize(record), {"status": "parity_failed"})
        record["expected_engines"] = [control["engine"], "llama.cpp-new"]
        self.assertEqual(inference.summarize(record)["status"], "matched")
        record["samples"][1]["turns"][1]["content_sha256"] = "e" * 64
        self.assertEqual(inference.summarize(record), {"status": "parity_failed"})
        record["samples"][1]["load"]["engine"] = "llama.cpp-unexpected"
        with self.assertRaisesRegex(ValueError, "Unexpected engine version"):
            inference.summarize(record)
        with self.assertRaisesRegex(ValueError, "matching APK presets"):
            inference.validate_engine_pair(["pin", "candidate:stock"], record["expected_engines"])

    def test_any_changed_turn_or_engine_excludes_timing(self):
        for key in ("events_sha256", "content_sha256", "reasoning_sha256", "used", "engine"):
            with self.subTest(key=key):
                record = pair()
                row = record["samples"][-1]
                if key == "engine":
                    row["load"]["engine"] += "-other"
                else:
                    turn = row["turns"][-1]
                    turn[key] = turn[key] + 1 if key == "used" else "f" * 64
                self.assertEqual(inference.summarize(record), {"status": "parity_failed"})

    def test_thermal_change_at_any_stage_excludes_timing(self):
        for index in range(5):
            with self.subTest(index=index):
                record = pair()
                row = record["samples"][-1]
                [row["load"], *row["turns"], row["end"]][index]["thermal"] = 1
                self.assertEqual(inference.summarize(record), {"status": "thermal_change"})

    def test_replay_requires_valid_capture_even_after_thermal_change(self):
        for change in (lambda r: r["native"].pop(), lambda r: r["native"][1].update(tokens=95),
                       lambda r: r["native"][1].update(wait_us=-1), lambda r: r["native"][1].pop("parse_us"),
                       lambda r: r["memory"].pop("VmHWM"), lambda r: r["memory"].update(VmHWM=0),
                       lambda r: r.update(battery_before_c=37.1), lambda r: r.update(battery_before_c=float("nan")),
                       lambda r: r["load"]["probe"].update(threads=2), lambda r: r.update(snapshots=snapshots())):
            with self.subTest(change=change), self.assertRaises(ValueError):
                record = pair()
                record["samples"][0]["end"]["thermal"] = 1
                change(record["samples"][-1])
                inference.summarize(record)

    def test_memory_diagnostics_require_six_ordered_nonempty_phases(self):
        def parse(rows):
            return inference.memory_records("\n".join("CARAML_MEMORY " + json.dumps(r) for r in rows))

        rows = snapshots()
        self.assertEqual(parse(rows), rows)
        for bad in (rows[1:], rows + rows[-1:], rows[::-1], [dict(rows[0], total=0), *rows[1:]],
                    [dict(rows[0], pss={}), *rows[1:]], [dict(rows[0], total=float("inf")), *rows[1:]],
                    [dict(rows[0], pss={"code": 400, "art": -1}), *rows[1:]]):
            with self.assertRaises(ValueError):
                parse(bad)
        record = pair()
        record["diagnostic"] = True
        for row in record["samples"]:
            row["snapshots"] = snapshots()
        self.assertEqual(inference.summarize(record), {"status": "matched"})
        record["samples"][-1]["snapshots"].pop()
        with self.assertRaises(ValueError):
            inference.summarize(record)

    def test_optional_settled_and_lifecycle_reload_phases(self):
        phases = snapshots()
        reload = dict(phases[0], phase="beforeReload")
        for tail in ([], [dict(phases[0], phase="settled")]):
            lifecycle = phases[:3] + [reload] + phases[3:] + tail
            inference.validate_memory(phases + tail, "speed")
            inference.validate_memory(phases + tail, "lifecycle")
            inference.validate_memory(lifecycle, "lifecycle")
            with self.assertRaises(ValueError):
                inference.validate_memory(lifecycle, "speed")
            with self.assertRaises(ValueError):
                inference.validate_memory(phases + [reload] + tail, "lifecycle")

    def test_idle_and_release_require_ordered_phases_and_consistent_allocation_totals(self):
        r = snapshots()
        rows = [*r[:4], dict(r[3], phase="idle"), r[4], dict(r[4], phase="released"), r[5]]
        rows[1].update(ALLOC_BYTES=128, FREE_BYTES=8, LIVE_BYTES=120, PEAK_BYTES=128,
                       SPIRV_BYTES=64, SHADER_COUNT=1)
        inference.validate_memory(rows, "speed")
        with self.assertRaises(ValueError):
            inference.validate_memory(rows[:6] + rows[7:], "speed")
        rows[1]["FREE_BYTES"] = 129
        with self.assertRaises(ValueError):
            inference.validate_memory(rows, "speed")

    def test_native_experiment_requires_matching_apk(self):
        with TemporaryDirectory() as tmp:
            apk = Path(tmp) / "app.apk"
            with ZipFile(apk, "w") as z:
                z.writestr("lib/arm64-v8a/libllama_runner.so", b"runner")
                z.writestr("lib/arm64-v8a/libggml-vulkan.so", b"CARAML_VK_ROWS")
            self.assertEqual(len(inference.native_metadata(apk, ["stock", "rows4"])), 2)
            with self.assertRaises(ValueError):
                inference.native_metadata(apk, ["vkcombined"])
            with self.assertRaises(ValueError):
                inference.native_metadata(apk, ["noReplay"])
            with ZipFile(apk, "a") as z:
                z.writestr("lib/arm64-v8a/libggml.so", b"GGML_VK_DISABLE_GRAPH_REPLAY")
            self.assertEqual(len(inference.native_metadata(apk, ["noReplay"])), 3)

    def test_native_profile_fields_and_order(self):
        line = "I native stage=GENERATION_PROFILE sample_us=1 decode_submit_us=2 wait_us=3 parse_us=4 parse_calls=5 tokens="
        expected = dict(sample_us=1, decode_submit_us=2, wait_us=3, parse_us=4, parse_calls=5)
        self.assertEqual(inference.parse_profile(line + "32\nunrelated\n" + line + "96"),
                         [dict(expected, tokens=32), dict(expected, tokens=96)])
        with self.assertRaises(ValueError):
            inference.parse_profile(line + "96x")

    @patch("inference.subprocess.check_output")
    def test_reject_bad_setup_before_contacting_device(self, shell):
        with TemporaryDirectory() as tmp:
            out = str(Path(tmp) / "results.json")
            apk, model = Path(tmp) / "probe.apk", Path(tmp) / "model.gguf"
            apk.touch()
            model.touch()
            args = ["--serial", "fake", "--apk", str(apk), "--model", str(model), "--output", out]
            for options in (["stock", "stock"], ["stock", "pin", "three"], ["sync"], ["pin3", "--gpu", "99"],
                            ["candidate:stock"], ["stock", "--blocks", "0"], ["stock", "--blocks", "31"],
                            ["stock", "--output", tmp], ["stock", "--model", str(apk)],
                            ["stock", "--apk", str(Path(tmp) / "missing.apk")]):
                with self.subTest(options=options), redirect_stderr(StringIO()), self.assertRaises(SystemExit):
                    inference.main([*args, "--profiles", *options])
            shell.assert_not_called()


if __name__ == "__main__":
    unittest.main()
