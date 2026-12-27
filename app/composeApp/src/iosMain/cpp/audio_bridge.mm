#import <AVFoundation/AVFoundation.h>
#import <Foundation/Foundation.h>

#include "sherpa_bridge.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <new>
#include <vector>

namespace {
constexpr int32_t kOutputRate = 16000;
constexpr double kMaxCaptureSeconds = 60.0;

struct Capture {
  AVAudioEngine* engine = nil;
  std::mutex mutex;
  std::vector<float> samples;
  double source_rate = 0.0;
  bool running = false;
};

struct Player {
  AVAudioPlayer* audio = nil;
};

void deactivateAudioSession() {
  [[AVAudioSession sharedInstance] setActive:NO
                                withOptions:AVAudioSessionSetActiveOptionNotifyOthersOnDeactivation
                                      error:nullptr];
}

void put16(uint8_t* out, uint16_t value) {
  out[0] = static_cast<uint8_t>(value & 0xff);
  out[1] = static_cast<uint8_t>((value >> 8) & 0xff);
}

void put32(uint8_t* out, uint32_t value) {
  out[0] = static_cast<uint8_t>(value & 0xff);
  out[1] = static_cast<uint8_t>((value >> 8) & 0xff);
  out[2] = static_cast<uint8_t>((value >> 16) & 0xff);
  out[3] = static_cast<uint8_t>((value >> 24) & 0xff);
}
}

