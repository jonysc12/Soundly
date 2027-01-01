package com.soundly.ai.director

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth

class DirectorMindTest {
    private val march = DirectorOption(DirectorTheme.Month(YearMonth.of(2026, 3)), "What they had on repeat in marzo 2026", listOf("Zoé", "Porter"))
    private val scene = DirectorScene(
        now = LocalDateTime.of(2026, 12, 26, 22, 0),
        options = listOf(DirectorOption(DirectorTheme.Favorites, "What they play the most lately"), march),
        avoided = listOf("reggaetón", "Maná"),
        played = listOf("Noche de siempre"),
    )

    @Test
    fun picksAnOptionInItsOwnWords() {
        val planned = DirectorMind.read("""{"sections":[{"option":2,"title":"Tu marzo en bucle","intro":"En marzo no soltabas a Zoé. Vamos a volver un ratito."}]}""", scene).single()
        assertEquals(march.theme, planned.theme)
        assertEquals(SectionWords("Tu marzo en bucle", "En marzo no soltabas a Zoé. Vamos a volver un ratito."), planned.words)
    }

    @Test
    fun hasIdeasOfItsOwn() {
        val planned = DirectorMind.read(
            """{"sections":[{"artists":["Caribou","Maná","Bonobo","Tycho","bonobo"],"title":"Madrugada en movimiento","intro":"Ya es de noche: bajamos la luz, no el ritmo."}, {"option":"1","title":"Lo de siempre","intro":"Y ahora, terreno conocido."}]}""",
            scene,
        )
        assertEquals(listOf(DirectorTheme.Idea("Madrugada en movimiento", listOf("Caribou", "Bonobo", "Tycho")), DirectorTheme.Favorites), planned.map { it.theme })
    }

    @Test
    fun dropsWhatCannotBeUsed() {
        fun read(section: String, scene: DirectorScene = this.scene) = DirectorMind.read("""{"sections":[$section]}""", scene)
        assertTrue("no existe", read("""{"option":9,"title":"Algo","intro":"Algo nuevo"}""").isEmpty())
        assertTrue("ya sonó", read("""{"artists":["A1","B2","C3"],"title":"Noche de siempre","intro":"Otra vez"}""").isEmpty())
        assertTrue("muy pocos", read("""{"artists":["Zoé"],"title":"Solo Zoé","intro":"Va"}""").isEmpty())
        assertTrue("sin conexión no inventa", read("""{"artists":["A1","B2","C3"],"title":"Idea","intro":"Va"}""", scene.copy(canInvent = false)).isEmpty())
        assertTrue(DirectorMind.read("no sé qué poner", scene).isEmpty())
        assertNull("lo que no quiere oír no se nombra", read("""{"option":1,"title":"Puro reggaetón","intro":"Va"}""").single().words)
    }

    @Test
    fun aMadeUpYearIsNotSaid() {
        fun intro(text: String) = DirectorMind.read("""{"option":2,"title":"Marzo","intro":"$text"}""", scene).single().words?.intro
        assertEquals("Esto sonaba en marzo de 2026.", intro("Esto sonaba en marzo de 2026."))
        assertNull(intro("Un clásico de 1997 para empezar."))
        assertEquals("Puro sabor de los 90.", intro("Puro sabor de los 90."))
    }

    @Test
    fun aLongIntroductionKeepsItsWholeSentences() {
        fun intro(text: String) = DirectorMind.read("""{"option":1,"title":"Lo tuyo","intro":"$text"}""", scene).single().words?.intro
        val tail = "Y ahora te cuento con muchísimo detalle todo lo que tengo pensado para el resto de la noche, que no es poco, ya verás."
        assertEquals("Volvemos a casa.", intro("Volvemos a casa. $tail"))
        assertNull(intro(tail.repeat(2).replace(".", ",")))
    }

    @Test
    fun theIntroductionMustMatchTheSongs() {
        val planned = PlannedSection(march.theme, SectionWords("Tu marzo", "Vuelven Zoé y compañía."), march.voices)
        assertEquals("Vuelven Zoé y compañía.", planned.wordsFor(listOf("Zoé", "Siddhartha"))?.intro)
        // Zoé no salió elegido: el título vale, la frase no.
        assertEquals(SectionWords("Tu marzo", null), planned.wordsFor(listOf("Siddhartha")))
    }

    @Test
    fun aPlanSurvivesClosingTheApp() {
        val sections = listOf(
            DirectorSection(0, DirectorTheme.Idea("Luz baja", listOf("Bonobo", "Tycho")), listOf(1, 2, 3), "Bonobo", SectionWords("Luz baja", "Bajamos la luz.")),
            DirectorSection(1, march.theme, listOf(4, 5), "Zoé", SectionWords("Tu marzo", null)),
            DirectorSection(2, DirectorTheme.Favorites, listOf(6), "Zoé"),
        )
        assertEquals(sections, DirectorRun.decode(DirectorRun.encode(sections)))
        // Lo que guardó la versión anterior, sin palabras propias.
        assertEquals(listOf(sections[2]), DirectorRun.decode("2\t6\tZoé\tfavorites"))
    }

    @Test
    fun knowsWhatHappened() {
        val text = DirectorMind.describe(scene.copy(liked = listOf("Porter"), skipped = listOf("Kenia OS"), wish = "algo para manejar"), count = 3)
        listOf("Saturday, 22:00", "They just liked: Porter", "They just skipped: Kenia OS", "They asked for: algo para manejar", "2. What they had on repeat in marzo 2026 (Zoé, Porter)", "next 3 sections")
            .forEach { assertTrue(it, it in text) }
    }
}
