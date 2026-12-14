package me.kitakeyos.j2me.infrastructure.network;

import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import me.kitakeyos.j2me.domain.network.model.SocketRoute;
import me.kitakeyos.j2me.domain.network.repository.SocketOpener;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/**
 * Opens real TCP connections with {@code java.net}.
 * <p>
 * Proxies are negotiated here, per connection, rather than through
 * {@code java.net.Authenticator}: that one is process-global, so two
 * instances behind proxies with different accounts would overwrite each
 * other's credentials. SOCKS5 (RFC 1928/1929) and HTTP {@code CONNECT} are
 * spoken by hand, which also sidesteps the JDK disabling Basic auth for
 * HTTP tunnels.
 */
public class PlainSocketOpener implements SocketOpener {

    static final int CONNECT_TIMEOUT_MS = 15_000;

    @Override
    public Socket open(SocketRoute route) throws IOException {
        ProxySettings proxy = route.getProxy();
        if (proxy == null) {
            return new Socket(route.getTargetHost(), route.getTargetPort());
        }
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(proxy.getHost(), proxy.getPort()), CONNECT_TIMEOUT_MS);
            socket.setSoTimeout(CONNECT_TIMEOUT_MS);
            if (proxy.getType() == ProxySettings.Type.SOCKS) {
                socks5Connect(socket.getInputStream(), socket.getOutputStream(), proxy,
                        route.getTargetHost(), route.getTargetPort());
            } else {
                httpConnect(socket.getInputStream(), socket.getOutputStream(), proxy,
                        route.getTargetHost(), route.getTargetPort());
            }
            socket.setSoTimeout(0);
            return socket;
        } catch (IOException e) {
            socket.close();
            throw new IOException("Proxy " + proxy.describe() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Plain http:// through an HTTP proxy carries credentials in a header.
     * HTTPS through a proxy and SOCKS with a password cannot be done per
     * connection with {@code URLConnection}; those go through without the
     * credentials and the proxy will usually refuse them.
     */
    @Override
    public URLConnection openUrl(URL url, ProxySettings proxy) throws IOException {
        if (proxy == null) {
            return url.openConnection();
        }
        Proxy.Type type = proxy.getType() == ProxySettings.Type.SOCKS ? Proxy.Type.SOCKS : Proxy.Type.HTTP;
        URLConnection connection = url.openConnection(
                new Proxy(type, new InetSocketAddress(proxy.getHost(), proxy.getPort())));
        if (proxy.hasAuthentication() && type == Proxy.Type.HTTP) {
            connection.setRequestProperty("Proxy-Authorization", basic(proxy));
        }
        return connection;
    }

    static void socks5Connect(InputStream rawIn, OutputStream out, ProxySettings proxy, String host, int port)
            throws IOException {
        DataInputStream in = new DataInputStream(rawIn);
        boolean auth = proxy.hasAuthentication();
        // Greeting: version 5, offered methods (0 = none, 2 = username/password)
        out.write(auth ? new byte[]{5, 2, 0, 2} : new byte[]{5, 1, 0});
        out.flush();
        if (in.readUnsignedByte() != 5) {
            throw new IOException("not a SOCKS5 proxy");
        }
        int method = in.readUnsignedByte();
        if (method == 2) {
            if (!auth) {
                throw new IOException("proxy requires a username and password");
            }
            byte[] user = proxy.getUsername().getBytes(StandardCharsets.UTF_8);
            byte[] pass = (proxy.getPassword() == null ? "" : proxy.getPassword()).getBytes(StandardCharsets.UTF_8);
            ByteArrayOutputStream req = new ByteArrayOutputStream();
            req.write(1);
            req.write(user.length);
            req.write(user);
            req.write(pass.length);
            req.write(pass);
            out.write(req.toByteArray());
            out.flush();
            in.readUnsignedByte(); // subnegotiation version
            if (in.readUnsignedByte() != 0) {
                throw new IOException("authentication rejected");
            }
        } else if (method != 0) {
            throw new IOException("no acceptable authentication method");
        }

        byte[] hostBytes = host.getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream req = new ByteArrayOutputStream();
        req.write(new byte[]{5, 1, 0, 3}); // CONNECT, domain name address
        req.write(hostBytes.length);
        req.write(hostBytes);
        req.write((port >> 8) & 0xFF);
        req.write(port & 0xFF);
        out.write(req.toByteArray());
        out.flush();

        if (in.readUnsignedByte() != 5) {
            throw new IOException("bad SOCKS5 reply");
        }
        int reply = in.readUnsignedByte();
        if (reply != 0) {
            throw new IOException("connect refused by proxy (SOCKS reply " + reply + ")");
        }
        in.readUnsignedByte(); // reserved
        int addressType = in.readUnsignedByte();
        int skip;
        if (addressType == 1) {
            skip = 4;
        } else if (addressType == 4) {
            skip = 16;
        } else if (addressType == 3) {
            skip = in.readUnsignedByte();
        } else {
            throw new IOException("bad SOCKS5 address type " + addressType);
        }
        in.readFully(new byte[skip + 2]); // bound address + port
    }

    static void httpConnect(InputStream in, OutputStream out, ProxySettings proxy, String host, int port)
            throws IOException {
        StringBuilder request = new StringBuilder()
                .append("CONNECT ").append(host).append(':').append(port).append(" HTTP/1.1\r\n")
                .append("Host: ").append(host).append(':').append(port).append("\r\n");
        if (proxy.hasAuthentication()) {
            request.append("Proxy-Authorization: ").append(basic(proxy)).append("\r\n");
        }
        request.append("\r\n");
        out.write(request.toString().getBytes(StandardCharsets.ISO_8859_1));
        out.flush();

        String status = readLine(in);
        // Drain headers byte by byte so no tunnel data is swallowed
        while (!readLine(in).isEmpty()) {
            // ignore
        }
        String[] parts = status.split(" ", 3);
        if (parts.length < 2 || !parts[1].equals("200")) {
            throw new IOException("CONNECT refused: " + status);
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != -1 && b != '\n') {
            if (b != '\r') {
                line.write(b);
            }
            if (line.size() > 8192) {
                throw new IOException("proxy response line too long");
            }
        }
        if (b == -1 && line.size() == 0) {
            throw new IOException("proxy closed the connection");
        }
        return line.toString("ISO-8859-1");
    }

    private static String basic(ProxySettings proxy) {
        String pair = proxy.getUsername() + ":" + (proxy.getPassword() == null ? "" : proxy.getPassword());
        return "Basic " + Base64.getEncoder().encodeToString(pair.getBytes(StandardCharsets.UTF_8));
    }
}
