package me.kitakeyos.j2me.domain.network.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RedirectionRuleTest {

    private static SocketRoute route(String app, String profile, String host, int port) {
        return new SocketRoute(1, new RouteContext(app, profile, null), host, port);
    }

    @Test
    public void wildcardHostAndAnyPort() {
        RedirectionRule rule = new RedirectionRule("*.game.com", 0, "127.0.0.1", 0);
        assertTrue(rule.matches(route("a", "p", "s1.GAME.com", 1234)));
        assertFalse(rule.matches(route("a", "p", "game.com", 1234)));
        assertFalse(rule.matches(route("a", "p", "s1.game.com.evil", 1234)));

        SocketRoute r = route("a", "p", "s1.game.com", 1234);
        rule.apply(r);
        assertEquals("127.0.0.1", r.getTargetHost());
        assertEquals("target port 0 keeps the port", 1234, r.getTargetPort());
    }

    @Test
    public void dotsAreLiteral() {
        assertFalse(new RedirectionRule("a.b", 80, "x", 1).matches(route("a", "p", "axb", 80)));
    }

    @Test
    public void exactPortAndScope() {
        RedirectionRule rule = new RedirectionRule("h", 80, "x", 81);
        rule.setScope("game", "profile1");
        assertTrue(rule.matches(route("game", "profile1", "h", 80)));
        assertFalse(rule.matches(route("game", "profile2", "h", 80)));
        assertFalse(rule.matches(route("other", "profile1", "h", 80)));
        assertFalse(rule.matches(route("game", "profile1", "h", 81)));

        rule.setScope("game", null);
        assertTrue(rule.matches(route("game", "profile2", "h", 80)));
        rule.setScope(null, "ignored without a game");
        assertNull(rule.getScopeProfileId());
        assertTrue(rule.matches(route("other", "x", "h", 80)));

        rule.setEnabled(false);
        assertFalse(rule.matches(route("other", "x", "h", 80)));
    }
}
