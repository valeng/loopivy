package io.github.valeng.loopivy.core

/** What someone still has to do before Loopivy can show a wallpaper. */
public enum class SetupStep {
    INSTALL_PROJECTIVY,

    /** The provider API has no way to report Premium, so the user has to confirm it. */
    CONFIRM_PREMIUM,
    CHOOSE_LOOPIVY,
}

public fun setupSteps(projectivyInstalled: Boolean): List<SetupStep> =
    if (projectivyInstalled) SetupStep.entries - SetupStep.INSTALL_PROJECTIVY else SetupStep.entries
