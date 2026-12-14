package me.contaria.seedqueue;

import com.google.common.collect.ImmutableSet;
import net.minecraft.resource.ResourcePack;
import net.minecraft.client.resource.ResourceMetadataProvider;
import net.minecraft.util.Identifier;
import net.minecraft.util.MetadataSerializer;

import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.Set;

/**
 * Serves SeedQueue's own assets (sounds, textures, lang) from the mod jar.
 * <p>
 * Legacy Fabric Loader does not add mod assets to the resource manager by itself (that is done by the optional
 * Legacy Fabric API), so SeedQueue adds this pack to the default resource packs, see {@code MinecraftClientMixin}.
 * Resource packs selected by the player still override these assets.
 */
public class SeedQueueResourcePack implements ResourcePack {
    public static final SeedQueueResourcePack INSTANCE = new SeedQueueResourcePack();
    private static final Set<String> NAMESPACES = ImmutableSet.of("seedqueue");

    private SeedQueueResourcePack() {
    }

    private static String getPath(Identifier id) {
        return "/assets/" + id.getNamespace() + "/" + id.getPath();
    }

    @Override
    public InputStream open(Identifier id) {
        InputStream stream = SeedQueueResourcePack.class.getResourceAsStream(getPath(id));
        if (stream == null) {
            // the 1.7.10 interface does not declare it, but callers expect a FileNotFoundException for missing files
            throw sneakyThrow(new FileNotFoundException(id.toString()));
        }
        return stream;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Throwable> RuntimeException sneakyThrow(Throwable throwable) throws T {
        throw (T) throwable;
    }

    @Override
    public boolean contains(Identifier id) {
        return NAMESPACES.contains(id.getNamespace()) && SeedQueueResourcePack.class.getResource(getPath(id)) != null;
    }

    @Override
    public Set getNamespaces() {
        return NAMESPACES;
    }

    @Override
    public ResourceMetadataProvider parseMetadata(MetadataSerializer serializer, String key) {
        return null;
    }

    @Override
    public BufferedImage getIcon() {
        return null;
    }

    @Override
    public String getName() {
        return "SeedQueue";
    }
}
