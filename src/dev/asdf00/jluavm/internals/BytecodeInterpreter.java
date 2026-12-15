package dev.asdf00.jluavm.internals;

import dev.asdf00.jluavm.exceptions.LuaError;
import dev.asdf00.jluavm.internals.bc.BytecodeGenerator.BytecodeOperations;
import dev.asdf00.jluavm.parsing.ir.IRElement;
import dev.asdf00.jluavm.runtime.types.LuaMetaObject.MetaKey;

import static dev.asdf00.jluavm.utils.LuaObjectHelpers.hasMeta;
import static dev.asdf00.jluavm.utils.LuaObjectHelpers.isTruthy;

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
                case BytecodeOperations.STACK_SWAP_TOP -> {
                    var oldTop = stack[sp];
                    stack[sp] = stack[sp - 1];
                    stack[sp - 1] = oldTop;
                    bcIdx++;
                }
                case BytecodeOperations.STACK_SHUFFLE_DOWN -> {
                    int distance = getBcInt16(bc, bcIdx + 1);
                    assert distance > 0; // 0 doesnt make any sense problably as it would be a NOP
                    //noinspection ConstantValue
                    if (distance > 0) {
                        var topElement = stack[sp];
                        for (int i = 0; i < distance; i++) {
                            stack[sp - i] = stack[sp - i - 1];
                        }
                        stack[sp - distance] = topElement;
                    }
                    bcIdx += 3;
                }
                case BytecodeOperations.BRANCH_IF_TRUTHY_PEEK -> {
                    if (isTruthy(stack[sp])) {
                        bcIdx = getBcInt16(bc, bcIdx);
                    }
                }
                case BytecodeOperations.BRANCH_IF_FALSY_PEEK -> {
                    if (!isTruthy(stack[sp])) {
                        bcIdx = getBcInt16(bc, bcIdx);
                    }
                }
                case BytecodeOperations.LUA_NOT -> {
                    stack[sp] = !isTruthy(stack[sp]);
                    bcIdx++;
                }
                case BytecodeOperations.LOAD_CONSTANT -> {
                    var constIdx = getBcInt16(bc, bcIdx + 1);
                    bcIdx += 3;

                    stack[++sp] = ((IRElement.ConstantNode) constants[constIdx]).data;
                }
                case BytecodeOperations.RAISE_ERROR -> {
                    var constIdx = getBcInt16(bc, bcIdx + 1);
                    //noinspection ReassignedVariable
                    bcIdx += 3;

                    // TODO: put this string at constants[constIdx]: "Lua error '%s' thrown at position %s".formatted(errorNode.msg.toString(), errorNode.pos)
                    throw new LuaError(constants[constIdx]);
                }
                case BytecodeOperations.LOAD_LOCAL -> {
                    var constIdx = getBcInt16(bc, bcIdx + 1);
                    bcIdx += 3;
                    stack[++sp] = ((IRElement.LocalAccessNode) constants[constIdx]).local.getVariable(); // TODO get the actual value as this is likely wrong
                }
                case BytecodeOperations.STORE_LOCAL -> {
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

    private static short getBcInt16(byte[] bc, int bcIdx) {
        // little endian --> lowest byte first
        return (short) ((bc[bcIdx] & 0xFF) | ((bc[bcIdx + 1] & 0xFF) << 8));
    }

    private static void handleAdd(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = al + bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = al + bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.ADD, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.ADD, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.ADD, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = ad + bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = ad + bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.ADD, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.ADD, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.ADD, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.ADD, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.ADD, a, a, b);
            } else if (hasMeta(MetaKey.ADD, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.ADD, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.ADD, a, b);
            }
        }
    }

    /**
     * This method must only be called if metaObj is confirmed to have {@code key}.
     *
     * @return result of the meta call adjusted to 1.
     */
    private static Object attemptMetaCall(MetaKey key, Object metaObj, Object... args) {
        // todo call with meta and adjust returns to 1
        throw new UnsupportedOperationException("not implemented");
    }

    private static String resolveSourcePos(int bcIdx) {
        // todo: track back to source pos
        return "unknown.pos";
    }
}
