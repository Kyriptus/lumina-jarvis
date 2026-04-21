package com.lumina;

import java.util.List;
import java.util.stream.Collectors;

public class TestbenchGenerator {

    public static String generate(List<LogicalGate> gates) {

        List<LogicalGate> inputs = gates.stream()
                .filter(g -> g.getType().equals("INPUT"))
                .toList();

        List<LogicalGate> outputs = gates.stream()
                .filter(g -> g.getType().equals("OUTPUT"))
                .toList();

        if (inputs.isEmpty() || outputs.isEmpty())
            return "// Need at least one INPUT and one OUTPUT.";

        String inputRegs = inputs.stream()
                .map(g -> "reg " + g.getName() + ";")
                .collect(Collectors.joining("\n"));

        String outputWires = outputs.stream()
                .map(g -> "wire " + g.getName() + ";")
                .collect(Collectors.joining("\n"));

        String portConnections = inputs.stream()
                .map(g -> "." + g.getName() + "(" + g.getName() + ")")
                .collect(Collectors.joining(",\n    "));

        portConnections += ",\n    " + outputs.stream()
                .map(g -> "." + g.getName() + "(" + g.getName() + ")")
                .collect(Collectors.joining(",\n    "));

        StringBuilder stimulus = new StringBuilder();

        int combinations = 1 << inputs.size();

        for (int i = 0; i < combinations; i++) {
            stimulus.append("#10 ");
            for (int j = 0; j < inputs.size(); j++) {
                int value = (i >> j) & 1;
                stimulus.append(inputs.get(j).getName())
                        .append(" = ")
                        .append(value)
                        .append("; ");
            }
            stimulus.append("\n");
        }

        stimulus.append("#10 $finish;");

        return """
                `timescale 1ns/1ps

                module lumina_tb;

                %s

                %s

                lumina uut(
                    %s
                );

                initial begin
                %s
                end

                endmodule
                """.formatted(inputRegs, outputWires, portConnections, stimulus);
    }
}
