package dev.noen.swvehicles;

/** Персонажи: здоровье, штатное оружие, цвет яйца призыва. */
public enum Clone {
    YVAN("yvan", 46, Weapon.DC15S, 0x8a4a22),
    AHSUR("ahsur", 40, Weapon.DC17_DUAL, 0x5a5f70),
    PYRON("pyron", 50, Weapon.WESTARM5, 0x2e3038),
    DEVRIS("devris", 40, Weapon.DC15A, 0x9a9a9a);

    public final String id;
    public final int health, color;
    public final Weapon weapon;

    Clone(String id, int health, Weapon weapon, int color) {
        this.id = id; this.health = health; this.weapon = weapon; this.color = color;
    }
}
