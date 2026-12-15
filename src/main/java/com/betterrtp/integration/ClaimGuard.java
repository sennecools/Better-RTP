package com.betterrtp.integration;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** FTB Chunks claim check: every claimed chunk is denied, and any doubt while FTB Chunks is installed denies too. */
final class ClaimGuard {

    static final String API = "dev.ftb.mods.ftbchunks.api.FTBChunksAPI";
    static final String POS = "dev.ftb.mods.ftblibrary.math.ChunkDimPos";

    private enum State { ABSENT, READY, BROKEN }

    private final State state;
    private final MethodHandle api;
    private final MethodHandle managerLoaded;
    private final MethodHandle manager;
    private final MethodHandle getChunk;
    private final MethodHandle newPos;

    private ClaimGuard(State state, MethodHandle api, MethodHandle managerLoaded, MethodHandle manager,
                       MethodHandle getChunk, MethodHandle newPos) {
        this.state = state;
        this.api = api;
        this.managerLoaded = managerLoaded;
        this.manager = manager;
        this.getChunk = getChunk;
        this.newPos = newPos;
    }

    static ClaimGuard load(ClassLoader loader, boolean installed) {
        if (!installed) {
            return new ClaimGuard(State.ABSENT, null, null, null, null, null);
        }
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> entry = Class.forName(API, false, loader);
            Class<?> apiType = Class.forName(API + "$API", false, loader);
            Class<?> managerType = Class.forName("dev.ftb.mods.ftbchunks.api.ClaimedChunkManager", false, loader);
            Class<?> chunkType = Class.forName("dev.ftb.mods.ftbchunks.api.ClaimedChunk", false, loader);
            Class<?> posType = Class.forName(POS, false, loader);
            return new ClaimGuard(State.READY,
                    lookup.findStatic(entry, "api", MethodType.methodType(apiType)),
                    lookup.findVirtual(apiType, "isManagerLoaded", MethodType.methodType(boolean.class)),
                    lookup.findVirtual(apiType, "getManager", MethodType.methodType(managerType)),
                    lookup.findVirtual(managerType, "getChunk", MethodType.methodType(chunkType, posType)),
                    lookup.findConstructor(posType, MethodType.methodType(void.class, ResourceKey.class, int.class, int.class)));
        } catch (ReflectiveOperationException | LinkageError incompatible) {
            return new ClaimGuard(State.BROKEN, null, null, null, null, null);
        }
    }

    boolean allowed(ServerLevel world, int blockX, int blockZ) {
        return switch (state) {
            case ABSENT -> true;
            case BROKEN -> false;
            case READY -> unclaimed(world.dimension(), blockX >> 4, blockZ >> 4);
        };
    }

    private boolean unclaimed(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        try {
            Object instance = api.invoke();
            if (instance == null || !(boolean) managerLoaded.invoke(instance)) {
                return false;
            }
            Object claims = manager.invoke(instance);
            return claims != null && getChunk.invoke(claims, newPos.invoke(dimension, chunkX, chunkZ)) == null;
        } catch (Throwable failure) {
            return false;
        }
    }
}
