package com.denizenscript.denizencore.scripts;

import com.denizenscript.denizencore.DenizenCore;
import com.denizenscript.denizencore.exceptions.InvalidArgumentsException;
import com.denizenscript.denizencore.exceptions.InvalidArgumentsRuntimeException;
import com.denizenscript.denizencore.objects.*;
import com.denizenscript.denizencore.objects.core.ElementTag;
import com.denizenscript.denizencore.objects.core.ListTag;
import com.denizenscript.denizencore.objects.core.ScriptTag;
import com.denizenscript.denizencore.scripts.commands.AbstractCommand;
import com.denizenscript.denizencore.scripts.commands.BracedCommand;
import com.denizenscript.denizencore.scripts.commands.CommandRegistry;
import com.denizenscript.denizencore.scripts.commands.Holdable;
import com.denizenscript.denizencore.scripts.commands.core.DebugInvalidCommand;
import com.denizenscript.denizencore.scripts.commands.generator.CommandExecutionGenerator;
import com.denizenscript.denizencore.scripts.containers.ScriptContainer;
import com.denizenscript.denizencore.scripts.queues.ScriptQueue;
import com.denizenscript.denizencore.tags.ParseableTag;
import com.denizenscript.denizencore.tags.TagContext;
import com.denizenscript.denizencore.tags.TagManager;
import com.denizenscript.denizencore.utilities.CoreConfiguration;
import com.denizenscript.denizencore.utilities.CoreUtilities;
import com.denizenscript.denizencore.utilities.DefinitionSlots;
import com.denizenscript.denizencore.utilities.Deprecations;
import com.denizenscript.denizencore.utilities.EnumHelper;
import com.denizenscript.denizencore.utilities.debugging.Debug;
import com.denizenscript.denizencore.utilities.debugging.DebugInternals;
import com.denizenscript.denizencore.utilities.debugging.Debuggable;
import com.denizenscript.denizencore.utilities.text.StringHolder;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLongFieldUpdater;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * ScriptEntry contain information about a single entry from a dScript. It is used
 * by the CommandExecutor, among other parts of Denizen.
 */
public class ScriptEntry implements Cloneable, Debuggable, Iterable<Argument> {

    public static class ScriptEntryInternal {

        public String command = null;

        public AbstractCommand actualCommand = null;

        /** Raw text of arguments list. */
        public List<String> pre_tagged_args = null;

        public List<BracedCommand.BracedData> bracedSet = null;

        /** Full unaltered arguments list. */
        public InternalArgument[] all_arguments = null;

        /** Arguments list, excluding the ones that have pre-handled prefixes. */
        public InternalArgument[] arguments_to_use = null;

        /** Set of arguments given as exact raw input. */
        public HashSet<String> raw_input_args = null;

        public ScriptTag script = null;

        public Object yamlSubcontent = null;

        public boolean instant = false;

        public boolean waitfor = false;

        public boolean hasTags = false;

        public List<Argument> preprocArgs = null;

        /**
         * Per-line data a command works out once and reuses (eg 'choose's jump table, 'repeat's callback entry).
         * Volatile because this is shared by every execution of the line, including ones on async queues: the field is written only after the value is fully built,
         * so a volatile write here is what lets another thread read that value without seeing it half-made.
         */
        public volatile Object specialProcessedData = null;

        public DefinitionSlots slotTable = null;

        public String originalLine = null;

        public int lineNumber;

        public boolean brokenArgs = false;

        public HashMap<String, Integer> argPrefixMap = null;

        public ArgumentIterator argumentIterator = null;

        public EnumArg[] enumVals = null;

        public BooleanArg[] booleans = null;

        public Integer[] prefixedArgMapper = null;

        public int[][] dynamicPrefixArgs = null;

        public StringHolder[][] dynamicPrefixKeys = null;

        public byte shouldDebugState = 0;

        public Boolean shouldDebugBool = null;

        public int defObjects = 8;

        /** If set, this internal data set is privately owned by that one ScriptEntry (for off-thread execution), rather than shared between clones. */
        public ScriptEntry asyncOwner = null;

        /**
         * For an <@link command async> block: the longest its contents have ever taken to run, in nanoseconds. -1 until it has run past its first few runs.
         * Shared between clones on purpose - this measures one line of one script, however many times it runs.
         * See {@link com.denizenscript.denizencore.utilities.CoreConfiguration#asyncBlockInlineThresholdNanos}.
         */
        public volatile long asyncBlockMaxNanos = -1;

        public volatile long waitedMaxNanos = -1;

        public volatile int asyncBlockRuns = 0, waitedRuns = 0;

        public static final int COST_WARMUP_RUNS = 2;

        private static final AtomicLongFieldUpdater<ScriptEntryInternal> ASYNC_BLOCK_MAX = AtomicLongFieldUpdater.newUpdater(ScriptEntryInternal.class, "asyncBlockMaxNanos");

        private static final AtomicLongFieldUpdater<ScriptEntryInternal> WAITED_MAX = AtomicLongFieldUpdater.newUpdater(ScriptEntryInternal.class, "waitedMaxNanos");

        public void recordAsyncBlockCost(long elapsedNanos) {
            int runs = asyncBlockRuns;
            if (runs < COST_WARMUP_RUNS) {
                asyncBlockRuns = runs + 1;
                return;
            }
            ASYNC_BLOCK_MAX.accumulateAndGet(this, elapsedNanos, Math::max);
        }

        public void recordWaitedCost(long elapsedNanos) {
            int runs = waitedRuns;
            if (runs < COST_WARMUP_RUNS) {
                waitedRuns = runs + 1;
                return;
            }
            WAITED_MAX.accumulateAndGet(this, elapsedNanos, Math::max);
        }

        public StringHolder loopValueHolder, loopKeyHolder;

        public volatile ScriptEntry asyncMarkerPrototype;

        /**
         * The internals this one was copied from by {@link #duplicateForAsync}, or null on the original.
         * <p>
         * Every queue running a given script gets its own {@link ScriptEntry} clones, but those clones share one set of internals - which is what lets
         * a command keep state that belongs to a script *line* rather than to a run of it. An async entry breaks that sharing on purpose, so anything
         * genuinely per-line has to be read and written through {@link ScriptEntry#sharedInternal()} instead.
         */
        public ScriptEntryInternal asyncSourceInternal = null;

        public boolean asyncCopyPinned = false;

        public boolean pendingMainThreadRelease = false;

        private static final int MAX_EXTRA_SPARE_ASYNC_COPIES = 16;

