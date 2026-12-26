package dev.noen.swvehicles;

/** Оружие клонов: урон, пауза между выстрелами (тики), магазин, дальность, разброс. */
public enum Weapon {
    DC15S("dc15s", "dc15s", 5f, 4, 30, 32, 0.020f),
    DC15A("dc15a", "dc15a", 10f, 12, 20, 48, 0.006f),
    WESTARM5("westarm5", "westarm5", 7f, 3, 40, 40, 0.028f),
    DC17("dc17", "dc17", 4f, 7, 16, 24, 0.022f),
    DC17_DUAL("dc17_dual", "dc17", 4f, 4, 32, 22, 0.038f),
    WESTAR35("westar35", "westar35", 6.5f, 10, 14, 28, 0.018f),
    WESTAR35_DUAL("westar35_dual", "westar35", 5.5f, 5, 28, 24, 0.034f);

    public final String id, texture;
    public final float damage, spread;
    public final int delay, magazine, range;

    Weapon(String id, String texture, float damage, int delay, int magazine, int range, float spread) {
        this.id = id; this.texture = texture; this.damage = damage; this.delay = delay;
        this.magazine = magazine; this.range = range; this.spread = spread;
    }

    public boolean dual() { return this == DC17_DUAL || this == WESTAR35_DUAL; }
    public boolean pistol() { return this == DC17 || this == WESTAR35; }
    public boolean longRifle() { return this == DC15A || this == WESTARM5; }
}
