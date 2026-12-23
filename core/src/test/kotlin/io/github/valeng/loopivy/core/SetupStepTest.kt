package io.github.valeng.loopivy.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupStepTest {
    @Test
    fun `without Projectivy the first step is to install it`() {
        assertEquals(
            listOf(SetupStep.INSTALL_PROJECTIVY, SetupStep.CONFIRM_PREMIUM, SetupStep.CHOOSE_LOOPIVY),
            setupSteps(projectivyInstalled = false),
        )
    }

    @Test
    fun `with Projectivy installed only Premium and the wallpaper source remain`() {
        assertEquals(
            listOf(SetupStep.CONFIRM_PREMIUM, SetupStep.CHOOSE_LOOPIVY),
            setupSteps(projectivyInstalled = true),
        )
    }
}