extern "C" {

void caraml_audio_request_microphone_permission(caraml_permission_callback callback, void* context) {
  if (!callback) return;
  [AVAudioApplication requestRecordPermissionWithCompletionHandler:^(BOOL granted) {
    callback(granted ? 1 : 0, context);
  }];
}

void* caraml_audio_capture_create(void) { return new (std::nothrow) Capture(); }

int32_t caraml_audio_capture_start(void* opaque) {
  auto* capture = static_cast<Capture*>(opaque);
  if (!capture || capture->running) return 0;
  AVAudioSession* session = [AVAudioSession sharedInstance];
  NSError* error = nil;
  if (![session setCategory:AVAudioSessionCategoryRecord
                       mode:AVAudioSessionModeMeasurement
                    options:0
                      error:&error] ||
      ![session setActive:YES error:&error]) {
    return 0;
  }
  auto* engine = [[AVAudioEngine alloc] init];
  AVAudioInputNode* input = [engine inputNode];
  AVAudioFormat* format = [input inputFormatForBus:0];
  if (!format || format.sampleRate <= 0.0 || format.channelCount == 0 || format.commonFormat != AVAudioPCMFormatFloat32) {
    deactivateAudioSession();
    return 0;
  }
  capture->engine = engine;
  capture->source_rate = format.sampleRate;
  capture->samples.clear();
  capture->running = true;
  [input installTapOnBus:0 bufferSize:2048 format:format block:^(AVAudioPCMBuffer* buffer, AVAudioTime*) {
    float* const* channels = buffer.floatChannelData;
    if (!channels || buffer.frameLength == 0) return;
    const uint32_t channel_count = buffer.format.channelCount;
    std::lock_guard<std::mutex> lock(capture->mutex);
    const size_t max_samples = static_cast<size_t>(capture->source_rate * kMaxCaptureSeconds);
    const size_t count = std::min<size_t>(buffer.frameLength, max_samples - capture->samples.size());
    for (size_t frame = 0; frame < count; ++frame) {
      float mixed = 0.0f;
      for (uint32_t channel = 0; channel < channel_count; ++channel) mixed += channels[channel][frame];
      capture->samples.push_back(std::clamp(mixed / static_cast<float>(channel_count), -1.0f, 1.0f));
    }
  }];
  [engine prepare];
  if (![engine startAndReturnError:&error]) {
    [input removeTapOnBus:0];
    capture->running = false;
    capture->engine = nil;
    deactivateAudioSession();
    return 0;
  }
  return 1;
}

float* caraml_audio_capture_stop(void* opaque, int32_t* sample_count) {
  auto* capture = static_cast<Capture*>(opaque);
  if (!capture || !capture->running || !sample_count) return nullptr;
  [capture->engine stop];
  [[capture->engine inputNode] removeTapOnBus:0];
  capture->engine = nil;
  capture->running = false;
  deactivateAudioSession();

  std::vector<float> source;
  double source_rate = 0.0;
  {
    std::lock_guard<std::mutex> lock(capture->mutex);
    source.swap(capture->samples);
    source_rate = capture->source_rate;
  }
  if (source.empty() || source_rate <= 0.0) return nullptr;
  const size_t output_count = static_cast<size_t>(std::floor(source.size() * kOutputRate / source_rate));
  if (output_count == 0 || output_count > static_cast<size_t>(INT32_MAX)) return nullptr;
  auto* output = static_cast<float*>(std::malloc(output_count * sizeof(float)));
  if (!output) return nullptr;
  for (size_t i = 0; i < output_count; ++i) {
    const double position = static_cast<double>(i) * source_rate / kOutputRate;
    const size_t left = std::min(static_cast<size_t>(position), source.size() - 1);
    const size_t right = std::min(left + 1, source.size() - 1);
    const float fraction = static_cast<float>(position - left);
    output[i] = source[left] + (source[right] - source[left]) * fraction;
  }
  *sample_count = static_cast<int32_t>(output_count);
  return output;
}

void caraml_audio_capture_destroy(void* opaque) {
  auto* capture = static_cast<Capture*>(opaque);
  if (!capture) return;
  if (capture->running) {
    int32_t ignored_count = 0;
    float* ignored_samples = caraml_audio_capture_stop(capture, &ignored_count);
    std::free(ignored_samples);
  }
  delete capture;
}

void caraml_audio_free_samples(float* samples) { std::free(samples); }

void* caraml_audio_player_create(const float* samples, int32_t sample_count, int32_t sample_rate) {
  if (!samples || sample_count <= 0 || sample_rate < 8000 || sample_rate > 96000) return nullptr;
  const uint64_t data_bytes = static_cast<uint64_t>(sample_count) * sizeof(int16_t);
  if (data_bytes > UINT32_MAX - 36) return nullptr;
  std::vector<uint8_t> wave(static_cast<size_t>(44 + data_bytes), 0);
  std::memcpy(wave.data(), "RIFF", 4);
  put32(wave.data() + 4, static_cast<uint32_t>(36 + data_bytes));
  std::memcpy(wave.data() + 8, "WAVEfmt ", 8);
  put32(wave.data() + 16, 16);
  put16(wave.data() + 20, 1);
  put16(wave.data() + 22, 1);
  put32(wave.data() + 24, static_cast<uint32_t>(sample_rate));
  put32(wave.data() + 28, static_cast<uint32_t>(sample_rate * 2));
  put16(wave.data() + 32, 2);
  put16(wave.data() + 34, 16);
  std::memcpy(wave.data() + 36, "data", 4);
  put32(wave.data() + 40, static_cast<uint32_t>(data_bytes));
  auto* pcm = reinterpret_cast<int16_t*>(wave.data() + 44);
  for (int32_t i = 0; i < sample_count; ++i) {
    const float scaled = std::clamp(samples[i], -1.0f, 1.0f) * 32767.0f;
    pcm[i] = static_cast<int16_t>(std::lrint(scaled));
  }
  NSData* data = [NSData dataWithBytes:wave.data() length:wave.size()];
  NSError* error = nil;
  AVAudioSession* session = [AVAudioSession sharedInstance];
  if (![session setCategory:AVAudioSessionCategoryPlayback mode:AVAudioSessionModeSpokenAudio options:0 error:&error] ||
      ![session setActive:YES error:&error]) return nullptr;
  AVAudioPlayer* audio = [[AVAudioPlayer alloc] initWithData:data error:&error];
  if (!audio || ![audio prepareToPlay] || ![audio play]) {
    deactivateAudioSession();
    return nullptr;
  }
  auto* player = new (std::nothrow) Player();
  if (!player) {
    [audio stop];
    deactivateAudioSession();
    return nullptr;
  }
  player->audio = audio;
  return player;
}

int32_t caraml_audio_player_is_playing(void* opaque) {
  auto* player = static_cast<Player*>(opaque);
  return player && [player->audio isPlaying] ? 1 : 0;
}

void caraml_audio_player_pause(void* opaque) {
  auto* player = static_cast<Player*>(opaque);
  if (player) [player->audio pause];
}

void caraml_audio_player_resume(void* opaque) {
  auto* player = static_cast<Player*>(opaque);
  if (player) [player->audio play];
}

void caraml_audio_player_stop(void* opaque) {
  auto* player = static_cast<Player*>(opaque);
  if (player) [player->audio stop];
}

void caraml_audio_player_destroy(void* opaque) {
  if (!opaque) return;
  delete static_cast<Player*>(opaque);
  deactivateAudioSession();
}

}
