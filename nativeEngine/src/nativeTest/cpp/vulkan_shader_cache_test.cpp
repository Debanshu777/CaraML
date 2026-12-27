// Exercise the actual Android cache with fixed compiler identities on POSIX.
// These synthetic words test storage only. They are never sent to a GPU.
#include <caraml-spirv-cache.h>

#include <cassert>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <map>

#ifdef NDEBUG
#error This test must be built with assertions enabled.
#endif

namespace fs = std::filesystem;
namespace {
using words = std::vector<uint32_t>;
const words shader = {0x07230203u, 0x00010500u, 2, 3, 4, 5, 6};

struct request {
    std::string recipe = "matmul\nTYPE=4";
    std::string build = "build A";
    bool optimize = true;
    std::string epilogue = "fusion";
    size_t slots = 1;

    caraml_shader_cache open(const fs::path & dir) const {
        return caraml_shader_cache(dir.c_str(), build, recipe.data(), recipe.size(), optimize, epilogue, slots);
    }

    bool hit(const fs::path & dir, const words & expected = shader) const {
        words out;
        const bool loaded = open(dir).load(out);
        if (loaded) assert(out == expected);
        else assert(out.empty());
        return loaded;
    }
};

void check_integrity(const fs::path & dir) {
    const request base;
    assert(!base.hit(dir));
    assert(base.open(dir).save(shader));
    assert(base.hit(dir));
    const fs::path path = fs::directory_iterator(dir)->path();
    {
        auto locked = base.open(dir);
        assert(!base.hit(dir));
        assert(!base.open(dir).save(shader));
        assert(!locked.save(words(4, shader[0])));
        assert(!locked.save(words(5, 0)));
        assert(!locked.save(words(32768, shader[0])));
    }
    assert(base.hit(dir));
    assert((!request{"different"}.hit(dir)));
    assert((!request{base.recipe, "build B"}.hit(dir)));
    assert((!request{base.recipe, base.build, false}.hit(dir)));
    assert((!request{base.recipe, base.build, true, "other"}.hit(dir)));
    assert((!request{base.recipe, base.build, true, base.epilogue, 2}.hit(dir)));

    std::ifstream input(path, std::ios::binary);
    std::string original((std::istreambuf_iterator<char>(input)), {});
    assert(!original.empty());
    const auto rewrite = [&](const std::string & bytes) {
        std::ofstream file(path, std::ios::binary | std::ios::trunc);
        file.write(bytes.data(), std::streamsize(bytes.size()));
        assert(file);
    };
    for (size_t i = 0; i < original.size(); ++i) {
        std::string corrupt = original;
        corrupt[i] ^= 1;
        rewrite(corrupt);
        assert(!base.hit(dir));
        rewrite(original.substr(0, i));
        assert(!base.hit(dir));
    }
    fs::resize_file(path, 128 * 1024 + 4);
    assert(!base.hit(dir));
    rewrite(original);
    assert(base.hit(dir));
    assert(chmod(dir.c_str(), 0755) == 0);
    assert(!base.hit(dir));
    assert(chmod(dir.c_str(), 0700) == 0);
    assert(chmod(path.c_str(), 0644) == 0);
    assert(!base.hit(dir));
    assert(chmod(path.c_str(), 0600) == 0);
    const auto target = dir / "unrelated";
    fs::rename(path, target);
    fs::create_symlink(target, path);
    assert(!base.hit(dir));
    assert(!base.open(dir).save(shader));
    fs::remove(path);
    fs::create_hard_link(target, path);
    assert(!base.hit(dir));
    assert(!base.open(dir).save(shader));
    fs::remove(path);
    fs::rename(target, path);
    assert(base.hit(dir));
}

void check_collisions(const fs::path & dir) {
    // Find four actual keys sharing a primary slot without reimplementing
    // hashing or using test hooks in the production cache.
    std::map<fs::path, std::vector<request>> buckets;
    std::vector<request> group;
    fs::path primary;
    for (int i = 0; i <= 3 * 256; ++i) {
        const request r{"case" + std::to_string(i)};
        assert(r.open(dir).save(shader));
        primary = fs::directory_iterator(dir)->path();
        fs::remove(primary);
        auto & keys = buckets[primary];
        keys.push_back(r);
        if (keys.size() == 4) {
            group = keys;
            break;
        }
    }
    assert(group.size() == 4);
    std::vector<words> outputs;
    for (size_t i = 0; i < group.size(); ++i) {
        outputs.push_back(shader);
        outputs.back()[2] = uint32_t(i);
        assert(!group[i].hit(dir));
        assert(group[i].open(dir).save(outputs[i]));
    }
    for (size_t i = 0; i < group.size(); ++i) assert(group[i].hit(dir, outputs[i]));
    // Evicting a primary must not hide live entries in the alternate slots.
    fs::remove(primary);
    for (size_t i = 1; i < group.size(); ++i) assert(group[i].hit(dir, outputs[i]));
    for (int i = 0; i < 1024; ++i) {
        const request r{"saturation" + std::to_string(i)};
        assert(!r.hit(dir));
        assert(r.open(dir).save(shader));
        assert(r.hit(dir));
    }
    assert(std::distance(fs::directory_iterator(dir), fs::directory_iterator()) <= 256);
}
} // namespace

int main() {
    std::string path = (fs::temp_directory_path() / "caraml-vk-XXXXXX").string();
    assert(mkdtemp(path.data()));
    const fs::path dir = fs::canonical(path);
    assert(!caraml_shader_cache(nullptr, "id", "x", 1, true, "", 0).save(shader));
    assert(!caraml_shader_cache("relative", "id", "x", 1, true, "", 0).save(shader));
    assert(!caraml_shader_cache(dir.c_str(), "", "x", 1, true, "", 0).save(shader));
    assert(fs::is_empty(dir));
    check_integrity(dir);
    const auto collisions = dir / "collisions";
    assert(mkdir(collisions.c_str(), 0700) == 0);
    check_collisions(collisions);
    fs::remove_all(dir);
    std::puts("PASS: Vulkan shader cache identity, integrity, contention, collision and size checks");
}
