package dev.asdf00.jluavm.internals;

import dev.asdf00.jluavm.exceptions.InternalLuaRuntimeError;
import dev.asdf00.jluavm.exceptions.LuaJavaError;
import dev.asdf00.jluavm.runtime.types.LuaFunctionOLD;
import dev.asdf00.jluavm.runtime.types.LuaObject;
import dev.asdf00.jluavm.runtime.utils.LFunc;
import dev.asdf00.jluavm.utils.ByteArrayBuilder;
import dev.asdf00.jluavm.utils.ByteArrayReader;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class InternalCallFrame extends AbstractCallStackFrame {
    private final FunctionCallFrame parentFuncFrame;
    private final LFunc callable;
    private final String funcName;
    public LuaObject[] arguments;

    private InternalCallFrame(DataContainer container, FunctionCallFrame parentFuncFrame, LFunc callable, String funcName, LuaObject[] arguments) {
        super(container);
        this.parentFuncFrame = parentFuncFrame;
        this.callable = callable;
        this.funcName = funcName;
        this.arguments = arguments;
    }

    public InternalCallFrame(FunctionCallFrame parentFuncFrame, int startLocals, LFunc callable, String funcName, LuaObject[] arguments) {
        super(startLocals);
        this.parentFuncFrame = parentFuncFrame;
        this.callable = callable;
        this.funcName = funcName;
        this.arguments = arguments;
    }

    @Override
    public void execute(LuaVM_RT vm) {
        try {
        callable.invoke(vm, parentFuncFrame.locals, arguments, resume, expressionStack, rvals);
        } catch (LuaJavaError e) {
            emitAsVmLuaError(vm, e);
        }
        rvals = null;
        arguments = null;
    }

    @Override
    public void reset() {
        init();
    }

    byte[] serialize(List<byte[]> serialData, Map<LuaObject, Integer> mappedObjs, Object additionalData) {
        var bb = new ByteArrayBuilder();
        serialize(serialData, mappedObjs, bb, additionalData);
        if (arguments == null) {
            bb.append(-1);
        } else {
            bb.append(arguments.length);
            for (var lo : arguments) {
                bb.append(lo.serialize(serialData, mappedObjs, additionalData));
            }
        }
        bb.appendAll(funcName.getBytes(StandardCharsets.UTF_8));
        return bb.toArray();
    }

    static InternalCallFrame deserialize(FunctionCallFrame parentFuncFrame, LuaFunctionOLD parentFuncObj, LuaObject[] objs, ByteArrayReader rdr) {
        DataContainer container = abstractDeserialize(objs, rdr);
        int argLen = rdr.readInt();
        LuaObject[] arguments = argLen == -1 ? null : new LuaObject[argLen];
        for (int i = 0; i < argLen; i++) {
            arguments[i] = objs[rdr.readInt()];
        }
        String funcName = new String(rdr.readArray(rdr.remaining()), StandardCharsets.UTF_8);

        LFunc callable = LuaFunctionOLD.staticLFuncs.get(funcName);
        if (callable == null) {
            // recover internal scopes using reflection
            Class<? extends LuaFunctionOLD> clazz = parentFuncObj.getClass();
            try {
                var m = Objects.requireNonNull(clazz.getMethod(funcName, LuaVM_RT.class, LuaObject[].class, LuaObject[].class, int.class, LuaObject[].class, LuaObject[].class));
                callable = (vm, stackFrame, args, resume, expressionStack, returned) -> {
                    try {
                        m.invoke(parentFuncObj, vm, stackFrame, args, resume, expressionStack, returned);
                    } catch (ReflectiveOperationException e) {
                        throw new InternalLuaRuntimeError("reflection error while executing deserialized internal scope");
                    }
                };

            } catch (NoSuchMethodException e) {
                throw new IllegalStateException(e);
            }
        }

        return new InternalCallFrame(container, parentFuncFrame, callable, funcName, arguments);
    }
}
