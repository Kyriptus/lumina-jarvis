package com.lumina;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class KMapGenerator {

    private static final int[] GRAY2 = {0, 1, 3, 2};
    private static final int[] GRAY4 = {0, 1, 3, 2};  

    public static class KMapResult {
        public final int        numVars;
        public final int[]      minterms;      
        public final List<Group> groups;        
        public final String     equation;       
        public final List<String> inputNames;
        public final String     outputName;

        public KMapResult(int numVars, int[] minterms, List<Group> groups,
                          String equation, List<String> inputNames, String outputName) {
            this.numVars    = numVars;
            this.minterms   = minterms;
            this.groups     = groups;
            this.equation   = equation;
            this.inputNames = inputNames;
            this.outputName = outputName;
        }
    }

    public static class Group {
        public final Set<Integer> cells;   
        public final String       term;    
        public final int          colorIndex;

        public Group(Set<Integer> cells, String term, int colorIndex) {
            this.cells      = cells;
            this.term       = term;
            this.colorIndex = colorIndex;
        }
    }

    public static KMapResult generate(List<LogicalGate> gates) {
        List<LogicalGate> inputs = gates.stream()
                .filter(g -> g.getType().equals("INPUT")).toList();
        List<LogicalGate> outputs = gates.stream()
                .filter(g -> g.getType().equals("OUTPUT")).toList();

        if (inputs.isEmpty() || outputs.isEmpty())
            return null;

        int n = inputs.size();
        if (n > 4) return null;

        int total = 1 << n;
        int[] minterms = new int[total];

        for (int i = 0; i < total; i++) {
            for (int j = 0; j < n; j++) {
                inputs.get(j).setValue(((i >> j) & 1) == 1);
            }
            for (LogicalGate g : gates) g.evaluate();
            minterms[i] = outputs.get(0).getValue() ? 1 : 0;
        }

        List<Group> groups = findGroups(minterms, n, inputs);

        String equation = buildEquation(groups, outputs.get(0).getName());

        List<String> inputNames = inputs.stream().map(LogicalGate::getName).toList();

        return new KMapResult(n, minterms, groups, equation,
                inputNames, outputs.get(0).getName());
    }

    private static List<Group> findGroups(int[] minterms, int n, List<LogicalGate> inputs) {
        List<Group> groups = new ArrayList<>();
        int total = 1 << n;

        List<Integer> ones = new ArrayList<>();
        for (int i = 0; i < total; i++)
            if (minterms[i] == 1) ones.add(i);

        if (ones.isEmpty()) return groups;

        Set<Integer> covered = new HashSet<>();
        int colorIdx = 0;

        for (int size = Math.min(8, total); size >= 1; size /= 2) {
            for (int start = 0; start < total; start++) {
                Set<Integer> group = tryGroup(start, size, n, minterms);
                if (group == null) continue;

                boolean hasNew = group.stream().anyMatch(c -> !covered.contains(c));
                if (hasNew) {
                    String term = buildTerm(group, n, inputs);
                    groups.add(new Group(group, term, colorIdx++));
                    covered.addAll(group);
                }
            }
        }

        return groups;
    }

    private static Set<Integer> tryGroup(int start, int size, int n, int[] minterms) {
        int total = 1 << n;
        Set<Integer> cells = new HashSet<>();

        if (size == 1) {
            if (minterms[start] == 1) { cells.add(start); return cells; }
            return null;
        }

        int bits = Integer.numberOfTrailingZeros(size);
        for (int mask = 0; mask < (1 << n); mask++) {
            if (Integer.bitCount(mask) != bits) continue;
            boolean valid = true;
            Set<Integer> candidate = new HashSet<>();
            for (int sub = 0; sub < size; sub++) {
                int cell = start;
                int subCopy = sub;
                for (int bit = 0; bit < n; bit++) {
                    if ((mask & (1 << bit)) != 0) {
                        if ((subCopy & 1) != 0) cell ^= (1 << bit);
                        subCopy >>= 1;
                    }
                }
                cell = cell % total;
                if (minterms[cell] != 1) { valid = false; break; }
                candidate.add(cell);
            }
            if (valid && candidate.size() == size) return candidate;
        }
        return null;
    }

    private static String buildTerm(Set<Integer> group, int n, List<LogicalGate> inputs) {
        if (group.isEmpty()) return "0";

        int first = group.iterator().next();
        int constant = (1 << n) - 1;
        int value    = first;

        for (int cell : group) {
            int diff = first ^ cell;
            constant &= ~diff;
        }

        if (constant == 0) return "1";

        StringBuilder sb = new StringBuilder();
        for (int i = n - 1; i >= 0; i--) {
            if ((constant & (1 << i)) != 0) {
                String varName = inputs.get(n - 1 - i).getName();
                if ((value & (1 << i)) == 0)
                    sb.append(varName).append("'");
                else
                    sb.append(varName);
            }
        }
        return sb.toString();
    }

    private static String buildEquation(List<Group> groups, String outputName) {
        if (groups.isEmpty()) return outputName + " = 0";

        for (Group g : groups)
            if (g.term.equals("1")) return outputName + " = 1";

        StringBuilder sb = new StringBuilder(outputName + " = ");
        for (int i = 0; i < groups.size(); i++) {
            if (i > 0) sb.append(" + ");
            sb.append(groups.get(i).term);
        }
        return sb.toString();
    }
}