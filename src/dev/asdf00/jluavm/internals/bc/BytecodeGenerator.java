package dev.asdf00.jluavm.internals.bc;

import dev.asdf00.jluavm.exceptions.loading.InternalLuaLoadingError;
import dev.asdf00.jluavm.parsing.container.Position;
import dev.asdf00.jluavm.parsing.ir.BasicBlock;
import dev.asdf00.jluavm.parsing.ir.ControlFlowGraph;
import dev.asdf00.jluavm.parsing.ir.IRElement;
import dev.asdf00.jluavm.parsing.ir.IRElement.*;

import java.util.BitSet;
import java.util.HashSet;

public class BytecodeGenerator {
    private final ControlFlowGraph cfg;
    private final BitSet visited;

    int bcPtr;
    private short[] bytecode; // contains instructions of the format [BytecodeOperations.*, <any amount of extra bytes depending on the instruction>]

    int constantsPtr;
    private Object[] constants; // constains constants like strings, etc. Is then references via an index stored in the bytecode array

    private HashSet<SetLaterProxy> unresolvedProxies = new HashSet<>();

    public BytecodeGenerator(ControlFlowGraph cfg) {
        this.cfg = cfg;
        this.visited = new BitSet(cfg.maxBlockId());
    }

    private void generate() {
        BasicBlock curBlk = cfg.entry;

    }

    private void bcAppend(byte... codes) {
        for (byte code : codes) {
            bytecode[bcPtr++] = code;
        }
    }

    private void bcAppendVarint(int len) {
        if (len > 255) // TODO use 253,254,255 for length 2,3,4 bytes
            throw new IllegalStateException("not implemented");
        bcAppend((byte) len);
    }

    /**
     * Provides a way of easily reserving space in the bytecode array and then setting this later.
     *
     * @return
     */
    private SetLaterProxy bcAppendVarintLater() {
        var oldBcPtr = bcPtr;
        bcAppend((byte) 0); // TODO this needs to be a max length int later, i.e Integer.MAX_VALUE such that we can fit all numbers
        return new SetLaterProxy(oldBcPtr);
    }

    private void bcStoreObjectAndIndex(Object toStore) {
        bcAppendVarint(constantsPtr);
        constants[constantsPtr++] = toStore;
    }

    /**
     * Special shorthand for bytecode operations that have exactly one object argument
     *
     * @param toStore the object  to store
     */
    private void bcOperationWithSingleObjectArg(byte bytecodeOperation, Object toStore) {
        bcAppend(bytecodeOperation);
        bcStoreObjectAndIndex(toStore);
    }

    private void processBlock(BasicBlock blk) {
        // wait if predecessors are not yet visited to achieve reverse post-order
        for (var upPred : blk.predecessors) {
            if (!visited.get(upPred.id)) {
                return;
            }
        }
        visited.set(blk.id);

        // generate bytecode for each statement
        for (int i = 0; i < blk.statements.size(); i++) {
            var s = blk.statements.get(i);

        }
        // TODO assert unresolvedProxies.size() == 0 when we are done processing the current lua function to make sure we didnt forget to resolve any such proxies
    }

