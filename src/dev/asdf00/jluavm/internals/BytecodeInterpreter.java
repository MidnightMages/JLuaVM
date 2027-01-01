package dev.asdf00.jluavm.internals;

import dev.asdf00.jluavm.exceptions.InternalLuaRuntimeError;
import dev.asdf00.jluavm.exceptions.LuaError;
import dev.asdf00.jluavm.internals.bc.BytecodeGenerator;
import dev.asdf00.jluavm.internals.bc.BytecodeGenerator.BytecodeOperations;
import dev.asdf00.jluavm.parsing.ir.IRElement;
import dev.asdf00.jluavm.runtime.types.LuaMetaObject.MetaKey;
import dev.asdf00.jluavm.runtime.types.LuaTable;

import java.util.ArrayList;
import java.util.Map;

import static dev.asdf00.jluavm.utils.LuaObjectHelpers.hasMeta;
import static dev.asdf00.jluavm.utils.LuaObjectHelpers.isTruthy;

public class BytecodeInterpreter {

    public static Object runFunc(Object[] constants, byte[] bc, int bcIdx, int maxStackSize, int maxLocalCnt, Object[] args) {
        Object[] locals = new Object[maxLocalCnt];
        Object[] stack = new Object[maxStackSize];

        // Points to the topmost element; -1 means the stack is empty; We likely should only ever use sp-- and ++sp.
        int sp = -1;

        while (true) {
            var bytecode = bc[bcIdx];
            switch (bytecode) {
                case BytecodeOperations.ADD -> {
                    handleAdd(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.SUB -> {
                    handleSub(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.MULT -> {
                    handleMul(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.DIV -> {
                    handleDiv(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.IDIV -> {
                    handleIDiv(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.MOD -> {
                    handleMod(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.EXPONENT -> {
                    handleExponent(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.SHL -> {
                    handleShl(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.SHR -> {
                    handleShr(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.BOR -> {
                    handleBor(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.BXOR -> {
                    handleBxor(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.BAND -> {
                    handleBand(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.DDOT -> {
                    handleDdot(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.LT -> {
                    handleLt(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.LE -> {
                    handleLe(stack, sp);
                    // total stack change
                    sp -= 1;
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.EQ -> {
                    handleEq(stack, sp);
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
                case BytecodeOperations.BRANCH_IF_FALSY -> {
                    if (!isTruthy(stack[sp--])) {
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
                case BytecodeOperations.LOAD_NULL -> {
                    bcIdx += 1;
                    stack[++sp] = null;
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
                    stack[++sp] = locals[constIdx];
                }
                case BytecodeOperations.STORE_LOCAL -> {
                    var constIdx = getBcInt16(bc, bcIdx + 1);
                    bcIdx += 3;
                    locals[constIdx] = stack[sp--];
                }
                case BytecodeOperations.STACK_DUP -> {
                    stack[++sp] = stack[sp];
                    bcIdx++;
                }
                case BytecodeOperations.LUA_LEN -> {
                    handleLen(stack, sp);
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.UNARY_SUB -> {
                    handleUnm(stack, sp);
                    // total movement
                    bcIdx++;

                }
                case BytecodeOperations.UNARY_BIT_NEG -> {
                    handleBnot(stack, sp);
                    // total movement
                    bcIdx++;
                }
                case BytecodeOperations.STACK_CLEAR -> {
                    sp = -1;
                    bcIdx++;
                }
                case BytecodeOperations.ADJUST_TO_ONE -> {
                    throw new IllegalStateException("not implemented");

                }
                case BytecodeOperations.ADJUST_TO_VAR -> {
                    throw new IllegalStateException("not implemented");

                }
                case BytecodeOperations.CALL_FUNC -> {
                    throw new IllegalStateException("not implemented");

                }
                case BytecodeOperations.INDEXED_GET -> {
                    throw new IllegalStateException("not implemented");

                }
                case BytecodeOperations.INDEXED_SET -> {
                    throw new IllegalStateException("not implemented");

                }
                case BytecodeOperations.RETURN -> {
                    throw new IllegalStateException("not implemented");

                }
                case BytecodeOperations.NEW_TABLE -> {
                    throw new IllegalStateException("not implemented");

                }
                case BytecodeOperations.WRAP_INTO_MULTIVAL -> {
                    var itemCount = getBcInt16(bc, bcIdx + 1);
                    bcIdx += 3;

                    assert itemCount > 1; // itemCount==0 would break some of the code below, so would need a special case. 1 shouuld be fine
                    // top item size: null -> 0; obj[] -> size of that; otherwise 1
                    var topElement = stack[sp];
                    var topItemSize = topElement == null ? 0 : (topElement instanceof Object[] arr ? arr.length : 1);
                    var resultingArray = new Object[itemCount - 1 + topItemSize];
                    int writtenCount = 0;

                    for (int i = sp - itemCount - 1; i < sp; i++) {
                        resultingArray[writtenCount++] = stack[i];
                    }

                    if (topElement instanceof Object[] arr) {
                        //noinspection ForLoopReplaceableByForEach
                        for (int j = 0; j < arr.length; j++) {
                            resultingArray[writtenCount++] = arr[j];
                        }
                    } else if (topElement != null) {
                        resultingArray[writtenCount++] = topElement;
                    }

                    assert writtenCount == resultingArray.length; // we should write all spots otherwise something went wrong
                    sp -= itemCount;
                    stack[++sp] = resultingArray;
                }
                case BytecodeOperations.JUMP_REL -> {
                    var jumpOffset = getBcInt16(bc, bcIdx + 1);
                    bcIdx += jumpOffset; // +3 would be a nop, +0 is an endless loop
                }
                case BytecodeOperations.FOR_STEP -> {
                    handleForStep(stack, sp);
                    sp = sp - 3 + 2; // pop 3 vals, push 2
                    bcIdx++;
                }
                case BytecodeOperations.FOR_SETUP -> {
                    var ctrlIdx = getBcInt16(bc, bcIdx + 1);
                    var stepIdx = getBcInt16(bc, bcIdx + 3);
                    var ctrl = locals[ctrlIdx];
                    var step = locals[stepIdx];
                    if (ctrl instanceof Long lctrl && step instanceof Double) {
                        locals[ctrlIdx] = lctrl.doubleValue();
                    } else if (ctrl instanceof Double && step instanceof Long lstep) {
                        locals[stepIdx] = lstep.doubleValue();
                    }
                }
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
                default -> throw new InternalLuaRuntimeError("unknown bytecode: %s".formatted(bytecode));
            }
        }
    }

    private static short getBcInt16(byte[] bc, int bcIdx) {
        // little endian --> lowest byte first
        return (short) ((bc[bcIdx] & 0xFF) | ((bc[bcIdx + 1] & 0xFF) << 8));
    }

    // =====================================================================
    // ==================== BEGIN DUPLICATED BINARY OPS ====================
    // =====================================================================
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

    private static void handleSub(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = al - bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = al - bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.SUB, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.SUB, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.SUB, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = ad - bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = ad - bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.SUB, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.SUB, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.SUB, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.SUB, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.SUB, a, a, b);
            } else if (hasMeta(MetaKey.SUB, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.SUB, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.SUB, a, b);
            }
        }
    }

    private static void handleLt(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = al < bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = al < bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.LT, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.LT, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.LT, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = ad < bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = ad < bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.LT, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.LT, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.LT, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.LT, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.LT, a, a, b);
            } else if (hasMeta(MetaKey.LT, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.LT, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.LT, a, b);
            }
        }
    }

    private static void handleLe(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = al <= bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = al <= bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.LE, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.LE, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.LE, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = ad <= bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = ad <= bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.LE, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.LE, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.LE, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.LE, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.LE, a, a, b);
            } else if (hasMeta(MetaKey.LE, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.LE, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.LE, a, b);
            }
        }
    }

    private static void handleEq(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];

        if (a == b) {
            stack[++sp] = true;
            return;
        }

        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = (al.longValue() == bl.longValue());
            } else if (b instanceof Double bd) {
                //noinspection UnnecessaryUnboxing
                stack[++sp] = (al.doubleValue() == bd.doubleValue());
            } else {
                // meta right
                if (hasMeta(MetaKey.EQ, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.EQ, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.EQ, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                //noinspection UnnecessaryUnboxing
                stack[++sp] = (ad.doubleValue() == bl.doubleValue());
            } else if (b instanceof Double bd) {
                stack[++sp] = (ad.doubleValue() == bd.doubleValue());
            } else {
                // meta right
                if (hasMeta(MetaKey.EQ, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.EQ, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.EQ, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.EQ, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.EQ, a, a, b);
            } else if (hasMeta(MetaKey.EQ, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.EQ, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.EQ, a, b);
            }
        }
    }

    private static void handleMul(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = al * bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = al * bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.MUL, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.MUL, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.MUL, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = ad * bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = ad * bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.MUL, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.MUL, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.MUL, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.MUL, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.MUL, a, a, b);
            } else if (hasMeta(MetaKey.MUL, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.MUL, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.MUL, a, b);
            }
        }
    }

    private static void handleDiv(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = (double) al / (double) bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = (double) al / bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.DIV, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.DIV, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.DIV, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = ad / (double) bl;
            } else if (b instanceof Double bd) {
                stack[++sp] = ad / bd;
            } else {
                // meta right
                if (hasMeta(MetaKey.DIV, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.DIV, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.DIV, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.DIV, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.DIV, a, a, b);
            } else if (hasMeta(MetaKey.DIV, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.DIV, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.DIV, a, b);
            }
        }
    }

    private static void handleIDiv(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = Math.floorDiv(al, bl);
            } else if (b instanceof Double bd) {
                stack[++sp] = Math.floor((double) al / bd);
            } else {
                // meta right
                if (hasMeta(MetaKey.IDIV, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.IDIV, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.IDIV, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = Math.floor(ad / (double) bl);
            } else if (b instanceof Double bd) {
                stack[++sp] = Math.floor(ad / bd);
            } else {
                // meta right
                if (hasMeta(MetaKey.IDIV, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.IDIV, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.IDIV, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.IDIV, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.IDIV, a, a, b);
            } else if (hasMeta(MetaKey.IDIV, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.IDIV, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.IDIV, a, b);
            }
        }
    }

    private static void handleMod(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = Math.floorMod(al, bl);
            } else if (b instanceof Double bd) {
                double m = ((double) al) % bd;
                if (m > 0 ? al < 0 : (m < 0 && bd != m)) {
                    // Lua reference semantics: fmod, then move the result to the sign of the divisor
                    m += bd;
                }
                stack[++sp] = m;
            } else {
                // meta right
                if (hasMeta(MetaKey.MOD, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.MOD, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.MOD, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                double m = ad % ((double) bl);
                if (m > 0 ? ad < 0 : (m < 0 && bl != m)) {
                    // Lua reference semantics: fmod, then move the result to the sign of the divisor
                    m += bl;
                }
                stack[++sp] = m;
            } else if (b instanceof Double bd) {
                double m = ad % bd;
                if (m > 0 ? ad < 0 : (m < 0 && bd != m)) {
                    // Lua reference semantics: fmod, then move the result to the sign of the divisor
                    m += bd;
                }
                stack[++sp] = m;
            } else {
                // meta right
                if (hasMeta(MetaKey.MOD, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.MOD, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.MOD, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.MOD, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.MOD, a, a, b);
            } else if (hasMeta(MetaKey.MOD, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.MOD, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.MOD, a, b);
            }
        }
    }

    private static void handleExponent(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al) {
            if (b instanceof Long bl) {
                stack[++sp] = Math.pow(al, bl);
            } else if (b instanceof Double bd) {
                stack[++sp] = Math.pow(al, bd);
            } else {
                // meta right
                if (hasMeta(MetaKey.POW, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.POW, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.POW, a, b);
                }
            }
        } else if (a instanceof Double ad) {
            if (b instanceof Long bl) {
                stack[++sp] = Math.pow(ad, bl);
            } else if (b instanceof Double bd) {
                stack[++sp] = Math.pow(ad, bd);
            } else {
                // meta right
                if (hasMeta(MetaKey.POW, b)) {
                    stack[++sp] = attemptMetaCall(MetaKey.POW, b, a, b);
                } else {
                    throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.POW, a, b);
                }
            }
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.POW, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.POW, a, a, b);
            } else if (hasMeta(MetaKey.POW, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.POW, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.POW, a, b);
            }
        }
    }

    private static Long getIntegerRepresentationOrThrow(Double x) {
        if (x < Long.MIN_VALUE || x > Long.MAX_VALUE)
            throw new LuaError("number has no integer representation");

        var rv = x.longValue();
        if ((double) rv == (double) x)
            return rv;

        throw new LuaError("number has no integer representation");
    }

    private static void handleShl(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al && b instanceof Long bl) {
            stack[++sp] = al << bl;
        } else if ((a instanceof Double || a instanceof Long) && (b instanceof Double || b instanceof Long)) {
            long convertedA = (a instanceof Double ad) ? getIntegerRepresentationOrThrow(ad) : (long) a;
            long convertedB = (b instanceof Double bd) ? getIntegerRepresentationOrThrow(bd) : (long) b;
            stack[++sp] = convertedA << convertedB;
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.SHL, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.SHL, a, a, b);
            } else if (hasMeta(MetaKey.SHL, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.SHL, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.SHL, a, b);
            }
        }
    }

    private static void handleShr(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al && b instanceof Long bl) {
            stack[++sp] = al >>> bl;
        } else if ((a instanceof Double || a instanceof Long) && (b instanceof Double || b instanceof Long)) {
            long convertedA = (a instanceof Double ad) ? getIntegerRepresentationOrThrow(ad) : (long) a;
            long convertedB = (b instanceof Double bd) ? getIntegerRepresentationOrThrow(bd) : (long) b;
            stack[++sp] = convertedA >>> convertedB;
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.SHR, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.SHR, a, a, b);
            } else if (hasMeta(MetaKey.SHR, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.SHR, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.SHR, a, b);
            }
        }
    }

    private static void handleBor(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al && b instanceof Long bl) {
            stack[++sp] = al | bl;
        } else if ((a instanceof Double || a instanceof Long) && (b instanceof Double || b instanceof Long)) {
            long convertedA = (a instanceof Double ad) ? getIntegerRepresentationOrThrow(ad) : (long) a;
            long convertedB = (b instanceof Double bd) ? getIntegerRepresentationOrThrow(bd) : (long) b;
            stack[++sp] = convertedA | convertedB;
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.BOR, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.BOR, a, a, b);
            } else if (hasMeta(MetaKey.BOR, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.BOR, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.BOR, a, b);
            }
        }
    }

    private static void handleBxor(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al && b instanceof Long bl) {
            stack[++sp] = al ^ bl;
        } else if ((a instanceof Double || a instanceof Long) && (b instanceof Double || b instanceof Long)) {
            long convertedA = (a instanceof Double ad) ? getIntegerRepresentationOrThrow(ad) : (long) a;
            long convertedB = (b instanceof Double bd) ? getIntegerRepresentationOrThrow(bd) : (long) b;
            stack[++sp] = convertedA ^ convertedB;
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.BXOR, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.BXOR, a, a, b);
            } else if (hasMeta(MetaKey.BXOR, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.BXOR, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.BXOR, a, b);
            }
        }
    }

    private static void handleBand(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof Long al && b instanceof Long bl) {
            stack[++sp] = al & bl;
        } else if ((a instanceof Double || a instanceof Long) && (b instanceof Double || b instanceof Long)) {
            long convertedA = (a instanceof Double ad) ? getIntegerRepresentationOrThrow(ad) : (long) a;
            long convertedB = (b instanceof Double bd) ? getIntegerRepresentationOrThrow(bd) : (long) b;
            stack[++sp] = convertedA & convertedB;
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.BAND, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.BAND, a, a, b);
            } else if (hasMeta(MetaKey.BAND, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.BAND, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.BAND, a, b);
            }
        }
    }

    private static void handleDdot(Object[] stack, int sp) {
        Object a = stack[sp--], b = stack[sp--];
        if (a instanceof String as && b instanceof String bs) { // string..string
            stack[++sp] = as + bs;
        } else if (a instanceof Long al && b instanceof String bs) { // long..string
            stack[++sp] = al + bs;
        } else if (a instanceof Double ad && b instanceof String bs) { // double..string
            stack[++sp] = ad + bs;
        } else if (a instanceof String as && b instanceof Long bl) { // string..long
            stack[++sp] = as + bl;
        } else if (a instanceof String as && b instanceof Double bd) { // string..double
            stack[++sp] = as + bd;
        } else if (a instanceof Long al && b instanceof Long bl) { // long..long
            stack[++sp] = "%s%s".formatted(al, bl);
        } else if (a instanceof Long al && b instanceof Double bd) { // long..double
            stack[++sp] = "%s%s".formatted(al, bd);
        } else if (a instanceof Double ad && b instanceof Long bl) { // double..long
            stack[++sp] = "%s%s".formatted(ad, bl);
        } else if (a instanceof Double ad && b instanceof Double bd) { // double..double
            stack[++sp] = "%s%s".formatted(ad, bd);
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.CONCAT, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.CONCAT, a, a, b);
            } else if (hasMeta(MetaKey.CONCAT, b)) {
                // meta right
                stack[++sp] = attemptMetaCall(MetaKey.CONCAT, b, a, b);
            } else {
                throw LuaError.binaryOpType(resolveSourcePos(-1), MetaKey.CONCAT, a, b);
            }
        }
    }

    private static void handleLen(Object[] stack, int sp) {
        Object a = stack[sp--];
        if (a instanceof String as) {
            stack[++sp] = as.length();
        } else if (a instanceof LuaTable tbl) {
            stack[++sp] = tbl.length();
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.LEN, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.LEN, a, a);
            } else {
                throw LuaError.unaryOpType(resolveSourcePos(-1), MetaKey.LEN, a);
            }
        }
    }

    private static void handleUnm(Object[] stack, int sp) {
        Object a = stack[sp--];
        if (a instanceof Long al) {
            stack[++sp] = -al;
        } else if (a instanceof Double ad) {
            stack[++sp] = -ad;
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.UNM, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.UNM, a, a);
            } else {
                throw LuaError.unaryOpType(resolveSourcePos(-1), MetaKey.UNM, a);
            }
        }
    }

    private static void handleBnot(Object[] stack, int sp) {
        Object a = stack[sp--];
        if (a instanceof Long al) {
            stack[++sp] = ~al;
        } else if (a instanceof Double ad) {
            stack[++sp] = ~getIntegerRepresentationOrThrow(ad);
        } else {
            // meta left or meta right
            if (hasMeta(MetaKey.BNOT, a)) {
                // meta left
                stack[++sp] = attemptMetaCall(MetaKey.BNOT, a, a);
            } else {
                throw LuaError.unaryOpType(resolveSourcePos(-1), MetaKey.BNOT, a);
            }
        }
    }

    private static void handleForStep(Object[] stack, int sp) {
        var ctrl = stack[sp--];
        var bound = stack[sp--];
        var step = stack[sp--];
        if (ctrl instanceof Long) {
            assert bound instanceof Long;
            assert step instanceof Long;
            long lctrl = (Long) ctrl;
            long lstep = (Long) step;
            try {
                long nuCtrl = Math.addExact(lctrl, lstep);
                stack[++sp] = nuCtrl;
                if (bound instanceof Long lbound) {
                    stack[++sp] = lstep > 0
                            ? nuCtrl <= lbound // counting upwards
                            : nuCtrl >= lbound; // counting downwards
                } else {
                    assert bound instanceof Double;
                    double dbound = (Double) bound;
                    stack[++sp] = lstep > 0
                            ? nuCtrl <= dbound // counting upwards
                            : nuCtrl >= dbound; // counting downwards
                }
            } catch (ArithmeticException ignored) {
                stack[++sp] = lctrl + lstep;
                stack[++sp] = false;
            }
        } else {
            assert ctrl instanceof Double;
            assert step instanceof Double;
            double dctrl = (Double) ctrl;
            double dstep = (Double) step;
            double nuCtrl = dctrl + dstep;
            stack[++sp] = nuCtrl;
            if (bound instanceof Long lbound) {
                stack[++sp] = dstep > 0
                        ? nuCtrl <= lbound // counting upwards
                        : nuCtrl >= lbound; // counting downwards
            } else {
                assert bound instanceof Double;
                double dbound = (Double) bound;
                stack[++sp] = dstep > 0
                        ? nuCtrl <= dbound // counting upwards
                        : nuCtrl >= dbound; // counting downwards
            }
        }
    }

    // =====================================================================
    // ===================== END DUPLICATED BINARY OPS =====================
    // =====================================================================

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


    public static String dumpBytecodeAsString(byte[] bc) {
        var rv = new ArrayList<String>();
        int bcPtr = 0;
        while (bcPtr < bc.length) {
            var bytecodeInfo = BytecodeGenerator.BytecodeOperations.disassembleSingleBytecode(bc, bcPtr);
            bcPtr += bytecodeInfo.consumedBytes();
            rv.add(bytecodeInfo.stringRepresentation());
        }
        return String.join("\n", rv);
    }
}
