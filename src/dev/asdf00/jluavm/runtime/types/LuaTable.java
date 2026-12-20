package dev.asdf00.jluavm.runtime.types;

public class LuaTable implements LuaMetaObject {
    @Override
    public boolean hasMeta(MetaKey key) {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    public Object resolveMeta(MetaKey key) {
        throw new UnsupportedOperationException("not implemented");
    }

    // used for #tableObject, i.e. the lua length operator
    public long length() {
        throw new UnsupportedOperationException("not implemented");
    }
}