        private ScriptEntryInternal[] extraSpareAsyncCopies = null;

        private volatile int extraSpareAsyncCopyCount = 0;

        private static final int SPARE_STRIPES = 8, SPARE_STRIDE = 16;

        private volatile AtomicReferenceArray<ScriptEntryInternal> stripedSpares = null;

        private static final AtomicInteger nextSpareStripe = new AtomicInteger();

        private static final ThreadLocal<Integer> spareStripe = ThreadLocal.withInitial(() -> (nextSpareStripe.getAndIncrement() & (SPARE_STRIPES - 1)) * SPARE_STRIDE + SPARE_STRIDE);

        public static int currentSpareStripe() {
            return spareStripe.get();
        }

        private AtomicReferenceArray<ScriptEntryInternal> createStripedSpares() {
            synchronized (this) {
                if (stripedSpares == null) {
                    stripedSpares = new AtomicReferenceArray<>((SPARE_STRIPES + 1) * SPARE_STRIDE);
                }
                return stripedSpares;
            }
        }

        public ScriptEntryInternal takeSpareAsyncCopy(int stripe) {
            AtomicReferenceArray<ScriptEntryInternal> stripes = stripedSpares;
            ScriptEntryInternal copy = stripes == null || stripes.getPlain(stripe) == null ? null : stripes.getAndSet(stripe, null);
            if (copy != null || extraSpareAsyncCopyCount == 0) {
                return copy;
            }
            synchronized (this) {
                if (extraSpareAsyncCopyCount == 0) {
                    return null;
                }
                int last = extraSpareAsyncCopyCount - 1;
                copy = extraSpareAsyncCopies[last];
                extraSpareAsyncCopies[last] = null;
                extraSpareAsyncCopyCount = last;
                return copy;
            }
        }

        public void offerSpareAsyncCopy(ScriptEntryInternal copy, int stripe) {
            AtomicReferenceArray<ScriptEntryInternal> stripes = stripedSpares;
            if (stripes == null) {
                stripes = createStripedSpares();
            }
            if (stripes.getPlain(stripe) == null && stripes.compareAndSet(stripe, null, copy)) {
                return;
            }
            synchronized (this) {
                if (extraSpareAsyncCopyCount == MAX_EXTRA_SPARE_ASYNC_COPIES) {
                    return;
                }
                if (extraSpareAsyncCopies == null) {
                    extraSpareAsyncCopies = new ScriptEntryInternal[MAX_EXTRA_SPARE_ASYNC_COPIES];
                }
                extraSpareAsyncCopies[extraSpareAsyncCopyCount] = copy;
                extraSpareAsyncCopyCount++;
            }
        }

        public void releaseRunState() {
            releaseArguments(all_arguments, true);
            if (argumentIterator != null) {
                argumentIterator.entry = null;
            }
        }

        public void releaseEntryReferences() {
            releaseArguments(all_arguments, false);
            if (argumentIterator != null && argumentIterator.entry != null) {
                argumentIterator.entry = null;
            }
        }

        private static void releaseArguments(InternalArgument[] args, boolean clearValues) {
            if (args == null) {
                return;
            }
            for (InternalArgument arg : args) {
                if (arg == null || arg == NULL_INTERNAL_ARGUMENT || arg.aHArg == null) {
                    continue;
                }
                if (arg.aHArg.scriptEntry != null) {
                    arg.aHArg.scriptEntry = null;
                }
                if (clearValues && arg.shouldParse && arg.value != null && arg.value.hasTag) {
                    arg.aHArg.clearParsedValue();
                }
            }
        }

        public void copyLineFieldsFrom(ScriptEntryInternal from) {
            command = from.command;
            actualCommand = from.actualCommand;
            pre_tagged_args = from.pre_tagged_args;
            bracedSet = from.bracedSet;
            raw_input_args = from.raw_input_args;
            script = from.script;
            yamlSubcontent = from.yamlSubcontent;
            instant = from.instant;
            waitfor = from.waitfor;
            hasTags = from.hasTags;
            specialProcessedData = from.specialProcessedData;
            loopValueHolder = from.loopValueHolder;
            loopKeyHolder = from.loopKeyHolder;
            slotTable = from.slotTable;
            originalLine = from.originalLine;
            lineNumber = from.lineNumber;
            brokenArgs = from.brokenArgs;
            argPrefixMap = from.argPrefixMap;
            prefixedArgMapper = from.prefixedArgMapper;
            dynamicPrefixArgs = from.dynamicPrefixArgs;
            dynamicPrefixKeys = from.dynamicPrefixKeys;
            shouldDebugState = from.shouldDebugState;
            shouldDebugBool = from.shouldDebugBool;
            defObjects = from.defObjects;
            asyncBlockMaxNanos = from.asyncBlockMaxNanos;
            waitedMaxNanos = from.waitedMaxNanos;
            asyncBlockRuns = from.asyncBlockRuns;
            waitedRuns = from.waitedRuns;
        }

        public void refreshLineFieldsFrom(ScriptEntryInternal from) {
            if (command != from.command) {
                command = from.command;
            }
            if (actualCommand != from.actualCommand) {
                actualCommand = from.actualCommand;
            }
            if (pre_tagged_args != from.pre_tagged_args) {
                pre_tagged_args = from.pre_tagged_args;
            }
            if (bracedSet != from.bracedSet) {
                bracedSet = from.bracedSet;
            }
            if (raw_input_args != from.raw_input_args) {
                raw_input_args = from.raw_input_args;
            }
            if (script != from.script) {
                script = from.script;
            }
            if (yamlSubcontent != from.yamlSubcontent) {
                yamlSubcontent = from.yamlSubcontent;
            }
            if (instant != from.instant) {
                instant = from.instant;
            }
            if (waitfor != from.waitfor) {
                waitfor = from.waitfor;
            }
            if (hasTags != from.hasTags) {
                hasTags = from.hasTags;
            }
            Object processed = from.specialProcessedData;
            if (specialProcessedData != processed) {
                specialProcessedData = processed;
            }
            if (loopValueHolder != from.loopValueHolder) {
                loopValueHolder = from.loopValueHolder;
            }
            if (loopKeyHolder != from.loopKeyHolder) {
                loopKeyHolder = from.loopKeyHolder;
            }
            if (slotTable != from.slotTable) {
                slotTable = from.slotTable;
            }
            if (originalLine != from.originalLine) {
                originalLine = from.originalLine;
            }
            if (lineNumber != from.lineNumber) {
                lineNumber = from.lineNumber;
            }
            if (brokenArgs != from.brokenArgs) {
                brokenArgs = from.brokenArgs;
            }
            if (argPrefixMap != from.argPrefixMap) {
                argPrefixMap = from.argPrefixMap;
            }
            if (prefixedArgMapper != from.prefixedArgMapper) {
                prefixedArgMapper = from.prefixedArgMapper;
            }
            if (dynamicPrefixArgs != from.dynamicPrefixArgs) {
                dynamicPrefixArgs = from.dynamicPrefixArgs;
            }
            if (dynamicPrefixKeys != from.dynamicPrefixKeys) {
                dynamicPrefixKeys = from.dynamicPrefixKeys;
            }
            if (shouldDebugState != from.shouldDebugState) {
                shouldDebugState = from.shouldDebugState;
            }
            if (shouldDebugBool != from.shouldDebugBool) {
                shouldDebugBool = from.shouldDebugBool;
            }
            if (defObjects != from.defObjects) {
                defObjects = from.defObjects;
            }
        }

