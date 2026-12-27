"""Cross-check the Pixel logit diagnostics without shipping a GGUF or native runtime."""
import hashlib
import json
from pathlib import Path
import struct
import unittest


RESULTS = Path(__file__).with_name("results")


def digest_ids(ids):
    return hashlib.sha256(struct.pack(f"<{len(ids)}i", *ids)).hexdigest()


def float32(value):
    return struct.unpack("<f", struct.pack("<f", value))[0]


class ResponseEvidenceTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        path = RESULTS / "pixel9-response-divergence-2026-12-26.json"
        cls.record = json.loads(path.read_text(encoding="utf-8"))

    def content_digest(self, ids):
        text = "".join(self.record["sampled_pieces"][str(token)] for token in ids)
        return hashlib.sha256(text.encode("utf-8")).hexdigest()

    def test_reconstructed_replies_match_both_uninstrumented_pairs(self):
        prompt = self.record["input_token_ids"]
        self.assertEqual(len(prompt), 40)
        self.assertEqual(digest_ids(prompt), self.record["input_ids_sha256"])
        for backend, study in (("cpu", "cpu-q6"), ("vulkan", "vk-final")):
            path = RESULTS / f"pixel9-inference-upstream-{study}-2026-12-26.json"
            control = json.loads(path.read_text(encoding="utf-8"))
            self.assertEqual(control["status"], "parity_failed")
            for key in ("model", "model_sha256", "device"):
                self.assertEqual(control[key], self.record[key])
            self.assertEqual(control["ctx"], self.record["profile"]["context"])
            result = self.record["backends"][backend]
            for version, profile in (("old", "pin"), ("new", "candidate:pin")):
                with self.subTest(backend=backend, version=version):
                    trace = result[version]
                    ids = trace["sampled_token_ids"]
                    self.assertEqual(self.content_digest(ids), trace["content_sha256"])
                    self.assertEqual(trace["greedy_mismatches"], 0)
                    samples = [r for r in control["samples"] if r["profile"] == profile]
                    self.assertEqual(len(samples), 2)
                    for row in samples:
                        self.assertEqual(row["load"]["engine"], trace["engine"])
                        self.assertEqual(row["load"]["layers"], result["offloaded_layers"])
                        self.assertEqual(sum(t["tokens"] for t in row["turns"]), trace["steps_checked"])
                        reply = next(t for t in row["turns"] if t["label"] == "speed")
                        self.assertEqual(len(ids), reply["tokens"])
                        self.assertEqual(len(ids) + len(prompt), reply["used"])
                        for key in ("content_sha256", "events_sha256"):
                            self.assertEqual(reply[key], trace[key])

    def test_first_difference_and_shared_prefix(self):
        for backend, first in (("cpu", 47), ("vulkan", 44)):
            with self.subTest(backend=backend):
                result = self.record["backends"][backend]
                old, new = (result[v]["sampled_token_ids"] for v in ("old", "new"))
                differences = [i for i, (x, y) in enumerate(zip(old, new, strict=True), 1) if x != y]
                self.assertEqual(differences[0], first)
                if backend == "vulkan":
                    self.assertEqual(differences, [44])
                self.assertEqual(result["first_different_token"], first)
                prefix = old[:first - 1]
                self.assertEqual(len(prefix), result["identical_prefix_tokens"])
                self.assertEqual(digest_ids(prefix), result["identical_prefix_ids_sha256"])
                self.assertEqual(self.content_digest(prefix), result["identical_prefix_content_sha256"])

    def test_pixel_cache_trials_keep_the_upgraded_engine_reply(self):
        reference = self.record["backends"]["vulkan"]["new"]
        for trial, state in (("first", "empty"), ("repeat", "populated")):
            with self.subTest(trial=trial):
                path = RESULTS / f"pixel9-inference-vulkan-{trial}-2026-12-26.json"
                study = json.loads(path.read_text())
                self.assertEqual(study["status"], "matched")
                self.assertEqual(study["candidate_shader_cache"], state)
                self.assertEqual(study["model_sha256"], self.record["model_sha256"])
                control, candidate = study["native_sha256"].values()
                self.assertEqual(control.keys(), candidate.keys())
                self.assertEqual([k for k in control if control[k] != candidate[k]], ["libggml-vulkan.so"])
                for row in study["samples"]:
                    self.assertEqual(row["load"]["engine"], reference["engine"])
                    main = next(turn for turn in row["turns"] if turn["label"] == "speed")
                    for key in ("content_sha256", "events_sha256"):
                        self.assertEqual(main[key], reference[key])

    def test_memory_probes_match_the_uninstrumented_reply_and_keep_decode_replay(self):
        diagnostics = json.loads((RESULTS / "pixel9-vulkan-capture-diagnostics-2026-12-26.json").read_text())
        reference = self.record["backends"]["vulkan"]["new"]
        trials = {row["name"]: row for row in diagnostics["trials"]}
        self.assertEqual(diagnostics["model_sha256"], self.record["model_sha256"])
        for row in trials.values():
            with self.subTest(name=row["name"]):
                self.assertEqual(row["layers"], self.record["backends"]["vulkan"]["offloaded_layers"])
                warmup, speed, follow = row["turns"]
                self.assertEqual(speed["content_sha256"], reference["content_sha256"])
                self.assertEqual(speed["events_sha256"], reference["events_sha256"])
                self.assertEqual(warmup["replay"]["captures"], 1)
                self.assertEqual(speed["replay"]["captures"], 2 if row["name"] == "empty" else 1)
                self.assertEqual(speed["replay"]["captures"], follow["replay"]["captures"])
                self.assertTrue(any(t["thermal"] for t in row["turns"]))
        self.assertEqual(trials["target-first"]["vulkan_sha256"], trials["target-hit"]["vulkan_sha256"])
        self.assertEqual(trials["target-first"]["shader_compiler"]["saved"],
                         sum(trials["target-hit"]["shader_compiler"].values()))

    def test_shared_vulkan_backend_keeps_the_sd_turbo_image(self):
        path = RESULTS.parents[1] / "diffusion/results/pixel9-sd-turbo-upstream-2026-12-26.json"
        earlier = json.loads(path.read_text())
        study = json.loads((path.parent / "pixel9-vulkan-sd-turbo-2026-12-26.json").read_text())
        chat = json.loads((RESULTS / "pixel9-inference-vulkan-repeat-2026-12-26.json").read_text())
        for key in ("device", "model", "prompt", "seed"):
            self.assertEqual(study[key], earlier[key])
        control = earlier["trials"]["sd-final"]["events"]
        for name in ("sd-cache", "sd-reuse"):
            with self.subTest(trial=name):
                trial = study["trials"][name]
                self.assertTrue(trial["success"])
                self.assertEqual(trial["apk_sha256"], [chat["apk_sha256"]["com.debanshu777.caraml.cppstudytune"]])
                events = trial["events"]
                for key in ("backend", "sampler", "steps", "size", "prediction", "scheduler", "vae_cpu"):
                    self.assertEqual(events[0][key], control[0][key])
                self.assertEqual(events[-1]["event"], "generation")
                self.assertEqual(events[-1]["sha256"], control[-1]["sha256"])

    def test_split_token_wins_after_the_configured_repetition_penalty(self):
        config = self.record["profile"]
        self.assertEqual(config["temperature"], 0)
        self.assertEqual((config["penalty_last_n"], config["penalty_repeat"]), (64, 1.1))
        penalty = float32(config["penalty_repeat"])
        for backend, result in self.record["backends"].items():
            index = result["first_different_token"] - 1
            for version in ("old", "new"):
                with self.subTest(backend=backend, version=version):
                    trace = result[version]
                    ids = trace["sampled_token_ids"]
                    history = ids[max(0, index - config["penalty_last_n"]):index]
                    winner, other = trace["top_two_after_penalty"]
                    choices = {result[v]["selected_token"] for v in ("old", "new")}
                    self.assertEqual({winner["id"], other["id"]}, choices)
                    self.assertEqual(trace["selected_token"], ids[index])
                    self.assertEqual(winner["id"], ids[index])
                    self.assertEqual(winner["piece"], trace["selected_piece"])
                    for item in (winner, other):
                        self.assertEqual(item["piece"], self.record["sampled_pieces"][str(item["id"])])
                        seen = item["id"] in history
                        self.assertEqual(item["previously_seen"], seen)
                        score = float32(item["raw_logit"])
                        if seen:
                            score = float32(score / penalty if score > 0 else score * penalty)
                        self.assertAlmostEqual(score, item["adjusted_logit"], places=7)
                    margin = winner["adjusted_logit"] - other["adjusted_logit"]
                    self.assertGreater(margin, 0)
                    self.assertAlmostEqual(margin, trace["adjusted_margin"], places=7)
