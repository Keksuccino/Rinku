package de.keksuccino.rinku;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RinkuNeoForgeTest {

    private final ClassLoader serverClassLoader = new DedicatedServerClassLoader(RinkuNeoForgeTest.class.getClassLoader());

    @Test
    void entrypointLinksWithoutClientClasses() {
        assertDoesNotThrow(() -> link("de.keksuccino.rinku.RinkuNeoForge"));
    }

    /** Makes sure the test above would notice client classes, instead of passing because they are still available. */
    @Test
    void clientPartNeedsClientClasses() {
        assertThrows(NoClassDefFoundError.class, () -> link("de.keksuccino.rinku.RinkuNeoForgeClient"));
    }

    /** FML looks up the constructors of the entrypoint the same way. This makes the JVM verify the class, without running any of its code. */
    private void link(String className) throws ClassNotFoundException {
        Class.forName(className, false, this.serverClassLoader).getDeclaredConstructors();
    }

    /** Hides Minecraft's client classes, like on a dedicated server. Rinku's classes are defined in here, so everything they need gets loaded through it too. */
    private static final class DedicatedServerClassLoader extends ClassLoader {

        private DedicatedServerClassLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("net.minecraft.client.") || name.startsWith("com.mojang.blaze3d.")) throw new ClassNotFoundException(name);
            if (!name.startsWith("de.keksuccino.rinku.")) return super.loadClass(name, resolve);
            synchronized (this.getClassLoadingLock(name)) {
                Class<?> loadedClass = this.findLoadedClass(name);
                return (loadedClass != null) ? loadedClass : this.findClass(name);
            }
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            try (InputStream in = this.getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                if (in == null) throw new ClassNotFoundException(name);
                byte[] classBytes = in.readAllBytes();
                return this.defineClass(name, classBytes, 0, classBytes.length);
            } catch (IOException ex) {
                throw new ClassNotFoundException(name, ex);
            }
        }

    }

}
