package dev.asdf00.jluavm.parsing.ir;

import dev.asdf00.jluavm.parsing.container.LocalVariable.LocalVariableAccessor;
import dev.asdf00.jluavm.parsing.container.Position;
import dev.asdf00.jluavm.parsing.container.Token;
import dev.asdf00.jluavm.parsing.container.TokenType;
import dev.asdf00.jluavm.utils.Tuple;

import static dev.asdf00.jluavm.parsing.ir.IRElement.ClassIds.*;

/**
 * Statements and expressions stored inside the {@link BasicBlock}s of a {@link ControlFlowGraph}. Control flow itself
 * is not represented by these nodes but by the {@link Terminator}s of the blocks.
 */
public abstract sealed class IRElement {
    public final Position pos;
    public final int classId;

    public IRElement(Position pos, int classId) {
        this.pos = pos;
        this.classId = classId;
    }

    @Override
    public String toString() {
        return "%s@%s".formatted(getClass().getSimpleName(), pos.sourcePos());
    }

    /*-
     * =================================================================================================================
     *    STATEMENTS     STATEMENTS     STATEMENTS     STATEMENTS     STATEMENTS     STATEMENTS     STATEMENTS
     * =================================================================================================================
     */

    public static final class ErrorNode extends IRElement {
        public final IRElement msg;

        public ErrorNode(Position pos, IRElement msg) {
            super(pos, ID_ErrorNode);
            this.msg = msg;
        }
    }

    public static final class LocalDeclarationNode extends IRElement {
        public final LocalVariableAccessor local;

        public LocalDeclarationNode(Position pos, LocalVariableAccessor local) {
            super(pos, ID_LocalDeclarationNode);
            this.local = local;
        }
    }

    public static final class AssignmentNode extends IRElement {
        public final IRElement[] locations;
        public final IRElement[] expressions;

        public AssignmentNode(Position pos, IRElement[] locations, IRElement... expressions) {
            super(pos, ID_AssignmentNode);
            for (int i = 0; i < locations.length; i++) {
                if (locations[i] instanceof LocalAccessNode access) {
                    access.local.getVariable().setWritten(pos);
                }
            }
            this.locations = locations;
            this.expressions = expressions;
        }

        public AssignmentNode(Position pos, IRElement location, IRElement... expressions) {
            this(pos, new IRElement[]{location}, expressions);
        }
    }

    public static final class CheckClosableNode extends IRElement {
        public final LocalVariableAccessor variable;

        public CheckClosableNode(Position pos, LocalVariableAccessor variable) {
            super(pos, ID_CheckClosableNode);
            assert variable.getVariable().isClosable : "%s is not to-be-closed".formatted(variable.getVariable().name);
            this.variable = variable;
        }
    }

    /*-
     * =================================================================================================================
     *    EXPRESSIONS     EXPRESSIONS     EXPRESSIONS     EXPRESSIONS     EXPRESSIONS     EXPRESSIONS     EXPRESSIONS
     * =================================================================================================================
     */

    public static final class FunctionDefNode extends IRElement {
        public final boolean isChunk;
        public final LocalVariableAccessor[] captures;
        public final LocalVariableAccessor[] accessors;
        public final ControlFlowGraph cfg;

        public FunctionDefNode(Position pos, boolean isChunk, LocalVariableAccessor[] captures,
                               LocalVariableAccessor[] accessors, ControlFlowGraph cfg) {
            super(pos, ID_FunctionDefNode);
            this.isChunk = isChunk;
            this.captures = captures;
            this.accessors = accessors;
            this.cfg = cfg;
        }
    }

    public static final class EnvAccessNode extends IRElement {
        public EnvAccessNode(Position pos) {
            super(pos, ID_EnvAccessNode);
        }
    }

    public static final class AdjustNumberOfValuesNode extends IRElement {
        public final int requested;
        public final IRElement multivalue;

        public AdjustNumberOfValuesNode(Position pos, int requested, IRElement multivalue) {
            super(pos, ID_AdjustNumberOfValuesNode);
            this.requested = requested;
            this.multivalue = multivalue;
        }

