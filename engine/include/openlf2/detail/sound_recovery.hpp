// SPDX-License-Identifier: MIT
#pragma once

#include "openlf2/ports/platform.hpp"
#include <set>
#include <utility>

namespace openlf2::detail {
// Missing optional sound effects must not abort a match. Keep the failed names
// for the lifetime of the loaded profile, but leave all other errors visible.
class SoundRecovery {
public:
    template<typename PlayOne>
    Result<void> play(std::span<const SoundCommand> sounds, PlayOne&& play_one) {
        for (const auto& sound : sounds) {
            if (missing_.contains(sound.resource)) continue;
            auto played = play_one(sound);
            if (played) continue;
            if (played.error().code != ErrorCode::not_found) return std::unexpected(played.error());
            if (missing_.insert(sound.resource).second) {
                warnings_.push_back("Missing sound (skipped, game continued): " +
                                    sound.resource + " (" + played.error().message + ")");
            }
        }
        return {};
    }

    std::vector<std::string> take_warnings() { return std::exchange(warnings_, {}); }

    void reset() {
        missing_.clear();
        warnings_.clear();
    }

private:
    std::set<std::string, std::less<>> missing_;
    std::vector<std::string> warnings_;
};
}
