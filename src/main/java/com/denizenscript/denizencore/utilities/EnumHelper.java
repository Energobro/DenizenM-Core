package com.denizenscript.denizencore.utilities;

import com.denizenscript.denizencore.utilities.debugging.Debug;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;

public class EnumHelper<T> {

    public static HashMap<Class<?>, EnumHelper<?>> helpers = new HashMap<>();

    private static final ConcurrentHashMap<Class<?>, EnumHelper<?>> lookup = new ConcurrentHashMap<>();

    public static <T> EnumHelper<T> get(Class<T> enumClass) {
        EnumHelper<?> helper = lookup.get(enumClass);
        if (helper == null) {
            synchronized (helpers) {
                helper = helpers.computeIfAbsent(enumClass, EnumHelper::new);
            }
            lookup.put(enumClass, helper);
        }
        return (EnumHelper<T>) helper;
    }

    public static String cleanKey(String name) {
        return CoreUtilities.toLowerCase(name).replace("_", "");
    }

    public Class<T> targetClass;

    public HashMap<String, T> valuesMapLower = new HashMap<>();

    public EnumHelper(Class<T> clazz) {
        targetClass = clazz;
        boolean publicClass = Modifier.isPublic(clazz.getModifiers());
        for (Field f : clazz.getDeclaredFields()) {
            int mods = f.getModifiers();
            if (!Modifier.isStatic(mods) || f.getType() != clazz) {
                continue;
            }
            try {
                if (!publicClass || !Modifier.isPublic(mods)) {
                    f.setAccessible(true);
                }
                valuesMapLower.put(cleanKey(f.getName()), (T) f.get(null));
            }
            catch (Throwable ex) {
                Debug.echoError(ex);
            }
        }
    }
}
