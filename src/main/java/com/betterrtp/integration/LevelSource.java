package com.betterrtp.integration;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/** Reflective read of BetterLevelingAPI; 0 when Better Leveling is absent, stopped or the player is unknown. */
final class LevelSource {

    static final String API = "com.betterleveling.api.BetterLevelingAPI";
    static final String VIEW = "com.betterleveling.api.PlayerProgressionView";
    static final LevelSource ABSENT = new LevelSource(null, null);

    private final Method getProgressionView;
    private final Method level;

    private LevelSource(Method getProgressionView, Method level) {
        this.getProgressionView = getProgressionView;
        this.level = level;
    }

    static LevelSource of(Class<?> api, Class<?> view) throws NoSuchMethodException {
        return new LevelSource(api.getMethod("getProgressionView", UUID.class), view.getMethod("level"));
    }

    /** Level 0 is the conservative answer, so an installed but unreadable Better Leveling also reads as absent. */
    static LevelSource load(ClassLoader loader, boolean installed) {
        if (!installed) {
            return ABSENT;
        }
        try {
            return of(Class.forName(API, false, loader), Class.forName(VIEW, false, loader));
        } catch (ReflectiveOperationException | LinkageError absent) {
            return ABSENT;
        }
    }

    int level(UUID player) {
        if (getProgressionView == null) {
            return 0;
        }
        try {
            Optional<?> view = (Optional<?>) getProgressionView.invoke(null, player);
            return view.isEmpty() ? 0 : Math.max(0, (Integer) level.invoke(view.get()));
        } catch (IllegalAccessException | InvocationTargetException | ClassCastException e) {
            return 0;
        }
    }
}
