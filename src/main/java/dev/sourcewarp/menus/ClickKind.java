package dev.sourcewarp.menus;

import org.bukkit.event.inventory.ClickType;

/** Click variants a menu item can react to. YAML keys: {@code left-click-actions}, {@code shift-right-click-actions}... */
public enum ClickKind {
    LEFT("left-click-actions"), RIGHT("right-click-actions"), SHIFT_LEFT("shift-left-click-actions"),
    SHIFT_RIGHT("shift-right-click-actions"), MIDDLE("middle-click-actions");

    public final String key;

    ClickKind(String key) { this.key = key; }

    public static ClickKind of(ClickType t) {
        return switch (t) {
            case LEFT, DOUBLE_CLICK -> LEFT;
            case RIGHT -> RIGHT;
            case SHIFT_LEFT -> SHIFT_LEFT;
            case SHIFT_RIGHT -> SHIFT_RIGHT;
            case MIDDLE -> MIDDLE;
            default -> null;
        };
    }
}
