package irstudio.core.adapters.graphics;

/**
 * Platform-agnostic GPU-backed dynamic RGBA texture supporting CPU pixel updates
 * in standard ARGB ({@code 0xAARRGGBB}) order and thread-safe resource release.
 */
public interface IDynamicTexture extends AutoCloseable {
    int width();

    int height();

    void setPixelArgb(int x, int y, int argb);

    void setLinearFilter(boolean linear);

    void upload();

    @Override
    void close();
}