    private void processNode(IRElement elem) {
        switch (IRElement.getElemId(elem.getClass())) {
            case 0 -> {
                assert elem.getClass() == ErrorNode.class;
                bcOperationWithSingleObjectArg(BytecodeOperations.ERROR_NODE, elem);
            }
            case 1 -> {
                assert elem.getClass() == LocalDeclarationNode.class;

            }
            case 2 -> {
                assert elem.getClass() == AssignmentNode.class;
                bcOperationWithSingleObjectArg(BytecodeOperations.STORE_LOCAL_FROM_STACK, elem);
            }
            case 3 -> {
                assert elem.getClass() == CheckClosableNode.class;

            }
            case 4 -> {
                assert elem.getClass() == FunctionDefNode.class;

            }
            case 5 -> {
                assert elem.getClass() == EnvAccessNode.class;
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_ENV_VAR_ONTO_STACK, elem);
            }
            case 6 -> {
                assert elem.getClass() == AdjustNumberOfValuesNode.class;

            }
            case 7 -> {
                assert elem.getClass() == ToNumberOrFailNode.class;

            }
            case 8 -> {
                assert elem.getClass() == FunctionCallNode.class;
                var n = ((FunctionCallNode) elem);
                // TODO make sure argument evaluation order is fixed, because as it is its wrong
                // push args in reverse order; that way on the stack we have the following arrangement:
                // [<.. earlier data..>; arg4; arg3; arg2; arg1; functionToCall]
                IRElement[] parameters = n.parameters;
                for (int i = parameters.length - 1; i >= 0; i--) {
                    processNode(parameters[i]); // push arg

                }

                processNode(n.callable); // push func
                bcAppend(BytecodeOperations.CALL_FUNC_N_ARGS);
                bcAppendVarint(n.parameters.length);
            }
            case 9 -> {
                assert elem.getClass() == OopCallNode.class;
                var n = ((OopCallNode) elem);
                // TODO make sure argument evaluation order is fixed, because as it is its wrong
                // push args in reverse order; that way on the stack we have the following arrangement:
                // [<.. earlier data..>; arg4; arg3; arg2; arg1; selfObjectArg; functionToCall]
                IRElement[] parameters = n.parameters;
                for (int i = parameters.length - 1; i >= 0; i--) {
                    processNode(parameters[i]); // push arg
                }

                processNode(n.obj); // push self

                bcAppend(BytecodeOperations.STACK_DUP); // duplicate current stack element as we need to transform it into obj.func once
                processNode(new IndexedAccessNode(Position.UNKNOWN, n.obj, n.key)); // push obj.func onto the stack

                // perform actual call
                bcAppend(BytecodeOperations.CALL_FUNC_N_ARGS);
                bcAppendVarint(n.parameters.length);
            }
            case 10 -> {
                assert elem.getClass() == IndexedAccessNode.class;

            }
            case 11 -> {
                assert elem.getClass() == LocalAccessNode.class;
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_LOCAL_ONTO_STACK, elem);
            }
            case 12 -> {
                assert elem.getClass() == OrNode.class;
                var n = (OrNode) elem;
                processNode(n.left); // compute left hand side value; if truthy, we are done; if falsy discard it, and return right hand side value

                bcAppend(BytecodeOperations.BRANCH_IF_FALSY_PEEK); // branch if truthy, do not consume element
                var proxy = bcAppendVarintLater(); // destination index
                {
                    bcAppend(BytecodeOperations.STACK_POP);
                    processNode(n.right);
                }
                proxy.setValue(bcPtr);
            }
            case 13 -> {
                assert elem.getClass() == AndNode.class;
                var n = (AndNode) elem;
                processNode(n.left); // compute left hand side value; if falsy, we are done; if truthy discard it, and return right hand side value

                bcAppend(BytecodeOperations.BRANCH_IF_TRUTHY_PEEK); // branch if truthy, do not consume element
                var proxy = bcAppendVarintLater(); // destination index
                {
                    bcAppend(BytecodeOperations.STACK_POP);
                    processNode(n.right);
                }
                proxy.setValue(bcPtr);
            }
            case 14 -> {
                assert elem.getClass() == NotNode.class;
                var n = (NotNode) elem;
                processNode(n.value);
                bcAppend(BytecodeOperations.LUA_NOT);
            }
            case 15 -> {
                assert elem.getClass() == BinaryOperationNode.class;
                var n = (BinaryOperationNode) elem;
                switch (n.op) {
                    case DDOT, LT, LE, EQ, BOR, BXOR, BAND, SHL, SHR, ADD, SUB, MULT, DIV, FDIV, MOD, EXPONENT -> {
                        processNode(n.left);
                        processNode(n.right);
                        bcAppend(switch (n.op) {
                            case DDOT -> BytecodeOperations.DDOT;
                            case LT -> BytecodeOperations.LT;
                            case LE -> BytecodeOperations.LE;
                            case EQ -> BytecodeOperations.EQ;
                            case BOR -> BytecodeOperations.BOR;
                            case BXOR -> BytecodeOperations.BXOR;
                            case BAND -> BytecodeOperations.BAND;
                            case SHL -> BytecodeOperations.SHL;
                            case SHR -> BytecodeOperations.SHR;
                            case ADD -> BytecodeOperations.ADD;
                            case SUB -> BytecodeOperations.SUB;
                            case MULT -> BytecodeOperations.MULT;
                            case DIV -> BytecodeOperations.DIV;
                            case FDIV -> BytecodeOperations.FDIV;
                            case MOD -> BytecodeOperations.MOD;
                            case EXPONENT -> BytecodeOperations.EXPONENT;
                            default -> throw new IllegalStateException("Unexpected value: %s".formatted(n.op));
                        });
                    }
                    // TODO should be able to flatten this double-switch into one by just removing the outer one at the cost of failing less fast
                    default -> throw new IllegalStateException("Binary operation %s is not implemented?".formatted(n.op));
                }
            }
            case 16 -> {
                assert elem.getClass() == UnaryOperationNode.class;
                var n = (UnaryOperationNode) elem;
                switch (n.op) {
                    case HASH, SUB, BXOR -> {
                        processNode(n.value);
                        bcAppend(switch (n.op) {
                            case HASH -> BytecodeOperations.UNARY_HASH;
                            case SUB -> BytecodeOperations.UNARY_SUB;
                            case BXOR -> BytecodeOperations.UNARY_BITWISE_NEGATE;
                            default -> throw new IllegalStateException("Unexpected value: %s".formatted(n.op));
                        });
                    }
                    // TODO should be able to flatten this double-switch into one by just removing the outer one at the cost of failing less fast
                    default -> throw new IllegalStateException("Binary operation %s is not implemented?".formatted(n.op));
                }
            }
            case 17 -> {
                assert elem.getClass() == ConstantNode.class;
                var n = (ConstantNode) elem;
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_CONSTANT, n.data);
            }
            case 18 -> {
                assert elem.getClass() == TableConstructionNode.class;

            }
            case 19 -> {
                assert elem.getClass() == ForStepNode.class;

            }
            default -> throw new InternalLuaLoadingError("should not reach here: unknown IRElement class " + elem.getClass().getName());
        }
    }

    public final static class BytecodeOperations {
        @SuppressWarnings("unused")
        public static final byte UNDEFINED = 0;

        // ==== POP 2 VALUES FROM STACK, COMPUTE, PUSH 1 VALUE
        public static final byte ADD = 1;
        public static final byte SUB = 2;
        public static final byte MULT = 3;
        public static final byte DIV = 4;
        public static final byte FDIV = 5;
        public static final byte MOD = 6;
        public static final byte EXPONENT = 7;
        public static final byte SHL = 8;
        public static final byte SHR = 9;
        public static final byte BOR = 10;
        public static final byte BXOR = 11;
        public static final byte BAND = 12;
        public static final byte DDOT = 13;
        public static final byte LT = 14;
        public static final byte LE = 15;
        public static final byte EQ = 16;
        // ===================================================

        // ==== POP 1 VALUE FROM STACK, COMPUTE, PUSH 1 VALUE
        /**
         * Pop the current stack element, evaluate `toPush = isTruthy(popped) ? LuaFalse : LuaTrue`, push toPush
         */
        public static final byte LUA_NOT = 17;
        public static final byte UNARY_HASH = 18;
        public static final byte UNARY_SUB = 19;
        public static final byte UNARY_BITWISE_NEGATE = 20;
        // ==================================================

        /**
         * Peek at the current stack element and jump to the bytecode position stored in {@link #constants} at the current position iff the peeked element
         * is truthy, that is neither LuaNil nor LuaFalse. This operation does *not* modify the stack, at all.
         */
        public static final byte BRANCH_IF_TRUTHY_PEEK = 21;
        public static final byte BRANCH_IF_FALSY_PEEK = 23;

        /**
         * Pop and discard the current stack element
         */
        public static final byte STACK_POP = 22;
        /**
         * Duplicate current stack element. Same as x=Pop(); Push(x); Push(x)
         */
        public static final byte STACK_DUP = 30;

        /**
         * Push current {@link #constants} element to the stack
         */
        public static final byte LOAD_CONSTANT = 24;

        public static final byte ERROR_NODE = 25;
        public static final byte LOAD_LOCAL_ONTO_STACK = 26; // access a local variable and push it to the stack
        public static final byte STORE_LOCAL_FROM_STACK = 27; // pop a value from the stack and store it in a local variable
        public static final byte LOAD_ENV_VAR_ONTO_STACK = 28; // access a local variable and push it to the stack

        /**
         * Pop current element from stack. This is the function to be called. Pop the next N elements from the stack which are the arguments.
         * N is stored in {@link #constants} at the index associated with this call operation.
         */
        public static final byte CALL_FUNC_N_ARGS = 29;
    }

    private final class SetLaterProxy {

        private final int oldBcPtr;

        public SetLaterProxy(int oldBcPtr) {
            this.oldBcPtr = oldBcPtr;
            unresolvedProxies.add(this);
        }

        public void setValue(int value) {
            // TODO handle varags as in bcAppendVarint
            if (value > 255) // TODO use 253,254,255 for length 2,3,4 bytes
                throw new IllegalStateException("not implemented");
            bytecode[oldBcPtr] = (byte) value;
            unresolvedProxies.remove(this);
        }
    }
}
