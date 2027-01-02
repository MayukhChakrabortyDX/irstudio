package irstudio.core.adapters.world;

/**
 * Server-side block and heightmap access used by {@code TerrainGrader}.
 */
public interface IServerWorld {
    int getMinBuildHeight();

    int getMaxBuildHeight();

    int getSurfaceHeight(int wx, int wz);

    boolean isRailBlock(int wx, int y, int wz);

    boolean isAir(int wx, int y, int wz);

    boolean isAirOrFluid(int wx, int y, int wz);

    boolean isOverburdenOrFluid(int wx, int y, int wz);

    boolean isClearableFoliage(int wx, int y, int wz);

    boolean isNaturalRock(int wx, int y, int wz);

    IGradingPalette resolvePalette(int wx, int y, int wz);

    void setAir(int wx, int y, int wz);

    void setSurface(int wx, int y, int wz, IGradingPalette palette);

    void setSubFill(int wx, int y, int wz, IGradingPalette palette);

    void setDeepFill(int wx, int y, int wz, IGradingPalette palette);

    boolean canGradeTerrain();

    boolean isChunkForced(int cx, int cz);

    void setChunkForced(int cx, int cz, boolean forced);

    void loadChunk(int cx, int cz);
}
