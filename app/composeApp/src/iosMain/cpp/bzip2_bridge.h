#pragma once

#ifdef __cplusplus
extern "C" {
#endif

/** Decompress one bzip2 stream into a caller-owned temporary destination file. */
int caraml_bzip2_decompress_file(const char* source_path, const char* destination_path);

#ifdef __cplusplus
}
#endif
