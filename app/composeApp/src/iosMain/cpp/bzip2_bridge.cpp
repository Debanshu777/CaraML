#include "bzip2_bridge.h"

#include <bzlib.h>
#include <cstdio>
#include <fcntl.h>
#include <unistd.h>
#include <vector>

extern "C" int caraml_bzip2_decompress_file(const char* source_path, const char* destination_path) {
  if (!source_path || !destination_path) return 0;
  const int input_fd = ::open(source_path, O_RDONLY | O_NOFOLLOW | O_CLOEXEC);
  if (input_fd < 0) return 0;
  const int output_fd = ::open(destination_path, O_WRONLY | O_CREAT | O_EXCL | O_NOFOLLOW | O_CLOEXEC, 0600);
  if (output_fd < 0) {
    ::close(input_fd);
    return 0;
  }
  FILE* input = fdopen(input_fd, "rb");
  FILE* output = fdopen(output_fd, "wb");
  if (!input || !output) {
    if (input) std::fclose(input); else ::close(input_fd);
    if (output) std::fclose(output); else ::close(output_fd);
    std::remove(destination_path);
    return 0;
  }

  int error = BZ_OK;
  BZFILE* stream = BZ2_bzReadOpen(&error, input, 0, 0, nullptr, 0);
  bool success = stream && error == BZ_OK;
  std::vector<char> buffer(128 * 1024);
  uint64_t expanded = 0;
  while (success && error == BZ_OK) {
    const int count = BZ2_bzRead(&error, stream, buffer.data(), static_cast<int>(buffer.size()));
    if (count > 0) {
      expanded += static_cast<uint64_t>(count);
      if (expanded > 64ULL * 1024ULL * 1024ULL ||
          std::fwrite(buffer.data(), 1, static_cast<size_t>(count), output) != static_cast<size_t>(count)) {
        success = false;
      }
    }
  }
  success = success && error == BZ_STREAM_END && std::fflush(output) == 0 && ::fsync(fileno(output)) == 0;
  if (stream) {
    int close_error = BZ_OK;
    BZ2_bzReadClose(&close_error, stream);
    success = success && close_error == BZ_OK;
  }
  success = std::fclose(output) == 0 && success;
  std::fclose(input);
  if (!success) std::remove(destination_path);
  return success ? 1 : 0;
}
