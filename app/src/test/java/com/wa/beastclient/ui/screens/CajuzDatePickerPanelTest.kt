package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],application=Application::class,qualifiers="pt-rBR-w411dp-h860dp-xxhdpi")
class CajuzDatePickerPanelTest(private val dark:Boolean,private val largeFont:Boolean) {
    @get:Rule val ui=createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="dark={0}_large={1}")
        fun modes():List<Array<Any>> = listOf(arrayOf<Any>(false,false),arrayOf<Any>(true,false),arrayOf<Any>(false,true))
    }
    private val mode get()=if(largeFont)"large_font" else if(dark)"dark" else "light"
    private fun setup() {
        AppStrings.init(RuntimeEnvironment.getApplication())
        if(largeFont) { RuntimeEnvironment.setQualifiers("pt-rBR-w320dp-h740dp-xxhdpi"); RuntimeEnvironment.setFontScale(1.3f) }
    }
    @Composable private fun Theme(content:@Composable ()->Unit) {
        WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,
            useSystemFont=true,assetManager=LocalContext.current.assets) { Box(Modifier.fillMaxSize()) { content() } }
    }
    @Test fun daySelectionRespectsBoundsAndSavesOnlyOnConfirmation() {
        setup()
        var value by mutableStateOf("2026-12-30")
        val min=LocalDate.of(2026,12,29)
        val max=LocalDate.of(2027,2,4)
        ui.setContent { Theme { BrazilianDateButton(value,com.wa.beastclient.R.string.carluz_picker_date,true,{value=it},minDate=min,maxDate=max) } }
        ui.onNodeWithText("30/12/2026").performClick()
        ui.onNodeWithTag("cajuz-picker-day-2026-12-28").assertIsNotEnabled()
        ui.onNodeWithTag("cajuz-picker-day-2026-12-30").assertIsSelected()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_date_picker_${mode}.png")
        ui.onNodeWithTag("cajuz-picker-next").performClick()
        ui.onNodeWithTag("cajuz-picker-day-2027-01-02").performScrollTo().performClick()
        ui.onNodeWithTag("cajuz-picker-day-2027-01-02").assertIsSelected()
        ui.runOnIdle { assertEquals("2026-12-30",value) }
        ui.onNodeWithTag("cajuz-date-picker-confirm").assertIsDisplayed().performClick()
        ui.runOnIdle{assertEquals("2027-01-02",value)}
        ui.onNodeWithText("02/01/2027").performClick()
        ui.onNodeWithTag("cajuz-picker-month").performClick()
        ui.onNodeWithTag("cajuz-picker-month-2027-02").performScrollTo().performClick()
        ui.onNodeWithTag("cajuz-picker-day-2027-02-05").assertIsNotEnabled()
        ui.onNodeWithTag("cajuz-picker-day-2027-02-04").performScrollTo().performClick()
        ui.onNodeWithTag("cajuz-date-picker-cancel").performClick()
        ui.runOnIdle{assertEquals("2027-01-02",value)}
    }

    @Test fun financeMonthSelectsMonthAndYearWithoutChoosingADay() {
        setup()
        var month by mutableStateOf(YearMonth.of(2026,12))
        ui.setContent { Theme { FinanceMonth(month,Locale.forLanguageTag("pt-BR"),change={month=it}) } }
        ui.onNodeWithTag("finance-month-picker").performClick()
        ui.onNodeWithTag("finance-month-calendar").assertExists()
        ui.onNodeWithTag("cajuz-picker-day-2026-12-01").assertDoesNotExist()
        ui.onNodeWithTag("cajuz-expanded-sheet").captureRoboImage("build/outputs/roborazzi/cajuz_month_picker_${mode}.png")
        ui.onNodeWithTag("cajuz-picker-year").performClick()
        ui.onNodeWithTag("cajuz-picker-year-2027").performScrollTo().performClick()
        ui.onNodeWithTag("cajuz-picker-month-2027-03").performScrollTo().performClick()
        ui.runOnIdle{assertEquals(YearMonth.of(2026,12),month)}
        ui.onNodeWithTag("cajuz-date-picker-confirm").assertIsDisplayed().performClick()
        ui.runOnIdle{assertEquals(YearMonth.of(2027,3),month)}
    }
}
