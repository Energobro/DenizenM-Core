package com.denizenscript.denizencore.scripts.commands.queue;

import com.denizenscript.denizencore.exceptions.InvalidArgumentsException;
import com.denizenscript.denizencore.objects.Argument;
import com.denizenscript.denizencore.utilities.CoreUtilities;
import com.denizenscript.denizencore.utilities.Deprecations;
import com.denizenscript.denizencore.utilities.debugging.Debug;
import com.denizenscript.denizencore.objects.core.ElementTag;
import com.denizenscript.denizencore.scripts.ScriptEntry;
import com.denizenscript.denizencore.scripts.commands.BracedCommand;
import com.denizenscript.denizencore.scripts.queues.ScriptQueue;

import java.util.ArrayList;
import java.util.List;

public class RandomCommand extends BracedCommand {

    public RandomCommand() {
        setName("random");
        setSyntax("random [<commands>]");
        setRequiredArguments(0, 1);
        isProcedural = true;
        asyncSafe = true; // Only touches its own queue and thread-safe data.
    }

    // <--[command]
    // @Name Random
    // @Syntax random [<commands>]
    // @Required 0
    // @Maximum 1
    // @Short Selects a random choice from the following script commands.
    // @Group queue
    //
    // @Description
    // The random command picks one of the following script command and skips all the other script commands that are in its section.
    // Commands like "repeat 1" or "if true" can be used to group together a sublisting of commands to execute together
    // (as a way to get around the 1-command limit).
    //
    // If wanting to choose a random long set of commands,
    // consider instead using <@link command choose> with <@link tag util.random.int.to>
    //
    // @Tags
    // <entry[saveName].possibilities> returns an ElementTag of the possibility count.
    // <entry[saveName].selected> returns an ElementTag of the selected number.
    //
    // @Usage
    // Use to choose randomly from a braced set of commands
    // - random:
    //   - narrate "hi"
    //   - narrate "hello"
    //   - narrate "hey"
    //
    // @Usage
    // Use to perform multiple commands randomly
    // - random:
    //   - repeat 1:
    //     - narrate "Hello"
    //     - narrate "How are you?"
    //   - repeat 1:
    //     - narrate "Hey"
    //     - narrate "It is a nice day."
    // -->

    @Override
    public void parseArgs(ScriptEntry scriptEntry) throws InvalidArgumentsException {
        List<BracedData> bdat = getBracedCommands(scriptEntry, false);
        if (bdat != null && bdat.size() > 0) {
            scriptEntry.addObject("braces", bdat);
        }
        for (Argument arg : scriptEntry) {
            if (arg.matches("{")) {
                break;
            }
            else if (!scriptEntry.hasObject("possibilities")
                    && arg.matchesInteger()) {
                Deprecations.oldStyleRandomCommand.warn(scriptEntry);
                scriptEntry.addObject("possibilities", arg.asElement());
            }
            else {
                arg.reportUnhandled();
            }
        }
        if (!scriptEntry.hasObject("braces")) {
            if (!scriptEntry.hasObject("possibilities")) {
                throw new InvalidArgumentsException("Missing possibilities!");
            }
            if (scriptEntry.getElement("possibilities").asInt() <= 1) {
                throw new InvalidArgumentsException("Must randomly select more than one item.");
            }
            if (scriptEntry.getResidingQueue().pendingEntryCount() < scriptEntry.getElement("possibilities").asInt()) {
                throw new InvalidArgumentsException("Invalid Size! Random # must not be larger than the script!");
            }
        }
    }

    private int previous = 0;
    private int previous2 = 0;
    private int previous3 = 0;

    @Override
    public void execute(ScriptEntry scriptEntry) {
        int possibilities;
        ScriptQueue queue = scriptEntry.getResidingQueue();
        List<ScriptEntry> bracedCommands = null;
        if (!scriptEntry.hasObject("braces")) {
            possibilities = scriptEntry.getElement("possibilities").asInt();
        }
        else {
            bracedCommands = ((List<BracedData>) scriptEntry.getObject("braces")).get(0).value;
            possibilities = bracedCommands.size();
            if (possibilities <= 0) {
                Debug.echoError(scriptEntry, "Random command has no braced choices to pick from!");
                return;
            }
        }
        int selected = CoreUtilities.getRandom().nextInt(possibilities);
        // Try to not duplicate
        if (selected == previous || selected == previous2 || selected == previous3) {
            selected = CoreUtilities.getRandom().nextInt(possibilities);
        }
        if (selected == previous || selected == previous2 || selected == previous3) {
            selected = CoreUtilities.getRandom().nextInt(possibilities);
        }
        previous3 = previous2;
        previous2 = previous;
        previous = selected;
        scriptEntry.saveObject("possibilities", new ElementTag(possibilities));
        scriptEntry.saveObject("selected", new ElementTag(selected));
        if (scriptEntry.dbCallShouldDebug()) {
            Debug.report(scriptEntry, getName(), db("possibilities", possibilities), db("choice", selected + 1));
        }
        scriptEntry.setInstant(true);
        if (bracedCommands == null) {
            ScriptEntry keeping = null;
            for (int x = 0; x < possibilities; x++) {
                ScriptEntry option = queue.consumePending();
                if (option == null) {
                    break;
                }
                if (x == selected) {
                    Debug.echoDebug(scriptEntry, "...selected '" + option.getCommandName() + ": " + option.getOriginalArguments() + "'.");
                    keeping = option;
                }
            }
            if (keeping != null) {
                queue.injectEntryAtStart(keeping);
            }
        }
        else {
            queue.injectEntryAtStart(optionFor(scriptEntry, selected, bracedCommands.get(selected)));
        }
    }

    /**
     * The copy of one option of this random line, built once per entry and reused.
     * <p>
     * Indexed by option, the same way {@link IfCommand#branchBodyFor} indexes branches: which option runs varies per execution, but each
     * one is the same line every time, and the previous run's copy is always consumed from the queue before the entry can run again.
     */
    public static ScriptEntry optionFor(ScriptEntry scriptEntry, int index, ScriptEntry source) {
        List<List<ScriptEntry>> options = scriptEntry.inlinedBranches;
        if (options == null) {
            options = new ArrayList<>(index + 1);
            scriptEntry.inlinedBranches = options;
        }
        while (options.size() <= index) {
            options.add(null);
        }
        List<ScriptEntry> holder = options.get(index);
        if (holder != null) {
            ScriptEntry.resetBodyForReuse(holder);
            return holder.get(0);
        }
        ScriptEntry copy = source.clone();
        copy.entryData.transferDataFrom(scriptEntry.entryData);
        copy.entryData.scriptEntry = copy;
        holder = new ArrayList<>(1);
        holder.add(copy);
        options.set(index, holder);
        return copy;
    }
}
