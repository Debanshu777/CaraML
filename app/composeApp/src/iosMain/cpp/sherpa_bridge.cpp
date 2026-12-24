#include "sherpa_bridge.h"

#include <cstring>
#include <cstdlib>
#include <new>
#include <vector>

#include "sherpa-onnx/c-api/c-api.h"

extern "C" {

void* caraml_sherpa_create_whisper(const char* encoder, const char* decoder, const char* tokens) {
  if (!encoder || !decoder || !tokens) return nullptr;
  SherpaOnnxOfflineRecognizerConfig config{};
  config.feat_config.sample_rate = 16000;
  config.feat_config.feature_dim = 80;
  config.model_config.whisper.encoder = encoder;
  config.model_config.whisper.decoder = decoder;
  config.model_config.whisper.language = "";
  config.model_config.whisper.task = "transcribe";
  config.model_config.tokens = tokens;
  config.model_config.num_threads = 2;
  config.model_config.provider = "cpu";
  config.decoding_method = "greedy_search";
  return const_cast<SherpaOnnxOfflineRecognizer*>(SherpaOnnxCreateOfflineRecognizer(&config));
}

void caraml_sherpa_destroy_whisper(void* recognizer) {
  if (recognizer) SherpaOnnxDestroyOfflineRecognizer(static_cast<SherpaOnnxOfflineRecognizer*>(recognizer));
}

char* caraml_sherpa_transcribe(void* recognizer, const float* samples, int32_t sample_count, int32_t sample_rate) {
  if (!recognizer || !samples || sample_count <= 0 || sample_rate <= 0) return nullptr;
  auto* handle = static_cast<SherpaOnnxOfflineRecognizer*>(recognizer);
  const SherpaOnnxOfflineStream* stream = SherpaOnnxCreateOfflineStream(handle);
  if (!stream) return nullptr;
  SherpaOnnxAcceptWaveformOffline(stream, sample_rate, samples, sample_count);
  SherpaOnnxDecodeOfflineStream(handle, stream);
  const SherpaOnnxOfflineRecognizerResult* result = SherpaOnnxGetOfflineStreamResult(stream);
  char* output = nullptr;
  if (result && result->text) {
    const size_t size = std::strlen(result->text) + 1;
    output = static_cast<char*>(std::malloc(size));
    if (output) std::memcpy(output, result->text, size);
  }
  if (result) SherpaOnnxDestroyOfflineRecognizerResult(result);
  SherpaOnnxDestroyOfflineStream(stream);
  return output;
}

void caraml_sherpa_free_string(char* value) { std::free(value); }

void* caraml_sherpa_create_kitten(const char* model, const char* voices, const char* tokens, const char* lexicon) {
  if (!model || !voices || !tokens || !lexicon) return nullptr;
  SherpaOnnxOfflineTtsConfig config{};
  config.model.kitten.model = model;
  config.model.kitten.voices = voices;
  config.model.kitten.tokens = tokens;
  config.model.kitten.lexicon = lexicon;
  config.model.kitten.length_scale = 1.0f;
  config.model.num_threads = 2;
  config.model.provider = "cpu";
  config.max_num_sentences = 2;
  config.silence_scale = 0.2f;
  return const_cast<SherpaOnnxOfflineTts*>(SherpaOnnxCreateOfflineTts(&config));
}

void caraml_sherpa_destroy_kitten(void* tts) {
  if (tts) SherpaOnnxDestroyOfflineTts(static_cast<SherpaOnnxOfflineTts*>(tts));
}

int32_t caraml_sherpa_synthesize(void* tts, const char* text, float** samples, int32_t* sample_count) {
  if (!tts || !text || !samples || !sample_count) return 0;
  SherpaOnnxGenerationConfig config{};
  config.sid = 0;
  config.speed = 1.0f;
  const auto* audio = SherpaOnnxOfflineTtsGenerateWithConfig(
      static_cast<SherpaOnnxOfflineTts*>(tts), text, &config, nullptr, nullptr);
  if (!audio || audio->n <= 0 || !audio->samples) {
    if (audio) SherpaOnnxDestroyOfflineTtsGeneratedAudio(audio);
    return 0;
  }
  auto* copy = static_cast<float*>(std::malloc(sizeof(float) * static_cast<size_t>(audio->n)));
  if (!copy) {
    SherpaOnnxDestroyOfflineTtsGeneratedAudio(audio);
    return 0;
  }
  std::memcpy(copy, audio->samples, sizeof(float) * static_cast<size_t>(audio->n));
  *samples = copy;
  *sample_count = audio->n;
  SherpaOnnxDestroyOfflineTtsGeneratedAudio(audio);
  return 1;
}

void caraml_sherpa_free_samples(float* samples) { std::free(samples); }

int32_t caraml_sherpa_tts_sample_rate(void* tts) {
  return tts ? SherpaOnnxOfflineTtsSampleRate(static_cast<SherpaOnnxOfflineTts*>(tts)) : 0;
}

}
