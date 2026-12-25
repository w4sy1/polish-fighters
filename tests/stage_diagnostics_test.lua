-- Stage telemetry does not alter actors or advance the campaign.
local constants = require('base/game/constants')
local stage = require('base/game/stage')
local run = stage.create(0)
run.phase, run.go, run.phase_done, run.last_phase = 1, 169, 1, 0
run.runtime[1] = {{total=5,count=3}}
local function actor(id,team,hp,x,blink,right)
 return {record={id=id,kind=constants.record_kinds.character},team=team,hp=hp,x_int=x,z_int=300,
   frame=0,blink=blink,vx=0,keys={right=right},blocked_right=true,human=team==1}
end
local player = actor(51,1,500,700,0,true)
local enemy = actor(3,5,500,710,72,false)
local state = {items={[0]=player,[20]=enemy,[21]=actor(5,5,0,710,0,false)},
 frame_number=300,background_row=1,stage={width=900},camera=100,camera_limit=106,stage_bound=700}
local report = stage.diagnostics(state,run)
assert(report:find('width=900 bound=700',1,true))
assert(report:find('enemies=2 alive=1 unspawned=2',1,true))
assert(report:find('s20 id=3 t=5 hp=500 f=0 blink=72',1,true))
assert(report:find('right=1 block=1',1,true))
assert(player.x_int==700 and enemy.blink==72 and run.phase==1 and run.go==169)
for i=10,19 do state.items[i]=actor(7,1,400,700,0,false);state.items[i].human=false end
report=stage.diagnostics(state,run)
assert(report:find('s20 id=3 t=5',1,true),'enemy must not be hidden by friendly actors')
for i=22,399 do state.items[i]=actor(7,5,400,700,0,false) end
report=stage.diagnostics(state,run)
assert(#report<=2000 and report:find('Other characters:',1,true))
package.loaded['base/ui/navigation']={}
package.loaded['base/ui/controls']={}
package.loaded['base/game/catalog']={}
local bug = require('polish-fighters/bug_report_screen')
local doc={polish_fighters_last_stage={profile='ntsd',frame=300,details=report},online_nick='private'}
assert(bug.stage_logs(7,doc):find('profile=ntsd',1,true))
assert(not bug.stage_logs(7,doc):find('private',1,true))
assert(#bug.stage_logs(7,doc)<=2000)
assert(bug.stage_logs(12,doc)=='')
assert(bug.stage_logs(7,{})=='')
print('PASS stage telemetry, bounded manual logs and no gameplay mutation')
