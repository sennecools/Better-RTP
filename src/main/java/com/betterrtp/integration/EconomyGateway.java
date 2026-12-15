package com.betterrtp.integration;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

interface EconomyGateway {

    EconomyGateway ABSENT = new EconomyGateway() {
        @Override
        public boolean installed() {
            return false;
        }

        @Override
        public long scale() {
            throw new IllegalStateException("no economy installed");
        }

        @Override
        public String format(long minor) {
            throw new IllegalStateException("no economy installed");
        }

        @Override
        public long balance(UUID player) {
            throw new IllegalStateException("no economy installed");
        }

        @Override
        public CompletableFuture<Outcome> withdraw(UUID player, long minor, String reason, String key) {
            return CompletableFuture.failedFuture(new IllegalStateException("no economy installed"));
        }

        @Override
        public CompletableFuture<Outcome> deposit(UUID player, long minor, String reason, String key) {
            return CompletableFuture.failedFuture(new IllegalStateException("no economy installed"));
        }
    };

    boolean installed();

    /** Minor units per whole coin; throws IllegalStateException when the economy is not running or unreadable. */
    long scale();

    String format(long minor);

    long balance(UUID player);

    CompletableFuture<Outcome> withdraw(UUID player, long minor, String reason, String key);

    CompletableFuture<Outcome> deposit(UUID player, long minor, String reason, String key);

    record Outcome(String status, String type, long amount) {
    }
}