        /**
         * Creates a copy of this internal data with its own private argument objects.
         * <p>
         * Normally, cloned script entries share their internals (including the single reusable Argument object per raw argument),
         * which is a major performance win but is only valid while every entry from a given script runs on one thread at a time.
         * An entry that will run async needs its own copies, so that a parallel run of the same script can't overwrite its parsed argument values mid-command.
         */
        public ScriptEntryInternal duplicateForAsync() {
            ScriptEntryInternal result = new ScriptEntryInternal();
            // Chains of duplicates all point at the one original, so per-line state stays in a single place no matter how the entry got here.
            result.asyncSourceInternal = asyncSourceInternal != null ? asyncSourceInternal : this;
            result.copyLineFieldsFrom(this);
            result.enumVals = enumVals == null ? null : enumVals.clone();
            result.booleans = booleans == null ? null : booleans.clone();
            if (preprocArgs != null) {
                result.preprocArgs = new ArrayList<>(preprocArgs.size());
                for (Argument arg : preprocArgs) {
                    result.preprocArgs.add(arg.clone());
                }
            }
            IdentityHashMap<InternalArgument, InternalArgument> copies = new IdentityHashMap<>();
            result.all_arguments = duplicateArguments(all_arguments, copies);
            result.arguments_to_use = duplicateArguments(arguments_to_use, copies);
            return result;
        }

        private static InternalArgument[] duplicateArguments(InternalArgument[] args, IdentityHashMap<InternalArgument, InternalArgument> copies) {
            if (args == null) {
                return null;
            }
            InternalArgument[] result = new InternalArgument[args.length];
            for (int i = 0; i < args.length; i++) {
                result[i] = duplicateArgument(args[i], copies);
            }
            return result;
        }

        private static InternalArgument duplicateArgument(InternalArgument arg, IdentityHashMap<InternalArgument, InternalArgument> copies) {
            if (arg == null || arg == NULL_INTERNAL_ARGUMENT) { // The null placeholder is never parsed into, so it's safe to keep shared.
                return arg;
            }
            InternalArgument existing = copies.get(arg);
            if (existing != null) { // 'arguments_to_use' holds the same objects as 'all_arguments' - that relationship must be preserved.
                return existing;
            }
            InternalArgument result = new InternalArgument();
            copies.put(arg, result);
            result.value = arg.value; // ParseableTag is read-only while parsing, so it's safe to share.
            result.shouldParse = arg.shouldParse;
            result.hadColon = arg.hadColon;
            result.fullOriginalRawValue = arg.fullOriginalRawValue;
            result.shouldUse = arg.shouldUse;
            result.prefix = duplicateArgument(arg.prefix, copies);
            result.aHArg = arg.aHArg == null ? null : arg.aHArg.clone();
            return result;
        }
    }

    public static class BooleanArg {

        public static BooleanArg TRUE = new BooleanArg(true, 0);
        public static BooleanArg FALSE = new BooleanArg(false, 0);

        public final Boolean rawValue;

        public final int argIndex;

        public BooleanArg(Boolean rawValue, int argIndex) {
            this.rawValue = rawValue;
            this.argIndex = argIndex;
        }
    }

    public static class EnumArg {

        public final Enum rawValue;

        public final int argIndex;

        public EnumArg(Enum rawValue, int argIndex) {
            this.rawValue = rawValue;
            this.argIndex = argIndex;
        }
    }

    public static class InternalArgument {

        public InternalArgument prefix = null;

        public ParseableTag value = null;

        public Argument aHArg = null;

        public boolean shouldParse = false;

        public boolean hadColon = false;

        public String fullOriginalRawValue = null;

        public boolean shouldUse = true;
    }

    public static class ArgumentIterator implements Iterator<Argument> {

        public ArgumentIterator(ScriptEntry entry) {
            this.entry = entry;
        }

        public ScriptEntry entry;

        public int index = 0;

        @Override
        public boolean hasNext() {
            return index < entry.internal.arguments_to_use.length;
        }

        @Override
        public Argument next() {
            return entry.argAtIndex(entry.internal.arguments_to_use, index++);
        }
    }

    /**
     * Gives this entry its own private copy of its internal argument data, so that it can safely be executed off the main thread.
     * Called automatically for entries in async queues and for '~' waited commands that run async - manual calls are only needed for custom execution paths.
     */
    /**
     * The one set of internals shared by every queue running this script line, which for an async entry is not its own.
     * <p>
     * Use this for state that belongs to the line rather than to a run of it - {@code ratelimit}'s timers are the case that matters.
     * Writing such state to {@link #internal} directly works right up until an async queue runs the line, at which point each queue
     * quietly gets its own copy and the state stops being shared at all.
     */
    public ScriptEntryInternal sharedInternal() {
        return internal.asyncSourceInternal != null ? internal.asyncSourceInternal : internal;
    }

    public void makeAsyncSafe() {
        if (internal.asyncOwner == this) {
            return;
        }
        internal = internal.duplicateForAsync();
        internal.asyncOwner = this;
        internal.argumentIterator = new ArgumentIterator(this);
    }

    public void makeAsyncSafe(ScriptQueue leasingQueue) {
        if (internal.asyncOwner == this) {
            return;
        }
        ScriptEntryInternal source = sharedInternal();
        ScriptEntryInternal copy = source.takeSpareAsyncCopy(leasingQueue.spareStripe());
        if (copy == null) {
            copy = internal.duplicateForAsync();
            copy.argumentIterator = new ArgumentIterator(this);
        }
        else {
            copy.refreshLineFieldsFrom(source);
            copy.argumentIterator.entry = this;
        }
        copy.asyncOwner = this;
        copy.asyncCopyPinned = false;
        internal = copy;
        leasingQueue.leaseAsyncCopy(copy);
    }

