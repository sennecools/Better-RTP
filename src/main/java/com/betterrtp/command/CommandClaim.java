package com.betterrtp.command;

import com.mojang.brigadier.CommandDispatcher;

final class CommandClaim {
    private CommandClaim() {
    }

    /** Whether {@code name} may be registered; the caller must register it right away if a foreign one was evicted. */
    static <S> boolean claim(CommandDispatcher<S> dispatcher, String name, boolean override) {
        if (dispatcher.getRoot().getChild(name) == null) {
            return true;
        }
        if (!override) {
            return false;
        }
        // Registering a taken name merges into the old node, which would keep its arguments and permission check.
        dispatcher.getRoot().getChildren().removeIf(node -> node.getName().equals(name));
        return true;
    }
}
