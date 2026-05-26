import korlibs.korge.view.*
import korlibs.math.geom.*
import kotlin.math.*

data class EnemyActor(
    val view: View,
    val runtime: EnemyRuntime
)

class InventorySystem(
    private val items: Map<String, ItemDefinition>
) {
    fun add(state: GameState, itemId: String, amount: Int = 1) {
        state.inventory[itemId] = count(state, itemId) + amount
    }

    fun remove(state: GameState, itemId: String, amount: Int = 1): Boolean {
        val current = count(state, itemId)
        if (current < amount) return false
        val next = current - amount
        if (next <= 0) state.inventory.remove(itemId) else state.inventory[itemId] = next
        return true
    }

    fun count(state: GameState, itemId: String): Int = state.inventory[itemId] ?: 0

    fun describe(state: GameState): String {
        if (state.inventory.isEmpty()) return "Inventory empty"
        return state.inventory.entries.joinToString("\n") { (id, amount) ->
            val name = items[id]?.name ?: id
            "$name x$amount"
        }
    }
}

class QuestSystem(
    private val quests: Map<String, QuestDefinition>
) {
    fun start(state: GameState, questId: String): Boolean {
        val current = state.questStates[questId]
        if (current == QuestStatus.ACTIVE || current == QuestStatus.COMPLETE) return false
        state.questStates[questId] = QuestStatus.ACTIVE
        state.activeQuestId = questId
        return true
    }

    fun complete(state: GameState, questId: String, inventorySystem: InventorySystem): String? {
        val quest = quests[questId] ?: return null
        if (state.questStates[questId] == QuestStatus.COMPLETE) return null
        state.questStates[questId] = QuestStatus.COMPLETE
        quest.setsFlag?.let { state.flags += it }
        state.stats.addXp(quest.rewardXp)
        state.stats.silver += quest.rewardSilver
        if (questId == "rookvale_intro") inventorySystem.add(state, "rookvale_seal", 1)
        quest.nextQuestId?.let {
            state.questStates[it] = QuestStatus.ACTIVE
            state.activeQuestId = it
        }
        return "${quest.title} complete"
    }

    fun activeQuestTitle(state: GameState): String {
        val quest = quests[state.activeQuestId] ?: return "No active quest"
        val status = state.questStates[state.activeQuestId] ?: QuestStatus.LOCKED
        return "${quest.title} [$status]"
    }
}

class CombatSystem {
    var swordCooldown = 0.0
        private set
    var pistolCooldown = 0.0
        private set
    var dodgeCooldown = 0.0
        private set
    var dodgeTimer = 0.0
        private set

    val isDodging: Boolean get() = dodgeTimer > 0.0

    fun update(seconds: Double) {
        swordCooldown = max(0.0, swordCooldown - seconds)
        pistolCooldown = max(0.0, pistolCooldown - seconds)
        dodgeCooldown = max(0.0, dodgeCooldown - seconds)
        dodgeTimer = max(0.0, dodgeTimer - seconds)
    }

    fun trySwordAttack(player: Point, facing: Direction, enemies: List<EnemyRuntime>, damage: Int = GameCatalog.weapons.getValue("hunter_sword").damage): Int {
        if (swordCooldown > 0.0 || facing == Direction.NONE) return 0
        val sword = GameCatalog.weapons.getValue("hunter_sword")
        swordCooldown = sword.cooldown
        var hits = 0
        enemies.forEach { enemy ->
            if (!enemy.defeated && isInFrontArc(player, facing, enemy.position, sword.range, 28.0)) {
                enemy.hp -= damage
                enemy.justHitTimer = 0.12
                hits += 1
            }
        }
        return hits
    }

    fun trySwordAttack(state: GameState, player: Point, facing: Direction, enemies: List<EnemyRuntime>): Int {
        val sword = GameCatalog.weapons.getValue("hunter_sword")
        if (swordCooldown > 0.0 || facing == Direction.NONE) return 0
        if (!state.stats.spendStamina(sword.staminaCost)) return 0
        return trySwordAttack(player, facing, enemies, state.stats.swordDamage)
    }

