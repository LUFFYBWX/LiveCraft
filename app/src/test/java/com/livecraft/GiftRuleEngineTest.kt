package com.livecraft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GiftRuleEngineTest {
    private val engine = GiftRuleEngine()

    @Test fun roseSummonsOneZombie() {
        assertEquals("summon ghast ~ ~1 ~", engine.handle(LiveGiftEvent("Rose", 1))?.command)
        assertEquals("clear @p", engine.handle(LiveGiftEvent("Rosa", 1))?.command)
    }

    @Test fun whiteRoseGivesGoldenApple() {
        assertEquals("give @p golden_apple 1", engine.handle(LiveGiftEvent("White Rose", 1))?.command)
    }

    @Test fun tinyDinyGivesNetheriteKit() {
        assertEquals("give @p netherite_helmet 1 0 {\"minecraft:enchantments\":{\"levels\":{\"protection\":4,\"unbreaking\":3,\"mending\":1}}}", engine.handle(LiveGiftEvent("Tiny Diny", 1))?.command)
    }

    @Test fun capybaraSummonsVex() {
        assertEquals("summon vex ~ ~1 ~", engine.handle(LiveGiftEvent("Capybara", 1))?.command)
    }

    @Test fun worldDeleteGiftIsSafelyDisabled() {
        assertNull(engine.handle(LiveGiftEvent("Chapéu e Bigode", 1)))
    }

    @Test fun oldTestGiftsAndGenericCoinRuleAreRemoved() {
        assertNull(engine.handle(LiveGiftEvent("Dinosaur", 299)))
        assertNull(engine.handle(LiveGiftEvent("Any gift", 101)))
    }

    @Test fun customGiftCanRunConfiguredAction() {
        val custom = GiftRuleEngine(listOf(GiftRule("Galaxy", "GIVE", "diamond", 12)))
        assertEquals("give @p diamond 12", custom.handle(LiveGiftEvent("Galaxy", 5))?.command)
    }

    @Test fun customEffectUsesSelectedLevel() {
        val custom = GiftRuleEngine(listOf(GiftRule("Magic", "EFFECT", "speed", 3)))
        assertEquals("effect @p speed 10 2 true", custom.handle(LiveGiftEvent("Magic", 5))?.command)
    }

    @Test fun invalidMinecraftIdentifierIsRejected() {
        val custom = GiftRuleEngine(listOf(GiftRule("Bad", "GIVE", "diamond;kill @a", 1)))
        assertNull(custom.handle(LiveGiftEvent("Bad", 5)))
    }

    @Test fun presetCommandCanChangeWorldTime() {
        val custom = GiftRuleEngine(listOf(GiftRule("Night", "COMMAND", "time_night")))
        assertEquals("time set night", custom.handle(LiveGiftEvent("Night", 5))?.command)
    }

    @Test fun presetCommandRejectsUnknownKeys() {
        val custom = GiftRuleEngine(listOf(GiftRule("Bad", "COMMAND", "kill_all")))
        assertNull(custom.handle(LiveGiftEvent("Bad", 5)))
    }

    @Test fun expandedEntertainmentCommandsAreAvailable() {
        val rules = listOf(
            GiftRule("Launch", "COMMAND", "tp_high"),
            GiftRule("Dragon", "COMMAND", "dragon_sound"),
            GiftRule("Warden", "COMMAND", "spawn_warden"),
            GiftRule("Clear", "COMMAND", "clear_inventory")
        )
        val expanded = GiftRuleEngine(rules)
        assertEquals("tp @p ~ ~40 ~", expanded.handle(LiveGiftEvent("Launch", 1))?.command)
        assertEquals("playsound mob.enderdragon.growl @a ~ ~ ~ 1 1", expanded.handle(LiveGiftEvent("Dragon", 1))?.command)
        assertEquals("summon warden ~ ~1 ~", expanded.handle(LiveGiftEvent("Warden", 1))?.command)
        assertEquals("clear @p", expanded.handle(LiveGiftEvent("Clear", 1))?.command)
    }

    @Test fun unfinishedComboIsIgnored() {
        assertNull(engine.handle(LiveGiftEvent("Rose", 1, repeatCount = 4, isCombo = true, isStreakOver = false)))
    }
}
