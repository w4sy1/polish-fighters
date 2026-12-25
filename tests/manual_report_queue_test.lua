-- A queued report is not labelled sent; actual success retains the server report number.
local nav={create=function()return {} end,target=function()return {} end,
 apply=function()return {nav={cancel=false},click=false} end}
package.loaded['base/ui/navigation']=nav
package.loaded['base/ui/controls']={}
package.loaded['base/game/catalog']={profile_id='ntsd'}
package.loaded['polish-fighters/updates']={version='0.18.32'}
local result, payload
local settings={polish_fighters_last_stage={profile='ntsd',frame=300,details='right=1 block=1'}}
engine={read_settings=function() return settings end,crt_random=function()return 42 end,
 json_encode=function(value)payload=value;return 'request' end,json_decode=function()return result end,
 report_bug=function(action) if action=='start' then return true else return 'response' end end}
local report=require('polish-fighters/bug_report_screen')
local state={hub_android=true}
local function submit(r)
 report.open(state);local s=state.hub_bug_report
 s.title,s.description='Stage','Cannot move right'
 report.activate(state,'send',{})
 assert(s.status=='sending' and payload.logs:find('right=1 block=1',1,true))
 result=r;report.update(state,{keys={}},{})
 return s
end
local queued=submit({ok=true,queued=true})
assert(queued.status=='queued' and queued.title=='' and queued.report==nil)
local sent=submit({ok=true,report='PF-BUG-000012'})
assert(sent.status=='sent' and sent.report=='PF-BUG-000012')
local error=submit({ok=true})
assert(error.status=='error' and error.title=='Stage')
print('PASS queued, sent and unconfirmed manual report outcomes; crash-category Stage context included')
