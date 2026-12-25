return function(base)
    local create,match_options = base.create,base.match_options
    function base.create(options)
        local state = create(options)
        local model = require("polish-fighters/dashboard_model")
        -- One-shot preset only when explicitly launched from the local dashboard.
        local row = model.pending_map
        model.pending_map = nil
        if options.mode == "versus" and row ~= nil then
            state.options.background, state.options.random_background = row, false
        end
        local campaign=model.pending_campaign
        model.pending_campaign=nil
        if options.mode=="stage" then
            state.pf_campaign=campaign or (options.previous and options.previous.pf_campaign)
            if campaign then state.options.stage_level=campaign.start_id end
        end
        return state
    end
    function base.match_options(state)
        local value=match_options(state)
        -- Community's legacy stage.dat can be an index of separate campaigns,
        -- not a playable stage 0. Keep valid ordinary/explicit selections unchanged.
        if not state.pf_campaign and value.mode==1 and value.stage_level==0 then
            local catalog=require("base/game/catalog")
            if catalog.profile_id=="ntsd-community" then
                local stage=require("base/game/stage")
                local function playable(path,id)
                    if type(path)~="string" or type(id)~="number" then return false end
                    local ok,stages=pcall(stage.list,path)
                    local data=ok and stages[id]
                    return data and type(data.phase_count)=="number" and data.phase_count>0
                end
                if not playable(catalog.stage_path,0) then
                    for _,campaign in ipairs(catalog.campaigns or {}) do
                        if not campaign.requires_custom_unlock and playable(campaign.path,campaign.start_id) then
                            state.pf_campaign=campaign
                            state.options.stage_level=campaign.start_id
                            value.stage_level=campaign.start_id
                            break
                        end
                    end
                end
            end
        end
        if state.pf_campaign then
            value.campaign_path=state.pf_campaign.path
            value.campaign_id=state.pf_campaign.id
            value.campaign_background=state.pf_campaign.background
        end
        return value
    end
    return base
end
