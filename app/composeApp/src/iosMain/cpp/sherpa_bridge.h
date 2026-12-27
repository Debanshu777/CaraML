#pragma once

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

void* caraml_sherpa_create_whisper(const char* encoder, const char* decoder, const char* tokens);
void caraml_sherpa_destroy_whisper(void* recognizer);
char* caraml_sherpa_transcribe(void* recognizer, const float* samples, int32_t sample_count, int32_t sample_rate);
void caraml_sherpa_free_string(char* value);

void* caraml_sherpa_create_kitten(const char* model, const char* voices, const char* tokens, const char* lexicon);
void caraml_sherpa_destroy_kitten(void* tts);
int32_t caraml_sherpa_synthesize(void* tts, const char* text, float** samples, int32_t* sample_count);
void caraml_sherpa_free_samples(float* samples);
int32_t caraml_sherpa_tts_sample_rate(void* tts);

typedef void (*caraml_permission_callback)(int32_t granted, void* context);
void caraml_audio_request_microphone_permission(caraml_permission_callback callback, void* context);
void* caraml_audio_capture_create(void);
int32_t caraml_audio_capture_start(void* capture);
float* caraml_audio_capture_stop(void* capture, int32_t* sample_count);
void caraml_audio_capture_destroy(void* capture);
void caraml_audio_free_samples(float* samples);
void* caraml_audio_player_create(const float* samples, int32_t sample_count, int32_t sample_rate);
int32_t caraml_audio_player_is_playing(void* player);
void caraml_audio_player_pause(void* player);
void caraml_audio_player_resume(void* player);
void caraml_audio_player_stop(void* player);
void caraml_audio_player_destroy(void* player);

#ifdef __cplusplus
}
#endif
