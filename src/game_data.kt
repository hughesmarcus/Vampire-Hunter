import korlibs.math.geom.*

enum class Direction(val dx: Double, val dy: Double) {
    UP(0.0, -1.0),
    RIGHT(1.0, 0.0),
    DOWN(0.0, 1.0),
    LEFT(-1.0, 0.0),
    NONE(0.0, 0.0)
}

enum class QuestStatus {
    LOCKED,
    ACTIVE,
    COMPLETE
}

enum class InteractableType {
    NPC,
    ENEMY,
    EVENT,
    EXIT,
    CHEST,
    SHOP,
    SAVE
}

data class WeaponDefinition(
    val id: String,
    val name: String,
    val damage: Int,
    val staminaCost: Double = 0.0,
    val cooldown: Double = 0.0,
    val range: Double = 0.0
)

data class EnemyDefinition(
    val id: String,
    val name: String,
    val maxHp: Int,
    val damage: Int,
    val xpReward: Int,
    val silverReward: Int,
    val speed: Double,
    val aggroRange: Double,
    val attackRange: Double,
    val attackCooldown: Double,
    val boss: Boolean = false
)

data class ItemDefinition(
    val id: String,
    val name: String,
    val description: String,
    val stackable: Boolean = true
)

data class QuestDefinition(
    val id: String,
    val title: String,
    val act: Int,
    val description: String,
    val rewardXp: Int,
    val rewardSilver: Int,
    val setsFlag: String? = null,
    val nextQuestId: String? = null
)

data class DialogueChoice(
    val label: String,
    val response: String,
    val startsQuestId: String? = null,
    val setsFlag: String? = null
)

data class DialogueDefinition(
    val id: String,
    val speaker: String,
    val lines: List<String>,
    val choices: List<DialogueChoice> = emptyList()
)

data class AreaDefinition(
    val id: String,
    val title: String,
    val act: Int,
    val mapPath: String,
    val startId: String = "start"
)

data class BossDefinition(
    val id: String,
    val enemyId: String,
    val act: Int,
    val unlockFlag: String
)

data class WorldInteractable(
    val id: String,
    val type: InteractableType,
    val position: Point,
    val radius: Double = 28.0,
    val dialogueId: String? = null,
    val questId: String? = null,
    val enemyId: String? = null,
    val itemId: String? = null,
    val amount: Int = 1,
    val targetMap: String? = null,
    val targetStart: String? = null,
    val requiresFlag: String? = null,
    val setsFlag: String? = null
)

object GameCatalog {
    val weapons = linkedMapOf(
        "hunter_sword" to WeaponDefinition("hunter_sword", "Ashen Saber", damage = 18, staminaCost = 18.0, cooldown = 0.35, range = 32.0),
        "silver_pistol" to WeaponDefinition("silver_pistol", "Twin Silver Pistols", damage = 16, cooldown = 0.45, range = 170.0)
    )

    val enemies = linkedMapOf(
        "blood_thrall" to EnemyDefinition(
            id = "blood_thrall",
            name = "Blood Thrall",
            maxHp = 34,
            damage = 8,
            xpReward = 18,
            silverReward = 5,
            speed = 28.0,
            aggroRange = 110.0,
            attackRange = 18.0,
            attackCooldown = 0.9
        ),
        "road_stalker" to EnemyDefinition(
            id = "road_stalker",
            name = "Road Stalker",
            maxHp = 46,
            damage = 10,
            xpReward = 26,
            silverReward = 8,
            speed = 24.0,
            aggroRange = 120.0,
            attackRange = 18.0,
            attackCooldown = 1.0
        ),
        "act1_thrall_boss" to EnemyDefinition(
            id = "act1_thrall_boss",
            name = "The Red-Caped Thrall",
            maxHp = 95,
            damage = 14,
            xpReward = 70,
            silverReward = 30,
            speed = 20.0,
            aggroRange = 150.0,
            attackRange = 22.0,
            attackCooldown = 0.8,
            boss = true
        )
    )

