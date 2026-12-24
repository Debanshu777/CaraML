#!/usr/bin/env python3
"""Run onboarding setup and offline chat and speech in the isolated Android benchmark app."""

import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import subprocess
import threading
import time
import uuid
import wave
from zipfile import ZipFile

from source_archive import archive_untracked_sources
from ui import battery_temperature, thermal_status


ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "com.debanshu777.caraml.benchmark"
TEST_PACKAGE = f"{PACKAGE}.tests"
JOURNEY = f"{TEST_PACKAGE}.OnboardingModelJourney"
APK = ROOT / "app/androidApp/build/outputs/apk/benchmark/androidApp-benchmark.apk"
TEST_APK = ROOT / "benchmarks/android/build/outputs/apk/benchmark/android-benchmark.apk"
TAG = "CaraMLOnboardingJourney"
SPEECH_TAG = "CaraMLOnboardingSpeech"
MEMINFO = re.compile(r"TOTAL PSS:\s+(\d+)\s+TOTAL RSS:\s+(\d+)")
NETWORK = re.compile(r"^Active default network:\s*(\S+)", re.MULTILINE)


def word_error_rate(reference, actual):
    expected, observed = (re.findall(r"\b[\w']+\b", text.lower()) for text in (reference, actual))
    if not expected:
        raise ValueError("The transcription reference must contain at least one word")
    distances = list(range(len(observed) + 1))
    for row, wanted in enumerate(expected, 1):
        next_row = [row]
        for index, heard in enumerate(observed, 1):
            next_row.append(min(distances[index] + 1, next_row[-1] + 1,
                                distances[index - 1] + (wanted != heard)))
        distances = next_row
    return distances[-1] / len(expected)


def require_steps(events, phase, microphone):
    dictation_steps = ["recording", "dictation"] if microphone else []
    expected = {
        "offlineWelcome": ["offlineWelcome", "offlineQueued"],
        "install": ["installed", "chatHandoff"],
        "nativeSpeechFixture": ["nativeSpeechFixture"],
        "cancelDictation": ["recording", "dictationCancelled"],
        "offlineChat": ["offlineReady", "chat", *dictation_steps, "chat", "playback", "playbackStopped"],
    }[phase]
    observed = [event["event"] for event in events]
    if observed != expected:
        raise RuntimeError(f"{phase} recorded steps {observed}, expected {expected}")


def speech_metrics(trial):
    ui = {event["event"]: event for event in trial["events"]}
    checkpoints = trial["speechEvents"]
    metrics = {}
    for metric, user_event, checkpoint in (
        ("tapToFirstPcmWriteMs", "playback", "first_audio_written"),
        ("tapToPlaybackStopMs", "playbackStopped", "playback_stopped"),
        ("tapToFinalTranscriptMs", "dictation", "transcription_completed:"),
    ):
        if user_event not in ui:
            continue
        action = ui[user_event]
        start = action["tapElapsedRealtimeMs"]
        finish = next((event["elapsedRealtimeMs"] for event in checkpoints
                       if event["event"].startswith(checkpoint)
                       and start <= event["elapsedRealtimeMs"] <= action["elapsedRealtimeMs"] + 1_000), None)
        metrics[metric] = None if finish is None else finish - start
    return metrics


def native_packaging(apk):
    result = {}
    with ZipFile(apk) as archive:
        for abi in ("arm64-v8a", "x86_64"):
            files = [entry for entry in archive.infolist() if entry.filename.startswith(f"lib/{abi}/")]
            for library in ("libsherpa-onnx-jni.so", "libonnxruntime.so"):
                if sum(entry.filename == f"lib/{abi}/{library}" for entry in files) != 1:
                    raise RuntimeError(f"Expected exactly one {library} for {abi} in the onboarding APK")
            if any(entry.filename == f"lib/{abi}/libwhisper_runner.so" for entry in files):
                raise RuntimeError(f"Standalone whisper.cpp runtime found for {abi} in the onboarding APK")
            result[abi] = sum(entry.file_size for entry in files)
    return result


