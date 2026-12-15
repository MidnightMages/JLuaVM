package dev.asdf00.jluavm.utils;

import dev.asdf00.jluavm.runtime.types.LuaFunction;
import dev.asdf00.jluavm.runtime.types.LuaMetaObject;
import dev.asdf00.jluavm.runtime.types.LuaMetaObject.MetaKey;
import dev.asdf00.jluavm.runtime.types.LuaNil;
import dev.asdf00.jluavm.runtime.types.LuaTable;

import java.util.EnumMap;

public class LuaObjectHelpers {

    public static boolean isTruthy(Object elem) {
        return elem != LuaNil.NIL && elem != Boolean.FALSE;
    }

    public static String typeOf(Object elem) {
        if (elem == LuaNil.NIL) {
            return "nil";
        } else if (elem == Boolean.TRUE || elem == Boolean.FALSE) {
            return "boolean";
        } else if (elem instanceof Long || elem instanceof Double) {
            return "number";
        } else if (elem instanceof String) {
            return "string";
        } else if (elem instanceof LuaTable) {
            return "table";
        } else if (elem instanceof LuaFunction) {
            return "function";
        } else {
            // TODO: thread, __multivalue__, __box__, userdata#<classname>
            return "__unknown_type_%s__".formatted(elem.getClass().getName());
        }
    }

    private static final EnumMap<MetaKey, LuaFunction> STRING_METAS = new EnumMap<>(MetaKey.class);

    public static boolean hasMeta(MetaKey key, Object elem) {
        return elem instanceof LuaMetaObject meta && meta.hasMeta(key) ||
                elem instanceof String && STRING_METAS.containsKey(key);
    }

    public static Object resolveMeta(MetaKey key, Object elem) {
        assert hasMeta(key, elem);
        return elem instanceof LuaMetaObject meta
                ? meta.resolveMeta(key)
                : STRING_METAS.get(key);
    }

    {
        // TODO add string meta functions
        STRING_METAS.put(MetaKey.ADD, null);
    }
}
