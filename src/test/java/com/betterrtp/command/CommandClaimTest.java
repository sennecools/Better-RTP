package com.betterrtp.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import org.junit.jupiter.api.Test;

import static com.mojang.brigadier.builder.LiteralArgumentBuilder.literal;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandClaimTest {
    private static CommandDispatcher<Object> withForeignRtp() {
        CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        dispatcher.register(literal("rtp").requires(source -> false).executes(context -> 1)
                .then(literal("foreign").executes(context -> 1)));
        dispatcher.register(literal("home").executes(context -> 3));
        return dispatcher;
    }

    @Test
    void freeNameIsClaimable() {
        assertTrue(CommandClaim.claim(new CommandDispatcher<>(), "rtp", false));
    }

    @Test
    void takenNameIsLeftAloneWithoutOverride() {
        CommandDispatcher<Object> dispatcher = withForeignRtp();

        assertFalse(CommandClaim.claim(dispatcher, "rtp", false));
        assertTrue(dispatcher.getRoot().getChild("rtp").getChild("foreign") != null);
    }

    @Test
    void overrideReplacesTheForeignCommandEntirely() throws CommandSyntaxException {
        CommandDispatcher<Object> dispatcher = withForeignRtp();

        assertTrue(CommandClaim.claim(dispatcher, "rtp", true));
        dispatcher.register(literal("rtp").executes(context -> 2));

        assertEquals(2, dispatcher.execute("rtp", new Object()));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("rtp foreign", new Object()));
        assertEquals(3, dispatcher.execute("home", new Object()));
    }
}