    val items = linkedMapOf(
        "silver_rounds" to ItemDefinition("silver_rounds", "Silver Rounds", "Ammunition for the hunter's pistols."),
        "blood_tonic" to ItemDefinition("blood_tonic", "Blood Tonic", "Restores health between hunts."),
        "rookvale_seal" to ItemDefinition("rookvale_seal", "Rookvale Seal", "Proof that the village contract is complete.", stackable = false)
    )

    val quests = linkedMapOf(
        "rookvale_intro" to QuestDefinition(
            id = "rookvale_intro",
            title = "Act I: Bells Over Rookvale",
            act = 1,
            description = "Speak to the watch, load silver rounds, destroy the red-caped thrall, then press E at the east road gate.",
            rewardXp = 90,
            rewardSilver = 35,
            setsFlag = "rookvale_thrall_slain",
            nextQuestId = "haunted_road"
        ),
        "haunted_road" to QuestDefinition(
            id = "haunted_road",
            title = "Act II: The Haunted Road",
            act = 2,
            description = "The road to the chapel is open. Contracts and pistol upgrades await.",
            rewardXp = 0,
            rewardSilver = 0
        )
    )

    val dialogues = linkedMapOf(
        "rookvale_watch" to DialogueDefinition(
            id = "rookvale_watch",
            speaker = "Rookvale Watch",
            lines = listOf(
                "Hunter! The night is kicking in the doors.",
                "Take the east road. Cut down the red-caped thrall, then press E at the red gate to leave Rookvale."
            ),
            choices = listOf(
                DialogueChoice("Accept contract", "The contract is yours. Steel for the close ones, silver for the loud ones.", startsQuestId = "rookvale_intro"),
                DialogueChoice("Ask about the road", "Head east until you see the red road marker. The old gate opens only after the thrall falls.")
            )
        ),
        "save_lantern" to DialogueDefinition(
            id = "save_lantern",
            speaker = "Hunter's Lantern",
            lines = listOf("The lantern drinks a spark from your flint. Your trail is marked.")
        ),
        "road_gate" to DialogueDefinition(
            id = "road_gate",
            speaker = "East Road Gate",
            lines = listOf("A blood ward snarls across the road. Kill the red-caped thrall, then press E here to leave Rookvale.")
        ),
        "haunted_road_unlocked" to DialogueDefinition(
            id = "haunted_road_unlocked",
            speaker = "East Road Gate",
            lines = listOf("The ward splits open. Vera leaves Rookvale for the Haunted Road. Act II is unlocked.")
        ),
        "haunted_road_notice" to DialogueDefinition(
            id = "haunted_road_notice",
            speaker = "Roadside Chapel Marker",
            lines = listOf("The chapel bell rings without a hand on the rope. Act II contracts will gather here.")
        )
    )

    val areas = linkedMapOf(
        "rookvale" to AreaDefinition("rookvale", "Rookvale Village", act = 1, mapPath = "BasicTilemap/untitled.tmx"),
        "haunted_road" to AreaDefinition("haunted_road", "Haunted Road", act = 2, mapPath = "BasicTilemap/untitled.tmx"),
        "manor_district" to AreaDefinition("manor_district", "Manor District", act = 3, mapPath = "BasicTilemap/untitled.tmx"),
        "catacombs" to AreaDefinition("catacombs", "Blood Catacombs", act = 4, mapPath = "BasicTilemap/untitled.tmx"),
        "castle_assault" to AreaDefinition("castle_assault", "Castle Assault", act = 5, mapPath = "BasicTilemap/untitled.tmx")
    )

    val bosses = linkedMapOf(
        "act1_thrall_boss" to BossDefinition("act1_thrall_boss", "act1_thrall_boss", act = 1, unlockFlag = "rookvale_thrall_slain")
    )

    val defaultArea: AreaDefinition get() = areas.getValue("rookvale")
}
