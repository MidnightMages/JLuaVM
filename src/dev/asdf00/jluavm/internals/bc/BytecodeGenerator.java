package dev.asdf00.jluavm.internals.bc;

import dev.asdf00.jluavm.exceptions.loading.InternalLuaLoadingError;
import dev.asdf00.jluavm.parsing.container.Position;
import dev.asdf00.jluavm.parsing.ir.BasicBlock;
import dev.asdf00.jluavm.parsing.ir.ControlFlowGraph;
import dev.asdf00.jluavm.parsing.ir.IRElement;
import dev.asdf00.jluavm.parsing.ir.IRElement.*;
import dev.asdf00.jluavm.parsing.ir.Terminator;
import dev.asdf00.jluavm.utils.Triple;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.function.Supplier;

public class BytecodeGenerator {
    private static final int U_SHORT_MAX = 0xffff;

    private final ControlFlowGraph cfg;
    private final BitSet visited;

    int bcPtr;
    private byte[] bytecode; // contains instructions of the format [BytecodeOperations.*, <any amount of extra bytes depending on the instruction>]
    int constantsPtr;
    private Object[] constants; // constains constants like strings, etc. Is then references via an index stored in the bytecode array
    private final Object env;

    private final int[] blockStarts;
    private final Triple<BasicBlock, SetLaterProxyInt16, SetLaterProxyInt16>[] jumpFixups;
    private final HashSet<SetLaterProxyInt16> unresolvedProxies;

    public BytecodeGenerator(ControlFlowGraph cfg, Object env) {
        this.cfg = cfg;
        this.visited = new BitSet(cfg.maxBlockId());
        bcPtr = 0;
        bytecode = new byte[16];
        constantsPtr = 0;
        constants = new Object[8];
        this.env = env;
        blockStarts = new int[cfg.maxBlockId() + 1];
        //noinspection unchecked
        jumpFixups = (Triple<BasicBlock, SetLaterProxyInt16, SetLaterProxyInt16>[]) new Triple<?, ?, ?>[cfg.maxBlockId() + 1];
        unresolvedProxies = new HashSet<>();
    }

    public byte[] generate() {
        processBlock(cfg.entry);

        processJumpFixups();

        if (!unresolvedProxies.isEmpty()) {
            throw new InternalLuaLoadingError("at least one unresolved int16 proxy remains");
        }
        return bcPtr == bytecode.length ? bytecode : Arrays.copyOf(bytecode, bcPtr);
    }

    private void processJumpFixups() {
        // resolve jump fixups
        for (Triple<BasicBlock, SetLaterProxyInt16, SetLaterProxyInt16> fixup : jumpFixups) {
            if (fixup == null) continue;

            var currentBlock = fixup.x();
            var trueBranch = fixup.y();
            trueBranch.setValue(blockStarts[currentBlock.successors().get(0).id]);

            var falseBranch = fixup.z();
            if (falseBranch != null)
                falseBranch.setValue(blockStarts[currentBlock.successors().get(1).id]);
        }
    }

