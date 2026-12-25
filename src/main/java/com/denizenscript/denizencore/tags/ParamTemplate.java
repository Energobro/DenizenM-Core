package com.denizenscript.denizencore.tags;

import com.denizenscript.denizencore.objects.ObjectFetcher;
import com.denizenscript.denizencore.objects.core.ElementTag;
import com.denizenscript.denizencore.objects.core.ListTag;
import com.denizenscript.denizencore.objects.core.MapTag;
import com.denizenscript.denizencore.utilities.CoreUtilities;
import com.denizenscript.denizencore.utilities.text.StringHolder;

import java.util.ArrayList;
import java.util.List;

class ParamTemplate {

    private static final ParamTemplate UNUSABLE = new ParamTemplate();

    private boolean isList;

    private boolean hasSlash;

    private StringHolder[] keys;

    private String[] rawKeys;

    private String[] fixedTexts;

    private ElementTag[] fixedValues;

    private Object[][] parts;

    private ParamTemplate() {
    }

    public boolean isUsable(boolean asList) {
        return parts != null && isList == asList;
    }

    private static boolean isSplittable(ParseableTag param) {
        if (param.rawObject != null || param.singleTag != null || param.pieces == null || param.pieces.size() < 2) {
            return false;
        }
        for (TagManager.ParseableTagPiece piece : param.pieces) {
            if (piece.isError || !piece.isTag && (CoreUtilities.contains(piece.content, '[') || CoreUtilities.contains(piece.content, ']'))) {
                return false;
            }
        }
        return true;
    }

    private static List<List<Object>> splitPieces(ParseableTag param, char separator) {
        List<List<Object>> result = new ArrayList<>();
        List<Object> current = new ArrayList<>(2);
        result.add(current);
        for (TagManager.ParseableTagPiece piece : param.pieces) {
            if (piece.isTag) {
                current.add(piece);
                continue;
            }
            List<String> texts = CoreUtilities.split(piece.content, separator);
            for (int i = 0; i < texts.size(); i++) {
                if (i > 0) {
                    current = new ArrayList<>(2);
                    result.add(current);
                }
                if (!texts.get(i).isEmpty()) {
                    current.add(texts.get(i));
                }
            }
        }
        return result;
    }

    private void fillParts(List<List<Object>> values) {
        int size = values.size();
        fixedTexts = new String[size];
        fixedValues = new ElementTag[size];
        parts = new Object[size][];
        for (int i = 0; i < size; i++) {
            List<Object> value = values.get(i);
            if (value.isEmpty() || value.size() == 1 && value.get(0) instanceof String) {
                fixedTexts[i] = value.isEmpty() ? "" : (String) value.get(0);
            }
            else {
                parts[i] = value.toArray();
            }
        }
    }

    public static ParamTemplate ofMap(ParseableTag param) {
        if (!isSplittable(param)) {
            return UNUSABLE;
        }
        List<List<Object>> entries = splitPieces(param, ';');
        ParamTemplate result = new ParamTemplate();
        result.keys = new StringHolder[entries.size()];
        result.rawKeys = new String[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            List<Object> entry = entries.get(i);
            if (entry.isEmpty() || !(entry.get(0) instanceof String text) || text.indexOf('=') == -1) {
                return UNUSABLE;
            }
            int equals = text.indexOf('=');
            result.rawKeys[i] = text.substring(0, equals);
            result.keys[i] = new StringHolder(ObjectFetcher.unescapeProperty(result.rawKeys[i]));
            if (equals + 1 == text.length()) {
                entry.remove(0);
            }
            else {
                entry.set(0, text.substring(equals + 1));
            }
            for (Object part : entry) {
                if (part instanceof String literal && (literal.indexOf('@') != -1 || literal.indexOf('|') != -1)) {
                    return UNUSABLE;
                }
                result.hasSlash = result.hasSlash || part instanceof String literal && literal.indexOf('/') != -1;
            }
            result.hasSlash = result.hasSlash || result.rawKeys[i].indexOf('/') != -1;
            if (result.rawKeys[i].indexOf('|') != -1) {
                return UNUSABLE;
            }
        }
        if (result.rawKeys[0].startsWith("map@")) {
            return UNUSABLE;
        }
        result.fillParts(entries);
        for (int i = 0; i < result.fixedTexts.length; i++) {
            if (result.fixedTexts[i] != null) {
                result.fixedValues[i] = new ElementTag(ObjectFetcher.unescapeProperty(result.fixedTexts[i]));
            }
        }
        return result;
    }

