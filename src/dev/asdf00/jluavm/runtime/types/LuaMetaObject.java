package dev.asdf00.jluavm.runtime.types;

import java.util.Locale;

/**
 * This is an object that can have meta functionality, i.e. a table or a userdata object.
 */
public interface LuaMetaObject {
    boolean hasMeta(MetaKey key);

    Object resolveMeta(MetaKey key);

    enum MetaKey {
        ADD,
        SUB,
        MUL,
        DIV,
        MOD,
        POW,
        UNM,
        IDIV,
        BAND,
        BOR,
        BXOR,
        BNOT,
        SHL,
        SHR,
        CONCAT,
        LEN,
        EQ,
        LT,
        LE,
        INDEX,
        NEWINDEX,
        CALL,
        METATABLE,
        MODE,
        CLOSE,
        GC,
        TOSTRING,
        NAME,
        PAIRS,
        IPAIRS;

        public String metaName() {
            return "__" + name().toLowerCase(Locale.ROOT);
        }

        public static MetaKey ofKey(String key) {
            if (key == null || !key.startsWith("__")) {
                throw new IllegalArgumentException("the key '%s' is not a valid meta key".formatted(key));
            }
            return MetaKey.valueOf(key.substring(2));
        }
    }
}
