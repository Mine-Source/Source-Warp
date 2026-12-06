package dev.sourcewarp.portals;

import dev.sourcewarp.model.PortalCommand;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CommandSafetyTest {
    @Test void blocksPrivilegeEscalationCommandsAndNamespaces() {
        assertTrue(CommandSafety.blocked("op Player", Set.of()));
        assertTrue(CommandSafety.blocked("minecraft:deop Player", Set.of()));
        assertTrue(CommandSafety.blocked("/luckperms user Player permission set x true", Set.of()));
        assertTrue(CommandSafety.blocked("custom:stop", Set.of()));
        assertTrue(CommandSafety.blocked("///op Player", Set.of()), "Repeated leading slashes must not bypass the command gate");
        assertFalse(CommandSafety.blocked("say Welcome", Set.of()));
    }

    @Test void consoleAndOpRequireExplicitSettings() {
        var console = new PortalCommand(PortalCommand.Type.CONSOLE, "say hello");
        var op = new PortalCommand(PortalCommand.Type.OP, "say hello");
        assertEquals(CommandSafety.CONSOLE_OFF, CommandSafety.check(console,
                new CommandSafety.Settings(true, false, false, Set.of())));
        assertEquals(CommandSafety.OP_OFF, CommandSafety.check(op,
                new CommandSafety.Settings(true, true, false, Set.of())));
        assertNull(CommandSafety.check(console, new CommandSafety.Settings(true, true, false, Set.of())));
    }

    @Test void rejectsControlCharactersAndAcceptsClosedPlaceholderExpansion() {
        var bad = new PortalCommand(PortalCommand.Type.CONSOLE, "say hello\nstop");
        assertEquals(CommandSafety.BAD_CHARS, CommandSafety.check(bad,
                new CommandSafety.Settings(true, true, true, Set.of())));
        assertEquals("say Steve world", CommandSafety.expand("say <player> <world>", "Steve",
                "00000000-0000-0000-0000-000000000000", "world", "spawn", 0, 64, 0));
        assertNull(CommandSafety.expand("say <player>", "bad name",
                "00000000-0000-0000-0000-000000000000", "world", "spawn", 0, 64, 0));
    }

    @Test void parsesAndRoundTripsPortalCommands() {
        var parsed = PortalCommand.parseInput("CONSOLE say hello");
        assertEquals(PortalCommand.Type.CONSOLE, parsed.type());
        assertEquals("say hello", parsed.command());
        var list = java.util.List.of(parsed, PortalCommand.parseInput("MESSAGE Welcome"));
        assertEquals(list, PortalCommand.deserialize(PortalCommand.serialize(list)));
    }
}
