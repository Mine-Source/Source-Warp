package dev.sourcewarp.util;

import java.util.function.Predicate;

/**
 * Tiny condition language used by menu requirements.
 * <pre>
 *   perm sourcewarp.admin        !perm some.node
 *   &lt;page&gt; &gt; 1                 (operators: == != &gt; &gt;= &lt; &lt;= contains !contains)
 *   a &amp;&amp; b                       (all must hold; "||" is also supported, lowest precedence)
 * </pre>
 * Placeholders must already be resolved. An empty expression is true. A malformed expression is false.
 */
public final class Conditions {
    private Conditions() { }

    public static boolean evaluate(String expression, Predicate<String> hasPermission) {
        if (expression == null || expression.isBlank()) return true;
        try {
            for (String orPart : expression.split("\\|\\|")) {
                boolean all = true;
                for (String andPart : orPart.split("&&")) {
                    if (!single(andPart.trim(), hasPermission)) { all = false; break; }
                }
                if (all) return true;
            }
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean single(String expr, Predicate<String> perm) {
        if (expr.isEmpty()) return true;
        if (expr.equalsIgnoreCase("true")) return true;
        if (expr.equalsIgnoreCase("false")) return false;
        if (expr.startsWith("!perm ")) return !perm.test(expr.substring(6).trim());
        if (expr.startsWith("perm ")) return perm.test(expr.substring(5).trim());
        String[] ops = {" !contains ", " contains ", " >= ", " <= ", " == ", " != ", " > ", " < "};
        for (String op : ops) {
            int i = expr.indexOf(op);
            if (i > 0) {
                String l = expr.substring(0, i).trim();
                String r = expr.substring(i + op.length()).trim();
                return compare(l, op.trim(), r);
            }
        }
        throw new IllegalArgumentException("Unknown condition: " + expr);
    }

    private static boolean compare(String l, String op, String r) {
        switch (op) {
            case "==": return numericOrText(l, r) == 0;
            case "!=": return numericOrText(l, r) != 0;
            case "contains": return l.toLowerCase().contains(r.toLowerCase());
            case "!contains": return !l.toLowerCase().contains(r.toLowerCase());
            case ">": return Double.parseDouble(l) > Double.parseDouble(r);
            case ">=": return Double.parseDouble(l) >= Double.parseDouble(r);
            case "<": return Double.parseDouble(l) < Double.parseDouble(r);
            case "<=": return Double.parseDouble(l) <= Double.parseDouble(r);
            default: throw new IllegalArgumentException(op);
        }
    }

    private static int numericOrText(String l, String r) {
        try {
            return Double.compare(Double.parseDouble(l), Double.parseDouble(r));
        } catch (NumberFormatException e) {
            return l.equalsIgnoreCase(r) ? 0 : 1;
        }
    }
}
