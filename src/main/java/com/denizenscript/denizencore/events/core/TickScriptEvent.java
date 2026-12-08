package com.denizenscript.denizencore.events.core;

import com.denizenscript.denizencore.events.ScriptEvent;
import com.denizenscript.denizencore.objects.core.ElementTag;
import com.denizenscript.denizencore.objects.ObjectTag;

public class TickScriptEvent extends ScriptEvent {

    // <--[event]
    // @Events
    // tick
    //
    // @Switch every:<count> to only run the event every *count* times (like "every:5" for every 5 ticks).
    //
    // @Group Core
    //
    // @Warning This event fires very rapidly and is usually not the most ideal way to handle things. Generally, prefer <@link event delta time>.
    //
    // @Triggers every single tick.
    //
    // @Context
    // <context.tick> how many ticks have passed since the server started.
    //
    // -->

    public static TickScriptEvent instance;

    public TickScriptEvent() {
        instance = this;
        registerCouldMatcher("tick");
        registerSwitches("every");
    }

    public long ticks = 0;

    @Override
    public ObjectTag getContext(String name) {
        if (name.equals("tick")) {
            return new ElementTag(ticks);
        }
        return super.getContext(name);
    }

    @Override
    public boolean matches(ScriptPath path) {
        String countString = path.switches.get("every");
        int count = 1;
        if (countString != null) {
            try {
                count = Integer.parseInt(countString);
            }
            catch (NumberFormatException ex) {
                return false;
            }
            if (count <= 0) {
                return false;
            }
        }
        if (ticks % count != 0) {
             return false;
        }
        return super.matches(path);
    }
}
