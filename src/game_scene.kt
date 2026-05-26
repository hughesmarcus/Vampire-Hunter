import korlibs.datastructure.iterators.*
import korlibs.event.*
import korlibs.image.atlas.*
import korlibs.image.color.*
import korlibs.image.format.*
import korlibs.image.tiles.tiled.*
import korlibs.io.file.std.*
import korlibs.korge.scene.*
import korlibs.korge.tiled.*
import korlibs.korge.view.*
import korlibs.korge.view.animation.*
import korlibs.korge.view.camera.*
import korlibs.korge.view.collision.*
import korlibs.korge.view.filter.*
import korlibs.math.geom.*
import korlibs.time.*
import kotlinx.coroutines.*
import kotlin.math.*

class GameScene : Scene() {
    private val atlas = MutableAtlasUnit(2048, 2048)
    private val saveRepository = SaveRepository()
    private val combat = CombatSystem()
    private val questSystem = QuestSystem(GameCatalog.quests)
    private val inventorySystem = InventorySystem(GameCatalog.items)
    private val mapEvents = MapEventSystem()
    private val dialogueSystem = DialogueSystem(GameCatalog.dialogues)

    private lateinit var state: GameState
    private lateinit var tilemap: TiledMap
    private lateinit var vampireSprites: ImageDataContainer

    override suspend fun SContainer.sceneInit() {
        state = saveRepository.loadOrDefault()
        if (!RookvaleNavigation.canStandAt(Point(state.playerX, state.playerY))) {
            state.playerX = 335.0
            state.playerY = 272.0
        }
        tilemap = resourcesVfs[GameCatalog.areas[state.mapId]?.mapPath ?: GameCatalog.defaultArea.mapPath].readTiledMap(atlas = atlas)
        vampireSprites = resourcesVfs["vampire.ase"].readImageDataContainer(ASE.toProps(), atlas = atlas)
    }

