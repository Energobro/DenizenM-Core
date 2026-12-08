package com.denizenscript.denizencore.scripts;

import com.denizenscript.denizencore.scripts.containers.ScriptContainer;
import com.denizenscript.denizencore.utilities.CoreConfiguration;
import com.denizenscript.denizencore.utilities.debugging.Debug;
import com.denizenscript.denizencore.objects.ArgumentHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class ScriptBuilder {

    public static final char LINE_PREFIX_CHAR = '^'; // This would be an invisible special character... if SnakeYAML allowed them!

    private static int findLinePrefixEnd(String rawLine) {
        if (rawLine.isEmpty() || rawLine.charAt(0) != LINE_PREFIX_CHAR) {
            return -1;
        }
        int infoEnd = rawLine.indexOf(LINE_PREFIX_CHAR, 1);
        if (infoEnd <= 1 || infoEnd + 1 >= rawLine.length() || rawLine.charAt(infoEnd + 1) != ' ') {
            return -1;
        }
        for (int i = 1; i < infoEnd; i++) {
            char c = rawLine.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
        }
        return infoEnd;
    }

    public static String stripLinePrefix(String rawLine) {
        int infoEnd = findLinePrefixEnd(rawLine);
        if (infoEnd == -1) {
            return rawLine;
        }
        return rawLine.substring(infoEnd + 2); // Skip the symbol and the space after.
    }

    public static List<ScriptEntry> buildScriptEntries(List<Object> contents, ScriptContainer parent, ScriptEntryData data) {
        if (contents == null || contents.isEmpty()) {
            if (CoreConfiguration.debugScriptBuilder) {
                Debug.echoError("Building script entries... no entries to build!");
            }
            return null;
        }
        if (CoreConfiguration.debugScriptBuilder) {
            Debug.echoDebug(parent, "Building script entries:");
        }
        List<ScriptEntry> scriptCommands = new ArrayList<>(contents.size());
        for (Object ientry : contents) {
            if (ientry == null) {
                ientry = "null";
            }
            String entry;
            Object inside;
            if (ientry instanceof Map) {
                Object key = ((Map) ientry).keySet().toArray()[0];
                entry = key.toString();
                Object rawValue = ((Map) ientry).get(key);
                if (!(rawValue instanceof List) && !(rawValue instanceof Map)) {
                    Debug.echoError("Script '" + parent.getName() + "' has invalid line " + ientry + ": line ends with ':' but no script body inside.");
                    return null;
                }
                inside = rawValue;
            }
            else {
                entry = ientry.toString();
                inside = null;
            }
            int lineNum = 1;
            int infoEnd = findLinePrefixEnd(entry);
            if (infoEnd != -1) {
                String lineNumStr = entry.substring(1, infoEnd);
                entry = entry.substring(infoEnd + 2); // Skip the symbol and the space after.
                lineNum = Integer.parseInt(lineNumStr);
            }
            String[] scriptEntry = entry.split(" ", 2);
            try {
                /* Build new script commands */
                String[] args = scriptEntry.length > 1 ?  ArgumentHelper.buildArgs(scriptEntry[1], true) : null;
                if (CoreConfiguration.debugScriptBuilder) {
                    Debug.echoDebug(parent, "Adding '" + scriptEntry[0] + "'  Args: " + Arrays.toString(args));
                }
                ScriptEntry newEntry = new ScriptEntry(scriptEntry[0], args, parent, inside, lineNum);
                newEntry.internal.originalLine = entry;
                newEntry.entryData.transferDataFrom(data);
                scriptCommands.add(newEntry);
            }
            catch (Exception e) {
                Debug.echoError("Exception while building script '" + (parent == null ? "(null)" : parent.getName()) + "'...");
                Debug.echoError(e);
            }
        }
        return scriptCommands;
    }
}
