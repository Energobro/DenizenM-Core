package com.denizenscript.denizencore.utilities.debugging;

import com.denizenscript.denizencore.utilities.CoreConfiguration;
import com.denizenscript.denizencore.utilities.CoreUtilities;

public class SlowWarning extends Warning {

    public long lastWarning;

    public boolean hasWarned;

    public SlowWarning(String id, String message) {
        super(id, message);
    }

    @Override
    public boolean testShouldWarn() {
        long cTime = CoreUtilities.monotonicMillis();
        if (hasWarned && cTime - lastWarning < CoreConfiguration.deprecationWarningRate) {
            return false;
        }
        hasWarned = true;
        lastWarning = cTime;
        return true;
    }
}
