import korlibs.math.geom.*
import kotlin.test.*

class RpgSystemsTest {
    @Test
    fun playerDamageHealingXpAndLevelingWork() {
        val stats = PlayerStats()
        stats.takeDamage(35)
        assertEquals(65, stats.hp)
        stats.heal(20)
        assertEquals(85, stats.hp)
        stats.addXp(90)
        assertEquals(2, stats.level)
        assertEquals(stats.maxHp, stats.hp)
        assertTrue(stats.swordDamage > 18)
    }

    @Test
    fun inventoryAddsAndRemovesStackedItems() {
        val state = GameState()
        val inventory = InventorySystem(GameCatalog.items)
        inventory.add(state, "silver_rounds", 4)
        assertEquals(16, inventory.count(state, "silver_rounds"))
        assertTrue(inventory.remove(state, "silver_rounds", 5))
        assertEquals(11, inventory.count(state, "silver_rounds"))
        assertFalse(inventory.remove(state, "silver_rounds", 99))
    }

    @Test
    fun questCompletionRewardsAndUnlocksNextQuest() {
        val state = GameState()
        val inventory = InventorySystem(GameCatalog.items)
        val quests = QuestSystem(GameCatalog.quests)
        val message = quests.complete(state, "rookvale_intro", inventory)
        assertEquals("Act I: Bells Over Rookvale complete", message)
        assertEquals(QuestStatus.COMPLETE, state.questStates["rookvale_intro"])
        assertEquals(QuestStatus.ACTIVE, state.questStates["haunted_road"])
        assertTrue("rookvale_thrall_slain" in state.flags)
        assertEquals("haunted_road", state.activeQuestId)
        assertEquals(1, inventory.count(state, "rookvale_seal"))
    }

    @Test
    fun actOneInteractionFlowCoversChestBossAndGate() {
        val state = GameState()
        val inventory = InventorySystem(GameCatalog.items)
        val quests = QuestSystem(GameCatalog.quests)
        val dialogue = DialogueSystem(GameCatalog.dialogues)
        val flashes = arrayListOf<String>()
        val transitions = arrayListOf<String>()

        val chest = WorldInteractable(
            id = "rookvale_chest",
            type = InteractableType.CHEST,
            position = Point.ZERO,
            itemId = "silver_rounds",
            amount = 6,
            setsFlag = "rookvale_chest_opened"
        )
        handleInteraction(chest, state, dialogue, quests, inventory, {}, flashes::add)
        assertEquals(18, inventory.count(state, "silver_rounds"))
        assertTrue("rookvale_chest_opened" in state.flags)

        quests.complete(state, "rookvale_intro", inventory)
        assertTrue("rookvale_thrall_slain" in state.flags)

        val gate = WorldInteractable(
            id = "road_gate",
            type = InteractableType.EXIT,
            position = Point.ZERO,
            requiresFlag = "rookvale_thrall_slain",
            dialogueId = "road_gate"
        )
        handleInteraction(gate, state, dialogue, quests, inventory, {}, flashes::add, transitions::add)
        assertEquals("Entering Haunted Road.", flashes.last())
        assertEquals("haunted_road", state.mapId)
        assertEquals(listOf("haunted_road"), transitions)
    }

    @Test
    fun huntLogKeepsRecentActionResults() {
        val log = HuntLog(capacity = 2)
        log.record("Opened chest.")
        log.record("Saber hit x1.")
        log.record("Entering Haunted Road.")
        assertEquals(listOf("Saber hit x1.", "Entering Haunted Road."), log.lines())
    }

    @Test
    fun rookvaleNavigationBlocksWaterAndBuildings() {
        assertTrue(RookvaleNavigation.canStandAt(Point(335, 272)), "start point should be walkable")
        assertFalse(RookvaleNavigation.canStandAt(Point(450, 120)), "inn/building should block movement")
        assertFalse(RookvaleNavigation.canStandAt(Point(650, 430)), "river below bridge should block movement")
        assertTrue(RookvaleNavigation.canStandAt(Point(650, 365)), "bridge corridor should allow crossing the river")
        assertFalse(RookvaleNavigation.canStandAt(Point(300, 430)), "water should block movement")
        assertFalse(RookvaleNavigation.canStandAt(Point(100, 100)), "outside map bounds should block movement")
    }

    @Test
    fun defaultObjectiveHintExplainsOpeningRoute() {
        assertEquals(
            "Talk to the Rookvale Watch west of the lantern.",
            defaultObjectiveHint(GameState())
        )
        val state = GameState()
        state.flags += "rookvale_thrall_slain"
        assertEquals(
            "Go east to the EAST ROAD sign, then press E.",
            defaultObjectiveHint(state)
        )
    }