class Pixel:
    def __init__(self, serial):
        self.adb = ["adb", "-s", serial]

    def capture(self, *command, timeout=15):
        return subprocess.check_output([*self.adb, *command], text=True, timeout=timeout).strip()

    def shell(self, *command):
        return self.capture("shell", *command)

    def snapshot(self):
        return {"battery": self.shell("dumpsys", "battery"), "thermal": self.shell("dumpsys", "thermalservice")}

    def wait_until_cool(self, maximum_celsius):
        deadline = time.monotonic() + 300
        waiting = False
        while time.monotonic() < deadline:
            snapshot = self.snapshot()
            temperature = battery_temperature(snapshot)
            status = thermal_status(snapshot)
            if status == 0 and temperature is not None and temperature <= maximum_celsius:
                return snapshot
            if not waiting:
                print(f"Waiting for thermal status 0 and battery at or below {maximum_celsius:g} °C", flush=True)
                waiting = True
            time.sleep(10)
        raise RuntimeError("The Pixel did not reach the benchmark starting temperature within five minutes")

    def radio_state(self):
        return {key: self.shell("settings", "get", "global", key)
                for key in ("airplane_mode_on", "wifi_on", "mobile_data")}

    def set_offline(self):
        self.shell("cmd", "connectivity", "airplane-mode", "enable")
        self.shell("svc", "wifi", "disable")
        self.shell("svc", "data", "disable")
        self.wait_for_network(online=False)

    def wait_for_network(self, online):
        deadline = time.monotonic() + 30
        while time.monotonic() < deadline:
            state = NETWORK.search(self.shell("dumpsys", "connectivity"))
            if state and (state[1].lower() not in {"none", "null", "-1"}) == online:
                return state[1]
            time.sleep(0.5)
        raise RuntimeError(f"Could not confirm default network with online={online}")

    def restore_radios(self, previous):
        self.shell("cmd", "connectivity", "airplane-mode",
                   "enable" if previous["airplane_mode_on"] == "1" else "disable")
        self.shell("svc", "wifi", "enable" if previous["wifi_on"] in {"1", "2"} else "disable")
        self.shell("svc", "data", "enable" if previous["mobile_data"] == "1" else "disable")

    def run_phase(self, phase, output, recording_ms=0, audio_command=None, local_models=False):
        events, samples, failures = [], [], []
        speech_events = []
        finished = threading.Event()
        run_id = uuid.uuid4().hex
        command = ["shell", "am", "instrument", "-w", "-r", "-e", "class", f"{JOURNEY}#{phase}",
                   "-e", "notAnnotation", "com.debanshu777.caraml.benchmark.tests.ProfileGeneration",
                   "-e", "microphoneMillis", str(recording_ms), "-e", "journeyRun", run_id,
                   "-e", "localModels", str(local_models).lower(),
                   f"{TEST_PACKAGE}/androidx.test.runner.AndroidJUnitRunner"]

        def sample_memory():
            while not finished.wait(0.5):
                try:
                    match = MEMINFO.search(self.capture("shell", "dumpsys", "meminfo", PACKAGE, timeout=6))
                    if match:
                        samples.append({"hostMonotonicSeconds": time.monotonic(),
                                        "pssKiB": int(match[1]), "rssKiB": int(match[2])})
                except (OSError, subprocess.SubprocessError) as error:
                    failures.append(f"Memory sampling interrupted: {error}")
                    return

        def read_events():
            for line in logcat.stdout:
                speech = re.fullmatch(
                    r"(\d+) (recording_stopped|transcription_completed:\d+|transcription_cancelled|"
                    r"first_audio_written|playback_finished|playback_stopped)\s*", line)
                if speech:
                    speech_events.append({"event": speech[2], "elapsedRealtimeMs": int(speech[1])})
                    continue
                try:
                    event = json.loads(line)
                except json.JSONDecodeError:
                    continue
                if event.get("run") != run_id:
                    continue
                print(f"{phase}: {event['event']}", flush=True)
                if event["event"] == "recording" and audio_command:
                    try:
                        subprocess.run(audio_command, check=True, timeout=recording_ms / 1000)
                    except (OSError, subprocess.SubprocessError) as error:
                        failures.append(f"Acoustic fixture playback failed: {error}")

        # Starting after the most recent buffered line avoids clearing other device logs.
        logcat = subprocess.Popen([*self.adb, "logcat", "-v", "raw", "-T", "1", "-s", f"{TAG}:I", f"{SPEECH_TAG}:I"],
                                  text=True, stdout=subprocess.PIPE)
        reader = threading.Thread(target=read_events)
        sampler = threading.Thread(target=sample_memory)
        reader.start()
        sampler.start()
        try:
            raw = self.capture(*command, timeout=540 if phase == "install" else 350)
            (output / f"{phase}.txt").write_text(raw + "\n")
            prefix = "INSTRUMENTATION_STATUS: onboardingEvent="
            events = [json.loads(line.removeprefix(prefix)) for line in raw.splitlines()
                      if line.startswith(prefix)]
            if "OK (1 test)" not in raw or "INSTRUMENTATION_CODE: -1" not in raw:
                raise RuntimeError(f"{phase} failed. See {output / (phase + '.txt')}")
        finally:
            finished.set()
            sampler.join()
            logcat.terminate()
            logcat.wait(timeout=10)
            reader.join()
            logcat.stdout.close()
            (output / f"{phase}.json").write_text(json.dumps(
                {"events": events, "speechEvents": speech_events, "sampledMemory": samples, "errors": failures},
                indent=2) + "\n")
        if failures:
            raise RuntimeError("; ".join(failures))
        require_steps(events, phase, recording_ms > 0)
        return {"events": events, "speechEvents": speech_events, "samples": len(samples),
                "peakSampledPssKiB": max((s["pssKiB"] for s in samples), default=None),
                "peakSampledRssKiB": max((s["rssKiB"] for s in samples), default=None)}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Authorized, unlocked USB Android device")
    parser.add_argument("--skip-build", action="store_true")
    parser.add_argument("--reuse-install", action="store_true", help="Keep the benchmark app’s existing installed pack and skip setup checks")
    parser.add_argument("--trials", type=int, default=3, choices=range(1, 11), metavar="1..10")
    parser.add_argument("--max-start-temperature", type=float, default=35.0)
    parser.add_argument("--fixture", type=Path, help="16 kHz mono 16-bit PCM WAV for the direct and acoustic speech checks")
    parser.add_argument("--local-models", type=Path, help="Use pinned model files from this directory for an offline engine-only check")
    parser.add_argument("--reference", help="Transcript of the clip, or phrase spoken manually when prompted")
    parser.add_argument("--recording-ms", type=int, default=8_000)
    args = parser.parse_args(argv)
    if not 20 <= args.max_start_temperature <= 40:
        parser.error("--max-start-temperature must be between 20 and 40 °C")
    if args.fixture and (not args.fixture.is_file() or not args.reference):
        parser.error("--fixture needs an existing audio file and --reference")
    if args.local_models and (not args.local_models.is_dir() or not args.fixture or args.reuse_install):
        parser.error("--local-models needs a directory and --fixture and is separate from --reuse-install")
    if not 1_000 <= args.recording_ms <= 25_000:
        parser.error("--recording-ms must be between 1000 and 25000")
    fixture_pcm = None
    if args.fixture:
        try:
            with wave.open(str(args.fixture), "rb") as fixture:
                if (fixture.getnchannels(), fixture.getsampwidth(), fixture.getframerate()) != (1, 2, 16_000):
                    parser.error("--fixture must be a mono 16-bit PCM WAV at 16 kHz")
                if not 3_200 <= fixture.getnframes() <= min(30_000, args.recording_ms - 500) * 16:
                    parser.error("--fixture must fit the recording window with 500 ms of slack")
                fixture_pcm = fixture.readframes(fixture.getnframes())
        except (wave.Error, EOFError) as error:
            parser.error(f"Invalid WAV fixture: {error}")
    audio = ["afplay", str(args.fixture.resolve())] if args.fixture else None
    if args.reference:
        word_error_rate(args.reference, "")

    pixel = Pixel(args.serial)
    if pixel.capture("get-state") != "device" or not pixel.capture("get-devpath").startswith("usb:"):
        parser.error("Use an authorized USB device so toggling its radios cannot disconnect ADB")
    output = ROOT / "build/benchmark-results/onboarding" / datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S.%fZ")
    output.mkdir(parents=True)
    print(output, flush=True)
    metadata = {"schemaVersion": 1, "device": pixel.shell("getprop", "ro.build.fingerprint"),
                "reference": args.reference, "trialCount": args.trials, "phases": {},
                "trials": [], "freshSetup": not args.reuse_install, "functionalPass": False,
                "fullOfflineJourney": False}
    original = pixel.radio_state()
    timeout_before = pixel.shell("settings", "get", "system", "screen_off_timeout")
    if original["airplane_mode_on"] not in {"0", "1"} or original["wifi_on"] not in {"0", "1", "2"} or original["mobile_data"] not in {"0", "1"}:
        parser.error(f"Cannot safely restore unexpected radio settings {original}")
    try:
        if not args.local_models:
            pixel.wait_for_network(online=True)
        pixel.shell("settings", "put", "system", "screen_off_timeout", "1800000")
        if not args.skip_build:
            with (output / "build.txt").open("w") as build_log:
                subprocess.run([str(ROOT / "gradlew"), "-PonboardingSpeechTrace=true",
                                ":app:androidApp:assembleBenchmark",
                                ":benchmarks:android:assembleBenchmark"], cwd=ROOT,
                               stdout=build_log, stderr=subprocess.STDOUT, check=True)
        metadata["apkBytes"] = APK.stat().st_size
        metadata["apkUnpackedNativeBytes"] = native_packaging(APK)
        with APK.open("rb") as file:
            metadata["apkSha256"] = hashlib.file_digest(file, "sha256").hexdigest()
        metadata["gitRevision"] = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
        (output / "working-tree.patch").write_bytes(subprocess.check_output(["git", "diff", "HEAD", "--binary"], cwd=ROOT))
        metadata["untrackedSourceArchive"] = archive_untracked_sources(ROOT, output)
        pixel.capture("install", "-r", "-t", str(APK), timeout=120)
        pixel.capture("install", "-r", "-t", str(TEST_APK), timeout=120)
        if args.local_models:
            metadata["freshSetup"] = False
            upload_fixture(pixel, output, fixture_pcm, args.local_models)
            pixel.set_offline()
            pixel.shell("am", "force-stop", PACKAGE)
            fixture = pixel.run_phase("nativeSpeechFixture", output, local_models=True)
            measurement = fixture["events"][0]["measurement"]
            measurement["wordErrorRate"] = word_error_rate(args.reference, measurement["transcript"])
            metadata["phases"]["nativeSpeechFixture"] = fixture
            metadata["functionalPass"] = True
            metadata["measurementValid"] = fixture["samples"] > 0
            metadata["arithmeticPass"] = all(
                bool(re.fullmatch(r"\s*5[.!]?\s*", turn["reply"]))
                for turn in measurement["chat"]["turns"]
            )
            return 0 if metadata["measurementValid"] and metadata["arithmeticPass"] else 1
        if not args.reuse_install:
            if pixel.shell("pm", "clear", PACKAGE) != "Success":
                raise RuntimeError("Could not reset the isolated benchmark app")
            pixel.set_offline()
            metadata["phases"]["offlineWelcome"] = pixel.run_phase("offlineWelcome", output)
            pixel.shell("am", "force-stop", PACKAGE)
            pixel.restore_radios(original)
            pixel.wait_for_network(online=True)
            metadata["phases"]["install"] = pixel.run_phase("install", output)
        pixel.set_offline()
        if args.reference and not audio:
            print(f'When each trial reports recording, speak: "{args.reference}"', flush=True)
        for number in range(1, args.trials + 1):
            trial_dir = output / f"trial-{number}"
            trial_dir.mkdir()
            pixel.shell("am", "force-stop", PACKAGE)
            before = pixel.wait_until_cool(args.max_start_temperature)
            temperature = battery_temperature(before)
            pixel.wait_for_network(online=False)
            trial = pixel.run_phase("offlineChat", trial_dir, args.recording_ms if args.reference else 0, audio)
            pixel.wait_for_network(online=False)
            after = pixel.snapshot()
            trial.update(startBatteryTemperatureC=temperature, endBatteryTemperatureC=battery_temperature(after),
                         timingValid=thermal_status(after) == 0 and trial["samples"] > 0)
            trial["speechMetrics"] = speech_metrics(trial)
            trial["timingValid"] &= all(value is not None for value in trial["speechMetrics"].values())
            cold_chat = next(event for event in trial["events"] if event.get("kind") == "cold")
            trial["arithmeticPass"] = bool(re.fullmatch(r"\s*5[.!]?\s*", cold_chat["reply"]))
            if args.reference:
                transcript = next(event["transcript"] for event in trial["events"] if event["event"] == "dictation")
                trial["wordErrorRate"] = word_error_rate(args.reference, transcript)
            metadata["trials"].append(trial)
        if fixture_pcm is not None:
            pixel.shell("am", "force-stop", PACKAGE)
            cancellation = pixel.run_phase("cancelDictation", output, args.recording_ms, audio)
            recording_started = cancellation["events"][0]["elapsedRealtimeMs"]
            speech_events = [event["event"] for event in cancellation["speechEvents"]
                             if event["elapsedRealtimeMs"] >= recording_started]
            if speech_events != ["recording_stopped", "transcription_cancelled"]:
                raise RuntimeError(f"Unexpected cancelled dictation trace: {speech_events}")
            metadata["phases"]["cancelDictation"] = cancellation
            upload_fixture(pixel, output, fixture_pcm)
            metadata["fixturePcmSha256"] = hashlib.sha256(fixture_pcm).hexdigest()
            pixel.shell("am", "force-stop", PACKAGE)
            fixture = pixel.run_phase("nativeSpeechFixture", output)
            measurement = fixture["events"][0]["measurement"]
            measurement["wordErrorRate"] = word_error_rate(args.reference, measurement["transcript"])
            metadata["phases"]["nativeSpeechFixture"] = fixture
        metadata["functionalPass"] = True
        metadata["fullOfflineJourney"] = bool(args.reference)
        metadata["measurementValid"] = all(trial["timingValid"] for trial in metadata["trials"])
        metadata["arithmeticPass"] = all(trial["arithmeticPass"] for trial in metadata["trials"])
    finally:
        try:
            pixel.restore_radios(original)
            metadata["radioStateRestored"] = pixel.radio_state() == original
        finally:
            if timeout_before == "null":
                pixel.shell("settings", "delete", "system", "screen_off_timeout")
            else:
                pixel.shell("settings", "put", "system", "screen_off_timeout", timeout_before)
            (output / "run.json").write_text(json.dumps(metadata, indent=2) + "\n")
    return 0 if metadata["measurementValid"] and metadata["arithmeticPass"] and metadata["radioStateRestored"] else 1


def upload_fixture(pixel, output, pcm, local_models=None):
    fixture_file = output / "onboarding-fixture.pcm"
    fixture_file.write_bytes(pcm)
    device_root = f"/sdcard/Android/data/{PACKAGE}/files"
    pixel.shell("mkdir", "-p", device_root)
    pixel.capture("push", str(fixture_file), f"{device_root}/{fixture_file.name}")
    if local_models:
        destination = f"{device_root}/onboarding-models-fixture"
        pixel.shell("mkdir", "-p", destination)
        for filename in ("SmolLM2-135M-Instruct-Q4_K_M.gguf",
                         "tiny-encoder.int8.onnx", "tiny-decoder.int8.onnx", "tiny-tokens.txt",
                         "model.int8.onnx", "voices.bin", "tokens.txt", "lexicon-en-us.txt"):
            file = local_models / filename
            if not file.is_file():
                raise RuntimeError(f"Missing local onboarding fixture {file}")
            pixel.capture("push", str(file), f"{destination}/{filename}", timeout=120)


if __name__ == "__main__":
    raise SystemExit(main())
