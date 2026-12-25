local sounds = require("base/game/sounds")
local catalog = require("base/game/catalog")
local original_path = catalog.source_path
local expected = "mods/dragon-ball-super/a/000588.wav"
local function play(profile, source, paths)
    catalog.profile_id, catalog.source_path = profile, source
    local state = {camera=0}
    for _,path in ipairs(paths) do sounds.item(state,200,path) end
    return sounds.flush(state,100)
end
local imported = "mods/dragon-ball-super/a/000785.txt"
local first, second = "sprite\\Kanba\\Getthis!.wav", "sprite\\Kanba\\ResultofMyTraining!.wav"
local result = play("dragon-ball-super",imported,{first,second,"mods/dragon-ball-super/a/000589.wav"})
assert(#result==3 and result[1].resource==expected and result[2].resource==expected)
assert(result[3].resource=="mods/dragon-ball-super/a/000589.wav")
assert(result[1].volume==result[2].volume and result[1].pan==result[2].pan)
for _,profile in ipairs({"lf2-classic","oplos","ntsd","ntsd-community"}) do
    result = play(profile,imported,{first,second})
    assert(result[1].resource=="sprite/kanba/getthis!.wav")
    assert(result[2].resource=="sprite/kanba/resultofmytraining!.wav")
end
result = play("dragon-ball-super",original_path,{first})
assert(result[1].resource=="sprite/kanba/getthis!.wav")
print("PASS: verified existing DBS sound alias, original channel keys and profile isolation")
