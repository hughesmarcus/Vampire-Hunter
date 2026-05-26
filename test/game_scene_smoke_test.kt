import korlibs.korge.scene.*
import korlibs.korge.tests.*
import kotlin.test.*

class GameSceneSmokeTest : ViewsForTesting() {
    @Test
    fun gameSceneBootsInTestHarness() = viewsTest {
        views.injector.mapPrototype { GameScene() }
        val scenes = sceneContainer()
        scenes.changeTo<GameScene>()
        assertTrue(views.stage.numChildren > 0)
    }
}
