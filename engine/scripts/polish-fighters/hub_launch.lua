return function(base)
 local create,update,draw,describe=base.create,base.update,base.draw,base.describe
 local nav=require("base/ui/navigation")
 local hub=require("polish-fighters/hub")
 local input_settings=require("polish-fighters/input_settings")
 local catalog=require("base/game/catalog")
 local font=require("base/ui/font")
 local variants=require("base/game/constants").font_variants
 local options=require("base/game/options")
 local packs=require("polish-fighters/pack_preferences")
 local locale=require('polish-fighters/menu_locale')
 local layout=require('polish-fighters/menu_layout')
 local function menu_box(state,index,count)
  if state.hub_mode=='information' and state.hub_android then return 147,293+(index-1)*62,500,26 end
  return layout.box(index,count)
 end
 local sounds=require('base/game/sounds')
 local online=require('polish-fighters/online_screen')
 local mods=require('polish-fighters/mod_browser')
 local bug_report=require('polish-fighters/bug_report_screen')
 local catalog_watch=require('polish-fighters/catalog_watch')
 function base.create(value)
  local state=create(value);state.hub_navigation=nav.create()
  local selected,problem=packs.read(hub.profiles)
  state.hub_selected=selected;state.hub_note=problem
  return state
 end
 -- Android starts the game with the module saved by GamePackSettings (same settings file);
 -- without this a module picked in the menu was replaced by the old one on the next start.
 local function remember_android_profile(state,doc,tag)
  if state.hub_android then doc.little_fighters_start_profile=(tag=='mixed' and 'all' or tag) end
 end
 local function activate(state,id,context)
  state.hub_note=nil;state.message=nil
  if id=='remote' then state.hub_mode='remote'
  elseif id=='remote_server' or id=='remote_wifi' or id=='remote_hotspot' then
   if catalog.profile_id=='mixed-all' then state.hub_note='Do gry w sieci wybierz samodzielny moduł.'
   elseif id=='remote_server' then online.open(state,true)
   elseif id=='remote_wifi' then online.open(state,true,true,'wifi')
   else online.open(state,true,true,'hotspot') end
  elseif id=='remote_bluetooth' then
   if catalog.profile_id=='mixed-all' then state.hub_note='Do gry w sieci wybierz samodzielny moduł.'
   else state.hub_mode='bluetooth';state.hub_bluetooth={} end
  elseif id=='bluetooth_back' then
   engine.network('bluetooth','cancel');state.hub_mode='remote';state.hub_bluetooth=nil
  elseif id=='bluetooth_cancel' then
   engine.network('bluetooth','cancel');state.hub_bluetooth={raw=(state.hub_bluetooth or {}).raw}
  elseif id=='bluetooth_next' or id=='bluetooth_previous' then
   local bt=state.hub_bluetooth
   bt.page=(bt.page or 0)+(id=='bluetooth_next' and 1 or -1)
  elseif id:sub(1,10)=='bluetooth_' then
   local ok,problem=engine.network('bluetooth',id:sub(11))
   state.hub_bluetooth={busy=ok~=nil,raw=state.hub_bluetooth and state.hub_bluetooth.raw}
   state.hub_note=problem
  elseif id=='capacity' then
   local model=require('polish-fighters/dashboard_model')
   local value=model.current().room_capacity%8+1
   if value<2 then value=2 end
   local ok,problem=model.save({room_capacity=value})
   if not ok then state.hub_note=tostring(problem) end
  elseif id=='information' then state.hub_mode=id
  elseif id=='discord' then context.action('open_discord')
  elseif id=='report_bug' then context.action('report_bug')
  elseif id=='report_bug_discord' then bug_report.open(state)
  elseif id=='check_android_update' then context.action(id)
  elseif id=='battle' or id=='settings' or id=='credits' or id=='credits_info' or id=='language' or id=='status' then
   state.hub_mode=id
  elseif id:sub(1,5)=='lang_' then
   local saved,problem=locale.select(id:sub(6))
   if not saved then state.hub_note=locale.text('save_error')..tostring(problem) end
  elseif id:sub(1,7)=='status_' then
   local item=require('polish-fighters/module_inventory')[id:sub(8)]
   state.hub_note=locale.text('assets')..item.assets..' / '..locale.text('missing_files')..item.missing
  elseif id=='campaign_unavailable' then state.hub_note=locale.text('campaign_unavailable')
  elseif id=='resume_campaign' then
   local saved,problem=require('base/game/campaign_save').options(catalog.profile_id)
   if saved then context.action(id) else state.hub_note=tostring(problem) end
  elseif id=='android_tools' then
   local opened,problem=hub.open_android_tools(context)
   if not opened then state.hub_note=locale.text('save_error')..tostring(problem) end
  elseif id=='training' then context.action(id)
  elseif id=='diagnostics' then state.page='diagnostics';state.diagnostics=require('base/ui/diagnostics').create()
  elseif id=='unavailable' then state.hub_note=locale.text('offline')
  elseif id=='account' then online.open(state)
  elseif id=='mods' then state.hub_catalog_notice=nil;mods.open(state,context)
  elseif id:sub(1,5)=='mode_' then
   local mode=id:sub(6)
   context.action(mode=='battle_setup' and 'battle' or mode)
  elseif id=='start_mode' then context.action(state.hub_pending_mode=='battle_setup' and 'battle' or state.hub_pending_mode or 'versus')
  elseif id=="packs" then
   local hide,problem=packs.hide_duplicates()
   if problem then state.hub_note=tostring(problem);return end
   state.hub_hide_duplicates=hide
   state.hub_pack_edit={}
   for _,entry in ipairs(hub.profiles) do state.hub_pack_edit[entry.id]=not state.hub_selected or state.hub_selected[entry.id]~=false end
   state.hub_mode="packs"
  elseif id:sub(1,7)=="toggle_" then
   local tag=id:sub(8);state.hub_pack_edit[tag]=not state.hub_pack_edit[tag]
  elseif id=="packs_all" then
   for _,entry in ipairs(hub.profiles) do state.hub_pack_edit[entry.id]=true end
  elseif id=="packs_duplicates" then state.hub_hide_duplicates=not state.hub_hide_duplicates
  elseif id=="packs_save" then
   local saved,problem=packs.save(hub.profiles,state.hub_pack_edit,state.hub_hide_duplicates)
   if saved then state.hub_selected=state.hub_pack_edit;state.hub_pack_edit=nil;state.hub_mode="library"
   else state.hub_note=tostring(problem) end
  elseif id=="packs_cancel" then state.hub_pack_edit=nil;state.hub_mode="library"
  elseif id=="root" or id=="library" or id=="optional_modules" then state.hub_mode=id;if id=="root" then state.hub_pending_mode=nil end
  elseif id=='profile_current' and state.hub_custom_profile then
   state.hub_preselected=true;state.hub_mode=state.hub_pending_mode and 'players' or 'profile'
  elseif id:sub(1,8)=="profile_" then
   local tag=id:sub(9)
   local audit=require('polish-fighters/module_inventory')[tag]
   local available=state.hub_available and state.hub_available[tag]
   if available==false or (available==nil and audit and audit.missing>0) then
    local title=tag=='mixed' and locale.text('mixed') or tag
    for _,entry in ipairs(hub.profiles) do if entry.id==tag then title=entry.title;break end end
    state.hub_note=title..' — '..locale.text('profile_package_unavailable')
    return
   end
   if tag=='mixed' then
    local doc,problem=engine.read_settings()
    if problem then state.hub_note=tostring(problem);return end
    doc=type(doc)=='table' and doc or {};doc.little_fighters_pending_mode=state.hub_pending_mode
    remember_android_profile(state,doc,tag)
    local saved,problem=engine.write_settings(doc)
    if not saved then state.hub_note=tostring(problem);return end
    context.action(id)
    return
   end
   local profiles=hub.profiles
   if state.hub_available and state.hub_available[tag] then
    for _,entry in ipairs(hub.optional_profiles) do
     if entry.id==tag then profiles={entry};break end
    end
   end
   for _,entry in ipairs(profiles) do
    if entry.id==tag then
     if entry.campaign==false and state.hub_pending_mode=='stage' then
      state.hub_note=locale.text('campaign_unavailable');return
     end
     if catalog.profile_id==entry.profile then state.hub_preselected=true;state.hub_mode=state.hub_pending_mode and 'players' or 'profile'
     else
      local doc,problem=engine.read_settings()
      if problem then state.hub_note=tostring(problem);return end
      doc=type(doc)=='table' and doc or {}
      doc.little_fighters_pending_mode=state.hub_pending_mode
      remember_android_profile(state,doc,tag)
      local saved,problem=engine.write_settings(doc)
      if not saved then state.hub_note=tostring(problem);return end
      context.action(id)
     end
     return
    end
   end
  elseif id=="network" and catalog.profile_id=='mixed-all' then
   state.hub_note='Wspólna pula: najpierw testy lokalne. Sieć uruchom w osobnym profilu.'
  elseif id=='network' then
   require('base/game/network').next_room=true
   context.action('network')
  elseif id=="controls" then input_settings.open(state)
  elseif id=="options" then
   state.page="options";state.options=options.current();state.options_focus=1
  elseif id=="recording" then
   local values=require("base/ui/controls").current()
   state.page="recording";state.record={record=values.record,author=values.author,email=values.email,info=values.info}
  elseif id=="extras" or id=="maps" or id=="fighters" or id=="guide" then
   state.hub_classic=true
   if id=="extras" then state.pf_panel="extras"
   elseif id=="maps" then state.pf_panel="maps"
   else state.pf_panel="combo-guide" end
   state.pf_root_panel=state.pf_panel
  else context.action(id) end
 end
 function base.update(state,input,context)
  if not state.hub_enabled then return update(state,input,context) end
  catalog_watch.poll(state)
  if state.hub_mode=='bluetooth' then
   local raw,problem=engine.network('bluetooth','status')
   local bt=state.hub_bluetooth or {}
   if raw and raw~='' and raw~=bt.raw then
    local data=engine.json_decode(raw)
    if data then
     data.raw=raw;state.hub_bluetooth=data
     state.hub_note=data.message~='' and data.message or nil
     if data.port and (data.role=='host' or data.role=='join') then
      require('polish-fighters/online_client').pending_join={
       port=data.port,address='127.0.0.1',host=data.role=='host',internet=false,bluetooth=true}
      context.action('network')
      return
     end
    end
   elseif problem then
    state.hub_bluetooth={};state.hub_note=problem
   end
  end
  if state.page=="menu" and not state.hub_android then
   state.hub_pointer_x,state.hub_pointer_y=input.pointer_x,input.pointer_y
  end
  if state.hub_wait_release then
   local pad=input.gamepad or {}
   if input.button or input.keys[13] or pad.a or pad.s then return end
   state.hub_wait_release=nil
  end
  if state.hub_current_controls then
   state.hub_controls_nav=state.hub_controls_nav or nav.create()
   local button=nav.target(332,350,462,387)
   local mapped=nav.apply(state.hub_controls_nav,input,{page='current-controls',targets={button},default=1,autofocus=true})
   if mapped.click and mapped.pointer_x>=button.left and mapped.pointer_x<=button.right
    and mapped.pointer_y>=button.top and mapped.pointer_y<=button.bottom then
    local saved,problem=engine.read_settings()
    if not problem then
     saved=type(saved)=='table' and saved or {}
     saved.current_controls_seen=true
     local ok
     ok,problem=engine.write_settings(saved)
     if not ok and not problem then problem='Błąd zapisu' end
    end
    state.hub_current_controls,state.hub_controls_nav=nil,nil
    state.hub_wait_release=true
    if problem then state.hub_note=locale.text('save_error')..tostring(problem) end
   end
   return
  end
  if state.hub_pending_touch_profile then
   if input.button or (input.touches and #input.touches>0) then return end
   local choice=state.hub_pending_touch_profile
   state.hub_pending_touch_profile=nil
   activate(state,choice,context)
   return
  end
  if state.hub_edit then return input_settings.update(state,input) end
  if state.hub_online then return online.update(state,input,context) end
  if state.hub_bug_report then return bug_report.update(state,input,context) end
  if state.hub_mods then return mods.update(state,input,context) end
  if state.page~="menu" then
   update(state,input,context)
   -- Etap 1.14 / Etap 5 final review: input_settings.lua's "hybrid_hud" row stashes
   -- an in-progress key/pad rebind here instead of dropping it while the HUD editor
   -- (state.page=='hud') is open. Once that delegated update hands state.page back
   -- to "menu", restore it so the player re-enters STEROWANIE with their edits
   -- intact, rather than it being silently lost.
   if state.page=="menu" and state.hub_hybrid_pending_edit then
    state.hub_edit=state.hub_hybrid_pending_edit;state.hub_hybrid_pending_edit=nil
   end
   return
  end
  if state.hub_classic then
   update(state,input,context)
   if not state.pf_panel then state.hub_classic=nil end
   return
  end
  local rows=hub.rows(state);local targets={}
  for index in ipairs(rows) do
   local x,y,w,h=menu_box(state,index,#rows);targets[#targets+1]=nav.target(x,y,x+w,y+h)
  end
  for index=1,2 do
   local x,y,w,h=layout.language(index);targets[#targets+1]=nav.target(x,y,x+w,y+h)
  end
  local mapped=nav.apply(state.hub_navigation,input,{page='hub:'..state.hub_mode,targets=targets,default=1,remember=true,autofocus=not input.click})
  local previous=state.hub_hover;state.hub_hover=nil
  for index,box in ipairs(targets) do
   if mapped.pointer_x>=box.left and mapped.pointer_x<=box.right and mapped.pointer_y>=box.top and mapped.pointer_y<=box.bottom then
    state.hub_hover=index
    if mapped.click then
     local choice=rows[index] and rows[index][1] or (index==#rows+1 and 'lang_pl' or 'lang_en')
     if state.hub_android and state.hub_mode=='optional_modules' and choice:sub(1,8)=='profile_' and input.button then
      state.hub_pending_touch_profile=choice
     else activate(state,choice,context) end
     sounds.direct(state,'ok');break
    end
   end
  end
  -- No sound on hover: data/m_pass.wav is LF2's stage-clear jingle, and packs map it to music.
  if mapped.nav.cancel and state.hub_mode~='root' then
   if state.hub_mode=='bluetooth' then
    local bt=state.hub_bluetooth or {}
    activate(state,(bt.busy or bt.peers and #bt.peers>0) and 'bluetooth_cancel' or 'bluetooth_back',context)
   elseif state.hub_mode=='information' then state.hub_mode='settings'
   elseif state.hub_mode=='credits_info' then state.hub_mode='credits'
   elseif state.hub_mode=='packs' then state.hub_pack_edit=nil;state.hub_mode='library'
   elseif state.hub_mode=='status' then state.hub_note=locale.text('audit_note')
  elseif state.hub_mode=='players' or state.hub_mode=='optional_modules' then state.hub_mode='library'
   elseif state.hub_mode=='library' and state.hub_pending_mode then state.hub_mode='battle'
   else state.hub_mode='root';state.hub_pending_mode=nil end
   sounds.direct(state,'cancel')
  end
  for _,sound in ipairs(sounds.flush(state)) do context.sound(sound.resource,sound.volume,sound.pan) end
 end

 local function text(context,value,x,y,variant,align)
  -- Lua menu positions can be half pixels (an odd-width language button).
  -- The native frame protocol requires integral text and sprite coordinates.
  font.draw(context,value,math.floor(x+0.5),math.floor(y+0.5),variant or variants.white,nil,align)
 end
 local function draw_menu(state,context)
  if state.hub_enabled and state.hub_mods then return mods.draw(state,context) end
  if not state.hub_enabled or state.page~="menu" or state.hub_classic then return draw(state,context) end
  if state.hub_online then return online.draw(state,context) end
  if state.hub_bug_report then return bug_report.draw(state,context) end
  -- Use the same scenic backdrop, logo art, and bitmap font as LF2's own
  -- launch menu. Keep the artwork bright; the old blue wash and modern cards
  -- obscured the original interface.
  context.viewport(794,550,16,32,108)
  context.pf_status_line=true -- the navigation hint at the bottom; the FPS counter stays off it
  context.image('pe/menu_back'..(state.background or 0),0,0,true)
  context.sprite('pe/menu_clip',{0,41,434,80},155,96,true)
  context.sprite('pe/menu_clip',{434,41,62,68},589,96,true)
  local heading=state.hub_edit and locale.text('controls') or
   (state.hub_mode=='bluetooth' and 'BLUETOOTH') or
   (state.hub_mode=='information' and 'INFORMACJE') or
   locale.text(({root='battle',profile='battle',library='modules',packs='modules',players='players'})[state.hub_mode] or state.hub_mode or 'battle')
  if state.hub_mode~='root' and not state.hub_edit then text(context,heading,397,181,variants.blue,'center') end
  if state.hub_edit then
   local set=state.hub_edit.sets[state.hub_player]
   text(context,"Wybierz gracza, urządzenie i kliknij akcję do przypisania.",397,199,variants.blue,"center")
   for index,row in ipairs(input_settings.rows(state,{})) do
    local selected=row[1]=="player:"..state.hub_player or index==state.hub_input_hover
    text(context,row[2],row[3]+row[5]/2,row[4]+4,selected and variants.white or variants.blue,"center")
   end
   local message=state.hub_control_message
   if state.hub_capture then message="Naciśnij nowy klawisz / przycisk. ESC anuluje."
   elseif set.device>0 then
    message="Pad "..set.device..": "..(state.hub_connected_pads and state.hub_connected_pads[set.device] and "WYKRYTY" or "NIEWYKRYTY - podłącz kontroler")
   end
   if not message and #input_settings.shared_keys(state)>0 then message="Wspólne klawisze graczy. Użyj USUŃ KOLIZJE Z INNYMI." end
   if message then text(context,message,397,480,variants.yellow,"center") end
   return
  end
  local rows=hub.rows(state,catalog.profile_id)
  for index,row in ipairs(rows) do
   local x,y,w,h=menu_box(state,index,#rows)
   if context.fill then
    if index==state.hub_hover then context.fill(x,y,w,h,20,42,82,220) end
    if row[3] then context.fill(x-8,y,4,h,255,211,76,255) end
   end
   local color=index==state.hub_hover and variants.white or (row[3] and variants.yellow or variants.blue)
   text(context,row[2],x+w/2,y+3,color,'center')
  end
  for index,id in ipairs({'pl','en'}) do
   local x,y,w,h=layout.language(index)
   text(context,id:upper(),x+math.floor(w/2),y+4,locale.id()==id and variants.white or variants.blue,'center')
  end
  text(context,locale.text('active')..hub.title(catalog.profile_id),16,492,variants.yellow)
  if state.hub_mode=='information' then
   local version=state.hub_installed_version
   if not version or version=='' then version=require('polish-fighters/updates').version end
   text(context,'ZAINSTALOWANA WERSJA '..version,397,252,variants.yellow,'center')
  elseif state.hub_mode=='credits_info' then
   -- Row (Wstecz) occupies y=207..230 (layout.box, 1 row); the credits text sits
   -- well below it so the two don't overlap.
   text(context,locale.text('credit_author'),397,280,variants.white,'center')
   text(context,locale.text('credit_text'),397,306,variants.white,'center')
   text(context,locale.text('credit_packs'),397,332,variants.white,'center')
   text(context,locale.text('credit_authors'),397,358,variants.white,'center')
  elseif state.hub_mode=='online' then text(context,locale.text('offline'),397,416,variants.yellow,'center')
  elseif state.hub_mode=='library' then text(context,locale.text('absent_turbo'),397,479,variants.yellow,'center')
  elseif state.hub_mode=='status' then text(context,locale.text('audit_note'),397,479,variants.yellow,'center')
  elseif state.hub_mode=='players' then text(context,locale.text('local_players'),397,370,variants.white,'center') end
  local message=state.hub_note or state.message or (state.hub_mode=='root' and state.hub_catalog_notice)
  local label=tostring(message or locale.text('navigation'))
  local limit=math.min(#label,92)
  while limit<#label and label:byte(limit+1)>=128 and label:byte(limit+1)<192 do limit=limit-1 end
  text(context,label:sub(1,limit),16,520,message and variants.yellow or variants.blue)

 end
 function base.draw(state,context)
  draw_menu(state,context)
  if state.hub_enabled and state.page=="menu" then
   if state.hub_current_controls then
    if context.fill then
     context.fill(163,225,468,175,98,181,239,255)
     context.fill(165,227,464,171,16,27,77,255)
     context.fill(332,350,130,37,20,42,82,255)
    end
    text(context,'AKTUALNE STEROWANIE',397,246,variants.white,'center')
    for i,line in ipairs(input_settings.current_lines(state.hub_android)) do
     text(context,line,397,278+(i-1)*28,variants.blue,'center')
    end
    text(context,'OK',397,359,variants.white,'center')
   end
   local x,y=state.hub_pointer_x,state.hub_pointer_y
   if x and y and x>=0 and x<794 and y>=0 and y<550 then
    context.image("pe/lf2_cursor",math.min(x,775),math.min(y+2,535),true)
   end
  end
 end
 function base.describe(state)
  return describe(state).." hub="..tostring(state.hub_enabled==true)..":"..tostring(state.hub_mode)..
    " input_settings="..tostring(state.hub_edit~=nil).." input_capture="..tostring(state.hub_capture and state.hub_capture.row or 0)..
    " online="..tostring(state.hub_online~=nil).." bug_report="..tostring(state.hub_bug_report~=nil)
 end
 return base
end
