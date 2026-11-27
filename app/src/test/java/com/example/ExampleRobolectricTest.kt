package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.domain.ChargesCalculator
import com.example.domain.ChatModeration
import com.example.domain.SimulatorEngine
import com.example.domain.TechnicalIndicators
import com.example.model.OrderSide
import com.example.model.OrderType
import com.example.model.ProductType
import com.example.model.Timeframe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches X Trading`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("X Trading", context.getString(R.string.app_name))
    }

    @Test
    fun `simulator generates valid candles and indicators`() {
        val stock = SimulatorEngine.initialStocks().first()
        val candles = SimulatorEngine.generateCandles(stock, Timeframe.M5)
        assertEquals(220, candles.size)
        val signal = TechnicalIndicators.computeSignal(candles)
        assertTrue(signal.rsi14 in 0.0..100.0)
        assertTrue(signal.ma20 > 0.0)
    }

    @Test
    fun `charges calculator computes realistic NSE charges and position size`() {
        val charges = ChargesCalculator.estimate(OrderSide.BUY, 10, 2945.0, OrderType.MARKET, ProductType.DELIVERY)
        assertTrue(charges.totalCharges > 0.0)
        val (budget, qty) = ChargesCalculator.computePositionSize(100_000.0, 1.0, 1000.0, 980.0)
        assertEquals(1000.0, budget, 0.01)
        assertEquals(50, qty)
    }

    @Test
    fun `chat moderation detects scam tips and extracts stock symbols`() {
        val res = ChatModeration.evaluateMessage("Join telegram for guaranteed profit on \$TCS and #RELIANCE")
        assertTrue(res.allowed)
        assertNotNull(res.warningBanner)
        val syms = ChatModeration.extractStockSymbols(res.sanitizedText, setOf("TCS", "RELIANCE", "INFY"))
        assertEquals(listOf("TCS", "RELIANCE"), syms)
    }
}