    private void bcStoreObjectAndIndex(Object toStore) {
        // TODO: reuse existing constants if already part of constants array
        bcAppendInt16(constantsPtr);
        if (constantsPtr >= U_SHORT_MAX) {
            throw new IllegalStateException("cannot have more than 32767 constants per function");
        }
        if (constantsPtr + 1 > constants.length) {
            constants = Arrays.copyOf(constants, Math.min(constants.length * 2, U_SHORT_MAX - 1));
        }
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

    // TODO: make this iterative with stack
    private void processBlock(BasicBlock blk) {
        if (visited.get(blk.id))
            return;

        // wait if predecessors are not yet visited to achieve reverse post-order
        for (var upPred : blk.predecessors) {
            if (!visited.get(upPred.id)) {
                return;
            }
        }
        visited.set(blk.id);
        // the current block starts at this index
        blockStarts[blk.id] = bcPtr;

        // generate bytecode for each statement
        for (int i = 0; i < blk.statements.size(); i++) {
            var s = blk.statements.get(i);
            processNode(s);
        }

        // generate terminator
        // TODO: handle closables
        switch (blk.terminator()) {
            case Terminator.Return ret -> {
                for (var rv : ret.values) {
                    processNode(rv);
                }
                if (ret.values.length == 0) {
                    bcAppend(BytecodeOperations.LOAD_NULL);
                } else if (ret.values.length > 1) {
                    bcAppend(BytecodeOperations.WRAP_INTO_MULTIVAL);
                    bcAppendInt16(ret.values.length);
                }
                bcAppend(BytecodeOperations.RETURN);
            }
            case Terminator.Jump jmp -> {
                BasicBlock succ = jmp.target();
                if (visited.get(succ.id)) {
                    // this is a backwards jump, we can instantly resolve that jump

                    bcAppend(BytecodeOperations.JUMP_REL);
                    bcAppendInt16(blockStarts[succ.id] - blockStarts[blk.id]);
                } else if (succ.predecessors.stream().anyMatch(b -> !visited.get(b.id))) {
                    // if we jump into a block we do not immediately generate, we generate a placeholder
                    bcAppend(BytecodeOperations.JUMP_REL);
                    jumpFixups[blk.id] = new Triple<>(blk, bcAppendInt16Later(), null);
                } else {
                    // this is a fallthrough, we need no jump here
                    assert succ.predecessors.stream().allMatch(b -> visited.get(b.id));
                }
                processBlock(succ);
            }
            case Terminator.Branch brn -> {
                processNode(brn.condition);
                bcAppend(BytecodeOperations.BRANCH_IF_FALSY);
                SetLaterProxyInt16 falseBranchFixup = bcAppendInt16Later();
                final SetLaterProxyInt16 trueBranchFixup;
                // TODO: canonicalize the cfg to a non-empty true branch, then we ALWAYS fall through
                if (brn.onTrue().predecessors.stream().allMatch(b -> visited.get(b.id))) {
                    // we can fall through into true
                    trueBranchFixup = null;
                } else {
                    // we generate a trampoline
                    bcAppend(BytecodeOperations.JUMP_REL);
                    trueBranchFixup = bcAppendInt16Later();
                }
                jumpFixups[blk.id] = new Triple<>(blk, falseBranchFixup, trueBranchFixup);
                processBlock(brn.onTrue());
                processBlock(brn.onFalse());
            }
        }
    }

    private void processNode(IRElement elem) {
        switch (elem.classId) {
            case ClassIds.ID_ErrorNode -> {
                assert elem.getClass() == ErrorNode.class;
                bcOperationWithSingleObjectArg(BytecodeOperations.RAISE_ERROR, elem);
            }
            case ClassIds.ID_LocalDeclarationNode -> {
                assert elem.getClass() == LocalDeclarationNode.class;
//                throw new UnsupportedOperationException("not implemented");
                // TODO could maybe add a sanity check such that we only allow emitting a variable-access after we have declared it maybe?
            }
            case ClassIds.ID_AssignmentNode -> {
                assert elem.getClass() == AssignmentNode.class;
                AssignmentNode n = (AssignmentNode) elem;
                // TODO: this could be either a single local set, single indexed get, or a multi-assign
                if (n.locations.length == 1) {
                    // single
                    if (n.locations[0] instanceof LocalAccessNode localAccess) {
                        // local
                        for (var exp : n.expressions)
                            processNode(exp);

                        bcAppend(BytecodeOperations.WRAP_INTO_MULTIVAL);
                        bcAppendInt16(n.expressions.length);
                        bcAppend(BytecodeOperations.ADJUST_TO_ONE);
                        bcAppend(BytecodeOperations.STORE_LOCAL);
                        var localSlot = localAccess.local.getVariable().getPositionInFrame();
                        bcAppendInt16(localSlot);
                    } else if (n.locations[0] instanceof IndexedAccessNode indexedAccess) {
                        // indexed
                        // prepare target
                        processNode(indexedAccess.obj);
                        processNode(indexedAccess.key);
                        // prepare value
                        for (var exp : n.expressions)
                            processNode(exp);

                        bcAppend(BytecodeOperations.WRAP_INTO_MULTIVAL);
                        bcAppendInt16(n.expressions.length);
                        bcAppend(BytecodeOperations.ADJUST_TO_ONE);
                        bcAppend(BytecodeOperations.INDEXED_SET);
                    }
                } else {
                    // multi
                    // TODO prep lefthand, prep arg1 + shuffle to prep1, prep arg2 + shuffle to prep2, ..., single assigns right-to-left
                    // TODO use adjustToN to handle possible multivalues at the end of the expression list
                    throw new UnsupportedOperationException("not implemented");
                }
            }
            case ClassIds.ID_CheckClosableNode -> {
                assert elem.getClass() == CheckClosableNode.class;
                throw new UnsupportedOperationException("not implemented");
            }
            case ClassIds.ID_FunctionDefNode -> {
                assert elem.getClass() == FunctionDefNode.class;
                throw new UnsupportedOperationException("not implemented");
            }
            case ClassIds.ID_EnvAccessNode -> {
                assert elem.getClass() == EnvAccessNode.class;
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_CONSTANT, env);
            }
            case ClassIds.ID_AdjustNumberOfValuesNode -> {
                assert elem.getClass() == AdjustNumberOfValuesNode.class;
                throw new UnsupportedOperationException("not implemented");
            }
            case ClassIds.ID_ToNumberOrFailNode -> {
                assert elem.getClass() == ToNumberOrFailNode.class;
                var n = ((ToNumberOrFailNode) elem);
                processNode(n.value);
                bcOperationWithSingleObjectArg(BytecodeOperations.TO_NUMBER_OR_FAIL, n.failFormat);
            }
            case ClassIds.ID_FunctionCallNode -> {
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
                bcAppend(BytecodeOperations.CALL_FUNC);
                bcAppendInt16(n.parameters.length);
            }
            case ClassIds.ID_OopCallNode -> {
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
                bcAppend(BytecodeOperations.CALL_FUNC);
                bcAppendInt16(n.parameters.length);
            }
            case ClassIds.ID_IndexedAccessNode -> {
                assert elem.getClass() == IndexedAccessNode.class;
                var n = ((IndexedAccessNode) elem);
                processNode(n.obj);
                processNode(n.key);
                bcAppend(BytecodeOperations.INDEXED_GET);
            }
            case ClassIds.ID_LocalAccessNode -> {
                assert elem.getClass() == LocalAccessNode.class;
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_LOCAL, elem);
            }
            case ClassIds.ID_OrNode -> {
                assert elem.getClass() == OrNode.class;
                var n = (OrNode) elem;
                processNode(n.left); // compute left hand side value; if truthy, we are done; if falsy discard it, and return right hand side value

                bcAppend(BytecodeOperations.BRANCH_IF_FALSY_PEEK); // branch if truthy, do not consume element
                var proxy = bcAppendInt16Later(); // destination index
                {
                    bcAppend(BytecodeOperations.STACK_POP);
                    processNode(n.right);
                }
                proxy.setValue(bcPtr);
            }
            case ClassIds.ID_AndNode -> {
                assert elem.getClass() == AndNode.class;
                var n = (AndNode) elem;
                processNode(n.left); // compute left hand side value; if falsy, we are done; if truthy discard it, and return right hand side value

                bcAppend(BytecodeOperations.BRANCH_IF_TRUTHY_PEEK); // branch if truthy, do not consume element
                var proxy = bcAppendInt16Later(); // destination index
                {
                    bcAppend(BytecodeOperations.STACK_POP);
                    processNode(n.right);
                }
                proxy.setValue(bcPtr);
            }
            case ClassIds.ID_NotNode -> {
                assert elem.getClass() == NotNode.class;
                var n = (NotNode) elem;
                processNode(n.value);
                bcAppend(BytecodeOperations.LUA_NOT);
            }
            case ClassIds.ID_BinaryOperationNode -> {
                assert elem.getClass() == BinaryOperationNode.class;
                var n = (BinaryOperationNode) elem;
                switch (n.op) {
                    case DDOT, LT, LE, EQ, BOR, BXOR, BAND, SHL, SHR, ADD, SUB, MULT, DIV, IDIV, MOD, EXPONENT -> {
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
                            case IDIV -> BytecodeOperations.IDIV;
                            case MOD -> BytecodeOperations.MOD;
                            case EXPONENT -> BytecodeOperations.EXPONENT;
                            default -> throw new IllegalStateException("Unexpected value: %s".formatted(n.op));
                        });
                    }
                    // TODO should be able to flatten this double-switch into one by just removing the outer one at the cost of failing less fast
                    default -> throw new IllegalStateException("Binary operation %s is not implemented?".formatted(n.op));
                }
            }
            case ClassIds.ID_UnaryOperationNode -> {
                assert elem.getClass() == UnaryOperationNode.class;
                var n = (UnaryOperationNode) elem;
                switch (n.op) {
                    case HASH, SUB, BXOR -> {
                        processNode(n.value);
                        bcAppend(switch (n.op) {
                            case HASH -> BytecodeOperations.LUA_LEN;
                            case SUB -> BytecodeOperations.UNARY_SUB;
                            case BXOR -> BytecodeOperations.UNARY_BIT_NEG;
                            default -> throw new IllegalStateException("Unexpected value: %s".formatted(n.op));
                        });
                    }
                    // TODO should be able to flatten this double-switch into one by just removing the outer one at the cost of failing less fast
                    default -> throw new IllegalStateException("Binary operation %s is not implemented?".formatted(n.op));
                }
            }
            case ClassIds.ID_ConstantNode -> {
                assert elem.getClass() == ConstantNode.class;
                var n = (ConstantNode) elem;
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_CONSTANT, n.data);
            }
            case ClassIds.ID_TableConstructionNode -> {
                assert elem.getClass() == TableConstructionNode.class;
                var n = ((TableConstructionNode) elem);
                for (var kv : n.keyVals) {
                    processNode(kv.x());
                    processNode(kv.y());
                }
                bcAppend(BytecodeOperations.NEW_TABLE);
                bcAppendInt16(n.keyVals.length);
            }
            case ClassIds.ID_ForStepNode -> {
                assert elem.getClass() == ForStepNode.class;
                var n = ((ForStepNode) elem);
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_LOCAL, n.controlVar);
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_LOCAL, n.upperBound);
                bcOperationWithSingleObjectArg(BytecodeOperations.LOAD_LOCAL, n.step);
                // stack: ctrl, bound, step
                bcAppend(BytecodeOperations.FOR_STEP);
                // stack: continue?, nuCtrl
                bcAppend(BytecodeOperations.STORE_LOCAL);
                var localSlot = n.controlVar.getVariable().getPositionInFrame();
                bcAppendInt16(localSlot);
                // stack: continue?
            }
            case ClassIds.ID_ForSetupNode -> {
                assert elem.getClass() == ForSetupNode.class;
                var n = ((ForSetupNode) elem);
                bcAppend(BytecodeOperations.FOR_SETUP);
                bcAppendInt16(n.controlVar.getVariable().getPositionInFrame());
                bcAppendInt16(n.step.getVariable().getPositionInFrame());
            }
            default -> throw new InternalLuaLoadingError("should not reach here: unknown IRElement class " + elem.getClass().getName());
        }
    }

    private void bcAppend(byte code) {
        if (bcPtr + 1 > bytecode.length) {
            bytecode = Arrays.copyOf(bytecode, (int) Math.min((long) bytecode.length * 2L, Integer.MAX_VALUE));
        }
        bytecode[bcPtr++] = code;
    }

    private void bcAppend(byte... codes) {
        if (bcPtr + codes.length > bytecode.length) {
            long target = (long) bytecode.length * 2L;
            while (bcPtr + codes.length > target) {
                target *= 2L;
            }
            bytecode = Arrays.copyOf(bytecode, (int) Math.min(target, Integer.MAX_VALUE));
        }
        for (byte code : codes) {
            bytecode[bcPtr++] = code;
        }
    }

    private void bcAppendInt16(int len) {
        if (len > Short.MAX_VALUE || len < Short.MIN_VALUE) {
            throw new IllegalStateException("length %d is out of range for int16 opcode".formatted(len));
        }
        bcAppend((byte) (len & 0x00FF));
        bcAppend((byte) ((len & 0xFF00) >>> 8));
    }

    /**
     * Provides a way of easily reserving space in the bytecode array and then setting this later.
     *
     * @return
     */
    private SetLaterProxyInt16 bcAppendInt16Later() {
        var oldBcPtr = bcPtr;
        bcAppendInt16(0);
        return new SetLaterProxyInt16(oldBcPtr);
    }

    public final static class BytecodeOperations {
        @SuppressWarnings("unused")
        public static final byte UNDEFINED = 0;

        // ==== POP 2 VALUES FROM STACK, COMPUTE, PUSH 1 VALUE
        public static final byte ADD = 1;
        public static final byte SUB = 2;
        public static final byte MULT = 3;
        public static final byte DIV = 4;
        public static final byte IDIV = 5;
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
         * Pop the current stack element, evaluate `toPush = !isTruthy(popped)`, push toPush
         */
        public static final byte LUA_NOT = 17;
        public static final byte LUA_LEN = 18;
        public static final byte UNARY_SUB = 19;
        public static final byte UNARY_BIT_NEG = 20;
        // ==================================================

        /**
         * Peek at the current stack element and jump to the bytecode position stored in {@link #constants} at the current position iff the peeked element
         * is truthy, that is neither LuaNil nor LuaFalse. This operation does *not* modify the stack, at all.
         */
        public static final byte BRANCH_IF_TRUTHY_PEEK = 21;
        public static final byte BRANCH_IF_FALSY_PEEK = 22;

        /**
         * Pop and discard the current stack element
         */
        public static final byte STACK_POP = 23;
        /**
         * Pop and discard all stack elements
         */
        public static final byte STACK_CLEAR = 24;
        /**
         * Duplicate current stack element. Same as x=Pop(); Push(x); Push(x)
         */
        public static final byte STACK_DUP = 25;
        /**
         * Swap the top two stack elements (for OOP call)
         */
        public static final byte STACK_SWAP_TOP = 26;
        /**
         * Shuffle the top stack element downwards by n elements and move passed values up 1 spot (Multi-Assign)
         * Followed by a 2 byte integer specifying the distance.
         */
        public static final byte STACK_SHUFFLE_DOWN = 27;

        /**
         * Push current {@link #constants} element to the stack
         */
        public static final byte LOAD_CONSTANT = 28;

        /**
         * Push Java null to the stack
         */
        public static final byte LOAD_NULL = 29;

        public static final byte RAISE_ERROR = 30;
        public static final byte LOAD_LOCAL = 31; // access a local variable and push it to the stack
        public static final byte STORE_LOCAL = 32; // pop a value from the stack and store it in a local variable

        /**
         * Same as {@link #ADJUST_TO_VAR}, with VAR=1
         */
        public static final byte ADJUST_TO_ONE = 33;
        /**
         * Take the top stack value (possibly null, possibly single value, possibly Object[]) and return VAR amount of
         * stack values using pruning / nil-padding. (Multi-Assign)
         */
        public static final byte ADJUST_TO_VAR = 34;

        /**
         * Pop current element from stack. This is the function to be called. Pop the next N elements from the stack which are the arguments.
         * N is stored in {@link #constants} at the index associated with this call operation.
         */
        public static final byte CALL_FUNC = 35;

        /**
         * Signature: (obj) -> void. This method returns a SINGLE value
         */
        public static final byte RETURN = 36;

        /**
         * Signature: (obj, key) -> value
         */
        public static final byte INDEXED_GET = 37;

        /**
         * Signature: (obj, key, value) -> void
         */
        public static final byte INDEXED_SET = 38;

        /**
         * Layout [opcode, int16 n]. Wraps the next n values on the stack into an Object[] and pushes that to the stack.
         * If the top-most element on the stack is an Object[], we inline that into the new Object[]. If the top-most
         * element is null, the resulting Object[] is of length n-1 and null is not copied.
         */
        public static final byte WRAP_INTO_MULTIVAL = 39;

        public static final byte JUMP_REL = 40;

        public static final byte BRANCH_IF_FALSY = 41;

        /**
         * Layout [opcode, int16 n]. Pops the top n*2 values (representing n key-value pairs) from the stack and creates a new table using those key-value pairs.
         * n=0 creates an empty table.
         * The created table is pushed onto the stack.
         */
        public static final byte NEW_TABLE = 42;
        /**
         * Layout [opcode, int16 constPtr]. Pops the top value X and tries to convert it to a number.
         * If this fails, an error is thrown using constants[constPtr] as a format.
         * On success, the converted value is pushed to the stack. On error the old value may still be on the stack.
         */
        public static final byte TO_NUMBER_OR_FAIL = 43;
        /**
         * Signature: (ctrl, bound, step) -> (nuCtrl, boolean).
         * Calculates the step and if the loop should be continued. Overflows break integer loops.
         */
        public static final byte FOR_STEP = 44;
        /**
         * Signature: void -> void.
         * Layout [opcode, int16 ctrlIdx, int16 stepIdx].
         * If both locals contain integers, nothing happens, else both are converted to floats.
         */
        public static final byte FOR_SETUP = 45;

        private static HashMap<Byte, String> _bytecodeToNameMap = null;

        private static HashMap<Byte, String> getBytecodeToNameMap() {
            if (_bytecodeToNameMap == null) {
                _bytecodeToNameMap = new HashMap<>();
                for (Field field : BytecodeOperations.class.getFields()) {
                    try {
                        _bytecodeToNameMap.put((Byte) field.get(null), field.getName());
                    } catch (IllegalAccessException e) {
                        throw new RuntimeException(e);
                    }
                }
            }
            return _bytecodeToNameMap;
        }

        public static BytecodeInfo disassembleSingleBytecode(byte[] bc, int _bcPtr) {
            var bcPtrRef = new int[]{_bcPtr};
            byte bytecodeOp = bc[bcPtrRef[0]++];
            var name = getBytecodeToNameMap().get(bytecodeOp);

            Supplier<String> nameInlineInt16 = () -> {
                var bcIdx = bcPtrRef[0];
                var shortArg = (short) ((bc[bcIdx] & 0xFF) | ((bc[bcIdx + 1] & 0xFF) << 8));
                bcPtrRef[0] += 2;
                return "%s %s".formatted(name, shortArg);
            };

            Supplier<String> nameInlineInt16x2 = () -> {
                var bcIdx = bcPtrRef[0];
                var shortArg = (short) ((bc[bcIdx] & 0xFF) | ((bc[bcIdx + 1] & 0xFF) << 8));
                bcPtrRef[0] += 2;
                bcIdx = bcPtrRef[0];
                var shortArg2 = (short) ((bc[bcIdx] & 0xFF) | ((bc[bcIdx + 1] & 0xFF) << 8));
                bcPtrRef[0] += 2;
                return "%s %s %s".formatted(name, shortArg, shortArg2);
            };

            return switch (bytecodeOp) {
                case ADD, SUB, MULT, DIV, IDIV, MOD, EXPONENT, SHL, SHR, BOR, BXOR, BAND, DDOT, LT, LE, EQ, STACK_POP, STACK_SWAP_TOP, LUA_NOT, LOAD_NULL,
                     STACK_DUP, LUA_LEN, UNARY_SUB, UNARY_BIT_NEG, STACK_CLEAR, INDEXED_SET, RETURN, ADJUST_TO_ONE, INDEXED_GET, FOR_STEP ->
                        new BytecodeInfo(name, 1); // no args at all
                case STACK_SHUFFLE_DOWN, BRANCH_IF_TRUTHY_PEEK, BRANCH_IF_FALSY_PEEK, BRANCH_IF_FALSY, LOAD_CONSTANT, RAISE_ERROR, LOAD_LOCAL,
                     WRAP_INTO_MULTIVAL, JUMP_REL, STORE_LOCAL, CALL_FUNC, NEW_TABLE, TO_NUMBER_OR_FAIL -> new BytecodeInfo(nameInlineInt16.get(), 3);
                case FOR_SETUP -> new BytecodeInfo(nameInlineInt16x2.get(), 5); // 2x int16ArgInline

                // placeholder because not implemented yet
                case ADJUST_TO_VAR -> new BytecodeInfo(name + "(UNKNOWN SIZE YMMV)", 1);
                default -> throw new IllegalStateException("Unexpected bytecode value '%s' at ptr=%s".formatted(bytecodeOp, _bcPtr));
            };
        }

        public record BytecodeInfo(String stringRepresentation, int consumedBytes) {
        }
    }

    private final class SetLaterProxyInt16 {
        private final int oldBcPtr;

        public SetLaterProxyInt16(int oldBcPtr) {
            this.oldBcPtr = oldBcPtr;
            unresolvedProxies.add(this);
        }

        public void setValue(int value) {
            if (value > Short.MAX_VALUE || value < Short.MIN_VALUE)
                throw new IllegalStateException("length %d is out of range for int16 opcode".formatted(value));
            bytecode[oldBcPtr] = (byte) (value & 0x00FF);
            bytecode[oldBcPtr + 1] = (byte) ((value & 0xFF00) >>> 8);
            unresolvedProxies.remove(this);
        }
    }
}
