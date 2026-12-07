package dev.asdf00.jluavm.internals;

import dev.asdf00.jluavm.exceptions.LuaError;
import dev.asdf00.jluavm.internals.bc.BytecodeGenerator.BytecodeOperations;
import dev.asdf00.jluavm.parsing.ir.IRElement;
import dev.asdf00.jluavm.runtime.types.LuaNil;
import dev.asdf00.jluavm.runtime.types.LuaObject;

public class BytecodeInterpreter {

    public static Object runFunc(Object[] constants, byte[] bc, int bcIdx, int maxStackSize, int maxLocalCnt, Object[] args) {
        Object[] locals = new Object[maxLocalCnt];
        Object[] stack = new Object[maxStackSize];

        // Points to the topmost element; -1 means the stack is empty; We likely should only ever use sp-- and ++sp.
        int sp = -1;

        while (true) {
            switch (bc[bcIdx] & 0xFF) {
                case BytecodeOperations.ADD -> {
                    // example Add
                    handleAdd(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.STACK_POP -> {
                    sp--;
                    bcIdx++;
                }
                case BytecodeOperations.BRANCH_IF_TRUTHY_PEEK -> {
                    if (bi_isTruthy(stack[sp])) {
                        bcIdx = getBcVarInt(bc, bcIdx);
                    }
                }
                case BytecodeOperations.BRANCH_IF_FALSY_PEEK -> {
                    if (!bi_isTruthy(stack[sp])) {
                        bcIdx = getBcVarInt(bc, bcIdx);
                    }
                }
                case BytecodeOperations.LUA_NOT -> {
                    stack[sp] = bi_isTruthy(stack[sp]) ? LuaObject.FALSE : LuaObject.TRUE;
                    bcIdx++;
                }
                case BytecodeOperations.LOAD_CONSTANT -> {
                    bcIdx++;
                    var constIdx = getBcVarInt(bc, bcIdx);
                    bcIdx += getBcVarIntLength(bc, bcIdx);

                    stack[++sp] = ((IRElement.ConstantNode) constants[constIdx]).data;
                }
                case BytecodeOperations.ERROR_NODE -> {
                    bcIdx++;
                    var constIdx = getBcVarInt(bc, bcIdx);
                    bcIdx += getBcVarIntLength(bc, bcIdx);

                    throw new LuaError((IRElement.ErrorNode) constants[constIdx]);
                }
                case BytecodeOperations.LOAD_LOCAL_ONTO_STACK -> {
                    bcIdx++;
                    var constIdx = getBcVarInt(bc, bcIdx);
                    bcIdx += getBcVarIntLength(bc, bcIdx);

                    stack[++sp] = ((IRElement.LocalAccessNode) constants[constIdx]).local.getVariable(); // TODO get the actual value as this is likely wrong
                }
                case BytecodeOperations.LOAD_ENV_VAR_ONTO_STACK -> {
//                    stack[++sp] = ((IRElement.EnvAccessNode) constants[bcIdx++]).getVariable(); // TODO implement properly
                    throw new IllegalStateException("not implemented");
                }
                case BytecodeOperations.STORE_LOCAL_FROM_STACK -> {
                    //((IRElement.AssignmentNode) constants[bcIdx++]).something = stack[sp--]; // TODO implement properly
                    throw new IllegalStateException("not implemented");
                }
                case BytecodeOperations.STACK_DUP -> stack[++sp] = stack[sp];
//                case 1 -> {
//                    // example Call
//                    // argument count is encoded in the upper bytecode byte
//                    int argCnt = (bc[bcIdx] >>> 8) & 0xFF; // todo allow for more than 255 args
//                    Object[] innerArgs = new Object[argCnt];
//                    for (int i = argCnt - 1; i >= 0; i--) {
//                        innerArgs[i] = stack[sp--];
//                    }
//                    Object func = stack[sp--];
//                    // todo adjust innerArgs for func
//                    // Object result = runFunc(func.constants, func.bytecode, 0, func.maxStackSize, func.maxLocalCnt, innerArgs)
//                    Object result = null;
//                    stack[++sp] = result;
//                    bcIdx++;
//                }
//                case 3 -> {
//                    // example jump
//                    int target = (Integer) constants[bcIdx];
//                    bcIdx = target;
//                }
                // ...
            }
        }
    }

    private static int getBcVarInt(byte[] bc, int bcIdx) { // TODO support 2-4 byte cases
        var rv = (bc[bcIdx] & 0xFF);
        if (rv > 252)
            throw new IllegalStateException("not implemented");
        return rv;
    }

    private static int getBcVarIntLength(byte[] bc, int bcIdx) { // TODO support 2-4 byte cases
        var rv = (bc[bcIdx] & 0xFF);
        if (rv > 252)
            throw new IllegalStateException("not implemented");
        return 1;
    }

    private static void handleAdd(Object[] stack, int sp) {
        // example Add
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = al + bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = al + bd;
            } else {
                // meta right
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = ad + bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = ad + bd;
            } else {
                // meta right
            }
        } else {
            // meta left or meta right
        }
    }

    private static boolean bi_isTruthy(Object o) {
        return o != LuaNil.NIL && o != Boolean.FALSE;
    }
}
