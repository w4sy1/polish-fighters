// SPDX-License-Identifier: MIT
#pragma once
#include "openlf2/ports/platform.hpp"
#include <set>
#include <utility>
namespace openlf2::detail {
// Validate without signed addition overflow. A corrupt rectangle cannot sample
// another sprite or read outside the supplied texture.
inline Result<void> check_sprite_bounds(std::string_view resource, Rectangle r, int width, int height) {
    if (r.x >= 0 && r.y >= 0 && r.width > 0 && r.height > 0
        && r.width <= width && r.height <= height
        && r.x <= width - r.width && r.y <= height - r.height) return {};
    return fail(ErrorCode::sprite_bounds, "sprite rectangle outside texture: " + std::string(resource)
        + " rect=" + std::to_string(r.x) + "," + std::to_string(r.y) + ","
        + std::to_string(r.width) + "," + std::to_string(r.height)
        + " texture=" + std::to_string(width) + "x" + std::to_string(height));
}
// Narrow fallback for audited legacy assets. No fabricated pixels, replacement
// animations, asset edits, or changes to combat. Valid draws still run.
class SpriteRecovery {
public:
    bool skip(const SpriteCommand& sprite, const Error& error) {
        const bool invalid_legacy = error.code == ErrorCode::sprite_bounds
            && (sprite.resource.starts_with("mods/dragon-ball-super/a/")
                || sprite.resource.starts_with("mods/oplos/a/"));
        // These three resources are absent even in the supplied OPLoS source.
        // Skip their rendering only; do not remove the objects or change collisions.
        const bool missing_oplos = error.code == ErrorCode::not_found
            && (sprite.resource == "mods/oplos/a/000412.bmp"
                || sprite.resource == "mods/oplos/a/000415.bmp"
                || sprite.resource == "mods/oplos/a/000416.bmp");
        if (!invalid_legacy && !missing_oplos) return false;
        if (reported_.size() < 128 && reported_.insert(sprite.resource).second)
            warnings_.push_back("Invalid sprite (skipped, game continued): " + error.message);
        return true;
    }
    std::vector<std::string> take_warnings() { return std::exchange(warnings_, {}); }
    void reset() { reported_.clear(); warnings_.clear(); }
private:
    std::set<std::string, std::less<>> reported_;
    std::vector<std::string> warnings_;
};
}
