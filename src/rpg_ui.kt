import korlibs.event.*
import korlibs.image.color.*
import korlibs.korge.view.*
import korlibs.math.geom.*
import kotlin.math.*

class EdgeInput(private val stage: Stage) {
    private val previous = mutableSetOf<Key>()
    private val watched = listOf(
        Key.UP, Key.RIGHT, Key.DOWN, Key.LEFT,
        Key.W, Key.A, Key.S, Key.D,
        Key.E, Key.J, Key.K, Key.R, Key.SPACE,
        Key.ESCAPE, Key.I, Key.N1, Key.N2
    )

    fun justPressed(key: Key): Boolean = stage.keys[key] && key !in previous

    fun movementDirection(): Direction {
        val left = stage.keys[Key.LEFT] || stage.keys[Key.A]
        val right = stage.keys[Key.RIGHT] || stage.keys[Key.D]
        val up = stage.keys[Key.UP] || stage.keys[Key.W]
        val down = stage.keys[Key.DOWN] || stage.keys[Key.S]
        val dx = when {
            left && !right -> -1
            right && !left -> 1
            else -> 0
        }
        val dy = when {
            up && !down -> -1
            down && !up -> 1
            else -> 0
        }
        return when {
            dx < 0 -> Direction.LEFT
            dx > 0 -> Direction.RIGHT
            dy < 0 -> Direction.UP
            dy > 0 -> Direction.DOWN
            else -> Direction.NONE
        }
    }

    fun finishFrame() {
        previous.clear()
        watched.filterTo(previous) { stage.keys[it] }
    }
}

class RpgUi(
    root: Container,
    private val stateProvider: () -> GameState,
    private val areaProvider: () -> String,
    private val activeQuestProvider: () -> String,
    private val inventoryProvider: () -> String,
    private val logProvider: () -> List<String>
) {
    private val hudText: Text
    private val questText: Text
    private val messageText: Text
    private val logText: Text
    private val promptText: Text
    private val dialoguePanel: Container
    private val dialogueSpeaker: Text
    private val dialogueLine: Text
    private val dialogueChoices: Text
    private val menuPanel: Container
    private val menuText: Text

    init {
        root.solidRect(256, 40, Colors["#120d14"]) {
            alpha = 0.88
        }
        hudText = root.text("", textSize = 8.0, color = Colors["#f4e7d0"]) {
            xy(4, 3)
        }
        questText = root.text("", textSize = 7.0, color = Colors["#c9ffec"]) {
            xy(4, 18)
        }
        messageText = root.text("", textSize = 8.0, color = Colors["#ffd36b"]) {
            xy(4, 30)
        }
        root.solidRect(256, 43, Colors["#090710"]) {
            xy(0, 198)
            alpha = 0.72
        }
        logText = root.text("", textSize = 7.0, color = Colors["#d7c8a0"]) {
            xy(4, 202)
        }
        promptText = root.text("", textSize = 8.0, color = Colors["#ffffff"]) {
            xy(48, 238)
        }

        dialoguePanel = root.container {
            visible = false
            xy(8, 172)
            solidRect(240, 76, Colors["#0b0710"]) {
                alpha = 0.92
            }
        }
        dialogueSpeaker = dialoguePanel.text("", textSize = 9.0, color = Colors["#ff637d"]) {
            xy(8, 6)
        }
        dialogueLine = dialoguePanel.text("", textSize = 8.0, color = Colors["#f7f0dc"]) {
            xy(8, 20)
        }
        dialogueChoices = dialoguePanel.text("", textSize = 7.0, color = Colors["#9ee6ff"]) {
            xy(8, 50)
        }

        menuPanel = root.container {
            visible = false
            xy(22, 42)
            solidRect(212, 166, Colors["#17111d"]) {
                alpha = 0.96
            }
        }
        menuPanel.text("Hunter Ledger", textSize = 11.0, color = Colors["#ffd36b"]) {
            xy(10, 8)
        }
        menuText = menuPanel.text("", textSize = 8.0, color = Colors["#f4e7d0"]) {
            xy(10, 28)
        }
        refresh()
    }

    fun refresh() {
        val state = stateProvider()
        hudText.text = "HP ${state.stats.hp}/${state.stats.maxHp}  STA ${state.stats.stamina.roundToInt()}/${state.stats.maxStamina.roundToInt()}  Ammo ${state.stats.ammo}/${state.stats.maxAmmo}  Silver ${state.stats.silver}"
        questText.text = "${areaProvider()}  Lv ${state.stats.level}  XP ${state.stats.xp}/${state.stats.xpToNext}  ${activeQuestProvider()}"
        logText.text = logProvider().joinToString("\n")
        menuText.text = buildString {
            appendLine(areaProvider())
            appendLine()
            appendLine("Quest")
            appendLine(activeQuestProvider())
            appendLine()
            appendLine("Inventory")
            appendLine(inventoryProvider())
            appendLine()
            appendLine("Controls")
            appendLine("WASD move  J sword  K pistol  R reload")
            appendLine("Space dodge  E interact  I close")
        }
    }

    fun setMessage(message: String) {
        messageText.text = message
    }

    fun setPrompt(message: String) {
        promptText.text = message
    }

    fun setMenuVisible(visible: Boolean) {
        menuPanel.visible = visible
    }

    fun renderDialogue(frame: DialogueFrame?) {
        dialoguePanel.visible = frame != null
        if (frame == null) return
        dialogueSpeaker.text = frame.speaker
        dialogueLine.text = wrap(frame.line, 44)
        dialogueChoices.text = if (frame.choices.isEmpty()) {
            "E: continue"
        } else {
            frame.choices.take(2).mapIndexed { index, choice -> "${index + 1}. ${choice.label}" }.joinToString("\n")
        }
    }

    private fun wrap(text: String, max: Int): String {
        val words = text.split(" ")
        val lines = arrayListOf<String>()
        var current = ""
        words.forEach { word ->
            val next = if (current.isEmpty()) word else "$current $word"
            if (next.length > max) {
                lines += current
                current = word
            } else {
                current = next
            }
        }
        if (current.isNotEmpty()) lines += current
        return lines.joinToString("\n")
    }
}
