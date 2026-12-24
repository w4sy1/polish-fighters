#include "openlf2/detail/sound_recovery.hpp"
#include "openlf2/core/files.hpp"
#include <cassert>
#include <chrono>
#include <filesystem>
#include <fstream>
#include <iostream>

int main() {
    using namespace openlf2;
    detail::SoundRecovery recovery;
    const std::string missing = "sprite/kanba/resultofmytraining!.wav";
    const std::vector<SoundCommand> sounds{{missing}, {"data/001.wav"}, {missing}, {"data/002.wav"}};
    std::vector<std::string> attempted, played;
    const auto play_one = [&](const SoundCommand& sound) -> Result<void> {
        attempted.push_back(sound.resource);
        if (sound.resource == missing) return fail(ErrorCode::not_found, "installer resource missing: " + missing);
        if (sound.resource == "bad.wav") return fail(ErrorCode::format, "malformed wave");
        if (sound.resource == "io.wav") return fail(ErrorCode::io, "short read");
        if (sound.resource == "platform.wav") return fail(ErrorCode::platform, "audio device failed");
        played.push_back(sound.resource);
        return {};
    };
    assert(recovery.play(sounds, play_one));
    assert((attempted == std::vector<std::string>{missing, "data/001.wav", "data/002.wav"}));
    assert((played == std::vector<std::string>{"data/001.wav", "data/002.wav"}));
    auto warnings = recovery.take_warnings();
    assert(warnings.size() == 1 && warnings[0].find(missing) != std::string::npos);
    assert(warnings[0].find("game continued") != std::string::npos);
    assert(recovery.take_warnings().empty());
    attempted.clear();
    assert(recovery.play(sounds, play_one));
    assert((attempted == std::vector<std::string>{"data/001.wav", "data/002.wav"}));
    assert(recovery.take_warnings().empty());
    // Changing modules permits a new attempt and a new warning for the same legacy path.
    recovery.reset();
    attempted.clear();
    assert(recovery.play(sounds, play_one));
    assert(attempted.front() == missing && recovery.take_warnings().size() == 1);
    // Missing audio is optional; corruption, IO errors and device failures remain fatal.
    for (const auto& sound : std::vector<SoundCommand>{{"bad.wav"}, {"io.wav"}, {"platform.wav"}}) {
        auto result = recovery.play(std::span(&sound, 1), play_one);
        assert(!result && result.error().code != ErrorCode::not_found);
        assert(recovery.take_warnings().empty());
    }
    namespace fs = std::filesystem;
    const auto root = fs::temp_directory_path() / ("pf-sound-test-" + std::to_string(
        std::chrono::steady_clock::now().time_since_epoch().count()));
    if (!fs::create_directory(root)) return 2;
    struct Cleanup {
        fs::path path;
        ~Cleanup() { std::error_code error; fs::remove_all(path, error); }
    } cleanup{root};
    const auto absent = package_file(root, "sound!.wav");
    assert(!absent && absent.error().code == ErrorCode::not_found);
    const auto unsafe = package_file(root, "../sound!.wav");
    assert(!unsafe && unsafe.error().code == ErrorCode::format);
    std::ofstream(root / "sound!.wav") << "test fixture";
    assert(package_file(root, "sound!.wav"));
    std::cout << "PASS: missing optional sounds continue, later valid sounds play, warnings deduplicate, fatal errors preserved\n";
}