        public AdjustNumberOfValuesNode(int requested, IRElement multivalue) {
            this(multivalue.pos, requested, multivalue);
        }
    }

    public static final class ToNumberOrFailNode extends IRElement {
        public final IRElement value;
        public final String failFormat;

        public ToNumberOrFailNode(Position pos, IRElement value, String failFormat) {
            super(pos, ID_ToNumberOrFailNode);
            this.value = value;
            this.failFormat = failFormat;
        }
    }

    public static final class FunctionCallNode extends IRElement {
        public final IRElement callable;
        public final IRElement[] parameters;

        public FunctionCallNode(Position pos, IRElement callable, IRElement... parameters) {
            super(pos, ID_FunctionCallNode);
            this.callable = callable;
            this.parameters = parameters;
        }
    }

    public static final class OopCallNode extends IRElement {
        public final IRElement env;
        public final IRElement obj;
        public final IRElement key;
        public final IRElement[] parameters;

        public OopCallNode(Position pos, IRElement env, IRElement obj, IRElement key, IRElement... parameters) {
            super(pos, ID_OopCallNode);
            this.env = env;
            this.obj = obj;
            this.key = key;
            this.parameters = parameters;
        }
    }

    public static final class IndexedAccessNode extends IRElement {
        public final IRElement obj;
        public final IRElement key;

        public IndexedAccessNode(Position pos, IRElement obj, IRElement key) {
            super(pos, ID_IndexedAccessNode);
            this.obj = obj;
            this.key = key;
        }
    }

    public static final class LocalAccessNode extends IRElement {
        public final LocalVariableAccessor local;

        public LocalAccessNode(Position pos, LocalVariableAccessor local) {
            super(pos, ID_LocalAccessNode);
            this.local = local;
        }
    }

    public static final class OrNode extends IRElement {
        public final IRElement left;
        public final IRElement right;

        public OrNode(Position pos, IRElement left, IRElement right) {
            super(pos, ID_OrNode);
            this.left = left;
            this.right = right;
        }
    }

    public static final class AndNode extends IRElement {
        public final IRElement left;
        public final IRElement right;

        public AndNode(Position pos, IRElement left, IRElement right) {
            super(pos, ID_AndNode);
            this.left = left;
            this.right = right;
        }
    }

    public static final class NotNode extends IRElement {
        public final IRElement value;

        public NotNode(Position pos, IRElement value) {
            super(pos, ID_NotNode);
            this.value = value;
        }
    }

    public static final class BinaryOperationNode extends IRElement {
        public final TokenType op;
        public final IRElement left;
        public final IRElement right;

        public BinaryOperationNode(Position pos, TokenType op, IRElement left, IRElement right) {
            super(pos, ID_BinaryOperationNode);
            this.op = op;
            this.left = left;
            this.right = right;
        }
    }

    public static final class UnaryOperationNode extends IRElement {
        public final TokenType op;
        public final IRElement value;

        public UnaryOperationNode(Position pos, TokenType op, IRElement value) {
            super(pos, ID_UnaryOperationNode);
            this.op = op;
            this.value = value;
        }
    }

    public static final class ConstantNode extends IRElement {
        public final ConstantType type;
        public final Object data;

        private ConstantNode(Position pos, ConstantType type, Object data) {
            super(pos, ID_ConstantNode);
            this.type = type;
            this.data = data;
        }

        public static ConstantNode ofString(Token sourceToken) {
            assert sourceToken.type() == TokenType.LITERAL_STRING;
            return ofString(sourceToken.pos(), sourceToken.stVal());
        }

        public static ConstantNode ofIdent(Token sourceToken) {
            assert sourceToken.type() == TokenType.IDENT;
            return ofIdent(sourceToken.pos(), sourceToken.stVal());
        }

        public static ConstantNode ofInteger(Token sourceToken) {
            assert sourceToken.type() == TokenType.NUMERAL;
            assert sourceToken.lVal() >= 0;
            return ofInteger(sourceToken.pos(), sourceToken.lVal());
        }

