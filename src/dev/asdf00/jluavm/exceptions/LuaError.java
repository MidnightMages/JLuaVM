package dev.asdf00.jluavm.exceptions;

import dev.asdf00.jluavm.runtime.types.LuaMetaObject.MetaKey;

import java.util.Locale;

import static dev.asdf00.jluavm.utils.LuaObjectHelpers.typeOf;

public class LuaError extends RuntimeException {
    private final Object errorValue;

    public LuaError(Object errorValue) {
        super(errorValue.toString());
        this.errorValue = errorValue;
    }

    public static LuaError binaryOpType(String pos, MetaKey op, Object left, Object right) {
        return new LuaError("lua: %s: attempt to %s a '%s' with a '%s'".formatted(pos, op.name().toLowerCase(Locale.ROOT), typeOf(left), typeOf(right)));
    }

    public static LuaError unaryOpType(String pos, MetaKey op, Object arg) {
        return new LuaError("lua: %s: attempt to %s a '%s'".formatted(pos, op.name().toLowerCase(Locale.ROOT), typeOf(arg)));
    }
}