    @Override
    public ArgumentIterator iterator() {
        // NOTE: This relies strongly on the assumption that any one set of internals is only executed by one thread at a time.
        // Entries that run off-thread get isolated internals via makeAsyncSafe() to uphold that.
        internal.argumentIterator.index = internal.actualCommand != null ? internal.actualCommand.linearHandledCount : 0;
        internal.argumentIterator.entry = this;
        return internal.argumentIterator;
    }

    public final Argument argAtIndex(boolean isLinear, int index) {
        return argAtIndex(isLinear ? internal.arguments_to_use : internal.all_arguments, index);
    }

    public final Argument argAtIndex(ScriptEntry.InternalArgument[] argSet, int index) {
        InternalArgument internalArg = argSet[index];
        Argument arg = internalArg.aHArg;
        if (internalArg.shouldParse) {
            TagManager.fillArgumentObjects(internalArg, arg, context);
            if (internalArg.hadColon && arg.prefix == null && arg.object instanceof ElementTag element && element.isRawInput) {
                arg.fillStr(arg.object.toString());
                if (arg.prefix != null && !internal.actualCommand.allowedDynamicPrefixes) {
                    arg.prefixWasDynamic = true;
                }
            }
            arg.canBeElement = arg.object instanceof ElementTag;
        }
        arg.scriptEntry = this;
        return arg;
    }

    public final boolean argAsBoolean(String argName) {
        Integer index = internal.actualCommand.booleansHandled.get(argName);
        if (index == null) {
            throw new InvalidArgumentsRuntimeException("Invalid command '" + internal.actualCommand.getName() + "' has mishandled booleans.");
        }
        BooleanArg boolArg = internal.booleans[index];
        if (boolArg == null) {
            return false;
        }
        if (boolArg.rawValue != null) {
            return boolArg.rawValue;
        }
        Argument arg = argAtIndex(internal.all_arguments, boolArg.argIndex);
        return arg.asElement().asBoolean();
    }

    /**
     * Gets the List(ObjectTag) value of an argument by prefix name and type class.
     * @param throwError true if objects of the wrong type should error. False if wrong type should be ignored. Missing prefix never errors.
     */
    public final <T extends ObjectTag> List<T> argForPrefixList(String prefix, Class<T> clazz, boolean throwError) {
        Argument arg = argForPrefix(prefix);
        if (arg == null) {
            return null;
        }
        if (arg.matchesArgumentList(clazz)) {
            return arg.asType(ListTag.class).filter(clazz, this);
        }
        else if (throwError) {
            throw new InvalidArgumentsRuntimeException("Invalid input to '" + prefix + "': '" + arg.getValue() + "': not a valid " + clazz.getName());
        }
        return null;
    }

    public <T extends ObjectTag> T requiredArgForPrefix(String prefix, Class<T> clazz) {
        T result = argForPrefix(prefix, clazz, true);
        if (result == null) {
            throw new InvalidArgumentsRuntimeException("Must specify input to '" + prefix + "' argument. Did you forget an argument? Check meta docs!");
        }
        return result;
    }

    /**
     * Gets the ObjectTag value of an argument by prefix name and type class.
     * @param throwError true if objects of the wrong type should error. False if wrong type should be ignored. Missing prefix never errors.
     */
    public final <T extends ObjectTag> T argForPrefix(String prefix, Class<T> clazz, boolean throwError) {
        Argument arg = argForPrefix(prefix);
        if (arg == null) {
            return null;
        }
        if (arg.matchesArgumentType(clazz)) {
            return arg.asType(clazz);
        }
        else if (throwError) {
            throw new InvalidArgumentsRuntimeException("Invalid input to '" + prefix + "': '" + arg.getValue() + "': not a valid " + DebugInternals.getClassNameOpti(clazz));
        }
        return null;
    }

    public final Argument argForPrefix(String prefix) {
        Integer index = internal.argPrefixMap.get(prefix);
        if (index == null) {
            return null;
        }
        return argAtIndex(internal.all_arguments, index);
    }

    public ElementTag requiredArgForPrefixAsElement(String prefix) {
        ElementTag result = argForPrefixAsElement(prefix, null);
        if (result == null) {
            throw new InvalidArgumentsRuntimeException("Must specify input to '" + prefix + "' argument. Did you forget an argument? Check meta docs!");
        }
        return result;
    }

    public final ElementTag argForPrefixAsElement(String prefix, String defaultValue) {
        Argument arg = argForPrefix(prefix);
        ElementTag result;
        if (arg == null) {
            if (defaultValue == null) {
                return null;
            }
            result = new ElementTag(defaultValue);
        }
        else {
            result = arg.asElement();
        }
        result.setPrefix(prefix);
        return result;
    }

    public ScriptEntryData entryData;

    public ScriptQueue queue = null;

    public ScriptEntryInternal internal;

    public TagContext context;

    private Map<String, Object> objects = null;

    private Object data;

    public Object commandState;

    public boolean forceInstant = false;

    private ScriptEntry owner = null;

    public String saveName = null;

    public List<ScriptEntry> inlinedBody = null;

    public List<List<ScriptEntry>> inlinedBranches = null;

    private static boolean carriesTag(InternalArgument arg) {
        return (arg.value != null && arg.value.hasTag) || (arg.prefix != null && arg.prefix.value != null && arg.prefix.value.hasTag);
    }

    public void resetForReuse() {
        if (objects != null) {
            objects.clear();
        }
        data = null;
        commandState = null;
        saveName = null;
    }

    public static void resetBodyForReuse(List<ScriptEntry> body) {
        for (int i = 0; i < body.size(); i++) {
            body.get(i).resetForReuse();
        }
    }

    public List<BracedCommand.BracedData> getBracedSet() {
        return internal.bracedSet;
    }

    private ScriptEntryData contextData;

    private int contextChangeCounter;

    public TagContext getContext() {
        return context;
    }

    public void updateContext() {
        if (context != null && contextData == entryData && contextChangeCounter == entryData.changeCounter
                && context.definitionProvider == queue && context.contextSource == (queue == null ? null : queue.contextSource)) {
            return;
        }
        context = DenizenCore.implementation.getTagContext(this);
        contextData = entryData;
        contextChangeCounter = entryData.changeCounter;
    }