    override suspend fun SContainer.sceneMain() {
        container {
            lateinit var player: ImageDataView
            lateinit var tiledMapView: TiledMapView
            val enemies = arrayListOf<EnemyActor>()
            val interactables = arrayListOf<WorldInteractable>()
            var facing = Direction.DOWN
            var menuOpen = false
            var messageTimer = 0.0
            var defeatRecoveryTimer = 0.0
            val input = EdgeInput(stage!!)

            val cameraContainer = cameraContainer(
                Size(views.actualVirtualWidth, 256),
                block = { clampToBounds = true }
            ) {
                tiledMapView = tiledMapView(tilemap, smoothing = false, showShapes = false)
                tiledMapView.filter = IdentityFilter(false)

                val charactersLayer = (tiledMapView["characters"].firstOrNull as? Container) ?: container()
                charactersLayer.keepChildrenSortedByY()

                spawnTiledNpcs(tiledMapView, charactersLayer, interactables)
                spawnCampaignInteractables(charactersLayer, interactables)
                spawnCampaignEnemies(charactersLayer, enemies)

                val startPos = tiledMapView["start"].firstOrNull?.pos ?: Point(state.playerX, state.playerY)
                player = charactersLayer.imageDataView(vampireSprites["vampire"], "down", playing = false, smoothing = false) {
                    xy(if (state.playerX > 0.0) state.playerX else startPos.x, if (state.playerY > 0.0) state.playerY else startPos.y)
                    name = "Vera Cross"
                }
            }

            cameraContainer.cameraViewportBounds = tiledMapView.getLocalBounds()
            cameraContainer.follow(player, setImmediately = true)

            onStageResized { _, _ ->
                cameraContainer.width = views.actualVirtualWidth.toDouble()
                cameraContainer.height = 256.0
            }

            val ui = RpgUi(
                root = this,
                stateProvider = { state },
                activeQuestProvider = { questSystem.activeQuestTitle(state) },
                inventoryProvider = { inventorySystem.describe(state) }
            )

            fun flash(message: String) {
                ui.setMessage(message)
                messageTimer = 2.2
            }

            fun saveGame(message: String = "Game saved") {
                state.playerX = player.x
                state.playerY = player.y
                @OptIn(DelicateCoroutinesApi::class)
                GlobalScope.launch {
                    saveRepository.save(state)
                }
                flash(message)
            }

            fun completeQuest(id: String) {
                val completed = questSystem.complete(state, id, inventorySystem)
                if (completed != null) flash(completed)
            }

            fun defeatEnemy(enemy: EnemyActor) {
                val def = enemy.runtime.definition
                enemy.view.visible = false
                enemy.runtime.defeated = true
                state.stats.addXp(def.xpReward)
                state.stats.silver += def.silverReward
                flash("+${def.xpReward} XP  +${def.silverReward} silver")
                if (def.boss) state.defeatedBosses += def.id
                if (def.id == "act1_thrall_boss") completeQuest("rookvale_intro")
            }

            addUpdater { dt ->
                val seconds = dt / 1.seconds
                combat.update(seconds)
                state.stats.recover(seconds)
                defeatRecoveryTimer = max(0.0, defeatRecoveryTimer - seconds)
                if (messageTimer > 0.0) {
                    messageTimer -= seconds
                    if (messageTimer <= 0.0) ui.setMessage("")
                }

                if (state.stats.hp <= 0 && defeatRecoveryTimer <= 0.0) {
                    state.stats.hp = max(1, state.stats.maxHp / 2)
                    state.stats.stamina = state.stats.maxStamina
                    state.stats.silver = max(0, state.stats.silver - 10)
                    player.xy(tiledMapView["start"].firstOrNull?.pos ?: Point(335, 272))
                    defeatRecoveryTimer = 2.0
                    flash("Vera staggers back to the lantern. -10 silver.")
                }

                if (input.justPressed(Key.ESCAPE) || input.justPressed(Key.I)) {
                    menuOpen = !menuOpen
                    ui.setMenuVisible(menuOpen)
                }

                if (dialogueSystem.isOpen) {
                    if (input.justPressed(Key.N1)) dialogueSystem.choose(0, state, questSystem)
                    if (input.justPressed(Key.N2)) dialogueSystem.choose(1, state, questSystem)
                    if (input.justPressed(Key.E) || input.justPressed(Key.SPACE)) dialogueSystem.advance(state, questSystem)
                    ui.renderDialogue(dialogueSystem.current())
                    ui.refresh()
                    input.finishFrame()
                    return@addUpdater
                } else {
                    ui.renderDialogue(null)
                }

                if (!menuOpen) {
                    val direction = input.movementDirection()
                    if (direction != Direction.NONE) {
                        facing = direction
                        val speed = if (combat.isDodging) 4.8 else 2.0
                        val dpos = Point(direction.dx, direction.dy).normalized * (speed * (dt / 16.0.milliseconds))
                        player.tryMoveInRookvale(tiledMapView, dpos.x, dpos.y)
                        player.animation = direction.animationName
                    }

                    if (input.justPressed(Key.SPACE) && combat.tryDodge(state)) {
                        player.tryMoveInRookvale(tiledMapView, facing.dx * 26.0, facing.dy * 26.0)
                    }

                    if (input.justPressed(Key.J)) {
                        val hits = combat.trySwordAttack(state, Point(player.x, player.y), facing, enemies.map { it.runtime })
                        if (hits == 0) flash("The blade cuts only moonlight.")
                    }

                    if (input.justPressed(Key.K)) {
                        val hit = combat.tryPistolShot(state, Point(player.x, player.y), facing, enemies.map { it.runtime })
                        if (hit == null) {
                            flash(if (state.stats.ammo <= 0) "Dry chambers. Press R to reload." else "Shot missed.")
                        } else {
                            flash("Silver shot!")
                        }
                    }

                    if (input.justPressed(Key.R)) {
                        val reloaded = combat.reloadPistol(state)
                        flash(if (reloaded) "Pistols reloaded." else "No silver rounds left.")
                    }

                    if (input.justPressed(Key.E)) {
                        val action = mapEvents.nearest(Point(player.x, player.y), interactables)
                        if (action == null) {
                            flash("No one close enough to talk to.")
                        } else {
                            handleInteraction(action, state, dialogueSystem, questSystem, inventorySystem, ::saveGame, ::flash)
                        }
                    }

                    ui.setPrompt(interactionPrompt(mapEvents.nearest(Point(player.x, player.y), interactables), state))
                    updateEnemyActors(seconds, Point(player.x, player.y), enemies, tiledMapView, state, combat.isDodging, ::defeatEnemy)
                    if (direction != Direction.NONE) {
                        player.play()
                    } else {
                        player.stop()
                        player.rewind()
                    }
                }

                enemies.fastForEach { enemy ->
                    enemy.view.alpha = if (enemy.runtime.justHitTimer > 0.0) 0.45 else 1.0
                    enemy.runtime.justHitTimer = max(0.0, enemy.runtime.justHitTimer - seconds)
                    if (enemy.runtime.hp <= 0 && !enemy.runtime.defeated) defeatEnemy(enemy)
                }

                state.playerX = player.x
                state.playerY = player.y
                ui.refresh()
                input.finishFrame()
            }
        }
    }

