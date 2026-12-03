package com.handytools.app.tools.gifmaker

import org.junit.Assert.assertEquals
import org.junit.Test

class GifOrderTest {
    @Test fun oneFrameIsWrittenTwiceSoItLoops() = assertEquals(listOf(0, 0), GifEncoder.playOrder(1))
    @Test fun manyFramesKeepTheirOrder() = assertEquals(listOf(0, 1, 2, 3), GifEncoder.playOrder(4))
    @Test fun twoFramesStayTwo() = assertEquals(listOf(0, 1), GifEncoder.playOrder(2))
}
