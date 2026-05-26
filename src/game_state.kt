import korlibs.io.file.*
import korlibs.io.file.std.*
import korlibs.io.serialization.json.*
import korlibs.math.geom.*
import kotlin.math.*

data class PlayerStats(
    var level: Int = 1,
    var xp: Int = 0,
    var xpToNext: Int = 80,
    var maxHp: Int = 100,
    var hp: Int = 100,
    var maxStamina: Double = 100.0,
    var stamina: Double = 100.0,
    var swordDamage: Int = 18,
    var pistolDamage: Int = 16,
    var maxAmmo: Int = 6,
    var ammo: Int = 6,
    var silver: Int = 20
) {
    fun takeDamage(amount: Int) {
        hp = max(0, hp - amount)
    }

    fun heal(amount: Int) {
        hp = min(maxHp, hp + amount)
    }

    fun recover(seconds: Double) {
        stamina = min(maxStamina, stamina + seconds * 26.0)
    }

    fun spendStamina(amount: Double): Boolean {
        if (stamina < amount) return false
        stamina -= amount
        return true
    }

    fun addXp(amount: Int) {
        xp += amount
        while (xp >= xpToNext) {
            xp -= xpToNext
            level += 1
            xpToNext += 40
            maxHp += 12
            maxStamina += 8.0
            swordDamage += 3
            pistolDamage += 2
            hp = maxHp
            stamina = maxStamina
        }
    }
}

data class GameState(
    var version: Int = 1,
    var mapId: String = "rookvale",
    var playerX: Double = 335.0,
    var playerY: Double = 272.0,
    val stats: PlayerStats = PlayerStats(),
    val inventory: MutableMap<String, Int> = linkedMapOf("silver_rounds" to 12),
    val questStates: MutableMap<String, QuestStatus> = linkedMapOf("rookvale_intro" to QuestStatus.ACTIVE),
    val flags: MutableSet<String> = linkedSetOf(),
    val defeatedBosses: MutableSet<String> = linkedSetOf(),
    var activeQuestId: String = "rookvale_intro"
)

object GameStateCodec {
    fun encode(state: GameState): String = Json.stringify(toMap(state), pretty = true)

    fun decode(json: String): GameState {
        val root = Json.parse(json) as? Map<*, *> ?: return GameState()
        val statsMap = root["stats"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val state = GameState(
            version = root.int("version", 1),
            mapId = root.string("mapId", "rookvale"),
            playerX = root.double("playerX", 335.0),
            playerY = root.double("playerY", 272.0),
            stats = PlayerStats(
                level = statsMap.int("level", 1),
                xp = statsMap.int("xp", 0),
                xpToNext = statsMap.int("xpToNext", 80),
                maxHp = statsMap.int("maxHp", 100),
                hp = statsMap.int("hp", 100),
                maxStamina = statsMap.double("maxStamina", 100.0),
                stamina = statsMap.double("stamina", 100.0),
                swordDamage = statsMap.int("swordDamage", 18),
                pistolDamage = statsMap.int("pistolDamage", 16),
                maxAmmo = statsMap.int("maxAmmo", 6),
                ammo = statsMap.int("ammo", 6),
                silver = statsMap.int("silver", 20)
            ),
            inventory = root.stringIntMap("inventory", linkedMapOf("silver_rounds" to 12)),
            questStates = root.questStatusMap("questStates", linkedMapOf("rookvale_intro" to QuestStatus.ACTIVE)),
            flags = root.stringSet("flags"),
            defeatedBosses = root.stringSet("defeatedBosses"),
            activeQuestId = root.string("activeQuestId", "rookvale_intro")
        )
        state.stats.hp = state.stats.hp.coerceIn(0, state.stats.maxHp)
        state.stats.ammo = state.stats.ammo.coerceIn(0, state.stats.maxAmmo)
        state.stats.stamina = state.stats.stamina.coerceIn(0.0, state.stats.maxStamina)
        return state
    }

    private fun toMap(state: GameState): Map<String, Any?> = linkedMapOf(
        "version" to state.version,
        "mapId" to state.mapId,
        "playerX" to state.playerX,
        "playerY" to state.playerY,
        "stats" to linkedMapOf(
            "level" to state.stats.level,
            "xp" to state.stats.xp,
            "xpToNext" to state.stats.xpToNext,
            "maxHp" to state.stats.maxHp,
            "hp" to state.stats.hp,
            "maxStamina" to state.stats.maxStamina,
            "stamina" to state.stats.stamina,
            "swordDamage" to state.stats.swordDamage,
            "pistolDamage" to state.stats.pistolDamage,
            "maxAmmo" to state.stats.maxAmmo,
            "ammo" to state.stats.ammo,
            "silver" to state.stats.silver
        ),
        "inventory" to state.inventory,
        "questStates" to state.questStates.mapValues { it.value.name },
        "flags" to state.flags.toList(),
        "defeatedBosses" to state.defeatedBosses.toList(),
        "activeQuestId" to state.activeQuestId
    )
}

class SaveRepository(
    private val saveFile: VfsFile = localCurrentDirVfs["vampire_hunter_save.json"]
) {
    suspend fun loadOrDefault(): GameState {
        return try {
            if (saveFile.exists()) GameStateCodec.decode(saveFile.readString()) else GameState()
        } catch (_: Throwable) {
            GameState()
        }
    }

    suspend fun save(state: GameState) {
        saveFile.writeString(GameStateCodec.encode(state))
    }
}

private fun Map<*, *>.string(key: String, default: String): String = this[key] as? String ?: default
private fun Map<*, *>.int(key: String, default: Int): Int = when (val value = this[key]) {
    is Int -> value
    is Double -> value.toInt()
    is Number -> value.toInt()
    is String -> value.toIntOrNull() ?: default
    else -> default
}

private fun Map<*, *>.double(key: String, default: Double): Double = when (val value = this[key]) {
    is Double -> value
    is Number -> value.toDouble()
    is String -> value.toDoubleOrNull() ?: default
    else -> default
}

private fun Map<*, *>.stringSet(key: String): MutableSet<String> {
    val values = this[key] as? Iterable<*> ?: return linkedSetOf()
    return values.mapNotNull { it as? String }.toMutableSet()
}

private fun Map<*, *>.stringIntMap(key: String, default: MutableMap<String, Int>): MutableMap<String, Int> {
    val map = this[key] as? Map<*, *> ?: return default
    return map.entries.associate { it.key.toString() to (it.value as? Number)?.toInt().orZero() }.toMutableMap()
}

private fun Map<*, *>.questStatusMap(key: String, default: MutableMap<String, QuestStatus>): MutableMap<String, QuestStatus> {
    val map = this[key] as? Map<*, *> ?: return default
    return map.entries.associate {
        it.key.toString() to (QuestStatus.values().firstOrNull { status -> status.name == it.value.toString() } ?: QuestStatus.LOCKED)
    }.toMutableMap()
}

private fun Int?.orZero(): Int = this ?: 0

data class EnemyRuntime(
    val definition: EnemyDefinition,
    var position: Point,
    var hp: Int = definition.maxHp,
    var defeated: Boolean = false,
    var attackTimer: Double = 0.0,
    var justHitTimer: Double = 0.0
)
