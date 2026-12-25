-- Large synthetic groups exercise the real Stage scheduler without copying game data.
local constants = require('base/game/constants')
local kinds, teams = constants.record_kinds, constants.teams
local diff, entry_kinds = constants.difficulties, constants.stage_entry_kinds
local catalog = {profile_id='ntsd-community'}
local records = {}
for _,id in ipairs({101,102,103,104,105,106,108}) do records[id]={id=id,kind=kinds.character} end
records[107]={id=107,kind=kinds.drink}
catalog.objects=function() return {by_id=records} end
package.loaded['base/game/catalog']=catalog
local loaded={}
local function actor(id,team,hp)
    return {record=records[id] or {id=id,kind=kinds.character},team=team,hp=hp or 500,lives=1,
        x_int=100,z_int=300,frame=0,blink=0}
end
package.loaded['base/game/objects']={
    record=function(_,id) return records[id] end,
    place=function(state,slot,id)
        local a=actor(id,teams.independent)
        state.items[slot]=a
        return a
    end,
}
engine={random=function() return 0 end,read_stage_data=function(path) return {stages=assert(loaded[path])} end}
local stage = require('base/game/stage')
local cases=0
local function entry(id,times,ratio,kind,join)
    return {id=id,times=times,ratio=ratio,kind=kind or 0,join=join or 0,
        join_reserve=0,hp=50,x=100,y=0,act=0,reserve=1}
end
local function fixture(profile,difficulty,entries,level)
    cases=cases+1
    catalog.profile_id=profile
    local path='balance-fixture-'..cases
    level=level or 0
    loaded[path]={[level]={phase_count=1,phases={[0]={bound=875,music='',when_clear_goto_phase=-1,entries=entries}}}}
    local state={items={},mode=constants.modes.stage,difficulty=difficulty,stage={width=1000,zboundary={300,400}},
        stage_bound=0,camera_limit=0,camera=0,frame_number=0,round_counter=0}
    -- Classic ID bonuses must not be assigned to different Community actors.
    state.items[0]=actor(51,teams.player_one)
    state.items[10]=actor(52,teams.player_one)
    for i=11,16 do state.items[i]=actor(8,teams.player_one) end
    state.items[0].human=true
    local run=stage.create(level,path);state.stage_run=run
    stage.update(state,run)
    return state,run
end
local function alive(state)
    local n=0
    for i=20,399 do
        local v=state.items[i]
        if v and v.record.kind==kinds.character and v.team==teams.enemies and v.hp>0 then n=n+1 end
    end
    return n
end
local function live_ids(state)
    local counts={}
    for i=20,399 do
        local v=state.items[i]
        if v then counts[v.record.id]=(counts[v.record.id] or 0)+1 end
    end
    return counts
end
local function unique_slots(run)
    local seen={}
    for _,wave in ipairs(run.runtime[run.phase]) do
        for _,id in pairs(wave.ids) do
            if id>=0 then assert(not seen[id],'two groups claimed the same slot');seen[id]=true end
        end
    end
end
local entries={entry(101,2,4),entry(102,1,3),entry(103,3,1)}
local tests={{diff.easy,5,math.ceil(64*.35),math.ceil(24*.35),math.ceil(24*.35),37},
    {diff.normal,8,math.ceil(64*.60),math.ceil(24*.60),math.ceil(24*.60),50},
    {diff.difficult,12,math.ceil(64*.85),math.ceil(24*.85),math.ceil(24*.85),50},
    -- Crazy keeps the game's existing party scaling (8 -> 13), but limits concurrent enemies.
    {diff.crazy,16,104,39,39,75}}
for _,test in ipairs(tests) do
    local state,run=fixture('ntsd-community',test[1],entries)
    local wave=run.runtime[0]
    assert(run.enemy_limit==test[2] and alive(state)==test[2],'wrong concurrent limit')
    assert(wave[1].total==test[3] and wave[2].total==test[4] and wave[3].total==test[5],'wrong total')
    assert(state.items[20].hp==test[6],'existing difficulty HP changed')
    assert(stage.diagnostics(state,run):find('wave_cap='..test[2],1,true))
    -- Defeat each batch; queued groups must appear, not share another group's slot,
    -- and not complete the phase early even when a group starts fully deferred.
    local total = test[3]+test[4]+test[5]
    local killed=0
    for tick=1,500 do
        unique_slots(run)
        if run.phase_done==1 then break end
        for i=20,399 do
            local v=state.items[i]
            if v and v.record.kind==kinds.character and v.team==teams.enemies then
                state.items[i]=nil;killed=killed+1
            end
        end
        stage.update(state,run)
        assert(alive(state)<=test[2],'population exceeded limit')
        assert(killed<=total,'generated extra enemies')
    end
    assert(killed==total and run.phase_done==1,'deferred groups stalled or were skipped')
end
-- Explicit bosses, scripted recruits and objects are not scaled or deferred.
local state,run=fixture('ntsd-community',diff.easy,{
    entry(101,2,4),entry(104,1,0,entry_kinds.boss),entry(105,1,0,entry_kinds.normal,100),entry(107,1,0)})
local wave=run.runtime[0]
local counts=live_ids(state)
assert(wave[2].total==1 and counts[104]==1 and not wave[2].enemy_limit)
assert(wave[3].total==1 and counts[105]==1 and not wave[3].enemy_limit)
assert(wave[4].total==1 and counts[107]==1 and not wave[4].enemy_limit)
-- Soldiers waiting behind a cap stop once the boss is gone, never soft-lock the phase.
state,run=fixture('ntsd-community',diff.easy,{
    entry(101,2,4),entry(106,50,2,entry_kinds.soldier),entry(104,1,0,entry_kinds.boss)})
for i=20,399 do local v=state.items[i];if v and v.record.id==104 then state.items[i]=nil end end
stage.update(state,run)
for tick=1,200 do
    if run.phase_done==1 then break end
    for i=20,399 do if state.items[i] then state.items[i]=nil end end
    stage.update(state,run)
end
assert(run.phase_done==1,'soldier queue survived its defeated boss')
-- Other profiles and the Community survival group keep the old rules, including old ID weighting.
state,run=fixture('lf2-classic',diff.easy,entries)
assert(not run.enemy_limit and run.runtime[0][1].total==88 and run.runtime[0][1].parallel==40)
state,run=fixture('ntsd',diff.easy,entries)
assert(not run.enemy_limit and run.runtime[0][1].total==88)
state,run=fixture('ntsd-community',diff.easy,entries,50)
assert(not run.enemy_limit and run.runtime[0][1].total==88)
assert(entries[1].times==2 and entries[1].ratio==4,'original stage data mutated')
print('PASS: Community story balance, global population pacing, full queue completion, original bosses, other profiles and survival')