    public void setBracedSet(List<BracedCommand.BracedData> set) {
        if (set != null && internal.slotTable != null) {
            for (BracedCommand.BracedData data : set) {
                SlotAllocator.allocate(data.value, internal.slotTable);
            }
        }
        internal.bracedSet = set;
    }

    public final static Argument NULL_ARGUMENT = new Argument("null_trick", "null_trick");

    private static final ArrayList<ScriptEntryInternal> pendingMainThreadReleases = new ArrayList<>();

    public static void markForMainThreadRelease(ScriptEntryInternal internal) {
        internal.pendingMainThreadRelease = true;
        pendingMainThreadReleases.add(internal);
    }

    public static void releasePendingMainThreadRuns() {
        ArrayList<ScriptEntryInternal> pending = pendingMainThreadReleases;
        for (int i = 0; i < pending.size(); i++) {
            ScriptEntryInternal internal = pending.get(i);
            internal.pendingMainThreadRelease = false;
            internal.releaseEntryReferences();
        }
        pending.clear();
    }

    public final static InternalArgument NULL_INTERNAL_ARGUMENT = new InternalArgument();

    static {
        NULL_INTERNAL_ARGUMENT.aHArg = NULL_ARGUMENT;
        NULL_INTERNAL_ARGUMENT.value = TagManager.DEFAULT_PARSEABLE_EMPTY;
        NULL_INTERNAL_ARGUMENT.fullOriginalRawValue = "";
    }

    @Override
    public ScriptEntry clone() {
        try {
            ScriptEntry se = (ScriptEntry) super.clone();
            se.inlinedBody = null;
            se.inlinedBranches = null;
            se.objects = null;
            se.entryData = entryData.clone();
            se.entryData.scriptEntry = se;
            se.updateContext();
            return se;
        }
        catch (CloneNotSupportedException ex) {
            throw new RuntimeException(ex);
        }
    }

    /**
     * Clones this entry with another entry's data, in one step.
     * <p>
     * Equivalent to {@code clone()} followed by {@link #copyFrom}, but without cloning this entry's own data and building a tag
     * context for it first, only to throw both away a line later. Loop bodies are rebuilt this way on every single iteration,
     * so that discarded pair was one of the most-repeated allocations in the engine.
     */
    public ScriptEntry cloneWithData(ScriptEntryData data) {
        return cloneWithData(data, null);
    }

    public ScriptEntry cloneWithData(ScriptEntryData data, ScriptQueue intoQueue) {
        try {
            ScriptEntry se = (ScriptEntry) super.clone();
            se.inlinedBody = null;
            se.inlinedBranches = null;
            se.objects = null;
            se.entryData = data.clone();
            if (intoQueue != null) {
                se.setSendingQueue(intoQueue);
            }
            se.updateContext();
            se.entryData.scriptEntry = se;
            return se;
        }
        catch (CloneNotSupportedException ex) {
            throw new RuntimeException(ex);
        }
    }

    public ScriptEntry cloneForSection(ScriptEntryData parentData) {
        try {
            ScriptEntry se = (ScriptEntry) super.clone();
            se.inlinedBody = null;
            se.inlinedBranches = null;
            se.objects = null;
            se.entryData = entryData.clone();
            se.entryData.transferDataFrom(parentData);
            se.entryData.scriptEntry = se;
            return se;
        }
        catch (CloneNotSupportedException ex) {
            throw new RuntimeException(ex);
        }
    }

    public ScriptEntry cloneWithDataFrom(ScriptEntry copyFrom) {
        try {
            ScriptEntry se = (ScriptEntry) super.clone();
            se.inlinedBody = null;
            se.inlinedBranches = null;
            se.objects = null;
            se.entryData = copyFrom.entryData.clone();
            se.setSendingQueue(copyFrom.getResidingQueue());
            se.updateContext();
            se.entryData.scriptEntry = se;
            return se;
        }
        catch (CloneNotSupportedException ex) {
            throw new RuntimeException(ex);
        }
    }

    public List<Object> getInsideList() {
        if (internal.yamlSubcontent instanceof List) {
            return (List<Object>) internal.yamlSubcontent;
        }
        return null;
    }

    public ScriptEntry(String command, String[] arguments, ScriptContainer script) {
        this(command, arguments, script, null, 0);
    }

    public void crunchInto(InternalArgument argVal, String arg, TagContext refContext) {
        argVal.value = TagManager.parseTextToTag(arg, refContext);
        if (argVal.value.hasTag) {
            internal.hasTags = true;
        }
        argVal.aHArg = new Argument(argVal.prefix == null ? null : argVal.prefix.aHArg.getRawValue(), arg);
        if (argVal.value.rawObject != null) {
            argVal.aHArg.object = argVal.value.rawObject;
            argVal.aHArg.unsetValue();
        }
    }