    fun tryPistolShot(player: Point, facing: Direction, enemies: List<EnemyRuntime>, damage: Int = GameCatalog.weapons.getValue("silver_pistol").damage): EnemyRuntime? {
        if (pistolCooldown > 0.0 || facing == Direction.NONE) return null
        pistolCooldown = GameCatalog.weapons.getValue("silver_pistol").cooldown
        return enemies
            .filter { !it.defeated && isInFrontArc(player, facing, it.position, GameCatalog.weapons.getValue("silver_pistol").range, 28.0) }
            .minByOrNull { distance(player, it.position) }
            ?.also {
                it.hp -= damage
                it.justHitTimer = 0.12
            }
    }

    fun tryPistolShot(state: GameState, player: Point, facing: Direction, enemies: List<EnemyRuntime>): EnemyRuntime? {
        if (pistolCooldown > 0.0 || facing == Direction.NONE || state.stats.ammo <= 0) return null
        val hit = tryPistolShot(player, facing, enemies, state.stats.pistolDamage)
        state.stats.ammo -= 1
        return hit
    }

    fun reloadPistol(state: GameState): Boolean {
        if (state.stats.ammo == state.stats.maxAmmo) return true
        val needed = state.stats.maxAmmo - state.stats.ammo
        val available = state.inventory["silver_rounds"] ?: 0
        if (available <= 0) return false
        val loaded = min(needed, available)
        state.inventory["silver_rounds"] = available - loaded
        if (state.inventory["silver_rounds"] == 0) state.inventory.remove("silver_rounds")
        state.stats.ammo += loaded
        return true
    }

    fun tryDodge(state: GameState): Boolean {
        if (dodgeCooldown > 0.0) return false
        if (!state.stats.spendStamina(24.0)) return false
        dodgeCooldown = 0.75
        dodgeTimer = 0.18
        return true
    }

    private fun isInFrontArc(origin: Point, facing: Direction, target: Point, range: Double, halfWidth: Double): Boolean {
        val dx = target.x - origin.x
        val dy = target.y - origin.y
        val forward = dx * facing.dx + dy * facing.dy
        if (forward < -4.0 || forward > range) return false
        val side = abs(dx * -facing.dy + dy * facing.dx)
        return side <= halfWidth
    }

    private fun distance(a: Point, b: Point): Double = hypot(a.x - b.x, a.y - b.y)
}

class DialogueSystem(
    private val dialogues: Map<String, DialogueDefinition>
) {
    private var openDialogue: DialogueDefinition? = null
    private var lineIndex = 0
    private var choiceResponse: String? = null

    val isOpen: Boolean get() = openDialogue != null

    fun open(dialogueId: String) {
        openDialogue = dialogues[dialogueId]
        lineIndex = 0
        choiceResponse = null
    }

    fun current(): DialogueFrame? {
        val dialogue = openDialogue ?: return null
        val line = choiceResponse ?: dialogue.lines.getOrNull(lineIndex) ?: ""
        val choices = if (choiceResponse == null && lineIndex >= dialogue.lines.lastIndex) dialogue.choices else emptyList()
        return DialogueFrame(dialogue.speaker, line, choices)
    }

    fun advance(state: GameState, questSystem: QuestSystem) {
        val dialogue = openDialogue ?: return
        if (choiceResponse != null) {
            close()
            return
        }
        if (lineIndex < dialogue.lines.lastIndex) {
            lineIndex += 1
        } else if (dialogue.choices.isEmpty()) {
            close()
        }
    }

    fun choose(index: Int, state: GameState, questSystem: QuestSystem) {
        val choice = openDialogue?.choices?.getOrNull(index) ?: return
        choice.startsQuestId?.let { questSystem.start(state, it) }
        choice.setsFlag?.let { state.flags += it }
        choiceResponse = choice.response
    }

    private fun close() {
        openDialogue = null
        lineIndex = 0
        choiceResponse = null
    }
}

data class DialogueFrame(
    val speaker: String,
    val line: String,
    val choices: List<DialogueChoice>
)

class MapEventSystem {
    fun nearest(player: Point, interactables: List<WorldInteractable>): WorldInteractable? {
        return interactables
            .filter { distance(player, it.position) <= it.radius }
            .minByOrNull { distance(player, it.position) }
    }

    private fun distance(a: Point, b: Point): Double = hypot(a.x - b.x, a.y - b.y)
}
