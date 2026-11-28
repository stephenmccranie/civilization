package dev.civilization;

/** The numbers behind a loot bag: how long each tier lasts and how much experience survives a death. */
public final class LootBagRules {
    public static final int SACK = 1, SATCHEL = 2, STRONGBOX = 3;
    private static final long HOUR = 3600000L;

    private LootBagRules() {}

    public static long lifetime(int tier) {
        return tier >= STRONGBOX ? 7 * 24 * HOUR : tier == SATCHEL ? 24 * HOUR : HOUR;
    }
    /** A bag never has more time left than its current tier lasts, so emptying it of valuables shortens its life. */
    public static long deadline(long deadline, int tier, long now) {
        return Math.min(deadline, now + lifetime(tier));
    }
    /** Experience points held at a level and progress, by vanilla's cost of each level. */
    public static int experience(int level, float progress) {
        int points = 0;
        for (int reached = 0; reached < level; reached++) points += cost(reached);
        return points + Math.round(progress * cost(level));
    }
    private static int cost(int level) {
        return level >= 30 ? 112 + (level - 30) * 9 : level >= 15 ? 37 + (level - 15) * 5 : 7 + level * 2;
    }
    /** A quarter of the experience is lost to the death. */
    public static int kept(int points) { return points - points / 4; }
}
