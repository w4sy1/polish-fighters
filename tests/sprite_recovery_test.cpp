// SPDX-License-Identifier: MIT
#include "openlf2/detail/sprite_recovery.hpp"
#include <cassert>
#include <climits>
#include <iostream>
using namespace openlf2;
int main() {
    detail::SpriteRecovery recovery;
    const std::string resource = "mods/dragon-ball-super/a/000307.bmp";
    SpriteCommand sprite{resource, {1028, 166, 343, 167}, 0, 0, true};
    // The audited sheet is 1029 x 167; a declared later cell is outside it.
    auto invalid = detail::check_sprite_bounds(sprite.resource, sprite.source, 1029, 167);
    assert(!invalid && invalid.error().code == ErrorCode::sprite_bounds);
    assert(recovery.skip(sprite, invalid.error()));
    assert(recovery.skip(sprite, invalid.error()));
    auto warnings = recovery.take_warnings();
    assert(warnings.size() == 1 && warnings[0].find("texture=1029x167") != std::string::npos);
    assert(warnings[0].find("000307.bmp") != std::string::npos);
    assert(recovery.take_warnings().empty());
    // Bounds validity is per draw, not per sheet: valid cells on the same sheet stay visible.
    assert(detail::check_sprite_bounds(sprite.resource, {0, 0, 343, 167}, 1029, 167));
    assert(detail::check_sprite_bounds(sprite.resource, {686, 0, 343, 167}, 1029, 167));
    assert(!detail::check_sprite_bounds(sprite.resource, {INT_MAX, 0, 10, 10}, 1029, 167));
    assert(!detail::check_sprite_bounds(sprite.resource, {0, 0, 0, 1}, 1029, 167));
    assert(!recovery.skip(sprite, Error{ErrorCode::not_found, "installer resource missing"}));
    assert(!recovery.skip(sprite, Error{ErrorCode::platform, "SDL failed"}));
    const Error missing{ErrorCode::not_found, "installer resource missing"};
    for (const auto* path : {"mods/oplos/a/000412.bmp", "mods/oplos/a/000415.bmp", "mods/oplos/a/000416.bmp"}) {
        sprite.resource = path;
        assert(recovery.skip(sprite, missing));
        assert(recovery.skip(sprite, invalid.error()));
        assert(recovery.skip(sprite, missing));
        assert(!recovery.skip(sprite, Error{ErrorCode::io, "read failed"}));
        assert(!recovery.skip(sprite, Error{ErrorCode::platform, "SDL failed"}));
        assert(recovery.take_warnings().size() == 1);
    }
    for (const auto* path : {"mods/oplos/a/000413.bmp", "mods/one-piece/a/000412.bmp",
                             "mods/oplos/a/000412.dat", "sprite/missing.bmp"}) {
        sprite.resource = path;
        assert(!recovery.skip(sprite, missing));
    }
    sprite.resource = "mods/oplos/a/000413.bmp";
    assert(recovery.skip(sprite, invalid.error()));
    assert(recovery.take_warnings().size() == 1);
    sprite.resource = "mods/one-piece/a/000412.bmp";
    assert(!recovery.skip(sprite, invalid.error()));
    sprite.resource = "sprite/missing.bmp";
    assert(!recovery.skip(sprite, invalid.error()));
    sprite.resource = resource;
    recovery.reset();
    assert(recovery.skip(sprite, invalid.error()));
    assert(recovery.take_warnings().size() == 1);
    std::cout << "PASS sprite bounds, narrow recovery, deduplication and valid cells\n";
}
