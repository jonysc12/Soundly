package com.soundly.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soundly.R
import com.soundly.cloud.containerTransformSource
import com.soundly.cloud.interceptSwipeBack
import com.soundly.cloud.markContainerTransformTap
import com.soundly.data.model.generateArtistId
import com.soundly.home.ui.DetailDestination
import com.soundly.home.ui.HomeBarAvatar
import com.soundly.home.ui.HomeDetailMochiHost
import com.soundly.home.ui.HomeDetailNavigator
import com.soundly.home.ui.encodeHomeRoute
import com.soundly.home.ui.homeRouteToDetail
import com.soundly.home.ui.rememberHomeDetailNavigator
import com.soundly.home.ui.toPersistedValue
import com.soundly.home.ui.withArtistName
import com.soundly.ui.componentes.DetailHeaderOption
import com.soundly.ui.componentes.RegisterDetailHeader
import com.soundly.ui.componentes.RegisterFloatingTabFilter
import com.soundly.ui.navigation.ArtistCatalogPage
import com.soundly.ui.navigation.DetailContainerTarget
import com.soundly.ui.navigation.LocalArtistCatalogPage
import com.soundly.ui.navigation.LocalDetailPageOwner
import com.soundly.ui.theme.SoundlyTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import ui.feice.mochi.basic.MochiBarIconDropdown
import ui.feice.mochi.basic.MochiItem

class HomeDetailMochiHostTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var nav: HomeDetailNavigator
    private var backEnabled by mutableStateOf(true)
    private var filterOptions by mutableStateOf<ImmutableList<String>?>(null)
    private var innerLayer by mutableStateOf(false)
    private lateinit var barAvatar: HomeBarAvatar
    private var menuOpens = 0
    private var innerCloses = 0
    private var outerBacks = 0
    private var cancelled = 0
    private var avatarClicks = 0
    private var composedDetails = 0
    private var pageTaps = 0
    private var selectedFilter = -1
    private val pageModels = mutableMapOf<Long, PageModel>()
    private val catalogPages = mutableMapOf<String?, Pair<Long, ArtistCatalogPage>>()

    @Before
    fun setUp() {
        rule.setContent {
            SoundlyTheme {
                nav = rememberHomeDetailNavigator("test")
                BackHandler { outerBacks++ }
                barAvatar = remember {
                    HomeBarAvatar(visible = { true }) { buttonModifier ->
                        // Cada página apilada tiene su propio botón, y por tanto su propio menú.
                        var expanded by remember { mutableStateOf(false) }
                        SideEffect { if (expanded) menuOpens++ }
                        MochiBarIconDropdown(
                            expanded = expanded,
                            onExpandedChange = { expanded = it },
                            items = persistentListOf(MochiItem("Settings")),
                            onItemClick = {
                                expanded = false
                                avatarClicks++
                            },
                            modifier = buttonModifier,
                            navId = "profile",
                            contentKey = "profile",
                        ) { Box(Modifier.size(20.dp).testTag("avatar")) }
                    }
                }
                HomeDetailMochiHost(
                    navigator = nav,
                    avatar = barAvatar,
                    backEnabled = backEnabled && nav.isNotEmpty(),
                    root = {
                        filterOptions?.let { options ->
                            RegisterFloatingTabFilter("Music", options, selectedIndex = { 0 }, onSelect = { selectedFilter = it })
                        }
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Box(
                                Modifier
                                    .size(120.dp)
                                    .containerTransformSource(CARD_KEY)
                                    .testTag("card")
                                    .clickable {
                                        markContainerTransformTap(CARD_KEY)
                                        nav.open(DetailDestination.Album(1, transitionKey = CARD_KEY))
                                    },
                            ) { Text("Card") }
                        }
                    },
                    detail = { destination ->
                        val id = (destination as DetailDestination.Album).id
                        val model = viewModel<PageModel>(checkNotNull(LocalDetailPageOwner.current))
                        val catalog = checkNotNull(LocalArtistCatalogPage.current)
                        SideEffect {
                            catalogPages[catalog.title] = id to catalog
                            composedDetails++
                            pageModels[id] = model
                        }
                        DetailContainerTarget(key = destination.transitionKey) {
                            RegisterDetailHeader(
                                title = "Title $id",
                                onBack = nav::pop,
                                options = listOf(
                                    DetailHeaderOption(Icons.Rounded.Close, "Cancel 45%", progress = 0.45f) { cancelled++ },
                                ),
                            )
                            BackHandler(enabled = innerLayer) { closeInner() }
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .interceptSwipeBack(innerLayer) { closeInner() }
                                    .testTag("page$id")
                                    .clickable { pageTaps++ },
                                Alignment.Center,
                            ) { Text("Detail $id") }
                        }
                    },
                )
            }
        }
    }

    private fun closeInner() {
        innerLayer = false
        innerCloses++
    }

    private fun systemBack() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    private fun openAlbums(count: Int) {
        for (id in 1..count) {
            rule.runOnUiThread { nav.open(DetailDestination.Album(id.toLong())) }
            rule.waitForIdle()
        }
    }

    @Test
    fun cardOpensDetailAndBackReturnsToIt() {
        rule.onNodeWithTag("card").performClick()
        rule.onNodeWithText("Detail 1").assertIsDisplayed()
        assertEquals(CARD_KEY, nav.single().transitionKey)
        systemBack()
        assertEquals(0, nav.size)
        rule.onNodeWithTag("card").assertIsDisplayed()
        assertEquals(0, outerBacks)
    }

    @Test
    fun backIsIgnoredWhileHomeIsNotTheVisibleTab() {
        openAlbums(1)
        backEnabled = false
        rule.waitForIdle()
        systemBack()
        assertEquals(1, nav.size)
        assertEquals(1, outerBacks)
        backEnabled = true
        rule.waitForIdle()
        systemBack()
        assertEquals(0, nav.size)
        assertEquals(1, outerBacks)
    }

    @Test
    fun backClosesTheProfileMenuBeforeThePage() {
        openAlbums(1)
        rule.onAllNodesWithTag("avatar", useUnmergedTree = true).onLast().performClick()
        rule.waitForIdle()
        assertEquals(1, menuOpens)
        rule.onNodeWithText("Settings").assertIsDisplayed()
        systemBack()
        rule.onNodeWithText("Settings").assertDoesNotExist()
        assertEquals(1, nav.size)
        assertEquals(0, outerBacks)
        systemBack()
        assertEquals(0, nav.size)
    }

    @Test
    fun backClosesTheOptionsMenuBeforeALayerComposedLater() {
        openAlbums(1)
        innerLayer = true
        rule.waitForIdle()
        val item = "45% · ${rule.activity.getString(R.string.exit_dialog_cancel)}"
        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.cd_more_options)).onLast().performClick()
        rule.onNodeWithText(item).assertIsDisplayed()
        systemBack()
        rule.onNodeWithText(item).assertDoesNotExist()
        assertEquals(0, innerCloses)
        systemBack()
        assertEquals(1, innerCloses)
        assertEquals(1, nav.size)
    }

    @Test
    fun innerLayerClosesBeforeThePageAfterTheGateIsToggled() {
        openAlbums(1)
        innerLayer = true
        backEnabled = false
        rule.waitForIdle()
        backEnabled = true
        rule.waitForIdle()
        systemBack()
        assertEquals(1, innerCloses)
        assertEquals(1, nav.size)
    }

    @Test
    fun swipeClosesTheInnerLayerFirstAndThenThePage() {
        openAlbums(2)
        innerLayer = true
        rule.waitForIdle()
        rule.onNodeWithTag("page2").performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(1, innerCloses)
        assertEquals(2, nav.size)
        rule.onNodeWithTag("page2").performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(1, nav.size)
        rule.onNodeWithText("Detail 1").assertIsDisplayed()
    }

    @Test
    fun barBackButtonAndProgressOptionWork() {
        openAlbums(2)
        // Mochi mantiene compuesta la página inferior: el último nodo es el de la visible.
        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.cd_more_options)).onLast().performClick()
        rule.onNodeWithText("45% · ${rule.activity.getString(R.string.exit_dialog_cancel)}").performClick()
        rule.waitForIdle()
        assertEquals(1, cancelled)
        rule.onAllNodesWithContentDescription(
            rule.activity.getString(ui.feice.mochi.R.string.mochi_back),
        ).onLast().performClick()
        rule.waitForIdle()
        assertEquals(1, nav.size)
    }

    @Test
    fun detailIsComposedWhenThePageArrivesWithoutWaitingForTheTransitionToEnd() {
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { nav.open(DetailDestination.Album(1)) }
        rule.mainClock.advanceTimeBy(100)
        assertEquals(true, nav.navigator.isTransitioning)
        assertEquals(0, composedDetails)
        rule.mainClock.advanceTimeUntil { composedDetails > 0 }
        assertEquals(true, nav.navigator.isTransitioning)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Detail 1").assertIsDisplayed()
    }

    @Test
    fun eachPageKeepsItsOwnViewModelUntilItIsClosed() {
        openAlbums(3)
        val (first, second, third) = listOf(1L, 2L, 3L).map(pageModels::getValue)
        assertEquals(3, setOf(first, second, third).size)
        systemBack()
        systemBack()
        rule.onNodeWithText("Detail 1").assertIsDisplayed()
        assertTrue(third.cleared && second.cleared)
        assertFalse(first.cleared)
        assertEquals(first, pageModels[1L])
        systemBack()
        assertTrue(first.cleared)
    }

    @Test
    fun tabFilterLivesInTheBarOfTheRootPage() {
        filterOptions = persistentListOf("Songs", "Albums")
        rule.waitForIdle()
        rule.onNodeWithText("Songs", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Albums").performClick()
        rule.waitForIdle()
        assertEquals(1, selectedFilter)
        openAlbums(1)
        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.cd_more_options)).onLast().assertIsDisplayed()
        systemBack()
        rule.onNodeWithText("Songs", useUnmergedTree = true).assertIsDisplayed()
    }

    /** Al deslizar entre pestañas el filtro lo dibuja la cabecera flotante; con un detalle abierto no hay filtro. */
    @Test
    fun floatingHeaderReceivesTheFilterOnlyAtTheRoot() {
        assertEquals(null, barAvatar.floatingFilter)
        filterOptions = persistentListOf("Songs", "Albums")
        rule.waitForIdle()
        assertEquals(listOf("Songs", "Albums"), barAvatar.floatingFilter?.options)

        rule.onNodeWithTag("card").performClick()
        rule.waitForIdle()
        assertEquals(null, barAvatar.floatingFilter)

        systemBack()
        assertEquals(listOf("Songs", "Albums"), barAvatar.floatingFilter?.options)
        filterOptions = null
        rule.waitForIdle()
        assertEquals(null, barAvatar.floatingFilter)
    }

    @Test
    fun tappedCardExpandsIntoTheDetail() {
        val restingLeft = cardLeft()
        val midLeft = cardLeftWhileOpening { rule.onNodeWithTag("card").performClick() }
        assertEquals(restingLeft, midLeft, 1f)
    }

    @Test
    fun detailOpenedWithoutACardSlidesIn() {
        val restingLeft = cardLeft()
        // Al entrar de lado, la página de debajo se desplaza; al expandirse una tarjeta, no.
        val midLeft = cardLeftWhileOpening {
            rule.runOnUiThread { nav.open(DetailDestination.Album(1, transitionKey = "not-on-screen")) }
        }
        assertTrue("$midLeft", midLeft < restingLeft - 5f)
    }

    private fun cardLeftWhileOpening(open: () -> Unit): Float {
        rule.mainClock.autoAdvance = false
        open()
        rule.mainClock.advanceTimeBy(130)
        val left = cardLeft()
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        return left
    }

    private fun cardLeft(): Float = rule.onNodeWithTag("card").fetchSemanticsNode().positionInRoot.x

    @Test
    fun barFollowsThePagesHoweverTheyAreClosed() {
        fun assertSameStack(size: Int) {
            rule.waitForIdle()
            assertEquals(size, nav.size)
            assertEquals(nav.navigator.backStack, nav.bar.backStack)
        }
        openAlbums(3)
        assertSameStack(3)
        systemBack()
        assertSameStack(2)
        rule.onNodeWithTag("page2").performTouchInput { swipeRight() }
        assertSameStack(1)
        openAlbums(3)
        rule.runOnUiThread { nav.navigator.popTo(0) }
        assertSameStack(0)
    }

    @Test
    fun swipeStartedBetweenTheBarButtonsClosesThePage() {
        openAlbums(1)
        val y = barCenterY()
        rule.onNodeWithTag("page1").performTouchInput { swipe(Offset(width * 0.3f, y), Offset(width * 0.9f, y)) }
        rule.waitForIdle()
        assertEquals(0, nav.size)
        assertEquals(nav.navigator.backStack, nav.bar.backStack)
    }

    @Test
    fun barButtonsKeepTheirTouchesAndTheRestReachesThePage() {
        openAlbums(1)
        rule.onAllNodesWithContentDescription(rule.activity.getString(R.string.cd_more_options)).onLast().performClick()
        rule.waitForIdle()
        assertEquals(0, pageTaps)
        systemBack()
        val y = barCenterY()
        rule.onNodeWithTag("page1").performTouchInput { click(Offset(width / 2f, y)) }
        rule.waitForIdle()
        assertEquals(1, pageTaps)
        assertEquals(1, nav.size)
    }

    private fun barCenterY(): Float = rule.onAllNodesWithTag("avatar", useUnmergedTree = true).onLast()
        .fetchSemanticsNode().boundsInRoot.center.y

    @Test
    fun seeAllIsOneMorePageOfTheHostDrawnByItsArtist() {
        val title = "Songs|A:B"
        openAlbums(1)
        rule.runOnUiThread { catalogPages.getValue(null).second.open(title) }
        rule.waitForIdle()
        assertEquals(2, nav.size)
        assertEquals(nav.navigator.backStack, nav.bar.backStack)
        assertEquals(1L, catalogPages.getValue(title).first)
        systemBack()
        rule.waitForIdle()
        assertEquals(listOf(DetailDestination.Album(1)), nav.toList())
    }

    @Test
    fun artistOpenedByIdKeepsItsNameInTheRoute() {
        val name = "Test|Artist: Ñ"
        val opened = DetailDestination.Artist(generateArtistId(name)).withArtistName()
        assertEquals(DetailDestination.Artist(generateArtistId(name), name = name), opened)
        assertEquals(opened, homeRouteToDetail(encodeHomeRoute(opened.toPersistedValue(), null)))
    }

    @Test
    fun avatarStaysVisibleAndClickableOnEveryPage() {
        for (depth in 0..2) {
            if (depth > 0) {
                rule.runOnUiThread { nav.open(DetailDestination.Album(depth.toLong())) }
                rule.waitForIdle()
            }
            rule.onAllNodesWithTag("avatar", useUnmergedTree = true).onLast().assertIsDisplayed().performClick()
            rule.waitForIdle()
            rule.onNodeWithText("Settings").performClick()
            rule.waitForIdle()
            assertEquals(depth + 1, avatarClicks)
        }
    }

    class PageModel : ViewModel() {
        var cleared = false
            private set

        override fun onCleared() {
            cleared = true
        }
    }

    private companion object {
        const val CARD_KEY = "test:album-1"
    }
}
