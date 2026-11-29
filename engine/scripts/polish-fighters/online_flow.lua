return function(base)
 local update=base.update
 local client=require('polish-fighters/online_client')
 function base.update(state,...)
  client.tick()
  local previous=(state.active=='network' or state.session) and state.network
  local previous_session=previous and previous.session or state.session
  local result=update(state,...)
  if previous_session and previous_session.bluetooth and state.active=='launch' then
   engine.network('bluetooth','cancel')
   state.launch.hub_mode='bluetooth';state.launch.hub_online=nil
   state.launch.hub_bluetooth={raw=(state.launch.hub_bluetooth or {}).raw}
   state.launch.hub_note=previous and previous.message or state.launch.message
  elseif previous and state.active=='launch' and not state.launch.hub_online then
   local screen=require('polish-fighters/online_screen')
   if previous.lan_kind then
    screen.open(state.launch,true,true,previous.lan_kind)
    state.launch.hub_online.address=previous.lan_address or ''
    local message=previous.message or state.launch.message
    if message then client.notice=message end
   elseif previous.session.internet then
    screen.open(state.launch,true)
    state.launch.hub_online.joining=true
    client.auto_refresh=client.token~=nil
   end
  end
  local session=state.network and state.network.session
  if session and session.host and session.phase=='lobby' then
   client.maintain_relay(session)
  end
  -- Leaving the lobby (POWRÓT/F4 drops state.network) or a closed/failed session ends
  -- the hosted room: withdraw its listing and stop the heartbeat. A running match keeps
  -- state.session, so the listing stays while the match is played.
  if client.host_started and client.room and not state.session and
    (not session or session.phase=='idle' or session.phase=='failed') then
   client.host_started=false;client.hosting_relay=nil;client.cleanup_room=true
  end
  return result
 end
 return base
end
