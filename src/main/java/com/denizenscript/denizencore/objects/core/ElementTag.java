package com.denizenscript.denizencore.objects.core;

import com.denizenscript.denizencore.events.ScriptEvent;
import com.denizenscript.denizencore.objects.*;
import com.denizenscript.denizencore.scripts.containers.core.FormatScriptContainer;
import com.denizenscript.denizencore.tags.*;
import com.denizenscript.denizencore.tags.core.EscapeTagUtil;
import com.denizenscript.denizencore.utilities.*;
import com.denizenscript.denizencore.utilities.debugging.Debug;

import java.io.UnsupportedEncodingException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ElementTag implements ObjectTag {

    // NOTE: Explicitly no example value
    // <--[ObjectType]
    // @name ElementTag
    // @prefix el
    // @base None
    // @ExampleTagBase element[hello_world]
    // @ExampleForReturns
    // - narrate %VALUE%
    // @format
    // Just the plain text of the element value, no prefix or formatting.
    //
    // @description
    // ElementTags are simple objects that contain a simple bit of text.
    // Their main usage is within the replaceable tag system,
    // often times returned from the use of another tag that isn't returning a specific object type, such as a location or entity.
    // For example, <player.name> or <list[item1|item2|item3].comma_separated> will both return ElementTags.
    //
    // Pluses to the ElementTag system is the ability to utilize its tag attributes,
    // which can provide a range of functionality that should be familiar from any other programming language,
    // such as 'to_uppercase', 'split', 'replace', 'contains', and many more.
    // See 'ElementTag.*' tags for more information.
    //
    // While information fetched from other tags resulting in an ElementTag is often times automatically handled,
    // it may be desirable to utilize element attributes from text/numbers/etc. that aren't already an element object.
    // To accomplish this, the standard 'element' tag base can be used for the creation of a new element.
    // For example: <element[This_is_a_test].to_uppercase>
    // will result in the value 'THIS_IS_A_TEST'.
    //
    // Note that while other objects often return their object identifier (p@, li@, e@, etc.), elements usually do not (except special type-validation circumstances).
    // They will, however, recognize the object notation "el@" if it is used.
    //
    // @Matchable
    // ElementTag matchers, often used as a default when other object types aren't available
    // "integer": plaintext: matches if the element is an integer number.
    // "decimal": plaintext: matches if the element is a decimal number.
    // "boolean": plaintext: matches if the element is a valid boolean ("true" or "false").
    //
    // -->

    // <--[language]
    // @name ElementTag(Boolean)
    // @group Object System
    // @description
    // When "ElementTag(Boolean)" appears in meta documentation, this means the input/output is an ElementTag
    // (refer to <@link objecttype ElementTag>) that is a boolean.
    // Boolean means either a "true" or a "false".
    // -->

    // <--[language]
    // @name ElementTag(Number)
    // @group Object System
    // @description
    // When "ElementTag(Number)" appears in meta documentation, this means the input/output is an ElementTag
    // (refer to <@link objecttype ElementTag>) that is an integer number.
    // That is, for example: 0, 1, 5, -4, 10002325 or any other number.
    // This does NOT include decimal numbers (like 1.5). Those will be documented as <@link language ElementTag(Decimal)>.
    //
    // In some cases, this will also be documented as "<#>".
    // -->

    // <--[language]
    // @name ElementTag(Decimal)
    // @group Object System
    // @description
    // When "ElementTag(Decimal)" appears in meta documentation, this means the input/output is an ElementTag
    // (refer to <@link objecttype ElementTag>) that is a decimal number.
    // That is, for example: 0, 1, 5, -4, 10002325, 4.2, -18.281241 or any other number.
    // While this is specifically for decimal numbers, the decimal itself is optional (will be assumed as ".0").
    //
    // In some cases, this will also be documented as "<#.#>".
    // -->

    /**
     * Should never be called directly, exists only for internal compatibility reasons.
     */
    @Fetchable("el")
    public static ElementTag valueOf(String string, TagContext context) {
        if (string == null) {
            return null;
        }
        return new ElementTag(CoreUtilities.toLowerCase(string).startsWith("el@") ? string.substring(3) : string);
    }

    /**
     * Should never be called directly, exists only for internal compatibility reasons.
     */
    public static boolean matches(String string) {
        return string != null;
    }

    /**
     * Handle null ObjectTags appropriately for potentionally null tags.
     * Will show a dB error message and return Element.NULL for null objects.
     *
     * @param tag    The input string that produced a potentially null object, for debugging.
     * @param object The potentially null object.
     * @param type   The type of object expected, for debugging. (EG: 'dNPC')
     * @return The object or Element.NULL if the object is null.
     */
    public static <T extends ObjectTag> T handleNull(String tag, T object, String type, boolean has_fallback) {
        if (object == null) {
            if (!has_fallback && !TagManager.isStaticParsing()) {
                Debug.echoError("'" + tag + "' is an invalid " + type + "!");
            }
            return null;
        }
        return object;
    }

    private final Object source;

    private String lazyText;

    private String prefix;

    /**
     * If true, this element is plain text only, even if it might look like an object, and so should not be reinterpreted.
     */
    public boolean isPlainText;

    /**
     * If true, the input was raw text exactly given by a user, or constructed by multiple tags. If not, it was constructed by a tag or the system.
     */
    public boolean isRawInput;

    public ElementTag(String string, boolean isPlain) {
        this(string);
        this.isPlainText = isPlain;
    }

    public ElementTag(Enum<?> enumVal) {
        this(enumVal.name());
        this.isPlainText = true;
    }

    public ElementTag(String string) {
        this.prefix = "element";
        if (string == null) {
            if (CoreConfiguration.debugVerbose) {
                Debug.echoError("Element - Null construction!");
            }
            this.source = this.lazyText = "null";
        }
        else {
            this.source = this.lazyText = string;
        }
    }

    public ElementTag(boolean bool) {
        this.prefix = "boolean";
        this.source = this.lazyText = String.valueOf(bool);
        this.isPlainText = true;
    }

    public ElementTag(int integer) {
        this.prefix = "number";
        Long boxed = Long.valueOf(integer);
        this.source = boxed;
        this.isPlainText = true;
        this.numberCache = boxed;
    }

    public ElementTag(byte byt) {
        this.prefix = "number";
        Long boxed = Long.valueOf(byt);
        this.source = boxed;
        this.isPlainText = true;
        this.numberCache = boxed;
    }

    public ElementTag(short shrt) {
        this.prefix = "number";
        Long boxed = Long.valueOf(shrt);
        this.source = boxed;
        this.isPlainText = true;
        this.numberCache = boxed;
    }

    public ElementTag(long lng) {
        this.prefix = "number";
        Long boxed = Long.valueOf(lng);
        this.source = boxed;
        this.isPlainText = true;
        this.numberCache = lng > -100000000000000000L && lng < 1000000000000000000L ? (Object) boxed : (Object) Double.valueOf((double) lng);
    }

    public ElementTag(BigDecimal bdl) {
        this.prefix = "decimal";
        BigDecimal stripped = CoreUtilities.stripDecimal(bdl);
        this.source = stripped;
        this.isPlainText = true;
        if (stripped.scale() <= 0) {
            this.numberCache = numberOf(stripped);
        }
    }

    private static Object numberOf(BigDecimal stripped) {
        return stripped.scale() == 0 && stripped.precision() + (stripped.signum() < 0 ? 1 : 0) <= 18
                ? (Object) Long.valueOf(stripped.longValue()) : (Object) Double.valueOf(stripped.doubleValue());
    }

    private boolean isFractionSource() {
        return source instanceof BigDecimal decimal && decimal.scale() > 0;
    }

    private ElementTag(BigDecimal stripped, long unscaled, int scale) {
        this.prefix = "decimal";
        this.source = stripped;
        this.isPlainText = true;
        this.fixedUnscaled = unscaled;
        this.fixedScale = scale;
        FIXED_STATE.setRelease(this, (byte) 1);
    }

    public ElementTag(double dbl) {
        this.prefix = "decimal";
        this.isPlainText = true;
        if (Double.isNaN(dbl) || Double.isInfinite(dbl)) {
            this.source = this.lazyText = CoreUtilities.doubleToString(dbl);
            this.numberCache = NOT_NUMERIC;
            return;
        }
        Double boxed = Double.valueOf(dbl);
        this.source = boxed;
        if ((long) dbl != dbl) {
            this.numberCache = boxed;
        }
        else if (Math.abs(dbl) < 1e15) {
            this.numberCache = Long.valueOf((long) dbl);
        }
        else {
            this.numberCache = text().length() <= 18 ? (Object) Long.valueOf((long) dbl) : (Object) boxed;
        }
    }

    public ElementTag(float flt) {
        this.prefix = "decimal";
        this.source = Float.valueOf(flt);
        this.isPlainText = true;
        if ((long) flt == flt && Math.abs(flt) < 1e15) {
            this.numberCache = Long.valueOf((long) flt);
        }
    }

    public ElementTag(String prefix, String string) {
        this(string);
        if (prefix != null) {
            this.prefix = prefix;
        }
    }

    private String text() {
        String result = lazyText;
        return result != null ? result : materialise();
    }

    private String materialise() {
        Object src = source;
        String result;
        if (src instanceof String str) {
            result = str;
        }
        else if (src instanceof Double value) {
            result = CoreUtilities.doubleToString(value.doubleValue());
        }
        else if (src instanceof Float value) {
            result = CoreUtilities.doubleToString(value.floatValue());
        }
        else if (src instanceof Long value) {
            result = Long.toString(value.longValue());
        }
        else {
            result = src.toString();
        }
        lazyText = result;
        return result;
    }

    static final BigDecimal max = new BigDecimal("10E1000");

    static final long doubleExactLimit = 1L << 53;

    public static AsciiMatcher percentageMatcher = new AsciiMatcher("%");

    private BigDecimal decimalCache;

    private long fixedUnscaled;

    private int fixedScale;

    private volatile byte fixedState;

    private static final VarHandle FIXED_STATE;

    static {
        try {
            FIXED_STATE = MethodHandles.lookup().findVarHandle(ElementTag.class, "fixedState", byte.class);
        }
        catch (ReflectiveOperationException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private boolean resolveFixed() {
        byte state = fixedState;
        if (state != 0) {
            return state == 1;
        }
        Object src = source;
        if (src instanceof Long value) {
            fixedUnscaled = value.longValue();
            fixedScale = 0;
            FIXED_STATE.setRelease(this, (byte) 1);
            return true;
        }
        try {
            BigDecimal parsed = parsedDecimal();
            int scale = parsed.scale();
            if (scale >= 0 && scale <= 18) {
                BigInteger unscaled = parsed.unscaledValue();
                if (unscaled.bitLength() < Long.SIZE) {
                    fixedUnscaled = unscaled.longValue();
                    fixedScale = scale;
                    FIXED_STATE.setRelease(this, (byte) 1);
                    return true;
                }
            }
        }
        catch (Throwable ex) {
        }
        FIXED_STATE.setRelease(this, (byte) 2);
        return false;
    }

    private static ElementTag compareDecimals(Attribute attribute, ElementTag left, ElementTag right, int mode) {
        int result;
        try {
            Long leftLong = left.asPlainLong(), rightLong = right.asPlainLong();
            result = leftLong != null && rightLong != null ? Long.compare(leftLong, rightLong) : left.asBigDecimalRaw().compareTo(right.asBigDecimalRaw());
        }
        catch (NumberFormatException ex) {
            attribute.echoError("Element '" + left + "' or '" + right + "' is not a valid decimal number!");
            return null;
        }
        return new ElementTag(switch (mode) {
            case 0 -> result > 0;
            case 1 -> result < 0;
            case 2 -> result >= 0;
            default -> result <= 0;
        });
    }

    private static int longDigits(long value) {
        long abs = value < 0 ? -value : value;
        int low = 0, high = TEN_POWERS.length - 1;
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            if (abs >= TEN_POWERS[mid]) {
                low = mid;
            }
            else {
                high = mid - 1;
            }
        }
        return low + 1;
    }

    private static final long[] TEN_POWERS = {1L, 10L, 100L, 1000L, 10000L, 100000L, 1000000L, 10000000L, 100000000L, 1000000000L,
            10000000000L, 100000000000L, 1000000000000L, 10000000000000L, 100000000000000L, 1000000000000000L,
            10000000000000000L, 100000000000000000L, 1000000000000000000L};

    private static ElementTag fixedResult(long unscaled, int scale) {
        if (unscaled == 0 || unscaled == Long.MIN_VALUE) {
            return null;
        }
        while (scale > 0) {
            long shortened = unscaled / 10;
            if (shortened * 10 != unscaled) {
                break;
            }
            unscaled = shortened;
            scale--;
        }
        if (scale == 0) {
            return decimalOf(unscaled);
        }
        if (scale > 6 && longDigits(unscaled) - 1 - scale < -6) {
            return null;
        }
        return new ElementTag(BigDecimal.valueOf(unscaled, scale), unscaled, scale);
    }

    private static ElementTag fixedAddSub(ElementTag first, ElementTag second, boolean subtract) {
        int scale = Math.max(first.fixedScale, second.fixedScale);
        if (scale > 18) {
            return null;
        }
        long unscaled;
        try {
            long left = Math.multiplyExact(first.fixedUnscaled, TEN_POWERS[scale - first.fixedScale]);
            long right = Math.multiplyExact(second.fixedUnscaled, TEN_POWERS[scale - second.fixedScale]);
            unscaled = subtract ? Math.subtractExact(left, right) : Math.addExact(left, right);
        }
        catch (ArithmeticException ex) {
            return null;
        }
        return fixedResult(unscaled, scale);
    }

    private static ElementTag fixedMultiply(ElementTag first, ElementTag second) {
        int scale = first.fixedScale + second.fixedScale;
        if (scale > 18) {
            return null;
        }
        long unscaled;
        try {
            unscaled = Math.multiplyExact(first.fixedUnscaled, second.fixedUnscaled);
        }
        catch (ArithmeticException ex) {
            return null;
        }
        return fixedResult(unscaled, scale);
    }

    private static ElementTag fixedRound(ElementTag value, int places, RoundingMode mode) {
        if (!value.resolveFixed() || value.fixedUnscaled == Long.MIN_VALUE) {
            return null;
        }
        long unscaled = value.fixedUnscaled;
        int scale = value.fixedScale;
        if (scale > places) {
            long power = TEN_POWERS[scale - places];
            long remainder = unscaled % power;
            unscaled /= power;
            scale = places;
            boolean awayFromZero = switch (mode) {
                case HALF_UP -> Math.abs(remainder) * 2 >= power;
                case CEILING -> remainder > 0;
                case FLOOR -> remainder < 0;
                default -> throw new IllegalArgumentException(mode.name());
            };
            if (awayFromZero) {
                unscaled += remainder > 0 ? 1 : -1;
            }
        }
        return unscaled == 0 ? decimalOf(0) : fixedResult(unscaled, scale);
    }

    private boolean resolvePlainFixed() {
        return resolveFixed() && !(source instanceof String str && CoreUtilities.contains(str, '%'));
    }

    public static ElementTag fixedSum(ElementTag first, ElementTag second, boolean subtract) {
        return first.resolvePlainFixed() && second.resolvePlainFixed() ? fixedAddSub(first, second, subtract) : null;
    }

    public static ElementTag fixedProduct(ElementTag first, ElementTag second) {
        return first.resolvePlainFixed() && second.resolvePlainFixed() ? fixedMultiply(first, second) : null;
    }

    static ElementTag numericElement(ObjectTag object) {
        if (object instanceof ElementTag element) {
            return element.isDouble() ? element : null;
        }
        String text = String.valueOf(object);
        return ArgumentHelper.matchesDouble(text) ? new ElementTag(text) : null;
    }

    static ElementTag sumOf(List<ObjectTag> values, boolean average) {
        BigDecimal sum = null;
        long unscaled = 0;
        int scale = 0, count = 0;
        for (ObjectTag value : values) {
            ElementTag element = numericElement(value);
            if (element == null) {
                continue;
            }
            count++;
            if (sum == null) {
                if (element.resolvePlainFixed()) {
                    int newScale = Math.max(scale, element.fixedScale);
                    try {
                        unscaled = Math.addExact(Math.multiplyExact(unscaled, TEN_POWERS[newScale - scale]),
                                Math.multiplyExact(element.fixedUnscaled, TEN_POWERS[newScale - element.fixedScale]));
                        scale = newScale;
                        continue;
                    }
                    catch (ArithmeticException ex) {
                    }
                }
                sum = BigDecimal.valueOf(unscaled, scale);
            }
            sum = sum.add(element.asBigDecimalRaw());
        }
        if (average && count == 0) {
            return new ElementTag(0);
        }
        if (average && (count > 1 || sum != null)) {
            if (sum == null) {
                ElementTag result = fixedAverage(unscaled, scale, count);
                if (result != null) {
                    return result;
                }
                sum = BigDecimal.valueOf(unscaled, scale);
            }
            return new ElementTag(sum.divide(new BigDecimal(count), 64, RoundingMode.HALF_UP));
        }
        if (sum != null) {
            return new ElementTag(sum);
        }
        ElementTag result = fixedResult(unscaled, scale);
        return result != null ? result : new ElementTag(BigDecimal.valueOf(unscaled, scale));
    }

    static ElementTag standardDeviationOf(List<ObjectTag> values) {
        int count = 0;
        double mean = 0, squares = 0;
        for (ObjectTag value : values) {
            ElementTag element = numericElement(value);
            if (element == null) {
                continue;
            }
            double number = element.asDouble();
            double delta = number - mean;
            mean += delta / ++count;
            squares += delta * (number - mean);
        }
        return new ElementTag(count == 0 ? 0 : Math.sqrt(squares / count));
    }

    private static ElementTag fixedAverage(long unscaled, int scale, int count) {
        long whole = unscaled / count, remainder = unscaled % count;
        for (int i = 0; remainder != 0; i++) {
            if (i == 6 || scale == 18 || Math.abs(whole) >= TEN_POWERS[16]) {
                return null;
            }
            remainder *= 10;
            whole = whole * 10 + remainder / count;
            remainder %= count;
            scale++;
        }
        return whole == 0 ? decimalOf(0) : fixedResult(whole, scale);
    }

    private static ElementTag roundToPrecision(ElementTag value, ElementTag precision, RoundingMode mode) {
        if (value.resolvePlainFixed() && precision.resolvePlainFixed() && value.fixedUnscaled != Long.MIN_VALUE && precision.fixedUnscaled != Long.MIN_VALUE) {
            int scale = Math.max(value.fixedScale, precision.fixedScale);
            try {
                long step = Math.abs(precision.fixedUnscaled);
                long left = Math.multiplyExact(value.fixedUnscaled, TEN_POWERS[scale - value.fixedScale]);
                long right = Math.multiplyExact(step, TEN_POWERS[scale - precision.fixedScale]);
                long quotient = left / right, remainder = left % right;
                boolean awayFromZero = switch (mode) {
                    case HALF_UP -> Math.abs(remainder) >= right - Math.abs(remainder);
                    case CEILING -> remainder > 0;
                    case FLOOR -> remainder < 0;
                    default -> throw new IllegalArgumentException(mode.name());
                };
                if (awayFromZero) {
                    quotient += remainder > 0 ? 1 : -1;
                }
                long unscaled = Math.multiplyExact(quotient, step);
                ElementTag result = unscaled == 0 ? decimalOf(0) : fixedResult(unscaled, precision.fixedScale);
                if (result != null) {
                    return result;
                }
            }
            catch (ArithmeticException ex) {
            }
        }
        BigDecimal prec = precision.asBigDecimal().abs();
        return new ElementTag(value.asBigDecimal().divide(prec, 0, mode).multiply(prec));
    }

    private static final int QUOTIENT_SCALE = 15;

    public static ElementTag fixedQuotient(ElementTag first, ElementTag second) {
        if (!first.resolvePlainFixed() || !second.resolvePlainFixed() || second.fixedUnscaled == 0 || first.fixedScale > QUOTIENT_SCALE
                || first.fixedUnscaled == Long.MIN_VALUE || second.fixedUnscaled == Long.MIN_VALUE) {
            return null;
        }
        int digits = QUOTIENT_SCALE - first.fixedScale + second.fixedScale;
        int step = 18 - longDigits(second.fixedUnscaled);
        if (digits > 18 || step <= 0) {
            return null;
        }
        boolean negative = (first.fixedUnscaled ^ second.fixedUnscaled) < 0;
        long dividend = Math.abs(first.fixedUnscaled), divisor = Math.abs(second.fixedUnscaled);
        long whole = dividend / divisor, remainder = dividend % divisor;
        if (remainder == 0 && first.fixedScale == second.fixedScale) {
            return decimalOf(negative ? -whole : whole);
        }
        long fraction = 0;
        for (int left = digits; left > 0; left -= step) {
            long power = TEN_POWERS[Math.min(step, left)];
            long scaled = remainder * power;
            fraction = fraction * power + scaled / divisor;
            remainder = scaled % divisor;
        }
        if (remainder >= divisor - remainder) {
            fraction++;
        }
        long unscaled;
        try {
            unscaled = Math.addExact(Math.multiplyExact(whole, TEN_POWERS[digits]), fraction);
        }
        catch (ArithmeticException ex) {
            if (digits != QUOTIENT_SCALE) {
                return null;
            }
            BigDecimal joined = BigDecimal.valueOf(whole).add(BigDecimal.valueOf(fraction, QUOTIENT_SCALE));
            return new ElementTag(negative ? joined.negate() : joined);
        }
        return fixedResult(negative ? -unscaled : unscaled, QUOTIENT_SCALE);
    }

    private BigDecimal parsedDecimal() {
        BigDecimal parsed = decimalCache;
        if (parsed == null) {
            parsed = decimalFromSource();
            if (parsed == null) {
                parsed = new BigDecimal(percentageMatcher.trimToNonMatches(text()));
            }
            decimalCache = parsed;
        }
        return parsed;
    }

    private BigDecimal decimalFromSource() {
        Object src = source;
        if (src instanceof BigDecimal bd) {
            return bd;
        }
        if (src instanceof Long value) {
            return BigDecimal.valueOf(value.longValue());
        }
        if (src instanceof Double value) {
            double dbl = value.doubleValue();
            if ((long) dbl == dbl && Math.abs(dbl) < 1e15) {
                return BigDecimal.valueOf((long) dbl);
            }
            double abs = Math.abs(dbl);
            if (abs >= 1e-3 && abs < 1e7) {
                return BigDecimal.valueOf(dbl);
            }
        }
        return null;
    }

    public BigDecimal asBigDecimal() {
        BigDecimal parsed = parsedDecimal();
        if (parsed.compareTo(max) >= 1) {
            Debug.echoError("Unreasonably large number detected!");
            return max;
        }
        if (parsed.scale() < 50) {
            return parsed.setScale(50);
        }
        return parsed;
    }

    public BigDecimal asBigDecimalRaw() {
        BigDecimal parsed = parsedDecimal();
        if (parsed.compareTo(max) >= 1) {
            Debug.echoError("Unreasonably large number detected!");
            return max;
        }
        return parsed;
    }

    public static boolean isPlainLong(String text) {
        int length = text.length();
        if (length == 0 || length > 18) {
            return false;
        }
        int start = text.charAt(0) == '-' || text.charAt(0) == '+' ? 1 : 0;
        if (start == length) {
            return false;
        }
        for (int i = start; i < length; i++) {
            char ch = text.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }

    static boolean wouldFormatScientific(BigDecimal value) {
        return value.scale() < 0 || value.precision() - 1 - value.scale() < -6;
    }

    static ElementTag decimalOf(long value) {
        ElementTag result = new ElementTag(value);
        result.prefix = "decimal";
        return result;
    }

    private static final Object NOT_NUMERIC = new Object();

    private Object numberCache;

    /**
     * The element's numeric value: a {@link Long} when the text is what {@link #isPlainLong} accepts, a {@link Double} when it is any
     * other plain number, or {@link #NOT_NUMERIC} (by identity) when it is not a number at all.
     * <p>
     * The source is final, so the answer never changes and the field is only ever written with a value derived from it - two threads
     * racing here compute the same result, and only a reference is written, never a long or a double. Percentage syntax is deliberately
     * not handled: {@link #asDouble()} still parses that itself.
     */
    private Object resolveNumber() {
        Object cached = numberCache;
        if (cached != null) {
            return cached;
        }
        if (source instanceof BigDecimal decimal) {
            Object number = numberOf(decimal);
            numberCache = number;
            return number;
        }
        Object resolved = NOT_NUMERIC;
        try {
            if (isPlainLong(text())) {
                resolved = Long.valueOf(Long.parseLong(text()));
            }
            else if (ArgumentHelper.matchesDouble(text())) {
                double parsed = Double.parseDouble(text());
                if (!Double.isNaN(parsed)) {
                    resolved = Double.valueOf(parsed);
                }
            }
        }
        catch (NumberFormatException ex) {
        }
        numberCache = resolved;
        return resolved;
    }

    /** The element's value as a long, or null when {@link #isPlainLong} does not accept the text. */
    public Long asPlainLong() {
        Object cached = numberCache;
        if (cached == null) {
            if (isFractionSource()) {
                return null;
            }
            cached = resolveNumber();
        }
        return cached instanceof Long value ? value : null;
    }

    public double asDouble() {
        Object cached = resolveNumber();
        if (cached != NOT_NUMERIC) {
            return ((Number) cached).doubleValue();
        }
        return Double.parseDouble(percentageMatcher.trimToNonMatches(text()));
    }

    public float asFloat() {
        return Float.parseFloat(percentageMatcher.trimToNonMatches(text()));
    }

    public int asInt() {
        return (int) asLong();
    }

    public String cleanedForLong() {
        String cleaned = percentageMatcher.trimToNonMatches(text());
        int dot = cleaned.indexOf('.');
        if (dot > 0) {
            cleaned = cleaned.substring(0, dot);
        }
        return cleaned;
    }

    public long asLong() {
        try {
            return Long.parseLong(cleanedForLong());
        }
        catch (NumberFormatException ex) {
            Debug.echoError("'" + text() + "' is not a valid integer!");
            return 0;
        }
    }

    public boolean asBoolean() {
        return CoreUtilities.equalsIgnoreCase(text(), "true");
    }

    public String asString() {
        return text();
    }

    public String asLowerString() {
        return CoreUtilities.toLowerCase(text());
    }

    public boolean isBoolean() {
        return CoreUtilities.equalsIgnoreCase(text(), "true") || CoreUtilities.equalsIgnoreCase(text(), "false");
    }

    public boolean isDouble() {
        Object cached = numberCache;
        if (cached == null) {
            if (isFractionSource()) {
                return true;
            }
            cached = resolveNumber();
        }
        return cached != NOT_NUMERIC;
    }

    public boolean isFloat() {
        try {
            if (!ArgumentHelper.matchesDouble(text())) {
                return false;
            }
            if (!Float.isNaN(Float.parseFloat(text()))) {
                return true;
            }
        }
        catch (Exception e) {
        }
        return false;
    }

    public boolean isInt() {
        try {
            return ArgumentHelper.matchesInteger(text());
        }
        catch (Exception e) {
        }
        return false;
    }

    public boolean isString() {
        return (text() != null && !text().isEmpty());
    }

    public boolean matchesType(Class<? extends ObjectTag> dClass) {
        return ObjectFetcher.checkMatch(dClass, text());
    }

    @Override
    public boolean shouldBeType(Class<? extends ObjectTag> type) {
        if (type == ElementTag.class || type == ObjectTag.class) {
            return true;
        }
        if (isPlainText || isRawInput) {
            return false;
        }
        String raw = toString();
        int atSign = raw.indexOf('@');
        if (atSign == -1) {
            return false;
        }
        ObjectType<?> typeData = ObjectFetcher.getType(type);
        return typeData.prefix.equals(raw.substring(0, atSign));
    }

    @Override
    public ElementTag asElement() {
        return this;
    }

    public boolean matchesEnum(Class<?> clazz) {
        return EnumHelper.get(clazz).valuesMapLower.containsKey(EnumHelper.cleanKey(text()));
    }

    public static <T> T asEnum(Class<T> clazz, String value) {
        return (T) EnumHelper.get(clazz).valuesMapLower.get(EnumHelper.cleanKey(value));
    }

    public <T> T asEnum(Class<T> clazz) {
        return (T) EnumHelper.get(clazz).valuesMapLower.get(EnumHelper.cleanKey(text()));
    }

    @Override
    public String getPrefix() {
        return prefix;
    }

    @Override
    public ObjectTag setPrefix(String prefix) {
        this.prefix = prefix;
        return this;
    }

    @Override
    public String identify() {
        return text();
    }

    @Override
    public String savable() {
        if (text().indexOf('@') == -1) {
            return text();
        }
        return "el@" + text();
    }

    @Override
    public String identifySimple() {
        return identify();
    }

    @Override
    public String toString() {
        return identify();
    }

    @Override
    public Object getJavaObject() {
        return text();
    }

    @Override
    public boolean isUnique() {
        return false;
    }

    @Override
    public boolean isTruthy() {
        if (text().equals("") || CoreUtilities.equalsIgnoreCase(text(), "null") || CoreUtilities.equalsIgnoreCase(text(), "false")) {
            return false;
        }
        if (ArgumentHelper.matchesDouble(text())) {
            try {
                if (asDouble() == 0) {
                    return false;
                }
            }
            catch (Throwable ex) {
                Debug.echoError(ex);
            }
        }
        return true;
    }

    public static void register() {

        /////////////////////
        //   CONVERSION ATTRIBUTES
        /////////////////

        // <--[tag]
        // @attribute <ElementTag.equals[<element>]>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether the element is equal to another element.
        // Equivalent to if comparison: ==
        // You should never ever use this tag inside any 'if', 'while', etc. command.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "equals", (attribute, object, compareVal) -> {
            return new ElementTag(CoreUtilities.equalsIgnoreCase(object.asString(), compareVal.asString()));
        });

        // <--[tag]
        // @attribute <ElementTag.is_more_than[<number>]>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether this decimal number is greater than the input decimal number.
        // Equivalent to if comparison: >
        // You should never ever use this tag inside any 'if', 'while', etc. command.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "is_more_than", (attribute, object, compareVal) -> {
            return compareDecimals(attribute, object, compareVal, 0);
        });

        // <--[tag]
        // @attribute <ElementTag.is_less_than[<number>]>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether this decimal number is less than the input decimal number.
        // Equivalent to if comparison: <
        // You should never ever use this tag inside any 'if', 'while', etc. command.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "is_less_than", (attribute, object, compareVal) -> {
            return compareDecimals(attribute, object, compareVal, 1);
        });

        // <--[tag]
        // @attribute <ElementTag.is_more_than_or_equal_to[<number>]>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether this decimal number is greater than or equal to the input decimal number.
        // Equivalent to if comparison: >=
        // You should never ever use this tag inside any 'if', 'while', etc. command.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "is_more_than_or_equal_to", (attribute, object, compareVal) -> {
            return compareDecimals(attribute, object, compareVal, 2);
        });

        // <--[tag]
        // @attribute <ElementTag.is_less_than_or_equal_to[<number>]>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether this decimal number is less than or equal to the input decimal number.
        // Equivalent to if comparison: <=
        // You should never ever use this tag inside any 'if', 'while', etc. command.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "is_less_than_or_equal_to", (attribute, object, compareVal) -> {
            return compareDecimals(attribute, object, compareVal, 3);
        });

        // <--[tag]
        // @attribute <ElementTag.is_boolean>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether the element is a boolean ('true' or 'false').
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "is_boolean", (attribute, object) -> {
            return new ElementTag(object.isBoolean());
        });

        // <--[tag]
        // @attribute <ElementTag.is_integer>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether the element is an integer number (a number without a decimal point), within the limits of a Java "long" (64-bit signed integer).
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "is_integer", (attribute, object) -> {
            if (!ArgumentHelper.matchesInteger(object.text())) {
                return new ElementTag(false);
            }
            try {
                Long.parseLong(object.text());
                return new ElementTag(true);
            }
            catch (NumberFormatException ex) {
                return new ElementTag(false);
            }
        });

        // <--[tag]
        // @attribute <ElementTag.is_decimal>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether the element is a valid decimal number (the decimal point is optional).
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "is_decimal", (attribute, object) -> {
            if (!ArgumentHelper.matchesDouble(object.text())) {
                return new ElementTag(false);
            }
            try {
                return new ElementTag(object.asBigDecimal() != null);
            }
            catch (NumberFormatException ex) {
                return new ElementTag(false);
            }
        });

        // <--[tag]
        // @attribute <ElementTag.is_odd>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether the element is an odd-valued decimal number. Returns 'false' for non-numbers.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "is_odd", (attribute, object) -> {
            String element = object.text();
            return new ElementTag(ArgumentHelper.matchesDouble(element) && (object.asBigDecimal().longValue() % 2) != 0);
        });

        // <--[tag]
        // @attribute <ElementTag.is_even>
        // @returns ElementTag(Boolean)
        // @group comparison
        // @description
        // Returns whether the element is an even-valued decimal number. Returns 'false' for non-numbers.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "is_even", (attribute, object) -> {
            String element = object.text();
            return new ElementTag(ArgumentHelper.matchesDouble(element) && (object.asBigDecimal().longValue() % 2) == 0);
        });

        // <--[tag]
        // @attribute <ElementTag.as_element>
        // @returns ElementTag
        // @group conversion
        // @description
        // Returns the element as itself.
        // For use in special cases, generally not very useful.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "as_element", (attribute, object) -> {
            return object;
        }, "aselement");

        // <--[tag]
        // @attribute <ElementTag.as_boolean>
        // @returns ElementTag(Boolean)
        // @group conversion
        // @description
        // Returns the element as true/false.
        // 'true', 't', or '1' become 'true', anything else becomes 'false'.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "as_boolean", (attribute, object) -> {
            String element = object.text();
            return new ElementTag(element.equalsIgnoreCase("true")
                    || element.equalsIgnoreCase("t")
                    || element.equalsIgnoreCase("1"));
        }, "asboolean");

        // <--[tag]
        // @attribute <ElementTag.as_decimal>
        // @returns ElementTag(Decimal)
        // @group conversion
        // @description
        // Returns the element as a decimal number, or shows an error.
        // Essentially an error-check-in-a-tag. Produces no functional output change in most cases.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "as_decimal", (attribute, object) -> {
            String element = object.text();
            try {
                return new ElementTag(Double.parseDouble(element));
            }
            catch (NumberFormatException e) {
                if (!attribute.hasAlternative()) {
                    attribute.echoError("'" + element + "' is not a valid decimal number.");
                }
                return null;
            }
        }, "as_double", "asdouble");

        // <--[tag]
        // @attribute <ElementTag.truncate>
        // @returns ElementTag(Number)
        // @group conversion
        // @description
        // Returns the element as a number without a decimal by way of stripping the decimal value off the end.
        // That is, rounds towards zero.
        // This is an extremely special case tag that should only be used in very specific situations.
        // If at all unsure, this is probably the wrong tag. Consider <@link tag elementtag.round> or <@link tag elementtag.round_down> instead.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "truncate", (attribute, object) -> {
            try {
                return new ElementTag(object.asBigDecimal().longValue());
            }
            catch (NumberFormatException e) {
                if (!attribute.hasAlternative()) {
                    attribute.echoError("'" + object.text() + "' is not a valid decimal number.");
                }
                return null;
            }
        });

        // <--[tag]
        // @attribute <ElementTag.as_money>
        // @returns ElementTag(Decimal)
        // @group conversion
        // @description
        // Returns the element as a number with two decimal places.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "as_money", (attribute, object) -> {
            String element = object.text();
            try {
                DecimalFormat d = new DecimalFormat("0.00", CoreUtilities.decimalFormatSymbols);
                return new ElementTag(d.format(Double.valueOf(element)));
            }
            catch (NumberFormatException e) {
                if (!attribute.hasAlternative()) {
                    attribute.echoError("'" + element + "' is not a valid decimal number.");
                }
                return null;
            }
        }, "asmoney");

        // <--[tag]
        // @attribute <ElementTag.as_list>
        // @returns ListTag
        // @group conversion
        // @deprecated use as[list]
        // @description
        // Deprecated in favor of <@link tag ObjectTag.as>
        // -->
        tagProcessor.registerStaticTag(ListTag.class, "as_list", (attribute, object) -> {
            Deprecations.asXTags.warn(attribute.context);
            String element = object.text();
            return handleNull(element, ListTag.valueOf(element, attribute.context), "ListTag", attribute.hasAlternative());
        }, "aslist");

        // <--[tag]
        // @attribute <ElementTag.as_map>
        // @returns MapTag
        // @group conversion
        // @deprecated use as[map]
        // @description
        // Deprecated in favor of <@link tag ObjectTag.as>
        // -->
        tagProcessor.registerStaticTag(MapTag.class, "as_map", (attribute, object) -> {
            Deprecations.asXTags.warn(attribute.context);
            String element = object.text();
            return handleNull(element, MapTag.valueOf(element, attribute.context), "MapTag", attribute.hasAlternative());
        });

        // <--[tag]
        // @attribute <ElementTag.as_custom>
        // @returns CustomObjectTag
        // @group conversion
        // @deprecated use as[custom]
        // @description
        // Deprecated in favor of <@link tag ObjectTag.as>
        // -->
        tagProcessor.registerTag(CustomObjectTag.class, "as_custom", (attribute, object) -> {
            Deprecations.asXTags.warn(attribute.context);
            String element = object.text();
            return handleNull(element, CustomObjectTag.valueOf(element, attribute.context), "Custom", attribute.hasAlternative());
        }, "ascustom");

        // <--[tag]
        // @attribute <ElementTag.as_script>
        // @returns ScriptTag
        // @group conversion
        // @deprecated use as[script]
        // @description
        // Deprecated in favor of <@link tag ObjectTag.as>
        // -->
        tagProcessor.registerStaticTag(ScriptTag.class, "as_script", (attribute, object) -> {
            Deprecations.asXTags.warn(attribute.context);
            String element = object.text();
            return handleNull(element, ScriptTag.valueOf(element, attribute.context), "ScriptTag", attribute.hasAlternative());
        }, "asscript");

        // <--[tag]
        // @attribute <ElementTag.as_queue>
        // @returns QueueTag
        // @group conversion
        // @deprecated use as[queue]
        // @description
        // Deprecated in favor of <@link tag ObjectTag.as>
        // -->
        tagProcessor.registerTag(QueueTag.class, "as_queue", (attribute, object) -> {
            Deprecations.asXTags.warn(attribute.context);
            String element = object.text();
            return handleNull(element, QueueTag.valueOf(element, attribute.context), "QueueTag", attribute.hasAlternative());
        }, "asqueue");

        // <--[tag]
        // @attribute <ElementTag.as_duration>
        // @returns DurationTag
        // @group conversion
        // @deprecated use as[duration]
        // @description
        // Deprecated in favor of <@link tag ObjectTag.as>
        // -->
        tagProcessor.registerStaticTag(DurationTag.class, "as_duration", (attribute, object) -> {
            Deprecations.asXTags.warn(attribute.context);
            String element = object.text();
            return handleNull(element, DurationTag.valueOf(element, attribute.context), "DurationTag", attribute.hasAlternative());
        }, "asduration");

        // <--[tag]
        // @attribute <ElementTag.escaped>
        // @returns ElementTag
        // @group conversion
        // @description
        // Returns the element, escaped for safe reuse.
        // Inverts <@link tag ElementTag.unescaped>.
        // See <@link language Escaping System>.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "escaped", (attribute, object) -> {
            String element = object.text();
            return new ElementTag(EscapeTagUtil.escape(element));
        });

        // <--[tag]
        // @attribute <ElementTag.html_escaped>
        // @returns ElementTag
        // @group conversion
        // @description
        // Returns the element, escaped for safe use in HTML.
        // -->
        AsciiMatcher htmlEscapable = new AsciiMatcher("&<>'\"");
        tagProcessor.registerStaticTag(ElementTag.class, "html_escaped", (attribute, object) -> {
            if (!htmlEscapable.containsAnyMatch(object.text())) {
                return object;
            }
            return new ElementTag(object.text().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;"));

        });

        // <--[tag]
        // @attribute <ElementTag.sql_escaped>
        // @returns ElementTag
        // @group conversion
        // @description
        // Returns the element, escaped for safe use in SQL.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "sql_escaped", (attribute, object) -> {
            String element = object.text();
            return new ElementTag(SQLEscaper.escapeSQL(element));
        });

        // <--[tag]
        // @attribute <ElementTag.unescaped>
        // @returns ElementTag
        // @group conversion
        // @description
        // Returns the element, unescaped.
        // Inverts <@link tag ElementTag.escaped>.
        // See <@link language Escaping System>.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "unescaped", (attribute, object) -> {
            String element = object.text();
            return new ElementTag(EscapeTagUtil.unEscape(element));
        });

        // <--[tag]
        // @attribute <ElementTag.parsed>
        // @returns ObjectTag
        // @group conversion
        // @description
        // Returns the element, with any contained tags parsed.
        // WARNING: THIS TAG IS DANGEROUS TO USE, DO NOT USE IT UNLESS
        // YOU KNOW WHAT YOU ARE DOING. USE AT YOUR OWN RISK.
        // -->
        tagProcessor.registerTag(ObjectTag.class, "parsed", (attribute, object) -> {
            return TagManager.tagObject(object.text(), attribute.context);
        });

        /////////////////////
        //   ELEMENT CHECKING ATTRIBUTES
        /////////////////

        // <--[tag]
        // @attribute <ElementTag.difference[<element>]>
        // @returns ElementTag(Number)
        // @group element checking
        // @description
        // Returns a number representing the difference between the two elements. (Uses Levenshtein logic).
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "difference", (attribute, object, compareVal) -> {
            return new ElementTag(CoreUtilities.getLevenshteinDistance(object.asString(), compareVal.asString()));
        });

        // <--[tag]
        // @attribute <ElementTag.contains_any_case_sensitive_text[<element>|...]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element contains any of a list of specified elements, case sensitive.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ListTag.class, "contains_any_case_sensitive_text", (attribute, object, list) -> {
            String element = object.text();
            for (String value : list) {
                if (element.contains(value)) {
                    return new ElementTag(true);
                }
            }
            return new ElementTag(false);
        });
        tagProcessor.registerFutureTagDeprecation("contains_any_case_sensitive_text", "contains_any_case_sensitive");

        // <--[tag]
        // @attribute <ElementTag.contains_any_text[<element>|...]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element contains any of a list of specified elements, case insensitive.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ListTag.class, "contains_any_text", (attribute, object, list) -> {
            String low = object.asLowerString();
            for (String value : list) {
                if (low.contains(CoreUtilities.toLowerCase(value))) {
                    return new ElementTag(true);
                }
            }
            return new ElementTag(false);
        });
        tagProcessor.registerFutureTagDeprecation("contains_any_text", "contains_any");

        // <--[tag]
        // @attribute <ElementTag.contains_case_sensitive_text[<element>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element contains a specified element, case sensitive.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "contains_case_sensitive_text", (attribute, object, contains) -> {
            return new ElementTag(object.asString().contains(contains.asString()));
        });
        tagProcessor.registerFutureTagDeprecation("contains_case_sensitive_text", "contains_case_sensitive");

        // <--[tag]
        // @attribute <ElementTag.contains_text[<element>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element contains a specified element, case insensitive.
        // Can use regular expression by prefixing the element with 'regex:'.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "contains_text", (attribute, object, contains) -> {
            String contLow = contains.asLowerString();
            if (contLow.startsWith("regex:")) {
                return new ElementTag(CoreUtilities.regexPattern(contains.asString().substring("regex:".length()), true).matcher(object.asString()).find());
            }
            return new ElementTag(object.asLowerString().contains(contLow));
        });
        tagProcessor.registerFutureTagDeprecation("contains_text", "contains");

        // <--[tag]
        // @attribute <ElementTag.contains_all_text[<element>|...]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element contains all of the specified elements, case insensitive.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ListTag.class, "contains_all_text", (attribute, object, list) -> {
            String low = object.asLowerString();
            for (String value : list) {
                if (!low.contains(CoreUtilities.toLowerCase(value))) {
                    return new ElementTag(false);
                }
            }
            return new ElementTag(true);
        });
        tagProcessor.registerFutureTagDeprecation("contains_all_text", "contains_all");

        // <--[tag]
        // @attribute <ElementTag.contains_all_case_sensitive_text[<element>|...]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element contains all of the specified elements, case sensitive.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ListTag.class, "contains_all_case_sensitive_text", (attribute, object, list) -> {
            String element = object.text();
            for (String value : list) {
                if (!element.contains(value)) {
                    return new ElementTag(false);
                }
            }
            return new ElementTag(true);
        });
        tagProcessor.registerFutureTagDeprecation("contains_all_case_sensitive_text", "contains_all_case_sensitive");

        // <--[tag]
        // @attribute <ElementTag.ends_with[<element>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element ends with a specified element.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "ends_with", (attribute, object, compare) -> {
            return new ElementTag(CoreUtilities.toLowerCase(object.text()).
                    endsWith(compare.asLowerString()));
        }, "endswith");

        // <--[tag]
        // @attribute <ElementTag.equals_case_sensitive[<element>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element matches another element, case-sensitive.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "equals_case_sensitive", (attribute, object, compare) -> {
            return new ElementTag(object.text().equals(compare.asString()));
        }, "equals_with_case");

        // <--[tag]
        // @attribute <ElementTag.regex_matches[<regex>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element matches a regex input.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "regex_matches", (attribute, object, regex) -> {
            return new ElementTag(object.text().matches(regex.asString()));
        }, "matches");

        // <--[tag]
        // @attribute <ElementTag.regex[<regex>].group[<group>]>
        // @returns ElementTag
        // @group element checking
        // @description
        // Returns the specific group from a regex match.
        // Specify group 0 for the whole match.
        // For example, <element[hello5world].regex[.*(\d).*].group[1]> returns '5'.
        // -->
        tagProcessor.registerTag(ElementTag.class, "regex", (attribute, object) -> { // non-static due to hacked sub-tag
            if (!attribute.hasParam() || !attribute.hasContext(2)) {
                return null;
            }
            String regex = attribute.getParam();
            Matcher m = CoreUtilities.regexPattern(regex, false).matcher(object.text());
            if (!m.matches()) {
                return null;
            }
            int group = new ElementTag(attribute.getContext(2)).asInt();
            if (group < 0) {
                group = 0;
            }
            if (group > m.groupCount()) {
                group = m.groupCount();
            }
            attribute.fulfill(1);
            return new ElementTag(m.group(group));
        });

        // <--[tag]
        // @attribute <ElementTag.is_in[<list>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element is contained by a list.
        // Essentially equivalent to <@link tag ListTag.contains_single>, but with input order reversed.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ListTag.class, "is_in", (attribute, object, list) -> {
            for (String element : list) {
                if (CoreUtilities.equalsIgnoreCase(element, object.asString())) {
                    return new ElementTag(true);
                }
            }
            return new ElementTag(false);
        });

        // <--[tag]
        // @attribute <ElementTag.length>
        // @returns ElementTag(Number)
        // @group element checking
        // @description
        // Returns the length of the element.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "length", (attribute, object) -> {
            return new ElementTag(object.text().length());
        });

        // <--[tag]
        // @attribute <ElementTag.not>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns the opposite of the element
        // IE, true returns false and false returns true.
        // You should never ever use this tag inside any 'if', 'while', etc. command (instead, use the '!' negation prefix).
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "not", (attribute, object) -> {
            String elem = object.asLowerString();
            if (elem.equals("true")) {
                return new ElementTag(false);
            }
            else if (elem.equals("false")) {
                return new ElementTag(true);
            }
            else {
                attribute.echoError("Invalid input to 'not' tag, '" + elem + "' is neither 'true' nor 'false'");
                return new ElementTag(true); // treat invalid as though it were 'false', so !invalid = true
            }
        });

        // <--[tag]
        // @attribute <ElementTag.and[<element>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether both the element and the second element are true.
        // You should never ever use this tag inside any 'if', 'while', etc. command.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "and", (attribute, object) -> { // Intentional don't register param to allow short-circuit-eval
            if (!object.asBoolean()) {
                return new ElementTag(false);
            }
            if (!attribute.hasParam()) {
                attribute.echoError("The tag 'ElementTag.and' must have input.");
                return null;
            }
            ElementTag param = attribute.getParamElement();
            if (param == null) {
                return null;
            }
            return new ElementTag(param.asBoolean());
        });

        // <--[tag]
        // @attribute <ElementTag.or[<element>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether either the element or the second element are true.
        // You should never ever use this tag inside any 'if', 'while', etc. command.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "or", (attribute, object) -> { // Intentional don't register param to allow short-circuit-eval
            if (object.asBoolean()) {
                return new ElementTag(true);
            }
            if (!attribute.hasParam()) {
                attribute.echoError("The tag 'ElementTag.or' must have input.");
                return null;
            }
            ElementTag param = attribute.getParamElement();
            if (param == null) {
                return null;
            }
            return new ElementTag(param.asBoolean());
        });

        // <--[tag]
        // @attribute <ElementTag.xor[<element>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element and the second element are true and false (exclusive or).
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "xor", (attribute, object, compare) -> {
            return new ElementTag(object.text().equalsIgnoreCase("true") != compare.asString().equalsIgnoreCase("true"));
        });

        // <--[tag]
        // @attribute <ElementTag.starts_with[<element>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns whether the element starts with a specified element.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "starts_with", (attribute, object, compare) -> {
            return new ElementTag(CoreUtilities.toLowerCase(object.text()).startsWith(compare.asLowerString()));
        }, "startswith");

        // <--[tag]
        // @attribute <ElementTag.index_of[<element>]>
        // @returns ElementTag(Number)
        // @group element checking
        // @description
        // Returns the index of the first occurrence of a specified element.
        // Returns 0 if the element never occurs within the element.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "index_of", (attribute, object, compare) -> {
            return new ElementTag(CoreUtilities.toLowerCase(object.text())
                    .indexOf(compare.asLowerString()) + 1);
        });

        // <--[tag]
        // @attribute <ElementTag.last_index_of[<element>]>
        // @returns ElementTag(Number)
        // @group element checking
        // @description
        // Returns the index of the last occurrence of a specified element.
        // Returns 0 if the element never occurs within the element.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "last_index_of", (attribute, object, compare) -> {
            return new ElementTag(CoreUtilities.toLowerCase(object.text())
                    .lastIndexOf(compare.asLowerString()) + 1);
        });

        // <--[tag]
        // @attribute <ElementTag.char_at[<#>]>
        // @returns ElementTag
        // @group element checking
        // @description
        // Returns the character at a specified index, supporting negative indexes to count from the end.
        // Returns null if the index is outside the range of the element.
        // @example
        // # Narrates 'l'.
        // - narrate <element[apple].char_at[-2]>
        // # Narrates 'a'.
        // - narrate <element[apple].char_at[1]>
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "char_at", (attribute, object, indexText) -> {
            int index = indexText.asInt();
            String element = object.text();
            int len = element.length();
            if (index == 0 || index > len || index < -len) {
                return null;
            }
            return new ElementTag(String.valueOf(element.charAt(index < 0 ? len + index : index - 1)));
        });

        /////////////////////
        //   ELEMENT MANIPULATION ATTRIBUTES
        /////////////////

        // <--[tag]
        // @attribute <ElementTag.repeat[<#>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns a copy of the element, repeated the specified number of times.
        // For example, "hello" .repeat[3] returns "hellohellohello"
        // An input value or zero or a negative number will result in an empty element.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "repeat", (attribute, object, countText) -> {
            int repeatTimes = countText.asInt();
            if (repeatTimes <= 0) {
                return new ElementTag("");
            }
            StringBuilder result = new StringBuilder(object.text().length() * repeatTimes);
            for (int i = 0; i < repeatTimes; i++) {
                result.append(object.text());
            }
            return new ElementTag(result.toString());
        });

        // <--[tag]
        // @attribute <ElementTag.after_last[<element>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the portion of an element after the last occurrence of a specified element.
        // For example: abcabc .after_last[b] returns c.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "after_last", (attribute, object, delimiter) -> {
            if (CoreUtilities.toLowerCase(object.text()).contains(delimiter.asLowerString())) {
                return new ElementTag(object.text().substring
                        (CoreUtilities.toLowerCase(object.text()).lastIndexOf(delimiter.asLowerString()) + delimiter.asString().length()));
            }
            else {
                return new ElementTag("");
            }
        });

        // <--[tag]
        // @attribute <ElementTag.after[<element>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the portion of an element after the first occurrence of a specified element.
        // For example: HelloWorld .after[Hello] returns World.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "after", (attribute, object, delimiter) -> {
            String text = object.text();
            int index = CoreUtilities.toLowerCase(text).indexOf(delimiter.asLowerString());
            if (index != -1) {
                return new ElementTag(text.substring(index + delimiter.asString().length()));
            }
            else {
                return new ElementTag("");
            }
        });

        // <--[tag]
        // @attribute <ElementTag.before_last[<element>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the portion of an element before the last occurrence of a specified element.
        // For example: abcabc .before_last[b] returns abca.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "before_last", (attribute, object, delimiter) -> {
            if (CoreUtilities.toLowerCase(object.text()).contains(delimiter.asLowerString())) {
                return new ElementTag(object.text().substring
                        (0, CoreUtilities.toLowerCase(object.text()).lastIndexOf(delimiter.asLowerString())));
            }
            else {
                return new ElementTag(object.text());
            }
        });

        // <--[tag]
        // @attribute <ElementTag.before[<element>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the portion of an element before the first occurrence of specified element.
        // For example: abcd .before[c] returns ab.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "before", (attribute, object, delimiter) -> {
            String text = object.text();
            int index = CoreUtilities.toLowerCase(text).indexOf(delimiter.asLowerString());
            if (index != -1) {
                return new ElementTag(text.substring(0, index));
            }
            else {
                return new ElementTag(text);
            }
        });

        // <--[tag]
        // @attribute <ElementTag.replace_text[((first)regex:)<element>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the element with all instances of an element removed.
        // -->

        // <--[tag]
        // @attribute <ElementTag.replace_text[((first)regex:)<element>].with[<element>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the element with all instances of a element replaced with another.
        // Specify regex: at the start of the replace element to use Regex replacement.
        // Specify firstregex: at the start of the replace element to Regex 'replaceFirst'
        // -->
        tagProcessor.registerTag(ElementTag.class, "replace_text", (attribute, object) -> { // non-static due to hacked sub-tag
            if (!attribute.hasParam()) {
                attribute.echoError("The tag ElementTag.replace[...] must have a value.");
                return null;
            }
            String replace = attribute.getParam();
            String replacement = "";
            if (attribute.startsWith("with", 2)) {
                if (attribute.hasContext(2)) {
                    replacement = attribute.getContext(2);
                    if (replacement == null) {
                        attribute.echoError("The tag ElementTag.replace[...].with[...] must have a value.");
                        return null;
                    }
                    attribute.fulfill(1);
                }
            }
            if (replace.startsWith("regex:")) {
                return new ElementTag(CoreUtilities.regexPattern(replace.substring("regex:".length()), false).matcher(object.text()).replaceAll(replacement));
            }
            if (replace.startsWith("firstregex:")) {
                return new ElementTag(CoreUtilities.regexPattern(replace.substring("firstregex:".length()), false).matcher(object.text()).replaceFirst(replacement));
            }
            else if (replace.isEmpty()) {
                return new ElementTag(object.text().replaceAll("(?i)" + Pattern.quote(replace), Matcher.quoteReplacement(replacement)));
            }
            else {
                return new ElementTag(CoreUtilities.replaceIgnoreCase(object.text(), replace, replacement));
            }
        });
        tagProcessor.registerFutureTagDeprecation("replace_text", "replace");

        // <--[tag]
        // @attribute <ElementTag.format_number[(<format>)]>
        // @returns ElementTag
        // @group element manipulation
        // @synonyms ElementTag.number_with_commas, ElementTag.thousands_separated
        // @description
        // Returns a number reformatted for easier reading.
        // For example: 1234567 will become 1,234,567.
        // Optionally, specify a standard number format code to instead use that.
        // For information on that optional input, refer to <@link url https://docs.oracle.com/javase/7/docs/api/java/text/DecimalFormat.html>.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "format_number", (attribute, object) -> {
            try {
                if (attribute.hasParam()) {
                    DecimalFormat format = new DecimalFormat(attribute.getParam(), CoreUtilities.decimalFormatSymbols);
                    return new ElementTag(format.format(object.asBigDecimal()));
                }
                int decimal = object.text().indexOf('.');
                String shortelement;
                String afterdecimal;
                if (decimal != -1) {
                    shortelement = object.text().substring(0, decimal);
                    afterdecimal = object.text().substring(decimal);
                }
                else {
                    shortelement = object.text();
                    afterdecimal = "";
                }
                String cleanShort = shortelement.replace("%", "");
                boolean isNegative = cleanShort.startsWith("-");
                String intform = Long.valueOf(cleanShort).toString();
                String negative = isNegative ? "-" : "";
                if (intform.startsWith("-")) {
                    intform = intform.substring(1);
                }
                for (int i = intform.length() - 3; i > 0; i -= 3) {
                    intform = intform.substring(0, i) + "," + intform.substring(i);
                }
                return new ElementTag(negative + intform + afterdecimal);
            }
            catch (Exception ex) {
                attribute.echoError(ex);
            }
            return null;
        });

        // <--[tag]
        // @attribute <ElementTag.to_list>
        // @returns ListTag
        // @group element manipulation
        // @description
        // Returns a ListTag of each letter in the element.
        // -->
        tagProcessor.registerStaticTag(ListTag.class, "to_list", (attribute, object) -> {
            ListTag list = new ListTag(object.text().length());
            for (int i = 0; i < object.text().length(); i++) {
                list.addObject(new ElementTag(String.valueOf(object.text().charAt(i)), true));
            }
            return list;
        });

        // <--[tag]
        // @attribute <ElementTag.trim>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the value of an element minus any leading or trailing whitespace.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "trim", (attribute, object) -> {
            return new ElementTag(object.text().trim());
        });

        // <--[tag]
        // @attribute <ElementTag.split_lines[<#>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the element split into separate lines based on a maximum number of characters per line.
        // This does not account for character width, so for example 20 "W"s and 20 "i"s will be treated as the same number of characters.
        // Spaces will be preferred to become newlines, unless a line does not contain any spaces.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "split_lines", (attribute, object, countText) -> {
            int characterCount = countText.asInt();
            return new ElementTag(CoreUtilities.splitLinesByCharacterCount(object.text(), characterCount));
        });

        // <--[tag]
        // @attribute <ElementTag.is_uppercase>
        // @returns ElementTag(Boolean)
        // @group element manipulation
        // @description
        // Returns whether all characters in the element are uppercase letters.
        // Numbers and symbols will return false.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "is_uppercase", (attribute, object) -> {
            for (char c : object.text().toCharArray()) {
                if (!Character.isUpperCase(c)) {
                    return new ElementTag(false);
                }
            }
            return new ElementTag(true);
        });

        // <--[tag]
        // @attribute <ElementTag.is_lowercase>
        // @returns ElementTag(Boolean)
        // @group element manipulation
        // @description
        // Returns whether all characters in the element are lowercase.
        // Numbers and symbols will return false.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "is_lowercase", (attribute, object) -> {
            for (char c : object.text().toCharArray()) {
                if (!Character.isLowerCase(c)) {
                    return new ElementTag(false);
                }
            }
            return new ElementTag(true);
        });

        // <--[tag]
        // @attribute <ElementTag.to_uppercase>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the value of an element in all uppercase letters.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "to_uppercase", (attribute, object) -> {
            // Intentionally do not use CoreUtilities here as users may expect multi-language compat.
            return new ElementTag(object.text().toUpperCase());
        }, "upper");

        // <--[tag]
        // @attribute <ElementTag.to_lowercase>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the value of an element in all lowercase letters.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "to_lowercase", (attribute, object) -> {
            // Intentionally do not use CoreUtilities here as users may expect multi-language compat.
            return new ElementTag(object.text().toLowerCase());
        }, "lower");

        // <--[tag]
        // @attribute <ElementTag.to_titlecase>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns The Value Of An ElementTag In Title Case (The First Letter Of Each Word Is Capitalized, Based On Spaces).
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "to_titlecase", (attribute, object) -> {
            if (object.text().isEmpty()) {
                return new ElementTag("");
            }
            StringBuilder titleCase = new StringBuilder(object.text().length());
            // Intentionally do not use CoreUtilities here as users may expect multi-language compat.
            List<String> words = CoreUtilities.split(object.text(), ' ');
            for (int i = 0; i < words.size(); i++) {
                String word = words.get(i);
                if (!word.isEmpty()) {
                    titleCase.append(Character.toUpperCase(word.charAt(0)));
                    titleCase.append(word.substring(1).toLowerCase());
                    if (i < words.size() - 1) {
                        titleCase.append(" ");
                    }
                }
            }
            return new ElementTag(titleCase.toString());
        }, "totitlecase");

        // <--[tag]
        // @attribute <ElementTag.to_sentence_case>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the value in sentence case (the first letter capitalized, the rest lowercase).
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "to_sentence_case", (attribute, object) -> {
            if (object.text().length() == 0) {
                return new ElementTag("");
            }
            return new ElementTag(Character.toUpperCase(object.text().charAt(0)) + object.text().substring(1).toLowerCase());
        });

        // <--[tag]
        // @attribute <ElementTag.to_roman_numerals>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the element in roman numeral form. Must be in the range of 1 and 4000 (inclusive).
        // For example: <element[1169].to_roman_numerals> returns MCLXIX.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "to_roman_numerals", (attribute, object) -> {
            if (!object.isInt()) {
                attribute.echoError("Element '" + object + "' is not a valid number.");
                return null;
            }
            int n = object.asInt();
            if (n < 1 || n > 4000) {
                attribute.echoError("Invalid range! Must be in the range of 1 and 4000 (inclusive).");
                return null;
            }
            return new ElementTag(RomanNumerals.arabicToRoman(object.asInt()));
        });

        // <--[tag]
        // @attribute <ElementTag.from_roman_numerals>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the roman numeral string in integer form.
        // For example: <element[MCLXIX].from_roman_numerals> returns 1169.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "from_roman_numerals", (attribute, object) -> {
            int result = RomanNumerals.romanToArabic(object.text());
            if (result == -1) {
                attribute.echoError("Invalid roman numeral string!");
                return null;
            }
            return new ElementTag(result);
        });

        // <--[tag]
        // @attribute <ElementTag.substring[<#>(,<#>)]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the portion of an element between two element indices.
        // If no second index is specified, it will return the portion of an
        // element after the specified index.
        // For example: <element[hello].substring[2,4]> returns "ell"
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "substring", (attribute, object, indices) -> {
            String[] split = indices.asString().split(",");
            int beginning_index = new ElementTag(split[0]).asInt() - 1;
            int ending_index;
            if (split.length > 1) {
                ending_index = new ElementTag(split[1]).asInt();
            }
            else {
                ending_index = object.text().length();
            }
            if (beginning_index < 0) {
                beginning_index = 0;
            }
            if (beginning_index > object.text().length()) {
                beginning_index = object.text().length();
            }
            if (ending_index > object.text().length()) {
                ending_index = object.text().length();
            }
            if (ending_index < beginning_index) {
                ending_index = beginning_index;
            }
            return new ElementTag(object.text().substring(beginning_index, ending_index));
        }, "substr");

        // <--[tag]
        // @attribute <ElementTag.split_args>
        // @returns ListTag
        // @group element manipulation
        // @description
        // Returns a list of portions of this element, split the same way command arguments are split.
        // That is, split by spaces but respecting the use of "quotes" to contain spaces within a single argument.
        // -->
        tagProcessor.registerStaticTag(ListTag.class, "split_args", (attribute, object) -> {
            return new ListTag(Arrays.asList(ArgumentHelper.buildArgs(object.text(), false)));
        });

        // <--[tag]
        // @attribute <ElementTag.split[((regex:)<string>)]>
        // @returns ListTag
        // @group element manipulation
        // @description
        // Returns a list of portions of this element, split by the specified string.
        // If a split string is unspecified, splits by space.
        // -->
        tagProcessor.registerTag(ListTag.class, "split", (attribute, object) -> { // non-static due to hacked sub-tag
            String split_string = (attribute.hasParam() ? attribute.getParam() : " ");
            boolean asRegex = CoreUtilities.toLowerCase(split_string).startsWith("regex:");
            if (asRegex) {
                split_string = split_string.split(":", 2)[1];
            }
            if (split_string.isEmpty()) {
                attribute.echoError("Cannot split over empty value. Did you mean to use 'to_list'?");
                if (!asRegex) {
                    split_string = "(?i)" + Pattern.quote(split_string);
                    asRegex = true;
                }
            }
            String[] split;

            // <--[tag]
            // @attribute <ElementTag.split[((regex:)<string>)].limit[<#>]>
            // @returns ListTag
            // @group element manipulation
            // @description
            // Returns a list of portions of this element, split by the specified string,
            // and capped at the specified number of max list items.
            // If a split string is unspecified, splits by space.
            // -->
            if (attribute.startsWith("limit", 2)) {
                int limit = (attribute.hasContext(2) ? attribute.getIntContext(2) : 1);
                attribute.fulfill(1);
                if (!asRegex) {
                    return new ListTag(CoreUtilities.splitIgnoreCase(object.text(), split_string, limit));
                }
                split = CoreUtilities.regexPattern(split_string, false).split(object.text(), limit);
            }
            else {
                if (!asRegex) {
                    return new ListTag(CoreUtilities.splitIgnoreCase(object.text(), split_string, 0));
                }
                split = CoreUtilities.regexPattern(split_string, false).split(object.text());
            }
            return new ListTag(Arrays.asList(split));
        });

        // <--[tag]
        // @attribute <ElementTag.pad_left[<#>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the value of an element extended to reach a minimum specified length by adding spaces to the left side.
        // -->
        tagProcessor.registerTag(ElementTag.class, ElementTag.class, "pad_left", (attribute, object, lengthText) -> { // non-static due to hacked sub-tag
            String with = CoreUtilities.NBSP;
            int length = lengthText.asInt();

            // <--[tag]
            // @attribute <ElementTag.pad_left[<#>].with[<element>]>
            // @returns ElementTag
            // @group element manipulation
            // @description
            // Returns the value of an element extended to reach a minimum specified length
            // by adding a specific symbol to the left side.
            // -->
            if (attribute.startsWith("with", 2) && attribute.hasContext(2)) {
                String withText = attribute.getContext(2);
                attribute.fulfill(1);
                if (withText == null || withText.isEmpty()) {
                    attribute.echoError("The tag 'ElementTag.pad_left.with' must have a non-empty input.");
                    return null;
                }
                with = String.valueOf(withText.charAt(0));
            }
            StringBuilder padded = new StringBuilder();
            length -= object.text().length();
            while (padded.length() < length) {
                padded.append(with);
            }
            padded.append(object.text());
            return new ElementTag(padded.toString());
        });

        // <--[tag]
        // @attribute <ElementTag.pad_right[<#>]>
        // @returns ElementTag
        // @group element manipulation
        // @description
        // Returns the value of an element extended to reach a minimum specified length by adding spaces to the right side.
        // -->
        tagProcessor.registerTag(ElementTag.class, ElementTag.class, "pad_right", (attribute, object, lengthText) -> { // non-static due to hacked sub-tag
            String with = CoreUtilities.NBSP;
            int length = lengthText.asInt();

            // <--[tag]
            // @attribute <ElementTag.pad_right[<#>].with[<element>]>
            // @returns ElementTag
            // @group element manipulation
            // @description
            // Returns the value of an element extended to reach a minimum specified length by adding a specific symbol to the right side.
            // -->
            if (attribute.startsWith("with", 2) && attribute.hasContext(2)) {
                String withText = attribute.getContext(2);
                attribute.fulfill(1);
                if (withText == null || withText.isEmpty()) {
                    attribute.echoError("The tag 'ElementTag.pad_right.with' must have a non-empty input.");
                    return null;
                }
                with = String.valueOf(withText.charAt(0));
            }
            StringBuilder padded = new StringBuilder(object.text());
            while (padded.length() < length) {
                padded.append(with);
            }
            return new ElementTag(padded.toString());
        });

        /////////////////////
        //   MATH ATTRIBUTES
        /////////////////

        // <--[tag]
        // @attribute <ElementTag.abs>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.absolute_value
        // @group math
        // @description
        // Returns the absolute value of the element.
        // For example: <element[-5].abs> returns 5.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "abs", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.abs(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.max[<#.#>]>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.larger,ElementTag.greater,ElementTag.higher,ElementTag.bigger,ElementTag.maximum
        // @group math
        // @description
        // Returns the higher number: this element or the specified one.
        // For example: <element[5].max[10]> returns 10.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "max", (attribute, ele, second) -> {
            if (!ele.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + ele + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.max(ele.asDouble(), second.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.min[<#.#>]>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.smaller,ElementTag.lesser,ElementTag.lower,ElementTag.minimum
        // @group math
        // @description
        // Returns the lower number: this element or the specified one.
        // For example: <element[5].min[10]> returns 5.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "min", (attribute, ele, second) -> {
            if (!ele.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + ele + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.min(ele.asDouble(), second.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.add_int[<#>]>
        // @returns ElementTag(Number)
        // @group math
        // @deprecated This tag hasn't conferred any real benefit for years.
        // @description
        // Don't use this, just use "add".
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "add_int", (attribute, ele, second) -> {
            Deprecations.intTagVariants.warn(attribute.context);
            if (!ele.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + ele + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(ele.asLong() + second.asLong());
        });

        // <--[tag]
        // @attribute <ElementTag.div_int[<#>]>
        // @returns ElementTag(Number)
        // @group math
        // @description
        // Returns the element divided by a number.
        // This is a special-case Java Long Integer logic tag, and generally you should use the variant without "_int" instead.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "div_int", (attribute, ele, second) -> {
            if (!ele.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + ele + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(ele.asLong() / second.asLong());
        });

        // <--[tag]
        // @attribute <ElementTag.mul_int[<#>]>
        // @returns ElementTag(Number)
        // @group math
        // @deprecated This tag hasn't conferred any real benefit for years.
        // @description
        // Don't use this, just use "mul".
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "mul_int", (attribute, ele, second) -> {
            Deprecations.intTagVariants.warn(attribute.context);
            if (!ele.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + ele + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(ele.asLong() * second.asLong());
        });

        // <--[tag]
        // @attribute <ElementTag.sub_int[<#>]>
        // @returns ElementTag(Number)
        // @group math
        // @deprecated This tag hasn't conferred any real benefit for years.
        // @description
        // Don't use this, just use "sub".
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "sub_int", (attribute, ele, second) -> {
            Deprecations.intTagVariants.warn(attribute.context);
            if (!ele.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + ele + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(ele.asLong() - second.asLong());
        });

        // <--[tag]
        // @attribute <ElementTag.add[<#.#>]>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.plus,ElementTag.addition,ElementTag.+
        // @group math
        // @description
        // Returns the element plus a number.
        // -->
        TagRunnable.ObjectWithParamInterface<ElementTag, ElementTag, ElementTag> addRunnable = (attribute, object, second) -> {
            if (!object.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + object + "' is not a valid decimal number!");
                return null;
            }
            Long objectLong = object.asPlainLong(), secondLong = second.asPlainLong();
            if (objectLong != null && secondLong != null) {
                try {
                    return decimalOf(Math.addExact(objectLong, secondLong));
                }
                catch (ArithmeticException e) {
                }
            }
            if (object.resolveFixed() && second.resolveFixed()) {
                ElementTag fastResult = fixedAddSub(object, second, false);
                if (fastResult != null) {
                    return fastResult;
                }
            }
            try {
                BigDecimal result = object.asBigDecimalRaw().add(second.asBigDecimalRaw());
                if (wouldFormatScientific(result)) {
                    result = object.asBigDecimal().add(second.asBigDecimal());
                }
                return new ElementTag(result);
            }
            catch (Throwable e) {
                return new ElementTag(object.asDouble() + second.asDouble());
            }
        };
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "add", addRunnable);
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "+", addRunnable);

        // <--[tag]
        // @attribute <ElementTag.div[<#.#>]>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.divide,ElementTag./
        // @group math
        // @description
        // Returns the element divided by a number.
        // -->
        TagRunnable.ObjectWithParamInterface<ElementTag, ElementTag, ElementTag> divRunnable = (attribute, object, second) -> {
            if (!object.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            Long objectLong = object.asPlainLong(), secondLong = second.asPlainLong();
            if (objectLong != null && secondLong != null && secondLong != 0
                    && objectLong % secondLong == 0 && !(objectLong == Long.MIN_VALUE && secondLong == -1)) {
                return decimalOf(objectLong / secondLong);
            }
            if ((objectLong == null || (objectLong <= doubleExactLimit && objectLong >= -doubleExactLimit))
                    && (secondLong == null || (secondLong <= doubleExactLimit && secondLong >= -doubleExactLimit))) {
                double result = object.asDouble() / second.asDouble();
                if (Double.isFinite(result) && result <= doubleExactLimit && result >= -doubleExactLimit) {
                    return new ElementTag(result);
                }
            }
            try {
                return new ElementTag(object.asBigDecimalRaw().divide(second.asBigDecimalRaw(), 20, RoundingMode.HALF_UP));
            }
            catch (Throwable e) {
                return new ElementTag(object.asDouble() / second.asDouble());
            }
        };
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "div", divRunnable);
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "/", divRunnable);

        // <--[tag]
        // @attribute <ElementTag.mod[<#.#>]>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.modulo,ElementTag.modulus,ElementTag.remainder/ElementTag.%
        // @group math
        // @description
        // Returns the remainder of the element divided by a number.
        // -->
        TagRunnable.ObjectWithParamInterface<ElementTag, ElementTag, ElementTag> modRunnable = (attribute, object, second) -> {
            if (!object.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            Long objectLong = object.asPlainLong(), secondLong = second.asPlainLong();
            if (objectLong != null && secondLong != null) {
                try {
                    return decimalOf(objectLong % secondLong);
                }
                catch (ArithmeticException e) {
                }
            }
            try {
                // Note: "remainder" method has doc "Note that this is not the modulo operation (the result can be negative)."
                // however this doc is misleading - standard modulo with "%" allows negatives in the exact same situation (first parameter is negative).
                BigDecimal result = object.asBigDecimalRaw().remainder(second.asBigDecimalRaw());
                if (wouldFormatScientific(result)) {
                    result = object.asBigDecimal().remainder(second.asBigDecimal());
                }
                return new ElementTag(result);
            }
            catch (Throwable e) {
                return new ElementTag(object.asDouble() % second.asDouble());
            }
        };
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "mod", modRunnable);
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "%", modRunnable);

        // <--[tag]
        // @attribute <ElementTag.mul[<#.#>]>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.multiply,ElementTag.times,ElementTag.*
        // @group math
        // @description
        // Returns the element multiplied by a number.
        // -->
        TagRunnable.ObjectWithParamInterface<ElementTag, ElementTag, ElementTag> mulRunnable = (attribute, object, second) -> {
            if (!object.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            Long objectLong = object.asPlainLong(), secondLong = second.asPlainLong();
            if (objectLong != null && secondLong != null) {
                try {
                    return decimalOf(Math.multiplyExact(objectLong, secondLong));
                }
                catch (ArithmeticException e) {
                }
            }
            if (object.resolveFixed() && second.resolveFixed()) {
                ElementTag fastResult = fixedMultiply(object, second);
                if (fastResult != null) {
                    return fastResult;
                }
            }
            try {
                BigDecimal result = object.asBigDecimalRaw().multiply(second.asBigDecimalRaw());
                if (wouldFormatScientific(result)) {
                    result = object.asBigDecimal().multiply(second.asBigDecimal());
                }
                return new ElementTag(result);
            }
            catch (Throwable e) {
                return new ElementTag(object.asDouble() * second.asDouble());
            }
        };
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "mul", mulRunnable);
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "*", mulRunnable);

        // <--[tag]
        // @attribute <ElementTag.sub[<#.#>]>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.subtract,ElementTag.-
        // @group math
        // @description
        // Returns the element minus a number.
        // -->
        TagRunnable.ObjectWithParamInterface<ElementTag, ElementTag, ElementTag> subRunnable = (attribute, object, second) -> {
            if (!object.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            Long objectLong = object.asPlainLong(), secondLong = second.asPlainLong();
            if (objectLong != null && secondLong != null) {
                try {
                    return decimalOf(Math.subtractExact(objectLong, secondLong));
                }
                catch (ArithmeticException e) {
                }
            }
            if (object.resolveFixed() && second.resolveFixed()) {
                ElementTag fastResult = fixedAddSub(object, second, true);
                if (fastResult != null) {
                    return fastResult;
                }
            }
            try {
                BigDecimal result = object.asBigDecimalRaw().subtract(second.asBigDecimalRaw());
                if (wouldFormatScientific(result)) {
                    result = object.asBigDecimal().subtract(second.asBigDecimal());
                }
                return new ElementTag(result);
            }
            catch (Throwable e) {
                return new ElementTag(object.asDouble() - second.asDouble());
            }
        };
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "sub", subRunnable);
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "-", subRunnable);

        // <--[tag]
        // @attribute <ElementTag.sqrt>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.square_root
        // @group math
        // @description
        // Returns the square root of the element.
        // Null for negative numbers.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "sqrt", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            if (ele.asDouble() < 0) {
                return null;
            }
            return new ElementTag(Math.sqrt(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.log[<#.#>]>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.logarithm
        // @group math
        // @description
        // Returns the logarithm of the element, with the base of the specified number.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "log", (attribute, object, base) -> {
            if (!object.isDouble() || !base.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + base + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.log(object.asDouble()) / Math.log(base.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.ln>
        // @returns ElementTag(Decimal)
        // @synonyms ElementTag.natural_logarithm
        // @group math
        // @description
        // Returns the natural logarithm of the element.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "ln", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.log(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.power[<#.#>]>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Returns the element to the power of a number.
        // -->
        TagRunnable.ObjectWithParamInterface<ElementTag, ElementTag, ElementTag> powerRunnable = (attribute, object, factor) -> {
            if (!object.isDouble() || !factor.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + factor + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.pow(object.asDouble(), factor.asDouble()));
        };
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "power", powerRunnable);
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "^", powerRunnable);

        // <--[tag]
        // @attribute <ElementTag.asin>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Returns the arc-sine of the element in radians.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "asin", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.asin(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.acos>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Returns the arc-cosine of the element in radians.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "acos", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.acos(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.atan>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Returns the arc-tangent of the element in radians.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "atan", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.atan(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.atan2[<#.#>]>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Interprets the element to be a Y value and the input value to be an X value (meaning: <Y.atan2[X]>),
        // and returns an angle in radians representing the vector of (X,Y).
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "atan2", (attribute, object, second) -> {
            if (!object.isDouble() || !second.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + second + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.atan2(object.asDouble(), second.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.cos>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Returns the cosine of the input radian angle.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "cos", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.cos(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.sin>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Returns the sine of the input radian angle.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "sin", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.sin(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.tan>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Returns the tangent of the input radian angle.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "tan", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.tan(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.factorial>
        // @returns ElementTag(Number)
        // @group math
        // @description
        // Returns the factorial of the element. This should only be used for small values (generally: less than 20), and will become ridiculous/unusable at larger values.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "factorial", (attribute, ele) -> {
            if (!ele.isInt()) {
                attribute.echoError("Element '" + ele + "' is not a valid number!");
                return null;
            }
            int count = ele.asInt();
            BigInteger result = BigInteger.ONE;
            for (int i = 2; i <= count; i++) {
                result = result.multiply(BigInteger.valueOf(i));
            }
            return new ElementTag(result.toString());
        });

        // <--[tag]
        // @attribute <ElementTag.to_degrees>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Converts the element from radians to degrees.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "to_degrees", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.toDegrees(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.to_radians>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Converts the element from degrees to radians.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "to_radians", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            return new ElementTag(Math.toRadians(ele.asDouble()));
        });

        // <--[tag]
        // @attribute <ElementTag.round_up>
        // @returns ElementTag(Number)
        // @group math
        // @description
        // Rounds a decimal upward.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "round_up", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            Long asLong = ele.asPlainLong();
            if (asLong != null) {
                return decimalOf(asLong);
            }
            ElementTag fastResult = fixedRound(ele, 0, RoundingMode.CEILING);
            if (fastResult != null) {
                return fastResult;
            }
            return new ElementTag(ele.asBigDecimal().setScale(0, RoundingMode.CEILING));
        });

        // <--[tag]
        // @attribute <ElementTag.round_down>
        // @returns ElementTag(Number)
        // @group math
        // @description
        // Rounds a decimal downward.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "round_down", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            Long asLong = ele.asPlainLong();
            if (asLong != null) {
                return decimalOf(asLong);
            }
            ElementTag fastResult = fixedRound(ele, 0, RoundingMode.FLOOR);
            if (fastResult != null) {
                return fastResult;
            }
            return new ElementTag(ele.asBigDecimal().setScale(0, RoundingMode.FLOOR));
        });

        // <--[tag]
        // @attribute <ElementTag.round_to[<#>]>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Rounds a decimal to the specified place.
        // For example, 0.12345 .round_to[3] returns "0.123".
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "round_to", (attribute, object, to) -> {
            if (!object.isDouble() || !to.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + to + "' is not a valid decimal number!");
                return null;
            }
            Long places = to.asPlainLong();
            if (places != null && places >= 0 && places <= 9) {
                ElementTag fastResult = fixedRound(object, places.intValue(), RoundingMode.HALF_UP);
                if (fastResult != null) {
                    return fastResult;
                }
            }
            long placeVal = to.asLong();
            if (placeVal < -1000 || placeVal > 1000) {
                attribute.echoError("Rounding place '" + placeVal + "' is out of range (-1000 to 1000).");
                return null;
            }
            BigDecimal result = object.asBigDecimal().setScale((int) placeVal, RoundingMode.HALF_UP);
            if (placeVal < 0) {
                result = result.setScale(0);
            }
            return new ElementTag(result);
        });

        // <--[tag]
        // @attribute <ElementTag.round_to_precision[<#.#>]>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Rounds a decimal to the specified precision.
        // For example, 0.12345 .round_to_precision[0.005] returns "0.125".
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "round_to_precision", (attribute, object, precText) -> {
            if (!object.isDouble() || !precText.isDouble()) {
                attribute.echoError("Element '" + object + "' or '" + precText + "' is not a valid decimal number!");
                return null;
            }
            if (precText.asBigDecimalRaw().signum() == 0) {
                attribute.echoError("Precision cannot be 0!");
                return null;
            }
            return roundToPrecision(object, precText, RoundingMode.HALF_UP);
        });

        // <--[tag]
        // @attribute <ElementTag.round_down_to_precision[<#.#>]>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Rounds a decimal downward to the specified precision.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "round_down_to_precision", (attribute, object, precText) -> {
            if (!object.isDouble() || !precText.isDouble()) {
                attribute.echoError("Element '" + object + "' is not a valid decimal number!");
                return null;
            }
            if (precText.asBigDecimalRaw().signum() == 0) {
                attribute.echoError("Precision cannot be 0!");
                return null;
            }
            return roundToPrecision(object, precText, RoundingMode.FLOOR);
        });

        // <--[tag]
        // @attribute <ElementTag.round_up_to_precision[<#.#>]>
        // @returns ElementTag(Decimal)
        // @group math
        // @description
        // Rounds a decimal upward to the specified precision.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "round_up_to_precision", (attribute, object, precText) -> {
            if (!object.isDouble() || !precText.isDouble()) {
                attribute.echoError("Element '" + object + "' is not a valid decimal number!");
                return null;
            }
            if (precText.asBigDecimalRaw().signum() == 0) {
                attribute.echoError("Precision cannot be 0!");
                return null;
            }
            return roundToPrecision(object, precText, RoundingMode.CEILING);
        });

        // <--[tag]
        // @attribute <ElementTag.round>
        // @returns ElementTag(Number)
        // @group math
        // @description
        // Rounds a decimal.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "round", (attribute, ele) -> {
            if (!ele.isDouble()) {
                attribute.echoError("Element '" + ele + "' is not a valid decimal number!");
                return null;
            }
            Long asLong = ele.asPlainLong();
            if (asLong != null) {
                return decimalOf(asLong);
            }
            ElementTag fastResult = fixedRound(ele, 0, RoundingMode.HALF_UP);
            if (fastResult != null) {
                return fastResult;
            }
            return new ElementTag(ele.asBigDecimal().setScale(0, RoundingMode.HALF_UP));
        });

        // <--[tag]
        // @attribute <ElementTag.number_to_hex>
        // @returns ElementTag
        // @group conversion
        // @description
        // Encodes base-10 integer number to hexadecimal (base-16) format.
        // For example input of "15" will return "F".
        // See also <@link tag ElementTag.hex_to_number>
        // Consider instead <@link tag ElementTag.integer_to_binary>
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "number_to_hex", (attribute, object) -> {
            if (!object.isInt()) {
                attribute.echoError("Element '" + object + "' is not a valid number!");
                return null;
            }
            return new ElementTag(Long.toHexString(object.asLong()));
        });

        // <--[tag]
        // @attribute <ElementTag.hex_to_number>
        // @returns ElementTag(Number)
        // @group conversion
        // @description
        // Encodes base-16 hexadecimal value to an integer number.
        // For example input of "F" will return "15".
        // See also <@link tag ElementTag.number_to_hex>
        // Consider instead <@link tag BinaryTag.decode_integer>
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "hex_to_number", (attribute, object) -> {
            String raw = object.text();
            if (raw.isEmpty() || !ArgumentHelper.HEX_MATCHER.isOnlyMatches(raw)) {
                attribute.echoError("Element '" + object + "' is not a valid hexadecimal number!");
                return null;
            }
            try {
                return new ElementTag(Long.parseUnsignedLong(raw, 16));
            }
            catch (NumberFormatException ex) {
                attribute.echoError("Element '" + object + "' is out of range for a 64-bit hexadecimal number!");
                return null;
            }
        });

        // <--[tag]
        // @attribute <ElementTag.integer_to_binary>
        // @returns BinaryTag
        // @group conversion
        // @description
        // Returns a BinaryTag holding 8 bytes of this integer number converted to binary format using big-endian 64-bit integer twos-complement encoding.
        // @example
        // # Narrates '00000000000000ff'
        // - narrate <element[255].integer_to_binary>
        // -->
        tagProcessor.registerStaticTag(BinaryTag.class, "integer_to_binary", (attribute, object) -> {
            ByteBuffer buffer = ByteBuffer.allocate(8);
            buffer.putLong(object.asLong());
            return new BinaryTag(buffer.array());
        });

        // <--[tag]
        // @attribute <ElementTag.base64_encode>
        // @returns ElementTag
        // @group conversion
        // @description
        // Encodes some text to UTF-8 Base64.
        // Equivalent to using <@link tag ElementTag.utf8_encode> and then <@link tag BinaryTag.to_base64>.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "base64_encode", (attribute, object) -> {
            String encoded = Base64.getEncoder().encodeToString(object.text().getBytes(StandardCharsets.UTF_8));
            return new ElementTag(encoded);
        });

        // <--[tag]
        // @attribute <ElementTag.base64_decode>
        // @returns ElementTag
        // @group conversion
        // @description
        // Decodes a Base64 UTF-8 encoded text to its original text.
        // Equivalent to using <@link tag ElementTag.base64_to_binary> and then <@link tag BinaryTag.utf8_decode>.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "base64_decode", (attribute, object) -> {
            String decoded = new String(Base64.getDecoder().decode(object.text()));
            return new ElementTag(decoded);
        });

        // <--[tag]
        // @attribute <ElementTag.base64_to_binary>
        // @returns BinaryTag
        // @group conversion
        // @description
        // Converts base64 encoded text to its raw binary form.
        // See also <@link tag BinaryTag.to_base64>
        // @example
        // - define data <binary[48454c4c4f20574f524c44]>
        // - define encoded <[data].to_base64>
        // - define decoded <[encoded].base64_to_binary>
        // - if <[decoded].to_hex> == <[data].to_hex>:
        //     - narrate "Everything works!"
        // -->
        tagProcessor.registerStaticTag(BinaryTag.class, "base64_to_binary", (attribute, object) -> {
            return new BinaryTag(Base64.getDecoder().decode(object.text()));
        });

        // <--[tag]
        // @attribute <ElementTag.utf8_encode>
        // @returns BinaryTag
        // @group conversion
        // @description
        // Converts the text to a binary representation encoded with the standard UTF-8 encoding.
        // See also <@link tag BinaryTag.utf8_decode>
        // @example
        // # narrates "48454c4c4f20574f524c44"
        // - narrate "<element[HELLO WORLD].utf8_encode.to_hex>"
        // -->
        tagProcessor.registerStaticTag(BinaryTag.class, "utf8_encode", (attribute, object) -> {
            return new BinaryTag(object.text().getBytes(StandardCharsets.UTF_8));
        });

        // <--[tag]
        // @attribute <ElementTag.text_encode[<encoding>]>
        // @returns BinaryTag
        // @group conversion
        // @description
        // Converts the text to a binary representation encoded using the specified encoding method.
        // Input can be for example "utf-8" or "iso-8859-1".
        // "encoding" label corresponds to the standard charset names listed at <@link url https://docs.oracle.com/javase/8/docs/api/java/nio/charset/Charset.html>, or any other charsets added by your Java environment.
        // See also <@link tag BinaryTag.text_decode>
        // @example
        // # narrates "48454c4c4f20574f524c44"
        // - narrate "<element[HELLO WORLD].text_encode[us-ascii].to_hex>"
        // -->
        tagProcessor.registerStaticTag(BinaryTag.class, ElementTag.class, "text_encode", (attribute, object, encoding) -> {
            try {
                return new BinaryTag(object.text().getBytes(encoding.asString()));
            }
            catch (UnsupportedEncodingException ex) {
                attribute.echoError("Invalid encoding '" + encoding + "'");
                return null;
            }
        });

        // <--[tag]
        // @attribute <ElementTag.hex_encode>
        // @returns ElementTag
        // @group conversion
        // @deprecated use utf8_encode
        // @description
        // Deprecated in favor of <@link tag ElementTag.utf8_encode> or <@link tag ElementTag.text_encode>
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "hex_encode", (attribute, object) -> {
            Deprecations.prebinaryTags.warn(attribute.context);
            String encoded = CoreUtilities.hexEncode(object.text().getBytes());
            return new ElementTag(encoded);
        });

        // <--[tag]
        // @attribute <ElementTag.hex_decode>
        // @returns ElementTag
        // @group conversion
        // @deprecated use BinaryTag.utf8_decode
        // @description
        // Deprecated in favor of <@link tag BinaryTag.utf8_decode> or <@link tag BinaryTag.text_decode>
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "hex_decode", (attribute, object) -> {
            Deprecations.prebinaryTags.warn(attribute.context);
            String decoded = new String(CoreUtilities.hexDecode(object.text()));
            return new ElementTag(decoded);
        });

        // <--[tag]
        // @attribute <ElementTag.url_encode>
        // @returns ElementTag
        // @group conversion
        // @description
        // Encodes the element using URL encoding.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "url_encode", (attribute, object) -> {
            try {
                String encoded = URLEncoder.encode(object.text(), "UTF-8");
                return new ElementTag(encoded);
            }
            catch (Exception e) {
                attribute.echoError(e);
                return null;
            }
        });

        // <--[tag]
        // @attribute <ElementTag.url_decode>
        // @returns ElementTag
        // @group conversion
        // @description
        // Decodes the element using URL encoding. Must be valid URL-encoded input.
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "url_decode", (attribute, object) -> {
            try {
                String decoded = URLDecoder.decode(object.text(), "UTF-8");
                return new ElementTag(decoded);
            }
            catch (Exception e) {
                attribute.echoError(e);
                return null;
            }
        });

        // <--[tag]
        // @attribute <ElementTag.matches_character_set[<characters>]>
        // @returns ElementTag(Boolean)
        // @group element checking
        // @description
        // Returns true if the element contains only symbols from the given character set.
        // The character set is expected to be ASCII only.
        // This tag is case-sensitive.
        // For example:
        // "alphabet" .matches_character_set[abcdefghijklmnopqrstuvwxyz]> returns "true",
        // "Alphabet" .matches_character_set[abcdefghijklmnopqrstuvwxyz]> returns "false" because it has a capital "A",
        // and "alphabet1" .matches_character_set[abcdefghijklmnopqrstuvwxyz]> returns "false" because it has a "1".
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "matches_character_set", (attribute, object, set) -> {
            return new ElementTag(new AsciiMatcher(set.text()).isOnlyMatches(object.text())); // TODO: Caching!
        });

        // <--[tag]
        // @attribute <ElementTag.trim_to_character_set[<characters>]>
        // @returns ElementTag
        // @group conversion
        // @description
        // Returns only the characters within the element that match the character set.
        // The character set is expected to be ASCII only.
        // This tag is case-sensitive.
        // For example:
        // "alphabet" .trim_to_character_set[abcdefghijklmnopqrstuvwxyz]> returns "alphabet",
        // "Alphabet" .trim_to_character_set[abcdefghijklmnopqrstuvwxyz]> returns "lphabet" without the capital "A".
        // and "alphabet1" .trim_to_character_set[abcdefghijklmnopqrstuvwxyz]> returns "alphabet" without the "1".
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, ElementTag.class, "trim_to_character_set", (attribute, object, set) -> {
            return new ElementTag(new AsciiMatcher(set.text()).trimToMatches(object.text())); // TODO: Caching!
        });

        // <--[tag]
        // @attribute <ElementTag.if_true[<object>].if_false[<object>]>
        // @returns ObjectTag
        // @group element checking
        // @description
        // If this element is 'true', returns the first given object. If it isn't 'true', returns the second given object.
        // If the input objects are tags, only the matching tag will be parsed.
        // For example: "<player.exists.if_true[<player.name>].if_false[server]>"
        // will return the player's name if there's a player present, or if not will return 'server', and won't show any errors from the '<player.name>' tag even without a player linked.
        // -->
        tagProcessor.registerTag(ObjectTag.class, "if_true", (attribute, object) -> { // non-static due to hacked sub-tag
            if (!attribute.hasParam() || !attribute.startsWith("if_false", 2) || !attribute.hasContext(2)) {
                attribute.echoError("ElementTag.if_true[...].if_false[...] malformed and missing at least one required part.");
                return null;
            }
            ObjectTag result = attribute.getContextObject(object.asBoolean() ? 1 : 2);
            attribute.fulfill(1);
            return result;
        });

        // <--[tag]
        // @attribute <ElementTag.parse_yaml>
        // @returns MapTag
        // @description
        // Parses the input YAML or JSON text into a MapTag.
        // -->
        tagProcessor.registerStaticTag(MapTag.class, "parse_yaml", (attribute, object) -> {
            YamlConfiguration loaded = YamlConfiguration.load(object.asString(), "the parse_yaml tag input");
            if (loaded == null) {
                return null;
            }
            return (MapTag) CoreUtilities.objectToTagForm(loaded.contents, attribute.context);
        });

        // <--[tag]
        // @attribute <ElementTag.millis_to_time>
        // @returns TimeTag
        // @group conversion
        // @description
        // Returns a TimeTag constructed from the given number of milliseconds after the Unix Epoch (Jan. 1st 1970).
        // See also <@link tag util.current_time_millis> and <@link tag TimeTag.epoch_millis>.
        // @example
        // # Takes an arbitrary unix timestamp from an external source, and formats it for a user-friendly date/time display message.
        // - define some_unix_timestamp <util.time_now.epoch_millis>
        // - narrate "The timestamp was <[some_unix_timestamp].millis_to_time.format>"
        // -->
        tagProcessor.registerStaticTag(TimeTag.class, "millis_to_time", (attribute, object) -> {
            return new TimeTag(object.asLong());
        });

        // <--[tag]
        // @attribute <ElementTag.unaccented>
        // @returns ElementTag
        // @description
        // Returns the input text with any accented characters replaced with their base counterparts.
        // Note that not all characters have a normalized form, such as "æ", and will be unchanged.
        // @example
        // # Narrates "TqaaCwIMæ"
        // - narrate <element[ⓉⓠäắÇẘℑℳæ].unaccented>
        // @example
        // # Narrates "these characters have diacritics: eac"
        // - narrate <element[these characters have diacritics: éàç].unaccented>
        // -->
        tagProcessor.registerStaticTag(ElementTag.class, "unaccented", (attribute, object) -> {
            return new ElementTag(UNACCENTED_PATTERN.matcher(Normalizer.normalize(object.asString(), Normalizer.Form.NFKD)).replaceAll(""), true);
        });

        // <--[tag]
        // @attribute <ElementTag.format[<format_script>]>
        // @returns ElementTag
        // @group text manipulation
        // @description
        // Returns the text re-formatted according to a <@link language Format Script Containers>.
        // -->
        ElementTag.tagProcessor.registerTag(ElementTag.class, ScriptTag.class, "format", (attribute, object, format) -> {
            if (!(format.getContainer() instanceof FormatScriptContainer formatScript) || formatScript.getFormatTag() == null) {
                attribute.echoError("Script '" + format + "' is not a format script.");
                return null;
            }
            return new ElementTag(formatScript.getFormattedText(object.asString(), attribute.context));
        });
    }

    public static ObjectTagProcessor<ElementTag> tagProcessor = new ObjectTagProcessor<>();

    @Override
    public ObjectTag getObjectAttribute(Attribute attribute) {
        return tagProcessor.getObjectAttribute(this, attribute);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof ElementTag)) {
            return false;
        }
        ElementTag other = (ElementTag) o;
        return text().equals(other.text());
    }

    @Override
    public int hashCode() {
        return text().hashCode();
    }

    public static class FailedObjectTag implements ObjectTag {
        @Override
        public String getPrefix() {
            return null;
        }
        @Override
        public boolean isUnique() {
            return false;
        }
        @Override
        public String identify() {
            return null;
        }
        @Override
        public String identifySimple() {
            return null;
        }
        @Override
        public ObjectTag setPrefix(String prefix) {
            return null;
        }
        @Override
        public ObjectTag getObjectAttribute(Attribute attribute) {
            if (CoreConfiguration.debugVerbose) {
                Debug.log("Element - Unfilled! Null!");
            }
            return null;
        }
    }

    @Override
    public ObjectTag getNextObjectTypeDown() {
        return new FailedObjectTag();
    }

    @Override
    public boolean advancedMatches(String matcher, TagContext context) {
        return switch (CoreUtilities.toLowerCase(matcher)) {
            case "integer" -> isInt();
            case "decimal" -> isDouble();
            case "boolean" -> isBoolean();
            default -> ScriptEvent.runGenericCheck(matcher, text());
        };
    }

    public static final Pattern UNACCENTED_PATTERN = Pattern.compile("[\\u0300-\\u036f]");
}
