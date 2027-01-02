package irstudio.core.adapters.graphics;

/**
 * Entry-point adapter interface for platform graphics primitives, dynamic texture
 * allocation, render-thread scheduling, and depth-buffer operations.
 */
public interface IGraphicsAdapter {
    IDynamicTexture createDynamicTexture(String name, int width, int height);

    boolean isOnRenderThread();

    void executeOnRenderThread(Runnable task);

    void clearDepthBuffer();
}
