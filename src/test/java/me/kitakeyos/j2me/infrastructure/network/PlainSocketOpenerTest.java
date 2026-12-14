package me.kitakeyos.j2me.infrastructure.network;

import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class PlainSocketOpenerTest {

    private static final ProxySettings SOCKS_A = new ProxySettings(ProxySettings.Type.SOCKS, "p", 1080, "alice", "pa");
    private static final ProxySettings HTTP_B = new ProxySettings(ProxySettings.Type.HTTP, "p", 8080, "bob", "pb");

    @Test
    public void socks5SendsItsOwnCredentialsAndTheTarget() throws IOException {
        byte[] reply = {
                5, 2,                       // method: username/password
                1, 0,                       // auth ok
                5, 0, 0, 1, 1, 2, 3, 4, 0, 80 // connected, bound IPv4 + port
        };
        ByteArrayOutputStream sent = new ByteArrayOutputStream();
        ByteArrayInputStream in = new ByteArrayInputStream(concat(reply, "DATA".getBytes()));

        PlainSocketOpener.socks5Connect(in, sent, SOCKS_A, "game.com", 443);

        byte[] expected = concat(
                new byte[] { 5, 2, 0, 2 },
                new byte[] { 1, 5 }, "alice".getBytes(), new byte[] { 2 }, "pa".getBytes(),
                new byte[] { 5, 1, 0, 3, 8 }, "game.com".getBytes(), new byte[] { 1, (byte) 187 });
        assertArrayEquals(expected, sent.toByteArray());
        assertEquals("tunnel data is left unread", 'D', in.read());
    }

    @Test
    public void socks5RejectedAuthFails() {
        byte[] reply = { 5, 2, 1, 1 };
        try {
            PlainSocketOpener.socks5Connect(new ByteArrayInputStream(reply), new ByteArrayOutputStream(), SOCKS_A,
                    "game.com", 80);
            fail();
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("rejected"));
        }
    }

    @Test
    public void httpConnectSendsBasicAuthAndKeepsTunnelData() throws IOException {
        ByteArrayOutputStream sent = new ByteArrayOutputStream();
        ByteArrayInputStream in = new ByteArrayInputStream(
                "HTTP/1.1 200 Connection established\r\nVia: x\r\n\r\nDATA".getBytes(StandardCharsets.ISO_8859_1));

        PlainSocketOpener.httpConnect(in, sent, HTTP_B, "game.com", 443);

        String request = new String(sent.toByteArray(), StandardCharsets.ISO_8859_1);
        assertTrue(request.startsWith("CONNECT game.com:443 HTTP/1.1\r\n"));
        assertTrue(request.contains("Proxy-Authorization: Basic "
                + Base64.getEncoder().encodeToString("bob:pb".getBytes(StandardCharsets.UTF_8)) + "\r\n"));
        byte[] rest = new byte[4];
        assertEquals(4, in.read(rest));
        assertArrayEquals("DATA".getBytes(), rest);
    }

    @Test
    public void httpConnectRefusedFails() {
        ByteArrayInputStream in = new ByteArrayInputStream(
                "HTTP/1.1 407 Proxy Authentication Required\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
        try {
            PlainSocketOpener.httpConnect(in, new ByteArrayOutputStream(), HTTP_B, "game.com", 443);
            fail();
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("407"));
        }
    }

    private static byte[] concat(byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) {
            n += p.length;
        }
        byte[] all = Arrays.copyOf(parts[0], n);
        int at = parts[0].length;
        for (int i = 1; i < parts.length; i++) {
            System.arraycopy(parts[i], 0, all, at, parts[i].length);
            at += parts[i].length;
        }
        return all;
    }
}
