package dev.noen.swvehicles;

/** Реплики клонов. Создано tools/make_voices.py. */
public final class Voice {
    public static final String[] LINES = {"voice_contact0", "voice_contact1", "voice_reload0", "voice_reload1", "voice_hurt0", "voice_hurt1", "voice_armor0", "voice_kill0", "voice_kill1", "voice_ack0", "voice_ack1", "voice_ack2", "voice_heal0", "voice_talk0_0", "voice_talk0_1", "voice_talk1_0", "voice_talk1_1", "voice_talk2_0", "voice_talk2_1", "voice_talk3_0", "voice_talk3_1", "voice_talk4_0", "voice_talk4_1", "voice_talk5_0", "voice_talk5_1"};
    public static final int[] TICKS = {24, 36, 21, 29, 17, 22, 21, 23, 18, 17, 15, 17, 20, 52, 43, 33, 50, 34, 46, 33, 15, 26, 47, 22, 18};
    public static final int TALKS = 6;
    public static final int CONTACT_COUNT = 2;
    public static final int RELOAD_COUNT = 2;
    public static final int HURT_COUNT = 2;
    public static final int ARMOR_COUNT = 1;
    public static final int KILL_COUNT = 2;
    public static final int ACK_COUNT = 3;
    public static final int HEAL_COUNT = 1;

    public static int index(String name) {
        for (int i = 0; i < LINES.length; i++) if (LINES[i].equals(name)) return i;
        return -1;
    }
}
