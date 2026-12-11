package de.keksuccino.rinku;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureHandle;
import org.jetbrains.annotations.Nullable;

/**
 * Texture handle that exposes an externally managed GPU texture to Minecraft's texture manager.
 * <p>
 * The handle gets registered once through {@link #createProvider()} and stays the same object for the whole life of its
 * renderer. Minecraft's texture manager keeps returning this object for the registered location, also after resource
 * reloads, so binding a new texture (for example after a browser resize) only replaces the view, never the registration.
 * The texture manager never closes anything of this handle: {@link RinkuRenderer} owns the texture and closes the view
 * through {@link #close()}.
 */
public class RinkuDirectTexture implements TextureHandle {

    // Repeating, nearest-filtered when minified, linear-filtered when magnified, no mipmaps.
    // Browsers usually get drawn at their native size, where the filters make no difference.
    private final GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.REPEAT, FilterMode.NEAREST, FilterMode.LINEAR, false);
    private @Nullable GpuTexture texture;
    private @Nullable GpuTextureView textureView;
    private int width;
    private int height;

    public RinkuDirectTexture() {
    }

    /**
     * Creates the provider that registers this handle in Minecraft's texture manager.
     * The browser texture can't get copied from the GPU, so texture dumps skip it.
     */
    public ExternalTextureProvider createProvider() {
        return new ExternalTextureProvider(this, (identifier, outputDirectory) -> {});
    }

    /**
     * Bind this wrapper to an existing GPU texture managed by RinkuRenderer.
     *
     * @param textureSource The texture to expose to Minecraft's texture manager
     * @param width The width of the texture
     * @param height The height of the texture
     */
    public void bindTexture(GpuTexture textureSource, int width, int height) {
        this.close();
        if (textureSource != null && !textureSource.isClosed() && width > 0 && height > 0) {
            this.texture = textureSource;
            this.textureView = RenderSystem.getDevice().createTextureView(textureSource);
            this.width = width;
            this.height = height;
        }
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public @Nullable GpuTexture getBoundTexture() {
        return this.texture;
    }

    public boolean isTextureViewReady() {
        return this.texture != null
                && !this.texture.isClosed()
                && this.textureView != null
                && !this.textureView.isClosed();
    }

    /** Throws when no texture is bound, so only draw the texture's location after {@link #isTextureViewReady()} returned true. */
    @Override
    public GpuTextureView textureView() {
        if (this.textureView == null) {
            throw new IllegalStateException("Rinku browser texture has no texture view, can't use it before the browser painted it");
        }
        return this.textureView;
    }

    @Override
    public GpuSampler sampler() {
        return this.sampler;
    }

    /** Closes the view of the bound texture. The texture itself belongs to {@link RinkuRenderer}. */
    public void close() {
        if (this.textureView != null) {
            this.textureView.close();
            this.textureView = null;
        }
        this.texture = null;
        this.width = 0;
        this.height = 0;
    }

}
