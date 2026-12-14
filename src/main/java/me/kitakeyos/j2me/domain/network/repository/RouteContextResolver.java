package me.kitakeyos.j2me.domain.network.repository;

import me.kitakeyos.j2me.domain.network.model.RouteContext;

/**
 * Maps a running instance to the game, profile and proxy it connects as.
 */
public interface RouteContextResolver {

    /**
     * @return the context, or {@link RouteContext#NONE} for an unknown instance
     */
    RouteContext resolve(int instanceId);
}
