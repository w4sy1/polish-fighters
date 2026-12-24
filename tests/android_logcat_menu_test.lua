-- Verifies the new diagnostics-only action without altering the existing back/paging controls.
local root=arg[1]
package.path=root..'/engine/scripts/?.lua;'..package.path
package.loaded['base/ui/font']={draw=function() end}
engine={read_settings=function() return {} end}
local diag=require('base/ui/diagnostics')
local android=diag.create(true)
local desktop=diag.create(false)
local click={click=true,pointer_x=513,pointer_y=520}
assert(diag.update(android,click)=='logcat')
assert(diag.update(desktop,click)==nil)
assert(diag.update(android,{click=true,pointer_x=700,pointer_y=520})=='back')
assert(diag.update(android,{nav={cancel=true}})=='back')
print('PASS: Android LOGCAT action; existing desktop and back behaviour retained')