    public ScriptEntry(String command, String[] arguments, ScriptContainer script, Object insides, int lineNum) {
        if (command == null) {
            throw new RuntimeException("Command name cannot be null!");
        }
        internal = new ScriptEntryInternal();
        internal.lineNumber = lineNum;
        entryData = DenizenCore.implementation.getEmptyScriptEntryData();
        internal.command = CoreUtilities.toUpperCase(command);
        internal.yamlSubcontent = insides;
        internal.argPrefixMap = new HashMap<>();
        if (script != null) {
            internal.script = script.getAsScriptArg();
        }
        updateContext();
        if (command.length() > 0) {
            if (command.charAt(0) == '^') {
                internal.instant = true;
                internal.command = command.substring(1);
            }
            else if (command.charAt(0) == '~') {
                internal.command = command.substring(1);
                internal.actualCommand = DenizenCore.commandRegistry.get(internal.command);
                if (internal.actualCommand instanceof Holdable) {
                    internal.waitfor = true;
                }
                else if (internal.actualCommand != null) {
                    Debug.echoError(this, "The command '" + internal.command + "' cannot be waited for!");
                }
            }
            internal.actualCommand = DenizenCore.commandRegistry.get(internal.command);
            if (internal.actualCommand != null && internal.actualCommand.forceHold) {
                internal.waitfor = true;
            }
            if (internal.actualCommand == null) {
                if (!AbstractCommand.noErrorCommandNames.contains(CoreUtilities.toLowerCase(internal.command))) {
                    Debug.echoError(this, "Unknown command '" + internal.command + "'.");
                }
            }
        }
        else {
            internal.actualCommand = null;
        }
        boolean hasBraces = false;
        internal.raw_input_args = new HashSet<>();
        if (internal.actualCommand != null) {
            internal.booleans = new BooleanArg[internal.actualCommand.booleansHandled.size()];
            internal.enumVals = new EnumArg[internal.actualCommand.enumsHandled.size()];
            internal.prefixedArgMapper = new Integer[internal.actualCommand.prefixesThusFar];
        }
        if (arguments != null) {
            internal.pre_tagged_args = new ArrayList<>(arguments.length);
            internal.preprocArgs = new ArrayList<>(arguments.length);
            int nested_depth = 0;
            for (String arg : arguments) {
                if (arg.lastIndexOf('>') > arg.indexOf('<') && arg.contains("<^")) {
                    Deprecations.instantTags.warn(this);
                }
                if (arg.equals("{")) {
                    if (!hasBraces) {
                        if (getScript() != null) { // ex command allowed to bypass
                            Deprecations.oldBraceSyntax.warn(this);
                        }
                        hasBraces = true;
                    }
                    nested_depth++;
                    internal.pre_tagged_args.add(arg);
                    continue;
                }
                if (arg.equals("}")) {
                    nested_depth--;
                    internal.pre_tagged_args.add(arg);
                    continue;
                }
                if (nested_depth > 0) {
                    internal.pre_tagged_args.add(arg);
                    continue;
                }
                String parg = arg;
                String after = null;
                if (parg.endsWith("{")) {
                    after = "{";
                    parg = parg.substring(0, parg.length() - 1);
                    Debug.echoError(this, "Command '" + command + "' in script '" + (script == null ? "(None)" : script.getName()) + "' has typo: brace written without space... like 'arg{' when it should be 'arg {'.");
                }
                Argument argObj = new Argument(arg);
                if (argObj.hasPrefix()) {
                    if (argObj.matchesPrefix("save")) {
                        argObj.preprocKind = Argument.PREPROC_SAVE;
                        internal.preprocArgs.add(argObj);
                    }
                    else if (argObj.matchesPrefix("if")) {
                        argObj.preprocKind = Argument.PREPROC_IF;
                        internal.preprocArgs.add(argObj);
                    }
                    else if (DenizenCore.implementation.needsHandleArgPrefix(argObj.prefix)) {
                        argObj.preprocKind = Argument.PREPROC_CUSTOM;
                        internal.preprocArgs.add(argObj);
                    }
                    else {
                        internal.pre_tagged_args.add(arg);
                    }
                }
                else {
                    internal.pre_tagged_args.add(parg);
                }
                if (after != null) {
                    internal.pre_tagged_args.add(after);
                    if (after.equals("{")) {
                        nested_depth++;
                        internal.pre_tagged_args.add(arg);
                        continue;
                    }
                }
            }
            nested_depth = 0;
            TagContext refContext = DenizenCore.implementation.getTagContext(this);
            ArrayList<InternalArgument> allArgs = new ArrayList<>(internal.pre_tagged_args.size());
            ArrayList<int[]> dynamicFound = null;
            ArrayList<StringHolder> dynamicKeys = null;
            for (int i = 0; i < internal.pre_tagged_args.size(); i++) {
                String arg = internal.pre_tagged_args.get(i);
                if (arg.equals("{")) {
                    InternalArgument brace = new InternalArgument();
                    brace.fullOriginalRawValue = "{";
                    brace.aHArg = new Argument("", "{");
                    allArgs.add(brace);
                    nested_depth++;
                    continue;
                }
                if (arg.equals("}")) {
                    InternalArgument brace = new InternalArgument();
                    brace.fullOriginalRawValue = "}";
                    brace.aHArg = new Argument("", "}");
                    allArgs.add(brace);
                    nested_depth--;
                    continue;
                }
                allArgs.add(NULL_INTERNAL_ARGUMENT);
                if (nested_depth > 0) {
                    continue;
                }
                InternalArgument argVal = new InternalArgument();
                argVal.fullOriginalRawValue = arg;
                allArgs.set(i, argVal);
                int first_colon = arg.indexOf(':');
                argVal.hadColon = first_colon > 0;
                int first_not_prefix = (internal.actualCommand != null && internal.actualCommand.anyPrefixSymbolAllowed) ? arg.length() : Argument.prefixCharsAllowed.indexOfFirstNonMatch(arg);
                if (first_colon > 0 && first_not_prefix >= first_colon) {
                    argVal.prefix = new InternalArgument();
                    argVal.prefix.fullOriginalRawValue = arg.substring(0, first_colon);
                    crunchInto(argVal.prefix, argVal.prefix.fullOriginalRawValue, refContext);
                    arg = arg.substring(first_colon + 1);
                }
                crunchInto(argVal, arg, refContext);
                boolean anyTag = argVal.value.hasTag || (argVal.prefix != null && argVal.prefix.value != null && argVal.prefix.value.hasTag);
                if (anyTag && (internal.actualCommand == null || internal.actualCommand.shouldPreParse())) {
                    argVal.shouldParse = true;
                }
                if (argVal.value.rawObject != null && argVal.prefix == null && internal.actualCommand != null) {
                    String raw = CoreUtilities.toLowerCase(argVal.value.rawObject.toString());
                    if (!internal.raw_input_args.contains(raw)) {
                        internal.raw_input_args.add(raw);
                        Integer booleanIndex = internal.actualCommand.booleansHandled.get(raw);
                        if (booleanIndex != null && internal.booleans[booleanIndex] == null) {
                            internal.booleans[booleanIndex] = BooleanArg.TRUE;
                            argVal.shouldUse = false;
                        }
                    }
                }
                if (argVal.prefix != null && argVal.prefix.value.rawObject != null) {
                    String prefix = CoreUtilities.toLowerCase(argVal.prefix.value.rawObject.toString());
                    if (internal.actualCommand != null) {
                        String altPrefix = internal.actualCommand.prefixRemapper.get(prefix);
                        if (altPrefix != null) {
                            prefix = altPrefix;
                        }
                        Integer prefixIndex = internal.actualCommand.prefixesHandled.get(prefix);
                        if (prefixIndex != null && !internal.argPrefixMap.containsKey(prefix)) {
                            argVal.shouldUse = false;
                            internal.prefixedArgMapper[prefixIndex] = i;
                        }
                        Integer enumIndex = internal.actualCommand.enumPrefixes.get(prefix);
                        if (enumIndex != null && internal.enumVals[enumIndex] == null) {
                            argVal.shouldUse = false;
                            internal.enumVals[enumIndex] = new EnumArg(null, i);
                        }
                        Integer booleanIndex = internal.actualCommand.booleansHandled.get(prefix);
                        if (booleanIndex != null && internal.booleans[booleanIndex] == null) {
                            argVal.shouldUse = false;
                            if (argVal.value.rawObject != null) {
                                String rawText = CoreUtilities.toLowerCase(argVal.value.rawObject.toString());
                                if (rawText.equals("true")) {
                                    internal.booleans[booleanIndex] = BooleanArg.TRUE;
                                }
                                else if (rawText.equals("false")) {
                                    internal.booleans[booleanIndex] = BooleanArg.FALSE;
                                }
                                else {
                                    Debug.echoError(this, "Argument '" + prefix + "' expects a boolean ('true' or 'false') but was given '" + rawText + "'");
                                    internal.booleans[booleanIndex] = new BooleanArg(null, i);
                                }
                            }
                            else {
                                internal.booleans[booleanIndex] = new BooleanArg(null, i);
                            }
                        }
                    }
                    internal.argPrefixMap.put(prefix, i);
                }
                if (argVal.prefix == null && argVal.value.rawObject != null && internal.actualCommand != null) {
                    String raw = CoreUtilities.toLowerCase(argVal.value.rawObject.toString());
                    for (Map.Entry<EnumHelper, Integer> enumType : internal.actualCommand.enumsHandled.entrySet()) {
                        Enum val = (Enum) enumType.getKey().valuesMapLower.get(EnumHelper.cleanKey(raw));
                        if (val != null && internal.enumVals[enumType.getValue()] == null) {
                            internal.enumVals[enumType.getValue()] = new EnumArg(val, 0);
                            argVal.shouldUse = false;
                            break;
                        }
                    }
                }
                if (first_colon > 0 && internal.actualCommand != null && !internal.actualCommand.dynamicPrefixFamilies.isEmpty()) {
                    String head = argVal.fullOriginalRawValue.substring(0, first_colon);
                    List<String> families = internal.actualCommand.dynamicPrefixFamilies;
                    for (int f = 0; f < families.size(); f++) {
                        String family = families.get(f);
                        if (head.length() > family.length() && head.startsWith(family)) {
                            argVal.shouldUse = false;
                            if (dynamicFound == null) {
                                dynamicFound = new ArrayList<>();
                                dynamicKeys = new ArrayList<>();
                            }
                            dynamicFound.add(new int[] {f, i});
                            dynamicKeys.add(head.indexOf('<') < 0 ? new StringHolder(head.substring(family.length())) : null);
                            break;
                        }
                    }
                }
            }
            if (dynamicFound != null) {
                int familyCount = internal.actualCommand.dynamicPrefixFamilies.size();
                internal.dynamicPrefixArgs = new int[familyCount][];
                internal.dynamicPrefixKeys = new StringHolder[familyCount][];
                for (int f = 0; f < familyCount; f++) {
                    int count = 0;
                    for (int[] found : dynamicFound) {
                        if (found[0] == f) {
                            count++;
                        }
                    }
                    if (count == 0) {
                        continue;
                    }
                    int[] indices = new int[count];
                    StringHolder[] keys = new StringHolder[count];
                    int filled = 0;
                    for (int j = 0; j < dynamicFound.size(); j++) {
                        if (dynamicFound.get(j)[0] == f) {
                            indices[filled] = dynamicFound.get(j)[1];
                            keys[filled] = dynamicKeys.get(j);
                            filled++;
                        }
                    }
                    internal.dynamicPrefixArgs[f] = indices;
                    internal.dynamicPrefixKeys[f] = keys;
                }
            }
            internal.all_arguments = allArgs.toArray(new InternalArgument[0]);
            ArrayList<InternalArgument> argsToUse = new ArrayList<>(internal.all_arguments.length);
            for (InternalArgument arg : internal.all_arguments) {
                if (internal.actualCommand instanceof BracedCommand && arg.fullOriginalRawValue.equals("{")) {
                    break;
                }
                if (arg.shouldUse) {
                    argsToUse.add(arg);
                }
            }
            internal.arguments_to_use = argsToUse.toArray(new InternalArgument[0]);
        }
        else {
            internal.preprocArgs = new ArrayList<>();
            internal.pre_tagged_args = new ArrayList<>();
            internal.all_arguments = new InternalArgument[0];
            internal.arguments_to_use = new InternalArgument[0];
            internal.raw_input_args = new HashSet<>();
        }
        if (internal.actualCommand != null) {
            int argCount = getOriginalArguments().size();
            if (argCount < internal.actualCommand.minimumArguments || (!hasBraces && argCount > internal.actualCommand.maximumArguments)
                    || (internal.actualCommand.generatedExecutor != null && !internal.actualCommand.generatorInfiniteArgs && internal.arguments_to_use.length > internal.actualCommand.linearHandledCount)) {
                internal.brokenArgs = true;
                DebugInvalidCommand.informBrokenArgs(internal.actualCommand, this);
                internal.actualCommand = CommandRegistry.debugInvalidCommand;
            }
            if (internal.actualCommand instanceof BracedCommand) {
                // 'false' because the return value is thrown away: this call exists to build and cache the braced set, and duplicating it
                // clones every line of the body only to drop the copies. Entries are built recursively, so a nested block paid that at
                // every level.
                BracedCommand.getBracedCommands(this, false);
            }
            if (internal.actualCommand.generatedExecutor != null) {
                for (CommandExecutionGenerator.ArgData arg : internal.actualCommand.generatedExecutor.args) {
                    if (arg.isLinear) {
                        if (arg.index < internal.arguments_to_use.length) {
                            InternalArgument target = internal.arguments_to_use[arg.index];
                            if (target != NULL_INTERNAL_ARGUMENT) {
                                target.shouldParse = arg.shouldParse && carriesTag(target);
                            }
                        }
                    }
                }
            }
        }
        else {
            internal.actualCommand = CommandRegistry.debugInvalidCommand;
        }
        internal.argumentIterator = new ArgumentIterator(this);
        internal.defObjects = internal.actualCommand.generatedExecutor != null ? 0 : 8;
    }

