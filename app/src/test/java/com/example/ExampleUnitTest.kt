package com.example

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

class ExampleUnitTest {

    @Test
    fun simulator_generates_220_candles_and_valid_indicators() {
        val stock = SimulatorEngine.initialStocks().first()
        val candles = SimulatorEngine.generateCandles(stock, Timeframe.M5)
        assertEquals(220, candles.size)
        val signal = TechnicalIndicators.computeSignal(candles)
        assertTrue(signal.rsi14 in 0.0..100.0)
        assertTrue(signal.ma20 > 0.0)
        assertTrue(TechnicalIndicators.vwap(candles).size == 220)
        assertTrue(TechnicalIndicators.supertrend(candles).size == 220)
    }

    @Test
    fun charges_calculator_computes_nse_charges_and_position_size() {
        val charges = ChargesCalculator.estimate(OrderSide.BUY, 10, 2945.0, OrderType.MARKET, ProductType.DELIVERY)
        assertTrue(charges.totalCharges > 0.0)
        val (budget, qty) = ChargesCalculator.computePositionSize(100_000.0, 1.0, 1000.0, 980.0)
        assertEquals(1000.0, budget, 0.01)
        assertEquals(50, qty)
    }

    @Test
    fun chat_moderation_flags_scam_spam_and_extracts_stock_chips() {
        val res = ChatModeration.evaluateMessage("Join telegram for guaranteed profit on \$TCS and #RELIANCE")
        assertTrue(res.allowed)
        assertNotNull(res.warningBanner)
        val syms = ChatModeration.extractStockSymbols(res.sanitizedText, setOf("TCS", "RELIANCE", "INFY"))
        assertEquals(listOf("TCS", "RELIANCE"), syms)
    }
}
