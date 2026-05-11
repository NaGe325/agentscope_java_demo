package com.example.xhs.extensions.profile;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;

/**
 * Loads {@link CreatorProfile} from a classpath JSON resource.
 *
 * <p>Cached on first call so the prompt-block string and the tool wrapper share one
 * deserialised instance per JVM.
 */
public final class CreatorProfileLoader {

    /** Default location inside the shaded jar. */
    public static final String DEFAULT_RESOURCE = "/creator/creator_profile.json";

    private static volatile CreatorProfile CACHED;

    private CreatorProfileLoader() {}

    public static CreatorProfile load() {
        return load(DEFAULT_RESOURCE);
    }

    public static CreatorProfile load(String classpathResource) {
        if (CACHED != null) return CACHED;
        synchronized (CreatorProfileLoader.class) {
            if (CACHED != null) return CACHED;
            try (InputStream in = CreatorProfileLoader.class.getResourceAsStream(classpathResource)) {
                if (in == null) {
                    throw new IllegalStateException("classpath 上找不到 " + classpathResource);
                }
                CACHED = new ObjectMapper().readValue(in, CreatorProfile.class);
                return CACHED;
            } catch (Exception e) {
                throw new RuntimeException("加载 CreatorProfile 失败: " + e.getMessage(), e);
            }
        }
    }
}