    public ScriptEntry saveObject(String key, ObjectTag object) {
        if (saveName != null) {
            synchronized (this) {
                queue.addDefinition("__save_entries." + saveName + "." + key, object);
            }
        }
        return this;
    }

    @Deprecated
    public ScriptEntry addObject(String key, Object object) {
        if (object == null) {
            return this;
        }
        if (object instanceof ObjectTag) {
            ((ObjectTag) object).setPrefix(key);
        }
        if (objects == null) {
            objects = new HashMap<>(8);
        }
        objects.put(key, object);
        return this;
    }

    @Deprecated
    public ScriptEntry defaultObject(String key, Object... objects) throws InvalidArgumentsException {
        if (this.objects == null || !this.objects.containsKey(key)) {
            for (Object obj : objects) {
                if (obj != null) {
                    this.addObject(key, obj);
                    break;
                }
            }
        }
        return this;
    }

    ////////////
    // INSTANCE METHODS
    //////////

    /**
     * Gets the original, pre-tagged arguments, as constructed. This is simply a copy of
     * the original arguments, immune from any changes that may be made (such as tag filling)
     * by the CommandExecutor.
     *
     * @return unmodified arguments from entry creation
     */
    public List<String> getOriginalArguments() {
        return internal.pre_tagged_args;
    }

