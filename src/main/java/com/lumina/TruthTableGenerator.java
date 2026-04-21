package com.lumina;

import java.util.List;

public class TruthTableGenerator {

    public static String generate(List<LogicalGate> gates) {

        List<LogicalGate> inputs = gates.stream()
                .filter(g -> g.getType().equals("INPUT"))
                .toList();

        List<LogicalGate> outputs = gates.stream()
                .filter(g -> g.getType().equals("OUTPUT"))
                .toList();

        if (inputs.isEmpty() || outputs.isEmpty())
            return "// Need at least one INPUT and one OUTPUT.";

        int colWidth = 8;
        StringBuilder sb = new StringBuilder();

        // Header row
        for (LogicalGate in : inputs)
            sb.append(padCenter(in.getName(), colWidth)).append(" | ");

        for (int i = 0; i < outputs.size(); i++) {
            sb.append(padCenter(outputs.get(i).getName(), colWidth));
            if (i < outputs.size() - 1) sb.append(" | ");
        }
        sb.append("\n");

        // Separator — plain ASCII dashes, no unicode
        int totalWidth = inputs.size() * (colWidth + 3) + outputs.size() * (colWidth + 3);
        sb.append("-".repeat(totalWidth)).append("\n");

        // One row per input combination
        int combinations = 1 << inputs.size();

        for (int i = 0; i < combinations; i++) {

            // Set input values for this row
            for (int j = 0; j < inputs.size(); j++) {
                int bit = (i >> j) & 1;
                inputs.get(j).setValue(bit == 1);
            }

            // Evaluate all gates with these input values
            for (LogicalGate g : gates)
                g.evaluate();

            // Print input values
            for (LogicalGate in : inputs)
                sb.append(padCenter(in.getValue() ? "1" : "0", colWidth)).append(" | ");

            // Print output values
            for (int k = 0; k < outputs.size(); k++) {
                sb.append(padCenter(outputs.get(k).getValue() ? "1" : "0", colWidth));
                if (k < outputs.size() - 1) sb.append(" | ");
            }

            sb.append("\n");
        }

        return sb.toString();
    }

    private static String padCenter(String text, int width) {
        int padding = width - text.length();
        int left    = padding / 2;
        int right   = padding - left;
        return " ".repeat(Math.max(0, left)) + text + " ".repeat(Math.max(0, right));
    }
}