    public static ParamTemplate ofList(ParseableTag param) {
        if (!isSplittable(param)) {
            return UNUSABLE;
        }
        List<List<Object>> entries = splitPieces(param, '|');
        if (entries.size() < 2 || entries.get(entries.size() - 1).isEmpty()) {
            return UNUSABLE;
        }
        ParamTemplate result = new ParamTemplate();
        result.isList = true;
        result.fillParts(entries);
        if (result.fixedTexts[0] != null && result.fixedTexts[0].startsWith("li@")) {
            return UNUSABLE;
        }
        return result;
    }

    private static boolean isWhole(String text, char separator, boolean strayClosingAllowed) {
        int brackets = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '[') {
                brackets++;
            }
            else if (c == ']') {
                if (brackets > 0) {
                    brackets--;
                }
                else if (!strayClosingAllowed) {
                    return false;
                }
            }
            else if (c == separator && brackets == 0) {
                return false;
            }
        }
        return brackets == 0;
    }

    private String[] readTexts(TagContext context) {
        String[] texts = new String[parts.length];
        for (int i = 0; i < texts.length; i++) {
            Object[] entry = parts[i];
            if (entry == null) {
                texts[i] = fixedTexts[i];
            }
            else if (entry.length == 1) {
                texts[i] = textOf(entry[0], context);
            }
            else {
                StringBuilder joined = new StringBuilder();
                for (Object part : entry) {
                    joined.append(textOf(part, context));
                }
                texts[i] = joined.toString();
            }
        }
        return texts;
    }

    private String join(String[] texts) {
        if (isList) {
            return String.join("|", texts);
        }
        StringBuilder joined = new StringBuilder();
        for (int i = 0; i < texts.length; i++) {
            joined.append(i > 0 ? ";" : "").append(rawKeys[i]).append('=').append(texts[i]);
        }
        return joined.toString();
    }

    record Filled(int index, ParamTemplate template, String[] texts, Filled prior) {

        public static String[] textsAt(Filled filled, int index, ParamTemplate template) {
            for (; filled != null; filled = filled.prior) {
                if (filled.index == index) {
                    return filled.template == template ? filled.texts : null;
                }
            }
            return null;
        }

        public static String textAt(Filled filled, int index) {
            for (; filled != null; filled = filled.prior) {
                if (filled.index == index) {
                    return filled.template.join(filled.texts);
                }
            }
            return null;
        }
    }

    private static String textOf(Object part, TagContext context) {
        return part instanceof TagManager.ParseableTagPiece piece ? TagManager.readSingleTagObject(piece, context).toString() : (String) part;
    }

    public MapTag fillMap(Attribute attribute, boolean asOptions) {
        TagContext context = attribute.context;
        String[] texts = attribute.filledTexts(this);
        if (texts == null) {
            texts = readTexts(context);
            attribute.rememberFilled(this, texts);
        }
        boolean whole = true, slash = hasSlash;
        for (int i = 0; i < texts.length; i++) {
            if (parts[i] != null) {
                whole = whole && isWhole(texts[i], ';', false);
                slash = slash || CoreUtilities.contains(texts[i], '/');
            }
        }
        if (!whole || slash && texts[texts.length - 1].endsWith("|")) {
            String joined = join(texts);
            MapTag parsed = MapTag.valueOf(joined, context);
            if (parsed == null && asOptions) {
                attribute.echoError("Invalid input to tag - expected a Map of options, but got a non-map value '" + joined + "'");
                return new MapTag();
            }
            return parsed;
        }
        MapTag result = new MapTag(texts.length);
        for (int i = 0; i < texts.length; i++) {
            if (parts[i] != null) {
                result.putObject(keys[i], ObjectFetcher.pickObjectFor(ObjectFetcher.unescapeProperty(texts[i]), context));
            }
            else {
                result.putObject(keys[i], asOptions ? fixedValues[i] : new ElementTag(fixedValues[i].asString()));
            }
        }
        return result;
    }

    public ListTag fillList(Attribute attribute) {
        TagContext context = attribute.context;
        String[] texts = attribute.filledTexts(this);
        if (texts == null) {
            texts = readTexts(context);
            attribute.rememberFilled(this, texts);
        }
        boolean whole = !texts[0].startsWith("li@") && !texts[texts.length - 1].isEmpty();
        for (int i = 0; whole && i < texts.length; i++) {
            whole = parts[i] == null || isWhole(texts[i], '|', true);
        }
        if (!whole) {
            return ListTag.valueOf(join(texts), context);
        }
        ListTag result = new ListTag(texts.length);
        result.wasLegacy = true;
        for (String text : texts) {
            result.addObject(ObjectFetcher.pickObjectFor(text, context));
        }
        return result;
    }
}
