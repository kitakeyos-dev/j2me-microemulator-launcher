package me.kitakeyos.j2me.domain.network.repository;

import me.kitakeyos.j2me.domain.network.model.ProxySettings;
import me.kitakeyos.j2me.domain.network.model.SocketRoute;

import java.io.IOException;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;

/**
 * Opens the real connection once the route is decided.
 */
public interface SocketOpener {

    /** A TCP connection to the route's target, through its proxy if it has one. */
    Socket open(SocketRoute route) throws IOException;

    /** An HTTP(S) connection to {@code url}, through {@code proxy} when not null. */
    URLConnection openUrl(URL url, ProxySettings proxy) throws IOException;
}
