import korlibs.datastructure.iterators.*
import korlibs.korge.view.*
import korlibs.korge.view.collision.*
import korlibs.math.geom.*
import korlibs.math.geom.collider.*
import kotlin.math.*

val Direction.animationName: String get() = when (this) {
    Direction.UP -> "up"
    Direction.RIGHT -> "right"
    Direction.DOWN -> "down"
    Direction.LEFT -> "left"
    Direction.NONE -> "down"
}

object RookvaleNavigation {
    private val walkable = listOf(
        Rectangle(196.0, 224.0, 408.0, 174.0),
        Rectangle(604.0, 224.0, 140.0, 190.0),
        Rectangle(704.0, 224.0, 104.0, 174.0),
        Rectangle(380.0, 332.0, 116.0, 72.0)
    )
    private val blocked = listOf(
        Rectangle(350.0, 78.0, 300.0, 186.0),
        Rectangle(188.0, 398.0, 370.0, 150.0),
        Rectangle(636.0, 398.0, 185.0, 150.0),
        Rectangle(760.0, 72.0, 48.0, 122.0)
    )

    fun canStandAt(point: Point): Boolean {
        return walkable.any { point in it } && blocked.none { point in it }
    }
}

fun campaignStartPoint(areaId: String): Point = when (areaId) {
    "haunted_road" -> Point(248, 270)
    else -> Point(335, 272)
}

fun areaTitle(areaId: String): String = GameCatalog.areas[areaId]?.title ?: areaId

fun interactionPrompt(action: WorldInteractable?, state: GameState): String {
    return when {
        action == null -> ""
        action.type == InteractableType.EXIT && action.requiresFlag !in state.flags -> "Defeat the red-caped thrall to open the east road"
        action.type == InteractableType.EXIT -> "Press E: travel to ${areaTitle(action.targetMap ?: "haunted_road")}"
        action.type == InteractableType.CHEST && action.setsFlag in state.flags -> ""
        action.type == InteractableType.CHEST -> "Press E: open chest"
        action.type == InteractableType.SAVE -> "Press E: save at lantern"
        action.type == InteractableType.NPC -> "Press E: talk"
        else -> "Press E: interact"
    }
}

fun defaultObjectiveHint(state: GameState): String {
    return when {
        state.mapId == "rookvale" && "rookvale_thrall_slain" in state.flags -> "Go east to the EAST ROAD sign, then press E."
        state.mapId == "rookvale" -> "Talk to the Rookvale Watch west of the lantern."
        state.mapId == "haunted_road" -> "Follow the road east toward the chapel marker."
        else -> "Hunt the next contract."
    }
}

fun View.tryMoveInRookvale(collider: HitTestable, dx: Double, dy: Double): Boolean {
    val old = pos
    pos = Point(x + dx, y + dy)
    if (!RookvaleNavigation.canStandAt(pos)) {
        pos = old
        return false
    }
    return pos != old
}

fun updateEnemyActors(
    seconds: Double,
    playerPos: Point,
    enemies: List<EnemyActor>,
    collider: HitTestable,
    state: GameState,
    playerInvulnerable: Boolean,
    defeatEnemy: (EnemyActor) -> Unit
) {
    enemies.fastForEach { actor ->
        val enemy = actor.runtime
        if (enemy.defeated) return@fastForEach
        val dx = playerPos.x - actor.view.x
        val dy = playerPos.y - actor.view.y
        val distance = hypot(dx, dy)
        if (distance < enemy.definition.aggroRange && distance > 8.0) {
            val step = Point(dx / distance, dy / distance) * (enemy.definition.speed * seconds)
            actor.view.tryMoveInRookvale(collider, step.x, step.y)
            enemy.position = Point(actor.view.x, actor.view.y)
        }
        enemy.attackTimer = max(0.0, enemy.attackTimer - seconds)
        if (!playerInvulnerable && state.stats.hp > 0 && distance < enemy.definition.attackRange && enemy.attackTimer <= 0.0) {
            state.stats.takeDamage(enemy.definition.damage)
            enemy.attackTimer = enemy.definition.attackCooldown
        }
        if (enemy.hp <= 0) defeatEnemy(actor)
    }
}

fun handleInteraction(
    action: WorldInteractable,
    state: GameState,
    dialogueSystem: DialogueSystem,
    questSystem: QuestSystem,
    inventorySystem: InventorySystem,
    saveGame: (String) -> Unit,
    flash: (String) -> Unit,
    changeArea: (String) -> Unit = {}
) {
    if (action.requiresFlag != null && action.requiresFlag !in state.flags) {
        action.dialogueId?.let { dialogueSystem.open(it) } ?: flash("A stronger curse bars the way.")
        return
    }
    when (action.type) {
        InteractableType.NPC, InteractableType.SHOP, InteractableType.ENEMY -> action.dialogueId?.let { dialogueSystem.open(it) }
        InteractableType.CHEST -> {
            if (action.setsFlag != null && action.setsFlag in state.flags) {
                flash("Already cleared out.")
            } else {
                inventorySystem.add(state, action.itemId ?: "silver_rounds", action.amount)
                action.setsFlag?.let { state.flags += it }
                flash("Found ${action.amount} silver rounds.")
            }
        }
        InteractableType.SAVE -> {
            action.dialogueId?.let { dialogueSystem.open(it) }
            saveGame("Lantern save recorded.")
        }
        InteractableType.EXIT -> {
            if ("rookvale_thrall_slain" in state.flags) {
                val targetMap = action.targetMap ?: "haunted_road"
                val start = campaignStartPoint(targetMap)
                state.mapId = targetMap
                state.playerX = start.x
                state.playerY = start.y
                action.dialogueId?.let { dialogueSystem.open("haunted_road_unlocked") }
                flash("Entering ${areaTitle(targetMap)}.")
                changeArea(targetMap)
            } else {
                action.dialogueId?.let { dialogueSystem.open(it) }
            }
        }
        InteractableType.EVENT -> action.dialogueId?.let { dialogueSystem.open(it) }
    }
    action.questId?.let { questSystem.start(state, it) }
}

fun Container.keepChildrenSortedByY() {
    addUpdater {
        children.fastForEach { it.zIndex = it.y }
    }
}
