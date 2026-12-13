package com.hideandseek.game;

import com.hideandseek.HideAndSeekClient;
import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Method;

/**
 * Best effort: switch the popular Freecam mod off when a seeker turns it on.
 * Works without a compile-time dependency; if the mod is missing or its code differs,
 * nothing happens and the blackout in {@link ClientGame} still blocks the view.
 */
final class FreecamCompat {
    private static boolean failed;

    private FreecamCompat() { }

    static void tryDisable() {
        if (failed || !FabricLoader.getInstance().isModLoaded("freecam")) return;
        try {
            Class<?> c = Class.forName("net.xolt.freecam.Freecam");
            Method enabled = c.getMethod("isEnabled");
            if (Boolean.TRUE.equals(enabled.invoke(null))) c.getMethod("toggle").invoke(null);
        } catch (Throwable t) {
            failed = true;
            HideAndSeekClient.LOG.info("Could not switch Freecam off ({}); the screen stays blacked out instead.", t.toString());
        }
    }
}