    private fun Container.spawnTiledNpcs(
        tiledMapView: TiledMapView,
        charactersLayer: Container,
        interactables: MutableList<WorldInteractable>
    ) {
        for (obj in tiledMapView.tiledMap.data.getObjectByType("npc")) {
            val npc = charactersLayer.imageDataView(
                vampireSprites[obj.str("skin")],
                "down",
                playing = false,
                smoothing = false
            ) {
                xy(obj.x, obj.y)
                name = obj.name.ifBlank { "rookvale_watch" }
            }
            interactables += WorldInteractable(
                id = obj.name.ifBlank { "rookvale_watch" },
                type = InteractableType.NPC,
                position = Point(npc.x, npc.y),
                dialogueId = "rookvale_watch"
            )
        }
    }

    private fun Container.spawnCampaignInteractables(
        charactersLayer: Container,
        interactables: MutableList<WorldInteractable>
    ) {
        charactersLayer.solidRect(10, 10, Colors["#7d4a24"]) {
            xy(378, 262)
        }
        interactables += WorldInteractable(
            id = "rookvale_chest",
            type = InteractableType.CHEST,
            position = Point(382, 266),
            itemId = "silver_rounds",
            amount = 6,
            setsFlag = "rookvale_chest_opened"
        )

        charactersLayer.solidRect(12, 12, Colors["#20615a"]) {
            xy(304, 246)
        }
        interactables += WorldInteractable(
            id = "rookvale_save_lantern",
            type = InteractableType.SAVE,
            position = Point(310, 252),
            dialogueId = "save_lantern"
        )

        charactersLayer.solidRect(16, 8, Colors["#a03d30"]) {
            xy(760, 224)
        }
        interactables += WorldInteractable(
            id = "road_gate",
            type = InteractableType.EXIT,
            position = Point(768, 228),
            requiresFlag = "rookvale_thrall_slain",
            dialogueId = "road_gate",
            targetMap = "haunted_road"
        )
    }

    private fun Container.spawnCampaignEnemies(
        charactersLayer: Container,
        enemies: MutableList<EnemyActor>
    ) {
        fun addEnemy(defId: String, position: Point, bossSprite: Boolean = false) {
            val def = GameCatalog.enemies.getValue(defId)
            val view = if (bossSprite) {
                charactersLayer.imageDataView(vampireSprites["vamp"], "down", playing = true, smoothing = false) {
                    xy(position)
                }
            } else {
                charactersLayer.imageDataView(vampireSprites["vamp"], "down", playing = true, smoothing = false) {
                    xy(position)
                }
            }
            enemies += EnemyActor(view, EnemyRuntime(def, position))
        }

        addEnemy("blood_thrall", Point(434, 256))
        addEnemy("road_stalker", Point(615, 246))
        if ("act1_thrall_boss" !in state.defeatedBosses) {
            addEnemy("act1_thrall_boss", Point(724, 244), bossSprite = true)
        }
    }
}
