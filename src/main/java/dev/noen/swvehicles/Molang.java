package dev.noen.swvehicles;

import java.util.Map;

/** Подмножество Molang из анимаций техники: числа, переменные, + - * /, скобки, math.*. Углы в градусах. */
public final class Molang {
    public interface Expr { float eval(Map<String, Float> vars); }

    private final String s;
    private int i;

    private Molang(String s) { this.s = s; }

    public static Expr parse(String text) {
        Molang p = new Molang(text.replace(" ", "").toLowerCase(java.util.Locale.ROOT));
        Expr e = p.sum();
        if (p.i != p.s.length()) throw new IllegalArgumentException("Molang: " + text);
        return e;
    }

    private boolean eat(char c) {
        if (i < s.length() && s.charAt(i) == c) { i++; return true; }
        return false;
    }

    private Expr sum() {
        Expr a = product();
        while (true) {
            Expr l = a;
            if (eat('+')) { Expr r = product(); a = v -> l.eval(v) + r.eval(v); }
            else if (eat('-')) { Expr r = product(); a = v -> l.eval(v) - r.eval(v); }
            else return a;
        }
    }

    private Expr product() {
        Expr a = unary();
        while (true) {
            Expr l = a;
            if (eat('*')) { Expr r = unary(); a = v -> l.eval(v) * r.eval(v); }
            else if (eat('/')) {
                Expr r = unary();
                a = v -> { float d = r.eval(v); return d == 0 ? 0 : l.eval(v) / d; };
            } else return a;
        }
    }

    private Expr unary() {
        if (eat('-')) { Expr a = unary(); return v -> -a.eval(v); }
        if (eat('(')) { Expr a = sum(); require(')'); return a; }
        int start = i;
        if (i < s.length() && Character.isDigit(s.charAt(i))) {
            while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
            float n = Float.parseFloat(s.substring(start, i));
            return v -> n;
        }
        while (i < s.length() && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_' || s.charAt(i) == '.')) i++;
        String name = s.substring(start, i);
        if (name.isEmpty()) throw new IllegalArgumentException("Molang: " + s);
        if (name.startsWith("math.")) return function(name.substring(5));
        String key = name.substring(name.indexOf('.') + 1);
        if (key.equals("property")) { // q.property('fighter:heat')
            require('(');
            int from = i + 1, to = s.indexOf('\'', from);
            String property = s.substring(from, to);
            i = to + 1;
            require(')');
            return v -> v.getOrDefault(property, 0f);
        }
        return v -> v.getOrDefault(key, 0f);
    }

    private Expr function(String name) {
        require('(');
        Expr a = sum();
        Expr b = eat(',') ? sum() : null;
        require(')');
        return switch (name) {
            case "cos" -> v -> (float) Math.cos(Math.toRadians(a.eval(v)));
            case "sin" -> v -> (float) Math.sin(Math.toRadians(a.eval(v)));
            case "abs" -> v -> Math.abs(a.eval(v));
            case "sqrt" -> v -> (float) Math.sqrt(Math.max(0, a.eval(v)));
            case "min" -> v -> Math.min(a.eval(v), b.eval(v));
            case "max" -> v -> Math.max(a.eval(v), b.eval(v));
            default -> throw new IllegalArgumentException("Molang: math." + name);
        };
    }

    private void require(char c) {
        if (!eat(c)) throw new IllegalArgumentException("Molang: ждали " + c + " в " + s);
    }
}
