package com.thebeyond.api.event;

import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.Event;
import org.jetbrains.annotations.ApiStatus;

@ApiStatus.Experimental
public abstract class BeyondServerLifecycleEvent extends Event {
    protected final MinecraftServer server;
    protected final boolean beyondTerrainActive;

    protected BeyondServerLifecycleEvent(MinecraftServer server, boolean beyondTerrainActive) {
        this.server = server;
        this.beyondTerrainActive = beyondTerrainActive;
    }

    public MinecraftServer getServer() { return server; }

    public boolean isBeyondTerrainActive() { return beyondTerrainActive; }

    public static class AboutToStart extends BeyondServerLifecycleEvent {
        public AboutToStart(MinecraftServer server, boolean beyondTerrainActive) {
            super(server, beyondTerrainActive);
        }
    }

    public static class Stopped extends BeyondServerLifecycleEvent {
        public Stopped(MinecraftServer server, boolean beyondTerrainActive) {
            super(server, beyondTerrainActive);
        }
    }
}
