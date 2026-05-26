import korlibs.image.color.*
import korlibs.korge.*
import korlibs.korge.scene.*
import korlibs.math.geom.*
import korlibs.time.*

suspend fun main() = Korge(
    windowSize = Size(1280, 720),
    virtualSize = Size(256, 256),
    backgroundColor = Colors["#151218"],
    displayMode = KorgeDisplayMode.TOP_LEFT_NO_CLIP
) {
    injector.mapPrototype { GameScene() }

    sceneContainer().changeTo<GameScene>(
        transition = AlphaTransition,
        time = 0.5.seconds
    )
}
