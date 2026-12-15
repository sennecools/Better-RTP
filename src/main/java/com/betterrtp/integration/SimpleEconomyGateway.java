package com.betterrtp.integration;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reflective bridge to com.simpleeconomy.api; every failure surfaces as an exception, never as a charge-free success. */
final class SimpleEconomyGateway implements EconomyGateway {

    static final String API = "com.simpleeconomy.api.SimpleEconomyAPI";
    static final String RESULT = "com.simpleeconomy.api.TransactionResult";
    private static final Pattern SMALLEST_UNIT = Pattern.compile("(?<![0-9.,])(?:0\\.(0{0,5})1|1)(?![0-9.,])");

    private final Method getIfAvailable;
    private final Method getBalance;
    private final Method format;
    private final Method withdraw;
    private final Method deposit;
    private final Method status;
    private final Method type;
    private final Method amount;

    SimpleEconomyGateway(Class<?> api, Class<?> result) throws NoSuchMethodException {
        getIfAvailable = api.getMethod("getIfAvailable");
        getBalance = api.getMethod("getBalance", UUID.class);
        format = api.getMethod("format", long.class);
        withdraw = api.getMethod("withdraw", UUID.class, long.class, String.class, String.class);
        deposit = api.getMethod("deposit", UUID.class, long.class, String.class, String.class);
        status = result.getMethod("status");
        type = result.getMethod("type");
        amount = result.getMethod("amount");
    }

    /** ABSENT when the mod is not installed; when installed, a missing or changed API rejects every charge. */
    static EconomyGateway load(ClassLoader loader, boolean installed) {
        if (!installed) {
            return ABSENT;
        }
        try {
            return new SimpleEconomyGateway(Class.forName(API, false, loader), Class.forName(RESULT, false, loader));
        } catch (ReflectiveOperationException | LinkageError incompatible) {
            return new Broken(incompatible);
        }
    }

    @Override
    public boolean installed() {
        return true;
    }

    @Override
    public long scale() {
        return scaleOf((String) invoke(format, api(), 1L));
    }

    @Override
    public String format(long minor) {
        return (String) invoke(format, api(), minor);
    }

    @Override
    public long balance(UUID player) {
        return (Long) invoke(getBalance, api(), player);
    }

    @Override
    public CompletableFuture<Outcome> withdraw(UUID player, long minor, String reason, String key) {
        return write(withdraw, player, minor, reason, key);
    }

    @Override
    public CompletableFuture<Outcome> deposit(UUID player, long minor, String reason, String key) {
        return write(deposit, player, minor, reason, key);
    }

    /** Minor units per whole unit from the formatted smallest amount ("0.01 coins", "$1"); separators are fixed by contract. */
    static long scaleOf(String formattedOne) {
        Matcher matcher = SMALLEST_UNIT.matcher(formattedOne);
        if (!matcher.find()) {
            throw new IllegalStateException("cannot read currency decimals from " + formattedOne);
        }
        String zeros = matcher.group(1);
        long scale = 1L;
        for (int digit = 0; zeros != null && digit <= zeros.length(); digit++) {
            scale *= 10L;
        }
        if (matcher.find()) {
            throw new IllegalStateException("ambiguous currency format " + formattedOne);
        }
        return scale;
    }

    private CompletableFuture<Outcome> write(Method method, UUID player, long minor, String reason, String key) {
        try {
            return ((CompletableFuture<?>) invoke(method, api(), player, minor, reason, key)).thenApply(this::outcome);
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private Outcome outcome(Object result) {
        return new Outcome(
                ((Enum<?>) invoke(status, result)).name(),
                ((Enum<?>) invoke(type, result)).name(),
                (Long) invoke(amount, result));
    }

    private Object api() {
        Optional<?> current = (Optional<?>) invoke(getIfAvailable, null);
        return current.orElseThrow(() -> new IllegalStateException("SimpleEconomy is not running"));
    }

    private static Object invoke(Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw new CompletionException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("SimpleEconomy API is not accessible", e);
        }
    }

    private record Broken(Throwable cause) implements EconomyGateway {

        @Override
        public boolean installed() {
            return true;
        }

        @Override
        public long scale() {
            throw failure();
        }

        @Override
        public String format(long minor) {
            throw failure();
        }

        @Override
        public long balance(UUID player) {
            throw failure();
        }

        @Override
        public CompletableFuture<Outcome> withdraw(UUID player, long minor, String reason, String key) {
            return CompletableFuture.failedFuture(failure());
        }

        @Override
        public CompletableFuture<Outcome> deposit(UUID player, long minor, String reason, String key) {
            return CompletableFuture.failedFuture(failure());
        }

        private IllegalStateException failure() {
            return new IllegalStateException("incompatible SimpleEconomy API", cause);
        }
    }
}
