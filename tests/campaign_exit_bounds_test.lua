-- Reproduce the final GO! exit when a mod declares a boundary beyond its map.
-- Use the real camera clamp and stage update, without modifying installed assets.
local constants = require('base/game/constants')
local source = {}
engine = {read_stage_data = function() return {stages = source} end}
local camera = require('base/game/camera')
local stage = require('base/game/stage')
local cases = 0

local function check(bound, width, x, expected, other_x, enemy)
    local phase = {bound = bound, entries = {}, when_clear_goto_phase = -1}
    source[0] = {phase_count = 1, phases = {[0] = phase}}
    source[1] = {phase_count = 1, phases = {[0] = phase}}
    cases = cases + 1
    local run = stage.create(0, 'exit-bounds-fixture-' .. cases)
    run.phase, run.go, run.phase_done = 0, 0, 1
    run.runtime[0] = {}
    local function actor(px, team, human)
        return {
            record = {kind = constants.record_kinds.character, frame = function() return {state = 0} end},
            human = human, team = team, x = px, x_int = px, z = 300, z_int = 300,
            y_int = 0, hp = 500, blink = 0, facing = 0, lives = 1,
        }
    end
    local state = {
        mode = constants.modes.stage, stage_run = run,
        stage = {width = width, zboundary = {200, 400}}, stage_bound = bound,
        camera_limit = bound - constants.screen.width, camera_step = 0, camera = 0,
        items = {[0] = actor(x, constants.teams.player_one, true)}, round_counter = 0,
    }
    if other_x then state.items[1] = actor(other_x, constants.teams.player_one, true) end
    if enemy then state.items[20] = actor(500, constants.teams.enemies, false) end
    camera.step(state)
    stage.update(state, run)
    assert((run.shutter > 0) == expected, 'Unexpected exit in case ' .. cases)
    assert(phase.bound == bound and state.stage.width == width, 'Source map data must not change')
    if enemy then assert(run.phase_done == 0 and run.last_phase == 0, 'Combat must not be skipped') end
end

check(1600, 1200, 1600, true)           -- Previously impossible exit; camera clamps x to 1200.
check(1200, 1600, 1199, false)          -- Normal exits still require the original threshold.
check(1200, 1600, 1200, true)
check(1600, 1200, 1199, false)          -- No premature advancement from inside the map.
check(1600, 1200, 1600, false, 1199)    -- All living players must reach the exit.
check(1600, 1200, 1600, true, 1600)
check(1600, 1200, 1600, false, nil, true) -- No exit while an enemy remains.
print('PASS campaign exit bounds: ' .. cases .. ' cases')
