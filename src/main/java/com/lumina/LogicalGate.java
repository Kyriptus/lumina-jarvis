package com.lumina;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class LogicalGate {

    private final String type;
    private final String name;

    private final List<LogicalGate> inputs = new ArrayList<>();

    private boolean value = false;

    public LogicalGate(String type, String name) {
        this.type = type;
        this.name = name;
    }

    public String getType() { return type; }
    public String getName() { return name; }

    public void addInput(LogicalGate gate) {
        inputs.add(gate);
    }

    public List<LogicalGate> getInputs() {
        return inputs;
    }

    public void setValue(boolean v) {
        this.value = v;
    }

    public boolean getValue() {
        return value;
    }

    public boolean evaluate() {
        return evaluate(new HashSet<>());
    }

    private boolean evaluate(Set<LogicalGate> visited) {

        if (type.equals("INPUT"))
            return value;
        if (!visited.add(this))
            return false;

        boolean left  = inputs.size() > 0 && inputs.get(0).evaluate(visited);
        boolean right = inputs.size() > 1 && inputs.get(1).evaluate(visited);

        value = switch (type) {
            case "AND"    -> left && right;
            case "OR"     -> left || right;
            case "XOR"    -> left ^ right;
            case "NAND"   -> !(left && right);
            case "NOR"    -> !(left || right);
            case "NOT"    -> !left;
            case "OUTPUT" -> left;
            default       -> false;
        };

        return value;
    }

    public String buildExpression() {

        if (type.equals("INPUT"))
            return name;

        if (type.equals("OUTPUT"))
            return inputs.isEmpty() ? "0" : inputs.get(0).buildExpression();

        String left  = inputs.size() > 0 ? inputs.get(0).buildExpression() : "";
        String right = inputs.size() > 1 ? inputs.get(1).buildExpression() : "";

        return switch (type) {
            case "AND"  -> "(" + left + " & "  + right + ")";
            case "OR"   -> "(" + left + " | "  + right + ")";
            case "XOR"  -> "(" + left + " ^ "  + right + ")";
            case "NAND" -> "~(" + left + " & " + right + ")";
            case "NOR"  -> "~(" + left + " | " + right + ")";
            case "NOT"  -> "~(" + left + ")";
            default     -> "0";
        };
    }
}