    @Test
    fun exitPromptExplainsHowToLeaveFirstArea() {
        val gate = WorldInteractable(
            id = "road_gate",
            type = InteractableType.EXIT,
            position = Point.ZERO,
            requiresFlag = "rookvale_thrall_slain"
        )
        assertEquals(
            "Defeat the red-caped thrall to open the east road",
            interactionPrompt(gate, GameState())
        )
        val state = GameState()
        state.flags += "rookvale_thrall_slain"
        assertEquals("Press E: travel to Haunted Road", interactionPrompt(gate, state))
    }

    @Test
    fun openingNpcCanBeReachedFromDefaultStart() {
        val events = MapEventSystem()
        val watch = WorldInteractable(
            id = "rookvale_watch",
            type = InteractableType.NPC,
            position = Point(251.833, 268.167),
            radius = 90.0
        )

        assertSame(watch, events.nearest(Point(335, 272), listOf(watch)))
    }

    @Test
    fun swordAndPistolDamageEnemiesInFacingArc() {
        val state = GameState()
        val combat = CombatSystem()
        val enemy = EnemyRuntime(GameCatalog.enemies.getValue("blood_thrall"), Point(20, 14))
        val missed = EnemyRuntime(GameCatalog.enemies.getValue("blood_thrall"), Point(-20, 0))
        assertEquals(1, combat.trySwordAttack(state, Point(0, 0), Direction.RIGHT, listOf(enemy, missed)))
        assertTrue(enemy.hp < enemy.definition.maxHp)
        assertEquals(missed.definition.maxHp, missed.hp)

        combat.update(1.0)
        val ammoBefore = state.stats.ammo
        val hit = combat.tryPistolShot(state, Point(0, 0), Direction.RIGHT, listOf(enemy, missed))
        assertSame(enemy, hit)
        assertEquals(ammoBefore - 1, state.stats.ammo)
    }

    @Test
    fun combatUsesProgressionDamageStats() {
        val state = GameState()
        state.stats.swordDamage = 30
        state.stats.pistolDamage = 25
        val combat = CombatSystem()
        val swordTarget = EnemyRuntime(GameCatalog.enemies.getValue("blood_thrall"), Point(20, 0))
        combat.trySwordAttack(state, Point(0, 0), Direction.RIGHT, listOf(swordTarget))
        assertEquals(swordTarget.definition.maxHp - 30, swordTarget.hp)

        combat.update(1.0)
        val pistolTarget = EnemyRuntime(GameCatalog.enemies.getValue("blood_thrall"), Point(40, 16))
        combat.tryPistolShot(state, Point(0, 0), Direction.RIGHT, listOf(pistolTarget))
        assertEquals(pistolTarget.definition.maxHp - 25, pistolTarget.hp)
    }

    @Test
    fun combatCooldownsDoNotDrainResources() {
        val state = GameState()
        val combat = CombatSystem()
        val enemy = EnemyRuntime(GameCatalog.enemies.getValue("blood_thrall"), Point(20, 0))

        assertEquals(1, combat.trySwordAttack(state, Point(0, 0), Direction.RIGHT, listOf(enemy)))
        val staminaAfterSwing = state.stats.stamina
        assertEquals(0, combat.trySwordAttack(state, Point(0, 0), Direction.RIGHT, listOf(enemy)))
        assertEquals(staminaAfterSwing, state.stats.stamina)

        combat.update(1.0)
        assertNotNull(combat.tryPistolShot(state, Point(0, 0), Direction.RIGHT, listOf(enemy)))
        val ammoAfterShot = state.stats.ammo
        assertNull(combat.tryPistolShot(state, Point(0, 0), Direction.RIGHT, listOf(enemy)))
        assertEquals(ammoAfterShot, state.stats.ammo)
    }

    @Test
    fun saveCodecRoundTripsGameState() {
        val state = GameState()
        state.playerX = 401.0
        state.playerY = 244.0
        state.flags += "rookvale_thrall_slain"
        state.defeatedBosses += "act1_thrall_boss"
        state.stats.takeDamage(22)
        state.inventory["silver_rounds"] = 3

        val decoded = GameStateCodec.decode(GameStateCodec.encode(state))

        assertEquals(state.playerX, decoded.playerX)
        assertEquals(state.playerY, decoded.playerY)
        assertEquals(state.stats.hp, decoded.stats.hp)
        assertEquals(3, decoded.inventory["silver_rounds"])
        assertTrue("rookvale_thrall_slain" in decoded.flags)
        assertTrue("act1_thrall_boss" in decoded.defeatedBosses)
    }
}
