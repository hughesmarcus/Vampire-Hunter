import korlibs.datastructure.iterators.*
import korlibs.korge.view.*
import korlibs.korge.view.collision.*
import korlibs.math.geom.*
import korlibs.math.geom.collider.*
import kotlin.math.*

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
            actor.view.moveWithHitTestable(collider, step.x, step.y)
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
    flash: (String) -> Unit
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
                flash("Act II route unlocked: Haunted Road.")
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
