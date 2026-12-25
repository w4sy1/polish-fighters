-- Only fall back to a real declared campaign when Community's Stage 1 has no phases.
local constants=require('base/game/constants')
local catalog={profile_id='ntsd-community',stage_path='index',campaigns={
    {id=9,path='locked',start_id=0,background=7,requires_custom_unlock=true},
    {id=0,path='empty',start_id=0,background=2},
    {id=1,path='campaign',start_id=0,background=1},
}}
package.loaded['base/game/catalog']=catalog
local model={};package.loaded['polish-fighters/dashboard_model']=model
local files={index={},locked={[0]={phase_count=1}},empty={[0]={phase_count=0}},campaign={[0]={phase_count=2}}}
files.campaign[0].phases={[0]={bound=900,music='',when_clear_goto_phase=-1,entries={}}}
local reads={}
engine={read_stage_data=function(path)
    reads[#reads+1]=path;return {stages=assert(files[path])}
end}
local selection=dofile(arg[1]..'/engine/scripts/polish-fighters/selection.lua')({
    create=function(o) return {options={stage_level=o.level or 0},mode=o.mode=='stage' and 1 or 0} end,
    match_options=function(s) return {stage_level=s.options.stage_level,mode=s.mode} end})
local s=selection.create({mode='stage'})
local o=selection.match_options(s)
assert(o.campaign_path=='campaign' and o.campaign_background==1 and o.stage_level==0)
assert(#reads==3 and reads[1]=='index' and reads[2]=='empty' and reads[3]=='campaign','never load a locked campaign')
local stage=require('base/game/stage')
local run=stage.create(o.stage_level,o.campaign_path)
local match={items={},stage={width=1020},difficulty=constants.difficulties.normal,stage_bound=0,camera_limit=0}
stage.update(match,run)
assert(run.phase==0 and match.stage_bound==900,'selected source must start a real phase instead of remaining at -1')
assert(selection.match_options(selection.create({mode='stage',previous=s})).campaign_path=='campaign')
assert(not selection.match_options(selection.create({mode='versus',previous=s})).campaign_path)
-- Explicit selection, valid default, other stage levels and other profiles stay untouched.
model.pending_campaign=catalog.campaigns[2]
assert(selection.match_options(selection.create({mode='stage'})).campaign_path=='empty')
catalog.stage_path='normal'
files.normal={[0]={phase_count=1}}
assert(not selection.match_options(selection.create({mode='stage'})).campaign_path)
catalog.stage_path='index'
assert(not selection.match_options(selection.create({mode='stage',level=10})).campaign_path)
catalog.profile_id='ntsd'
assert(not selection.match_options(selection.create({mode='stage'})).campaign_path)
print('PASS NTSD Community Stage 1 selection, explicit choices and other modes preserved')
