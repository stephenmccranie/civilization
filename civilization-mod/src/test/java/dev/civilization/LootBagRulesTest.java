package dev.civilization;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LootBagRulesTest {
    private static final long HOUR = 3600000L, DIED = 1000000L;

    @Test void tiersLastAnHourADayAndAWeek() {
        assertEquals(HOUR, LootBagRules.lifetime(LootBagRules.SACK));
        assertEquals(24 * HOUR, LootBagRules.lifetime(LootBagRules.SATCHEL));
        assertEquals(7 * 24 * HOUR, LootBagRules.lifetime(LootBagRules.STRONGBOX));
    }

    @Test void aNewBagLastsItsTiersLifetime() {
        assertEquals(DIED + 7 * 24 * HOUR, LootBagRules.deadline(Long.MAX_VALUE, LootBagRules.STRONGBOX, DIED));
    }

    @Test void droppingATierCutsTheTimeLeftToTheNewTiersLifetime() {
        long strongbox = DIED + 7 * 24 * HOUR, dayThree = DIED + 3 * 24 * HOUR;
        long satchel = LootBagRules.deadline(strongbox, LootBagRules.SATCHEL, dayThree);
        assertEquals(dayThree + 24 * HOUR, satchel);
        assertEquals(dayThree + HOUR, LootBagRules.deadline(satchel, LootBagRules.SACK, dayThree));
    }

    @Test void lootingNeverExtendsABag() {
        long sack = DIED + HOUR;
        assertEquals(sack, LootBagRules.deadline(sack, LootBagRules.SACK, DIED + HOUR / 2));
        long lastHour = DIED + 7 * 24 * HOUR;
        assertEquals(lastHour, LootBagRules.deadline(lastHour, LootBagRules.SATCHEL, lastHour - HOUR));
    }

    @Test void experienceFollowsVanillaLevelCosts() {
        assertEquals(0, LootBagRules.experience(0, 0));
        assertEquals(7, LootBagRules.experience(1, 0));
        assertEquals(315, LootBagRules.experience(15, 0));
        assertEquals(1395, LootBagRules.experience(30, 0));
        assertEquals(1395 + 56, LootBagRules.experience(30, .5f));
    }

    @Test void aQuarterOfExperienceIsLost() {
        assertEquals(1047, LootBagRules.kept(1395));
        assertEquals(0, LootBagRules.kept(0));
        assertEquals(3, LootBagRules.kept(3));
    }
}
