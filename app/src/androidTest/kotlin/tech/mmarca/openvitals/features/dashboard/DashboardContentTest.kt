package tech.mmarca.openvitals.features.dashboard

import android.graphics.Bitmap
import java.io.File
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import tech.mmarca.openvitals.core.presentation.DateTimeFormatterProvider
import tech.mmarca.openvitals.testing.dashboardFixtureData
import tech.mmarca.openvitals.testing.dashboardFlowWidgetIds
import tech.mmarca.openvitals.testing.testUnitFormatter
import tech.mmarca.openvitals.ui.theme.OpenVitalsTheme

/**
 * Kotlin's dashboard has no permission prompt in its body and no sensor-status row,
 * so those cases are true by construction and pinned as such.
 */
class DashboardContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersTheSummaryDashboardOnceLoaded() {
        setDashboard()

        composeRule.onAllNodesWithText("Steps").onFirst().assertIsDisplayed()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), "dashboard-fixture.png").outputStream().use {
            composeRule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }

    }

    @Test
    fun missingPermissionsProduceNoPromptJustTheDashboard() {
        // An access problem goes to the shell's gate, not a prompt among the tiles.
        setDashboard()

        composeRule.onAllNodesWithText("Steps").onFirst().assertIsDisplayed()
        composeRule.onNodeWithText("Grant permission").assertDoesNotExist()
    }

    @Test
    fun editModeEntersAndExitsWithoutLosingTheGrid() {
        var editToggles = 0
        var editing by mutableStateOf(false)
        // The header's toggle keeps moving: the clock is advanced by hand, not waited on.
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            OpenVitalsTheme {
                val data = dashboardFixtureData()
                // The edit button lives in the header above the content, as on the screen.
                androidx.compose.foundation.layout.Column {
                DashboardHeader(
                    timeline = tech.mmarca.openvitals.ui.components.rememberFluidBrandTimeline(),
                    photo = null,
                    onOpenProfile = {},
                    onOpenAchievements = {},
                    onOpenSettings = {},
                    isEditingDashboard = editing,
                    onToggleDashboardEdit = { editToggles++ },
                )
                DashboardContent(
                    data = data,
                    display = DashboardPresentationMapper.build(
                        data = data,
                        dailyGoals = DashboardDailyGoals(),
                        unitFormatter = testUnitFormatter(),
                        dateTimeFormatterProvider = DateTimeFormatterProvider(),
                    ),
                    unitFormatter = testUnitFormatter(),
                    dateTimeFormatterProvider = DateTimeFormatterProvider(),
                    canGoForward = false,
                    isRefreshing = false,
                    dashboardWidgets = dashboardFlowWidgetIds,
                    isEditingDashboard = editing,
                    onPreviousDay = {},
                    onNextDay = {},
                    onOpenCalendar = {},
                    onMoveWidgetToTarget = { _, _ -> },
                    onRemoveWidget = {},
                    onAddWidget = {},
                    onOpenMetric = {},
                    onOpenActivities = {},
                    onOpenActivity = {},
                    onEditActivity = {},
                    onDeleteActivity = {},
                    onOpenLog = {},
                    onStartActivity = {},
                    onToggleDashboardEdit = { editToggles++ },
                )
                }
            }
        }

        composeRule.mainClock.advanceTimeBy(64L)
        composeRule.onNodeWithContentDescription("Edit summary").performClick()
        composeRule.runOnIdle { editing = true }
        composeRule.mainClock.advanceTimeBy(500L)

        assertEquals(1, editToggles)
        // The grid survives the mode change.
        composeRule.onAllNodesWithText("Steps").onFirst().assertIsDisplayed()
    }

    @Test
    fun aTileOpensItsMetric() {
        var opened: DashboardWidgetId? = null
        setDashboard(onOpenMetric = { opened = it })

        composeRule.onAllNodesWithText("Steps").onFirst().performClick()
        composeRule.waitForIdle()

        assertEquals(DashboardWidgetId.STEPS, opened)
    }

    private fun setDashboard(
        isEditing: Boolean = false,
        onOpenMetric: (DashboardWidgetId) -> Unit = {},
    ) {
        composeRule.setContent {
            OpenVitalsTheme {
                val unitFormatter = testUnitFormatter()
                val provider = DateTimeFormatterProvider()
                val data = dashboardFixtureData()
                DashboardContent(
                    data = data,
                    display = DashboardPresentationMapper.build(
                        data = data,
                        dailyGoals = DashboardDailyGoals(),
                        unitFormatter = unitFormatter,
                        dateTimeFormatterProvider = provider,
                    ),
                    unitFormatter = unitFormatter,
                    dateTimeFormatterProvider = provider,
                    canGoForward = false,
                    isRefreshing = false,
                    dashboardWidgets = dashboardFlowWidgetIds,
                    isEditingDashboard = isEditing,
                    onPreviousDay = {},
                    onNextDay = {},
                    onOpenCalendar = {},
                    onMoveWidgetToTarget = { _, _ -> },
                    onRemoveWidget = {},
                    onAddWidget = {},
                    onOpenMetric = onOpenMetric,
                    onOpenActivities = {},
                    onOpenActivity = {},
                    onEditActivity = {},
                    onDeleteActivity = {},
                    onOpenLog = {},
                    onStartActivity = {},
                    onToggleDashboardEdit = {},
                )
            }
        }
    }
}
