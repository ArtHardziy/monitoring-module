package io.github.monitoring.support;

import java.lang.reflect.Method;

import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.lang.Nullable;

/**
 * Evaluates SpEL expressions against a method invocation, exposing each argument by its
 * parameter name plus {@code #result} and {@code #args}.
 *
 * <p>Expressions are parsed once and cached implicitly by reuse at the call site; the
 * evaluation context is cheap to build per invocation.
 */
public class SpelEvaluator {

    private final ExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer parameterNameDiscoverer = new DefaultParameterNameDiscoverer();

    /**
     * Evaluate {@code expression} and return the raw result, or {@code null} when the
     * expression is blank.
     */
    @Nullable
    public Object evaluate(String expression, Method method, Object[] args, @Nullable Object result) {
        if (expression == null || expression.isBlank()) {
            return null;
        }
        EvaluationContext context = buildContext(method, args, result);
        Expression parsed = parser.parseExpression(expression);
        return parsed.getValue(context);
    }

    /** Evaluate {@code expression} and coerce the result to a {@link String} for use as a tag value. */
    public String evaluateAsString(String expression, Method method, Object[] args, @Nullable Object result) {
        Object value = evaluate(expression, method, args, result);
        return value == null ? "unknown" : value.toString();
    }

    /**
     * Evaluate {@code expression} and coerce the result to a {@code double}. Returns
     * {@code NaN} when the value is {@code null} or not numeric, signalling "do not record".
     */
    public double evaluateAsDouble(String expression, Method method, Object[] args, @Nullable Object result) {
        Object value = evaluate(expression, method, args, result);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return Double.NaN;
            }
        }
        return Double.NaN;
    }

    private EvaluationContext buildContext(Method method, Object[] args, @Nullable Object result) {
        StandardEvaluationContext context = new StandardEvaluationContext();
        context.setVariable("args", args);
        context.setVariable("result", result);
        String[] names = parameterNameDiscoverer.getParameterNames(method);
        if (names != null) {
            for (int i = 0; i < names.length && i < args.length; i++) {
                context.setVariable(names[i], args[i]);
            }
        }
        return context;
    }
}
