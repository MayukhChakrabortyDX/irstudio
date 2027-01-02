package irstudio.core.adapters.world;

import java.io.File;

/**
 * Abstraction over client-side world context, chunk terrain sampling, and logging
 * used by {@code MapRegionCache}.
 */
public interface IClientWorldAdapter {
    boolean hasWorld();

    /**
     * Returns a sanitized world+dimension cache key ({@code sp_<level>_<dim>},
     * {@code mp_<ip>_<dim>}, or {@code world_<dim>}), or {@code null} if no world is loaded.
     */
    String getWorldCacheKey();

    File getGameDirectory();

    int getEffectiveRenderDistance();

    int getMinBuildHeight();

    boolean isChunkLoaded(int cx, int cz);

    /**
     * Live chunk fallback scan (skipping air, leaves, logs, wart blocks, and non-fluid
     * replaceable blocks) returning {@code y + 1}, or {@code fallbackY} if chunk is unloaded/empty.
     */
    int sampleTrackY(int wx, int wz, int fallbackY);

    /**
     * Samples a 16x16 chunk into the caller-provided 256-element arrays indexed by
     * {@code (lz << 4) | lx}. Returns {@code false} if the chunk is not loaded.
     */
    boolean sampleChunk(int cx, int cz, int fallbackY, int railTint, int emptyColor, int lavaColor,
                        int[] outArgb, short[] outSurfaceY, short[] outGroundY, byte[] outWaterDepth);

    void clearBlockColorCache();

    void logWarn(String message);
}
