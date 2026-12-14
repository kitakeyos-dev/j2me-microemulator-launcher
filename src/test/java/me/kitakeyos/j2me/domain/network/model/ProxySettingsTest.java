package me.kitakeyos.j2me.domain.network.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ProxySettingsTest {

    @Test
    public void parsesPoolLines() {
        ProxySettings plain = ProxySettings.parse(" 1.2.3.4:1080 ", ProxySettings.Type.SOCKS);
        assertEquals("1.2.3.4", plain.getHost());
        assertEquals(1080, plain.getPort());
        assertFalse(plain.hasAuthentication());

        ProxySettings auth = ProxySettings.parse("h:8080:user:pa:ss", ProxySettings.Type.HTTP);
        assertEquals("user", auth.getUsername());
        assertEquals("password may contain ':'", "pa:ss", auth.getPassword());
        assertTrue(auth.hasAuthentication());
        assertFalse("describe never shows the password", auth.describe().contains("pa:ss"));
    }

    @Test
    public void rejectsMalformedLines() {
        assertNull(ProxySettings.parse("", ProxySettings.Type.SOCKS));
        assertNull(ProxySettings.parse("host", ProxySettings.Type.SOCKS));
        assertNull(ProxySettings.parse("host:x", ProxySettings.Type.SOCKS));
        assertNull(ProxySettings.parse("host:70000", ProxySettings.Type.SOCKS));
        assertNull(ProxySettings.parse("host:80:user", ProxySettings.Type.SOCKS));
    }
}