    public String getCommandName() {
        return internal.command;
    }

    public AbstractCommand getCommand() {
        return internal.actualCommand;
    }

    public void setOwner(ScriptEntry owner) {
        this.owner = owner;
    }

    public ScriptEntry getOwner() {
        return owner;
    }

    public Object getData() {
        return data;
    }

    public void setData(Object result) {
        this.data = result;
    }

    public void copyFrom(ScriptEntry entry) {
        entryData = entry.entryData.clone();
        setSendingQueue(entry.getResidingQueue());
        updateContext();
    }

    //////////////////
    // SCRIPTENTRY CONTEXT
    //////////////

    @Deprecated
    public Object getObject(String key) {
        try {
            if (objects == null) {
                return null;
            }
            return objects.get(key);
        }
        catch (Exception ex) {
            if (CoreConfiguration.debugVerbose) {
                Debug.echoError(ex);
            }
            return null;
        }
    }

    @Deprecated
    public <T> T getObjectTag(String key) {
        try {
            if (objects == null) {
                return null;
            }
            Object gotten = objects.get(key);
            if (gotten == null) {
                return null;
            }
            if (gotten instanceof Enum) {
                return (T) new ElementTag(((Enum) gotten));
            }
            return (T) gotten;
        }
        catch (Exception ex) {
            if (CoreConfiguration.debugVerbose) {
                Debug.echoError(ex);
            }
            return null;
        }
    }

    @Deprecated
    public ElementTag getElement(String key) {
        try {
            if (objects == null) {
                return null;
            }
            Object gotten = objects.get(key);
            if (gotten == null) {
                return null;
            }
            return (ElementTag) gotten;
        }
        catch (Exception ex) {
            if (CoreConfiguration.debugVerbose) {
                Debug.echoError(ex);
            }
            return null;
        }
    }

    @Deprecated
    public boolean hasObject(String key) {
        return objects != null && objects.containsKey(key);
    }

    /////////////
    // CORE LINKED OBJECTS
    ///////

    public ScriptTag getScript() {
        return internal.script;
    }

    public ScriptContainer getScriptContainer() {
        return getScript() != null ? getScript().getContainer() : null;
    }

    public ScriptEntry setScript(String scriptName) {
        internal.script = ScriptTag.valueOf(scriptName, CoreUtilities.basicContext);
        return this;
    }

    public ScriptQueue getResidingQueue() {
        return queue;
    }

    public void setSendingQueue(ScriptQueue scriptQueue) {
        queue = scriptQueue;
    }

    //////////////
    // TimedQueue FEATURES
    /////////

    public boolean isInstant() {
        return internal.instant || forceInstant;
    }

    public ScriptEntry setInstant(boolean instant) {
        forceInstant = instant;
        return this;
    }

    public boolean shouldWaitFor() {
        return internal.waitfor && queue.holdingOn == this;
    }

    /**
     * Returns true if this entry was written with the given word as a plain unprefixed argument, eg "per_player".
     * <p>
     * Reads the raw script text, gathered when the entry was created, so this works before the arguments have been parsed.
     * The name must be given in lowercase, and must be a word the script wrote literally - a tag that resolves to it won't match.
     */
    public boolean hasRawArgument(String argName) {
        return internal.raw_input_args != null && internal.raw_input_args.contains(argName);
    }

    /**
     * Returns true if this entry was written with the given prefix, eg the "to_permission" of "to_permission:my.node".
     * <p>
     * The same idea as {@link #hasRawArgument}, but for the prefixed form, which that one never sees - it only gathers arguments written without a prefix.
     * Reads the raw script text, so this works before the arguments have been parsed. The name must be given in lowercase, and must be a prefix the script wrote literally.
     */
    public boolean hasRawArgumentPrefix(String prefixName) {
        if (internal.all_arguments == null) {
            return false;
        }
        for (InternalArgument arg : internal.all_arguments) {
            if (arg != null && arg.prefix != null && prefixName.equals(CoreUtilities.toLowerCase(arg.prefix.fullOriginalRawValue))) {
                return true;
            }
        }
        return false;
    }

    public void setFinished(boolean finished) {
        if (!finished) {
            throw new RuntimeException("setFinished called weird");
        }
        if (!internal.waitfor) {
            return;
        }
        if (queue.holdingOn == this) {
            queue.holdingOn = null;
            // Volatile write above, so anything the async worker did before finishing is visible to the queue's thread once it sees the null.
            queue.wake();
        }
    }

    /////////////
    // DEBUGGABLE
    /////////

    public boolean debugThisLine = false;

    public boolean dbCallShouldDebug() {
        if (CoreConfiguration.debugOverride) {
            return true;
        }
        if (!CoreConfiguration.shouldShowDebug) {
            return false;
        }
        return shouldDebug();
    }

    @Override
    public boolean shouldDebug() {
        Boolean override = internal.shouldDebugBool;
        if (override != null) {
            return override;
        }
        byte state = internal.shouldDebugState;
        return state != 0 ? state == 1 : computeShouldDebug();
    }

    private boolean computeShouldDebug() {
        boolean result = internal.script == null || internal.script.getContainer() == null || internal.script.getContainer().shouldDebug();
        byte state = result ? (byte) 1 : (byte) 2;
        internal.shouldDebugState = state;
        if (internal.asyncSourceInternal != null) {
            internal.asyncSourceInternal.shouldDebugState = state;
        }
        return result;
    }

    private static String stringifyArg(String arg) {
        arg = arg.replace("\"", "<&dq>");
        if (CoreUtilities.contains(arg, ' ')) {
            return '"' + arg + '"';
        }
        else {
            return arg;
        }
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (String str : getOriginalArguments()) {
            sb.append(" ").append(stringifyArg(str));
        }
        for (Argument arg : internal.preprocArgs) {
            sb.append(" ").append(stringifyArg(arg.toString()));
        }
        return internal.command + sb;
    }
}
