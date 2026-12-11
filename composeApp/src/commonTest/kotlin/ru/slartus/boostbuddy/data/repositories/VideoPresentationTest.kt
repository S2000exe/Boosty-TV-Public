package ru.slartus.boostbuddy.data.repositories

import ru.slartus.boostbuddy.data.repositories.models.videoDisplayTitle
import kotlin.test.Test
import kotlin.test.assertEquals

class VideoPresentationTest {
    @Test
    fun prefersThePublicationTitleAndKeepsClipsDistinct() {
        assertEquals("Название выпуска", videoDisplayTitle(" Название  выпуска ", "IMG_0028.MOV"))
        assertEquals("Название выпуска · Видео 2", videoDisplayTitle("Название выпуска", "part2", 1, 2))
    }

    @Test
    fun usesAReadableVideoTitleWhenThePublicationHasNone() {
        assertEquals("Съёмка на натуре", videoDisplayTitle("", "Съёмка на натуре"))
        assertEquals("Видео", videoDisplayTitle(null, "DSC_1234"))
        assertEquals("Видео 2", videoDisplayTitle("a.mp4", "b.mov", 1, 2))
    }
}
