-- A 4xxx state in the original NTSD changes the character record, not its HP/team.
-- Synthetic frames only: no original character graphics or data are reconstructed.
local constants=require('base/game/constants')
local catalog=require('base/game/catalog')
local item=require('base/game/item')
local frame_rules=require('base/game/frame_rules')
local characters=constants.record_kinds.character
engine={new_array=function() return {} end}
local function record(id,kind,states)
    local frames={}
    for i,st in pairs(states) do
        local f={}
        for k,v in pairs(item.empty_frame) do f[k]=v end
        f.state=st;f.undefined=nil
        if st==0 then f.bodies={{kind=0,x=0,y=0,w=20,h=30}} end
        frames[i]=f
    end
    return item.record({id=id,kind=kind},{frames=frames,movement={}})
end
local source=record(39,characters,{[0]=0,[339]=4003})
local target=record(3,characters,{[0]=0})
local other=record(11,characters,{[0]=0})
local non_character=record(12,constants.record_kinds.ball,{[0]=0})
local function run(profile,from,frame,destination)
    catalog.profile_id=profile
    local v=item.create(from)
    v.frame,v.previous_frame,v.pic_offset,v.wait_counter=frame,frame,140,200
    v.team,v.hp,v.dark_hp,v.max_hp,v.mp=constants.teams.enemies,321,350,500,219
    v.x_int,v.z_int,v.lives,v.join_hp,v.owner=123,234,2,100,21
    local state={items={[21]=v},records={[3]=destination or false,[11]=other,[12]=non_character}}
    frame_rules.before_advance(state,21,v)
    assert(state.items[21]==v and v.team==constants.teams.enemies and v.hp==321
       and v.dark_hp==350 and v.max_hp==500 and v.mp==219
       and v.x_int==123 and v.z_int==234 and v.lives==2 and v.join_hp==100 and v.owner==21,
       'transform must not replace the actor, grant health or change Stage ownership')
    return v
end
local v=run('ntsd',source,339,target)
assert(v.record==target and v.frame==0 and v.pic_offset==0 and v.wait_counter==0)
assert(#v.record.frame(v.frame).bodies==1 and v.record.frame(v.frame).state==0)
-- The destination comes from the state, not the original object's ID.
local another=record(43,characters,{[15]=4011})
assert(run('ntsd',another,15,target).record==other)
-- Other profiles, undefined/missing targets, and non-character objects are untouched.
for _,profile in ipairs({'lf2-classic','ntsd-community','dragon-ball-super','bleach'}) do
    local unchanged=run(profile,source,339,target)
    assert(unchanged.record==source and unchanged.frame==339 and unchanged.pic_offset==140)
end
assert(run('ntsd',source,339,nil).record==source)
assert(run('ntsd',source,339,record(3,characters,{[1]=0})).record==source)
assert(run('ntsd',record(44,characters,{[15]=4012}),15,target).frame==15)
assert(run('ntsd',record(45,constants.record_kinds.ball,{[15]=4003}),15,target).frame==15)
-- The classic 8xxx path still uses its existing +140 behavior.
local classic=run('lf2-classic',record(39,characters,{[339]=8003}),339,target)
assert(classic.record==target and classic.frame==0 and classic.pic_offset==140)
print('PASS NTSD 4xxx transform, live enemy state, missing destination and other-profile isolation')
