package com.lumina;

import java.util.List;
import java.util.stream.Collectors;

public class VerilogGenerator {

    public static String generate(List<LogicalGate> gates) {

        List<LogicalGate> inputs = gates.stream()
                .filter(g -> g.getType().equals("INPUT"))
                .toList();

        List<LogicalGate> outputs = gates.stream()
                .filter(g -> g.getType().equals("OUTPUT"))
                .toList();

        if (outputs.isEmpty())
            return "// No OUTPUT defined.";

        String inputDecl = inputs.stream()
                .map(g -> g.getName())
                .collect(Collectors.joining(", "));

        String outputDecl = outputs.stream()
                .map(g -> g.getName())
                .collect(Collectors.joining(", "));

        StringBuilder assignBlock = new StringBuilder();

        for (LogicalGate out : outputs) {
            assignBlock.append("assign ")
                    .append(out.getName())
                    .append(" = ")
                    .append(out.buildExpression())
                    .append(";\n");
        }

        return """
                module lumina(%s, %s);

                input %s;
                output %s;

                %s
                endmodule
                """.formatted(inputDecl, outputDecl, inputDecl, outputDecl, assignBlock);
    }
}