        public static ConstantNode ofDouble(Token sourceToken) {
            assert sourceToken.type() == TokenType.NUMERAL;
            assert sourceToken.nVal() >= 0;
            return new ConstantNode(sourceToken.pos(), ConstantType.Double, sourceToken.nVal());
        }

        public static ConstantNode ofBoolean(Token sourceToken, boolean value) {
            assert sourceToken.type() == TokenType.TRUE || sourceToken.type() == TokenType.FALSE;
            return new ConstantNode(sourceToken.pos(), ConstantType.Boolean, value);
        }

        public static ConstantNode ofNil(Token sourceToken) {
            assert sourceToken.type() == TokenType.NIL;
            return ofNil(sourceToken.pos());
        }

        // =============== UNCHECKED, TOKEN-FREE VERSIONS ===============
        public static ConstantNode ofString(Position pos, String stVal) {
            return new ConstantNode(pos, ConstantType.String, stVal);
        }

        public static ConstantNode ofIdent(Position pos, String identName) {
            return new ConstantNode(pos, ConstantType.Ident, identName);
        }

        public static ConstantNode ofInteger(Position pos, long lVal) {
            return new ConstantNode(pos, ConstantType.Integer, lVal);
        }

        public static ConstantNode ofNil(Position pos) {
            return new ConstantNode(pos, ConstantType.Nil, null);
        }
        // ==============================================================

        public enum ConstantType {
            Ident,
            String,
            Integer,
            Double,
            Boolean,
            Nil
        }
    }

    public static final class TableConstructionNode extends IRElement {
        public final Tuple<IRElement, IRElement>[] keyVals;

        @SafeVarargs
        public TableConstructionNode(Position pos, Tuple<IRElement, IRElement>... keyVals) {
            super(pos, ID_TableConstructionNode);
            this.keyVals = keyVals;
        }
    }

    public static final class ForStepNode extends IRElement {
        public final LocalVariableAccessor controlVar;
        public final LocalVariableAccessor upperBound;
        public final LocalVariableAccessor step;

        public ForStepNode(Position pos, LocalVariableAccessor controlVar, LocalVariableAccessor upperBound,
                           LocalVariableAccessor step) {
            super(pos, ID_ForStepNode);
            controlVar.getVariable().setWritten(pos);
            this.controlVar = controlVar;
            this.upperBound = upperBound;
            this.step = step;
        }
    }

    public static final class ForSetupNode extends IRElement {
        public final LocalVariableAccessor controlVar;
        public final LocalVariableAccessor step;

        public ForSetupNode(Position pos, LocalVariableAccessor controlVar, LocalVariableAccessor step) {
            super(pos, ID_ForSetupNode);
            controlVar.getVariable().setWritten(pos);
            this.controlVar = controlVar;
            this.step = step;
        }
    }

    public static final class ClassIds {
        public static final int ID_ErrorNode = 0;
        public static final int ID_LocalDeclarationNode = 1;
        public static final int ID_AssignmentNode = 2;
        public static final int ID_CheckClosableNode = 3;
        public static final int ID_FunctionDefNode = 4;
        public static final int ID_EnvAccessNode = 5;
        public static final int ID_AdjustNumberOfValuesNode = 6;
        public static final int ID_ToNumberOrFailNode = 7;
        public static final int ID_FunctionCallNode = 8;
        public static final int ID_OopCallNode = 9;
        public static final int ID_IndexedAccessNode = 10;
        public static final int ID_LocalAccessNode = 11;
        public static final int ID_OrNode = 12;
        public static final int ID_AndNode = 13;
        public static final int ID_NotNode = 14;
        public static final int ID_BinaryOperationNode = 15;
        public static final int ID_UnaryOperationNode = 16;
        public static final int ID_ConstantNode = 17;
        public static final int ID_TableConstructionNode = 18;
        public static final int ID_ForStepNode = 19;
        public static final int ID_ForSetupNode = 20;
    }
}
